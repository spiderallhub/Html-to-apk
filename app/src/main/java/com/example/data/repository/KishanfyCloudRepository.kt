package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.FollowedArtistRecord
import com.example.data.model.LikedSongRecord
import com.example.data.model.ListeningHistoryRecord
import com.example.data.model.PlatformSong
import com.example.data.model.PlaylistSongItem
import com.example.data.model.SavedAlbumRecord
import com.example.data.model.Song
import com.example.data.model.UserPlaylist
import com.example.data.model.UserPreferencesRecord
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class KishanfyCloudRepository(
    internal val db: FirebaseFirestore,
    internal val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    internal fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Sign-In required before accessing Firestore")

    fun isBootstrapAdminEmail(email: String?, emailVerified: Boolean): Boolean =
        emailVerified && email?.trim().equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)

    fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").trim('_')
        return cleaned.ifBlank { UUID.randomUUID().toString() }.take(120)
    }

    suspend fun ensureUserProfileAndPrefs(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val userPath = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val displayName = (user.displayName?.trim()?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore('@')
                ?: "Kishanfy Listener").take(80)
            val email = user.email?.trim().orEmpty().take(160)
            val photoUrl = user.photoUrl?.toString()?.take(800).orEmpty()

            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "role" to "user",
                    "activeStatus" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to displayName,
                        "email" to email,
                        "photoUrl" to photoUrl,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }

            val prefRef = db.collection("userPreferences").document(uid)
            if (!prefRef.get().await().exists()) {
                prefRef.set(
                    mapOf(
                        "userId" to uid,
                        "favoriteGenres" to emptyList<String>(),
                        "favoriteLanguages" to listOf("hindi", "english"),
                        "searchHistory" to emptyList<String>(),
                        "audioQualityKbps" to 320,
                        "explicitAllowed" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrReport(err, OperationType.GET, "users/$userId") }

    fun observeAdminAccess(userId: String): Flow<Boolean> =
        db.collection("admins").document(userId)
            .snapshots()
            .map { it.exists() }
            .catch { emit(false) }

    fun observePublishedSongs(): Flow<List<PlatformSong>> =
        db.collection("songs")
            .whereEqualTo("published", true)
            .snapshots()
            .map { it.toObjects(PlatformSong::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "songs") }

    fun observePublishedArtists(): Flow<List<ArtistProfile>> =
        db.collection("artists")
            .whereEqualTo("published", true)
            .snapshots()
            .map { it.toObjects(ArtistProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "artists") }

    fun observePublishedAlbums(): Flow<List<AlbumModel>> =
        db.collection("albums")
            .whereEqualTo("published", true)
            .snapshots()
            .map { it.toObjects(AlbumModel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "albums") }

    fun observeOwnedPlaylists(userId: String): Flow<List<UserPlaylist>> =
        db.collection("playlists")
            .whereEqualTo("ownerId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(UserPlaylist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt?.seconds ?: 0L }
            }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "playlists") }

    fun observePublicPlaylists(): Flow<List<UserPlaylist>> =
        db.collection("playlists")
            .whereEqualTo("visibility", "public")
            .snapshots()
            .map { snap ->
                snap.toObjects(UserPlaylist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.featured }
            }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "playlists") }

    fun observePlaylistSongs(playlist: UserPlaylist, currentUserId: String): Flow<List<PlaylistSongItem>> = flow {
        val query = if (playlist.ownerId == currentUserId) {
            db.collection("playlistSongs")
                .whereEqualTo("playlistId", playlist.id)
                .whereEqualTo("ownerId", currentUserId)
        } else {
            db.collection("playlistSongs")
                .whereEqualTo("playlistId", playlist.id)
                .whereEqualTo("visibility", "public")
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(PlaylistSongItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.position }
                }
                .catch { err -> rethrowOrReport(err, OperationType.LIST, "playlistSongs") },
        )
    }

    fun observeLikedSongs(userId: String): Flow<List<LikedSongRecord>> =
        db.collection("likedSongs")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(LikedSongRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.likedAt?.seconds ?: 0L }
            }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "likedSongs") }

    fun observeSavedAlbums(userId: String): Flow<List<SavedAlbumRecord>> =
        db.collection("savedAlbums")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(SavedAlbumRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.savedAt?.seconds ?: 0L }
            }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "savedAlbums") }

    fun observeFollowedArtists(userId: String): Flow<List<FollowedArtistRecord>> =
        db.collection("followedArtists")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(FollowedArtistRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.followedAt?.seconds ?: 0L }
            }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "followedArtists") }

    fun observeListeningHistory(userId: String): Flow<List<ListeningHistoryRecord>> =
        db.collection("listeningHistory")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(ListeningHistoryRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.playedAt?.seconds ?: 0L }
            }
            .catch { err -> rethrowOrReport(err, OperationType.LIST, "listeningHistory") }

    fun observeUserPreferences(userId: String): Flow<UserPreferencesRecord?> =
        db.collection("userPreferences").document(userId)
            .snapshots()
            .map { it.toObject(UserPreferencesRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrReport(err, OperationType.GET, "userPreferences/$userId") }

    suspend fun createPlaylist(
        name: String,
        description: String = "",
        coverUrl: String = "",
        visibility: String = "private",
        featured: Boolean = false,
    ): Result<String> {
        val cleanName = name.trim().take(100)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Playlist name is required"))
        val safeVisibility = if (visibility == "public") "public" else "private"
        val docRef = db.collection("playlists").document()
        return try {
            val uid = requireUserId()
            val ownerName = (auth.currentUser?.displayName?.trim()?.ifBlank { null } ?: "Listener").take(80)
            val payload = mapOf(
                "ownerId" to uid,
                "ownerName" to ownerName,
                "name" to cleanName,
                "description" to description.trim().take(400),
                "coverUrl" to coverUrl.trim().take(800),
                "visibility" to safeVisibility,
                "featured" to featured,
                "songCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylist(
        playlistId: String,
        name: String? = null,
        description: String? = null,
        coverUrl: String? = null,
        visibility: String? = null,
        markPlayed: Boolean = false,
    ): Result<Unit> {
        val path = "playlists/$playlistId"
        return try {
            requireUserId()
            require(playlistId.isNotBlank()) { "Playlist ID is blank" }
            val updates = linkedMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (name != null) {
                val trimmed = name.trim().take(100)
                require(trimmed.isNotBlank()) { "Playlist name cannot be empty" }
                updates["name"] = trimmed
            }
            if (description != null) updates["description"] = description.trim().take(400)
            if (coverUrl != null) updates["coverUrl"] = coverUrl.trim().take(800)
            if (visibility != null) updates["visibility"] = if (visibility == "public") "public" else "private"
            if (markPlayed) updates["lastPlayedAt"] = FieldValue.serverTimestamp()
            db.collection("playlists").document(playlistId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        val path = "playlists/$playlistId"
        return try {
            val uid = requireUserId()
            val items = db.collection("playlistSongs")
                .whereEqualTo("playlistId", playlistId)
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            val batch = db.batch()
            items.documents.forEach { batch.delete(it.reference) }
            batch.delete(db.collection("playlists").document(playlistId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addSongToPlaylist(playlist: UserPlaylist, song: Song, position: Int): Result<Unit> {
        val itemId = sanitizeDocId("${playlist.id}_${song.id}")
        val path = "playlistSongs/$itemId"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val itemRef = db.collection("playlistSongs").document(itemId)
            val existed = itemRef.get().await().exists()
            batch.set(
                itemRef,
                mapOf(
                    "playlistId" to playlist.id,
                    "ownerId" to uid,
                    "visibility" to playlist.visibility,
                    "songId" to sanitizeDocId(song.id),
                    "title" to song.title.trim().take(160).ifBlank { "Track" },
                    "artistName" to song.artist.trim().take(120).ifBlank { "Artist" },
                    "albumName" to song.album.trim().take(140),
                    "artworkUrl" to (song.highResArtworkUrl.ifBlank { song.artworkUrl }).take(800),
                    "durationMs" to song.durationMs.coerceAtLeast(0L),
                    "source" to song.source.name,
                    "audioUrl" to song.directStreamUrl.orEmpty().take(1200),
                    "position" to position.coerceAtLeast(0),
                    "addedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (!existed) {
                batch.update(
                    db.collection("playlists").document(playlist.id),
                    mapOf(
                        "songCount" to (playlist.songCount + 1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeSongFromPlaylist(playlist: UserPlaylist, itemId: String): Result<Unit> {
        val path = "playlistSongs/$itemId"
        return try {
            requireUserId()
            val batch = db.batch()
            batch.delete(db.collection("playlistSongs").document(itemId))
            batch.update(
                db.collection("playlists").document(playlist.id),
                mapOf(
                    "songCount" to (playlist.songCount - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun syncLikedSong(song: Song, isLiked: Boolean): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val safeSongId = sanitizeDocId(song.id)
        val docId = sanitizeDocId("${uid}_$safeSongId")
        val docRef = db.collection("likedSongs").document(docId)
        return try {
            if (isLiked) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "songId" to song.id.take(128),
                        "title" to song.title.trim().take(160).ifBlank { "Track" },
                        "artistName" to song.artist.trim().take(120).ifBlank { "Artist" },
                        "albumName" to song.album.trim().take(140),
                        "artworkUrl" to (song.highResArtworkUrl.ifBlank { song.artworkUrl }).take(800),
                        "durationMs" to song.durationMs.coerceAtLeast(0L),
                        "source" to song.source.name,
                        "audioUrl" to song.directStreamUrl.orEmpty().take(1200),
                        "likedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isLiked) OperationType.WRITE else OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setAlbumSaved(album: AlbumModel, saved: Boolean): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val docId = sanitizeDocId("${uid}_${album.id}")
        val docRef = db.collection("savedAlbums").document(docId)
        return try {
            if (saved) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "albumId" to album.id.take(128),
                        "albumName" to album.title.trim().take(140).ifBlank { "Album" },
                        "artistName" to album.artistName.trim().take(100).ifBlank { "Artist" },
                        "artworkUrl" to album.artworkUrl.take(800),
                        "releaseDate" to album.releaseDate.take(32),
                        "savedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (saved) OperationType.CREATE else OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setArtistFollowed(artist: ArtistProfile, followed: Boolean): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val docId = sanitizeDocId("${uid}_${artist.id}")
        val docRef = db.collection("followedArtists").document(docId)
        return try {
            if (followed) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "artistId" to artist.id.take(128),
                        "artistName" to artist.name.trim().take(100).ifBlank { "Artist" },
                        "imageUrl" to artist.imageUrl.take(800),
                        "followedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (followed) OperationType.CREATE else OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordListeningEvent(song: Song): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val docId = sanitizeDocId("${uid}_${song.id}")
        val docRef = db.collection("listeningHistory").document(docId)
        return try {
            val snap = docRef.get().await()
            val payload = mapOf(
                "userId" to uid,
                "songId" to song.id.take(128),
                "title" to song.title.trim().take(160).ifBlank { "Track" },
                "artistName" to song.artist.trim().take(120).ifBlank { "Artist" },
                "albumName" to song.album.trim().take(140),
                "genre" to song.genre.trim().take(60),
                "language" to song.language.trim().take(40),
                "artworkUrl" to (song.highResArtworkUrl.ifBlank { song.artworkUrl }).take(800),
                "durationMs" to song.durationMs.coerceAtLeast(0L),
                "source" to song.source.name,
                "audioUrl" to song.directStreamUrl.orEmpty().take(1200),
                "playCount" to if (snap.exists()) FieldValue.increment(1L) else 1L,
                "playedAt" to FieldValue.serverTimestamp(),
            )
            if (snap.exists()) {
                docRef.update(payload).await()
            } else {
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveSearchQueryHistory(updatedHistory: List<String>, favoriteGenres: List<String>, favoriteLanguages: List<String>, qualityKbps: Int): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val docRef = db.collection("userPreferences").document(uid)
        val safeQuality = if (qualityKbps in listOf(96, 160, 320)) qualityKbps else 320
        return try {
            val snap = docRef.get().await()
            val payload = mapOf(
                "userId" to uid,
                "favoriteGenres" to favoriteGenres.distinct().take(12),
                "favoriteLanguages" to favoriteLanguages.distinct().take(12),
                "searchHistory" to updatedHistory.distinct().take(25),
                "audioQualityKbps" to safeQuality,
                "explicitAllowed" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (snap.exists()) docRef.update(payload).await() else docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    private fun rethrowOrReport(error: Throwable, op: OperationType, path: String): Nothing {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && error is CancellationException) throw error
        handleFirestoreError(fsErr ?: error, op, path)
        throw error
    }

    companion object {
        const val BOOTSTRAP_ADMIN_EMAIL = "kishanparihar8528@gmail.com"
    }
}
