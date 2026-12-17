package com.example.data.repository

import com.example.data.model.AlbumModel
import com.example.data.model.ArtistProfile
import com.example.data.model.ListeningHistoryRecord
import com.example.data.model.PlatformSong
import com.example.data.model.UserPlaylist
import com.example.data.model.UserProfile
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AdminCatalogRepository(
    private val cloud: KishanfyCloudRepository,
) {
    private val db get() = cloud.db

    fun observeAllUsersForAdmin(): Flow<List<UserProfile>> =
        db.collection("users")
            .snapshots()
            .map { it.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrHandle(err, "users") }

    fun observeAllSongsForAdmin(): Flow<List<PlatformSong>> =
        db.collection("songs")
            .snapshots()
            .map { snap ->
                snap.toObjects(PlatformSong::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt?.seconds ?: 0L }
            }
            .catch { err -> rethrowOrHandle(err, "songs") }

    fun observeAllArtistsForAdmin(): Flow<List<ArtistProfile>> =
        db.collection("artists")
            .snapshots()
            .map { it.toObjects(ArtistProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrHandle(err, "artists") }

    fun observeAllAlbumsForAdmin(): Flow<List<AlbumModel>> =
        db.collection("albums")
            .snapshots()
            .map { it.toObjects(AlbumModel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrHandle(err, "albums") }

    fun observeAllHistoryForAdmin(): Flow<List<ListeningHistoryRecord>> =
        db.collection("listeningHistory")
            .snapshots()
            .map { it.toObjects(ListeningHistoryRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { err -> rethrowOrHandle(err, "listeningHistory") }

    suspend fun upsertSong(
        existingId: String?,
        title: String,
        artistName: String,
        artistId: String = "",
        albumName: String = "",
        albumId: String = "",
        description: String = "",
        genre: String = "",
        language: String = "",
        durationMs: Long,
        audioUrl: String,
        artworkUrl: String = "",
        releaseYear: String = "",
        featured: Boolean,
        trending: Boolean,
        published: Boolean = true,
    ): Result<String> {
        val cleanTitle = title.trim().take(160)
        val cleanArtist = artistName.trim().take(120)
        val cleanAudio = audioUrl.trim().take(1200)
        if (cleanTitle.isBlank() || cleanArtist.isBlank() || cleanAudio.isBlank()) {
            return Result.failure(IllegalArgumentException("Title, artist, and audio URL/file are required"))
        }
        val docRef = if (!existingId.isNullOrBlank()) {
            db.collection("songs").document(existingId)
        } else {
            db.collection("songs").document()
        }
        return try {
            val uid = cloud.requireUserId()
            if (existingId.isNullOrBlank()) {
                docRef.set(
                    mapOf(
                        "title" to cleanTitle,
                        "artistName" to cleanArtist,
                        "artistId" to artistId.trim().take(128),
                        "albumName" to albumName.trim().take(140),
                        "albumId" to albumId.trim().take(128),
                        "description" to description.trim().take(1000),
                        "genre" to genre.trim().take(60),
                        "language" to language.trim().take(40),
                        "durationMs" to durationMs.coerceIn(0L, 36_000_000L),
                        "audioUrl" to cleanAudio,
                        "artworkUrl" to artworkUrl.trim().take(800),
                        "releaseYear" to releaseYear.trim().take(12),
                        "featured" to featured,
                        "trending" to trending,
                        "published" to published,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "title" to cleanTitle,
                        "artistName" to cleanArtist,
                        "artistId" to artistId.trim().take(128),
                        "albumName" to albumName.trim().take(140),
                        "albumId" to albumId.trim().take(128),
                        "description" to description.trim().take(1000),
                        "genre" to genre.trim().take(60),
                        "language" to language.trim().take(40),
                        "durationMs" to durationMs.coerceIn(0L, 36_000_000L),
                        "audioUrl" to cleanAudio,
                        "artworkUrl" to artworkUrl.trim().take(800),
                        "releaseYear" to releaseYear.trim().take(12),
                        "featured" to featured,
                        "trending" to trending,
                        "published" to published,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteSong(songId: String): Result<Unit> = runCatchingFirestore("songs/$songId", OperationType.DELETE) {
        cloud.requireUserId()
        db.collection("songs").document(songId).delete().await()
    }

    suspend fun upsertArtist(
        existingId: String?,
        name: String,
        imageUrl: String,
        biography: String,
        genre: String,
        featured: Boolean,
        published: Boolean = true,
    ): Result<String> {
        val cleanName = name.trim().take(100)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Artist name required"))
        val docRef = if (!existingId.isNullOrBlank()) {
            db.collection("artists").document(existingId)
        } else {
            db.collection("artists").document()
        }
        return try {
            val uid = cloud.requireUserId()
            if (existingId.isNullOrBlank()) {
                docRef.set(
                    mapOf(
                        "name" to cleanName,
                        "imageUrl" to imageUrl.trim().take(800),
                        "biography" to biography.trim().take(2000),
                        "genre" to genre.trim().take(60),
                        "featured" to featured,
                        "published" to published,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "imageUrl" to imageUrl.trim().take(800),
                        "biography" to biography.trim().take(2000),
                        "genre" to genre.trim().take(60),
                        "featured" to featured,
                        "published" to published,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteArtist(artistId: String): Result<Unit> = runCatchingFirestore("artists/$artistId", OperationType.DELETE) {
        cloud.requireUserId()
        db.collection("artists").document(artistId).delete().await()
    }

    suspend fun upsertAlbum(
        existingId: String?,
        title: String,
        artistName: String,
        artistId: String = "",
        artworkUrl: String,
        releaseDate: String,
        genre: String,
        featured: Boolean,
        newRelease: Boolean,
        published: Boolean = true,
    ): Result<String> {
        val cleanTitle = title.trim().take(140)
        val cleanArtist = artistName.trim().take(100)
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) {
            return Result.failure(IllegalArgumentException("Album title and artist name required"))
        }
        val docRef = if (!existingId.isNullOrBlank()) {
            db.collection("albums").document(existingId)
        } else {
            db.collection("albums").document()
        }
        return try {
            val uid = cloud.requireUserId()
            if (existingId.isNullOrBlank()) {
                docRef.set(
                    mapOf(
                        "title" to cleanTitle,
                        "artistId" to artistId.trim().take(128),
                        "artistName" to cleanArtist,
                        "artworkUrl" to artworkUrl.trim().take(800),
                        "releaseDate" to releaseDate.trim().take(32),
                        "genre" to genre.trim().take(60),
                        "featured" to featured,
                        "newRelease" to newRelease,
                        "published" to published,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "title" to cleanTitle,
                        "artistId" to artistId.trim().take(128),
                        "artistName" to cleanArtist,
                        "artworkUrl" to artworkUrl.trim().take(800),
                        "releaseDate" to releaseDate.trim().take(32),
                        "genre" to genre.trim().take(60),
                        "featured" to featured,
                        "newRelease" to newRelease,
                        "published" to published,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteAlbum(albumId: String): Result<Unit> = runCatchingFirestore("albums/$albumId", OperationType.DELETE) {
        cloud.requireUserId()
        db.collection("albums").document(albumId).delete().await()
    }

    suspend fun togglePlaylistFeatured(playlist: UserPlaylist, featured: Boolean): Result<Unit> =
        runCatchingFirestore("playlists/${playlist.id}", OperationType.UPDATE) {
            cloud.requireUserId()
            db.collection("playlists").document(playlist.id).update(
                mapOf(
                    "featured" to featured,
                    "visibility" to if (featured) "public" else playlist.visibility,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }

    suspend fun setUserAdminRole(targetUser: UserProfile, makeAdmin: Boolean): Result<Unit> =
        runCatchingFirestore("users/${targetUser.userId}", OperationType.UPDATE) {
            cloud.requireUserId()
            val batch = db.batch()
            val adminRef = db.collection("admins").document(targetUser.userId)
            if (makeAdmin) {
                batch.set(
                    adminRef,
                    mapOf(
                        "uid" to targetUser.userId,
                        "email" to targetUser.email.take(160),
                        "role" to "admin",
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else {
                batch.delete(adminRef)
            }
            batch.update(
                db.collection("users").document(targetUser.userId),
                mapOf(
                    "role" to if (makeAdmin) "admin" else "user",
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
        }

    private suspend inline fun runCatchingFirestore(
        path: String,
        op: OperationType,
        crossinline block: suspend () -> Unit,
    ): Result<Unit> {
        return try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, path)
            Result.failure(e)
        }
    }

    private fun rethrowOrHandle(error: Throwable, path: String): Nothing {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && error is CancellationException) throw error
        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
        throw error
    }
}
