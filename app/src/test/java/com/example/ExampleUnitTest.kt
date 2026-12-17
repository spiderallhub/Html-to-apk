package com.example

import com.example.data.api.LrclibClient
import com.example.data.api.YouTubeDataApiClient
import com.example.data.api.YouTubeSearchResult
import com.example.data.model.MusicSource
import com.example.data.model.Song
import com.example.player.YouTubePlayerController
import com.example.remote.RemoteAction
import com.example.remote.RemoteCommand
import com.example.remote.RemoteTvState
import com.example.remote.TvRemoteClient
import com.example.remote.TvRemoteServer
import com.example.remote.VoiceCommandParser
import com.example.remote.VoiceIntent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun parseLrc_parsesTimestampsChronologically() {
        val raw = """
            [00:12.50]First line
            [01:05.250]Third line
            [00:30.00]Second line
        """.trimIndent()

        val parsed = LrclibClient().parseLrc(raw)
        assertEquals(3, parsed.size)
        assertEquals(12_500L, parsed[0].timeMs)
        assertEquals("First line", parsed[0].text)
        assertEquals(30_000L, parsed[1].timeMs)
        assertEquals("Second line", parsed[1].text)
        assertEquals(65_250L, parsed[2].timeMs)
        assertEquals("Third line", parsed[2].text)
    }

    @Test
    fun voiceCommandParser_recognizesCommandsAndPlayQueries() {
        assertEquals(VoiceIntent.Command(RemoteAction.PAUSE), VoiceCommandParser.parse("pause"))
        assertEquals(VoiceIntent.Command(RemoteAction.NEXT), VoiceCommandParser.parse("agla gana"))
        assertEquals(VoiceIntent.Command(RemoteAction.PREVIOUS), VoiceCommandParser.parse("previous"))
        assertEquals(VoiceIntent.PlayQuery("kesariya"), VoiceCommandParser.parse("play kesariya"))
        assertEquals(VoiceIntent.PlayQuery("apna bana le"), VoiceCommandParser.parse("apna bana le bajao"))
        assertEquals(VoiceIntent.SearchQuery("arijit singh sad"), VoiceCommandParser.parse("arijit singh sad"))
    }

    @Test
    fun remoteServerAndClient_exchangePlayQueueAndStatus() = runBlocking {
        var currentSong: Song? = null
        var isPlaying = false
        val receivedActions = mutableListOf<RemoteAction>()
        val server = TvRemoteServer(
            onStatusRequest = {
                RemoteTvState(
                    deviceName = "Test TV",
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
            },
            onCommand = { cmd ->
                receivedActions.add(cmd.action)
                when (cmd.action) {
                    RemoteAction.PLAY_QUEUE -> {
                        currentSong = cmd.queue.getOrNull(cmd.index)
                        isPlaying = true
                    }
                    RemoteAction.PAUSE -> isPlaying = false
                    else -> Unit
                }
                RemoteTvState(
                    deviceName = "Test TV",
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
            },
        )

        val port = server.start()
        assertTrue(port > 0)
        try {
            val client = TvRemoteClient()
            val sampleSong = Song(
                id = "saavn_99",
                title = "Sample TV Track",
                artist = "Sample Artist",
                source = MusicSource.JIOSAAVN,
            )
            val afterPlay = client.sendCommand(
                host = "127.0.0.1",
                port = port,
                command = RemoteCommand(
                    action = RemoteAction.PLAY_QUEUE,
                    queue = listOf(sampleSong),
                    index = 0,
                ),
            )
            assertNotNull(afterPlay)
            assertEquals("saavn_99", afterPlay?.currentSong?.id)
            assertTrue(afterPlay?.isPlaying == true)

            val afterPause = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.PAUSE))
            assertTrue(afterPause?.isPlaying == false)

            client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.DPAD_UP))
            client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.VOL_UP))
            assertTrue(receivedActions.contains(RemoteAction.DPAD_UP))
            assertTrue(receivedActions.contains(RemoteAction.VOL_UP))

            val polled = client.fetchStatus("127.0.0.1", port)
            assertEquals("Sample TV Track", polled?.currentSong?.title)
        } finally {
            server.release()
        }
    }

    @Test
    fun youtubeDataApiClient_parsesIsoDurationDecodesEntitiesAndValidatesKey() {
        assertEquals(262_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT4M22S"))
        assertEquals(3_725_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT1H2M5S"))
        assertEquals(45_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT45S"))
        assertEquals(
            "Tum Hi Ho & Live 'Acoustic'",
            YouTubeDataApiClient.decodeHtmlEntities("Tum Hi Ho &amp; Live &#39;Acoustic&#39;"),
        )

        val clientNoKey = YouTubeDataApiClient(apiKeyProvider = { "MY_YOUTUBE_API_KEY" })
        assertFalse(clientNoKey.hasValidApiKey())
        val errResult = runBlocking { clientNoKey.searchSongs("Tum Hi Ho") }
        assertTrue(errResult is YouTubeSearchResult.Error && errResult.isKeyMissing)

        val clientWithKey = YouTubeDataApiClient(apiKeyProvider = { "AIzaSyDummyTestKey123456" })
        assertTrue(clientWithKey.hasValidApiKey())
    }

    @Test
    fun youtubePlayerController_mapsErrorCodesAndHelpers() {
        assertEquals(
            "Embedding restricted by video owner",
            YouTubePlayerController.mapYouTubeErrorMessage(150),
        )
        assertEquals(
            "Video unavailable or removed",
            YouTubePlayerController.mapYouTubeErrorMessage(100),
        )
        assertEquals(
            "Invalid video parameter",
            YouTubePlayerController.mapYouTubeErrorMessage(2),
        )

        val cleanedUa = YouTubePlayerController.sanitizeUserAgent(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36",
        )
        assertFalse(cleanedUa.contains("; wv"))
        assertFalse(cleanedUa.contains("Version/4.0"))

        assertTrue(YouTubePlayerController.isAuthOrSignInUrl("https://accounts.google.com/v3/signin/identifier"))
        assertTrue(YouTubePlayerController.isAuthOrSignInUrl("https://www.youtube.com/signin?action_handle_signin=true"))
        assertFalse(YouTubePlayerController.isAuthOrSignInUrl("https://www.youtube.com/embed/BddP6PYo2gs"))
        assertTrue(YouTubePlayerController.isPostSignInYouTubeLanding("https://www.youtube.com/?app=desktop"))
        assertFalse(YouTubePlayerController.isPostSignInYouTubeLanding("https://www.youtube.com/signin"))
    }

    @Test
    fun youtubeTitleCleaner_cleansNoisyTitlesAndMatchesPhonetics() {
        val cleaner = com.example.data.api.YouTubeTitleCleaner
        assertTrue(cleaner.isRecordLabelChannel("T-Series"))
        assertTrue(cleaner.isRecordLabelChannel("SonyMusicIndiaVEVO"))
        assertFalse(cleaner.isRecordLabelChannel("Arijit Singh"))

        val millionaireQueries = cleaner.buildSearchQueries(
            "MILLIONAIRE SONG (Full Video): @YoYoHoneySingh | GLORY | BHUSHAN KUMAR",
            "T-Series",
        )
        assertTrue(millionaireQueries.any { it.equals("millionaire", ignoreCase = true) })

        assertTrue(cleaner.isTitleMatch("O Mahi O Mahi : Dunki | Shah Rukh Khan", "O Maahi"))
        assertTrue(cleaner.isTitleMatch("Aaj Ki Raat | Stree 2 | Tamannaah Bhatia", "Aaj Ki Raat"))
    }

    @Test
    fun youtubeDataApiClient_filtersShortsByDurationAndHashtags() {
        assertTrue(YouTubeDataApiClient.isShortOrClip("Amazing song #shorts", 210_000L))
        assertTrue(YouTubeDataApiClient.isShortOrClip("New Viral Reel", 180_000L))
        assertTrue(YouTubeDataApiClient.isShortOrClip("Kesariya", 58_000L))
        assertFalse(YouTubeDataApiClient.isShortOrClip("Kesariya (Official Video)", 172_000L))
    }

    @Test
    fun remoteServerAndClient_exchangePlayerModeSwitchActions() = runBlocking {
        var mode = "SONG"
        val server = TvRemoteServer(
            onStatusRequest = { RemoteTvState(deviceName = "Test TV", playerMode = mode) },
            onCommand = { cmd ->
                when (cmd.action) {
                    RemoteAction.SET_MODE_VIDEO -> mode = "VIDEO"
                    RemoteAction.SET_MODE_SONG -> mode = "SONG"
                    else -> Unit
                }
                RemoteTvState(deviceName = "Test TV", playerMode = mode)
            },
        )
        val port = server.start()
        try {
            val client = TvRemoteClient()
            val afterVideo = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.SET_MODE_VIDEO))
            assertEquals("VIDEO", afterVideo?.playerMode)

            val afterSong = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.SET_MODE_SONG))
            assertEquals("SONG", afterSong?.playerMode)
        } finally {
            server.release()
        }
    }

    @Test
    fun youtubeTitleCleaner_matchesArtistDashSongAndPipeFormats() {
        val cleaner = com.example.data.api.YouTubeTitleCleaner
        assertTrue(cleaner.isTitleMatch("Diljit Dosanjh - Born to Shine (Official Music Video)", "Born to Shine"))
        assertTrue(cleaner.isTitleMatch("Coke Studio | Season 14 | Pasoori | Ali Sethi x Shae Gill", "Pasoori"))
        val queries = cleaner.buildSearchQueries("The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO")
        assertTrue(queries.any { it.contains("Blinding Lights", ignoreCase = true) })
    }

    @Test
    fun musicRepository_keepsCatalogResultsAnchoredAheadOfYouTubeAdditions() {
        val repo = com.example.data.repository.MusicRepository()
        val catalog = listOf(
            Song(id = "saavn_1", title = "Kesariya", artist = "Arijit Singh", source = MusicSource.JIOSAAVN),
            Song(id = "saavn_2", title = "Kesariya (Dance Mix)", artist = "Arijit Singh", source = MusicSource.JIOSAAVN),
        )
        val youtube = listOf(
            Song(id = "yt_1", title = "Kesariya Official Video", artist = "Sony Music India", source = MusicSource.YOUTUBE),
            Song(id = "yt_2", title = "Kesariya Lofi Version", artist = "Chill Channel", source = MusicSource.YOUTUBE),
        )
        val combined = repo.combineStableSearchResults("Kesariya", catalog, youtube, limit = 40)
        assertEquals("saavn_1", combined.first().id)
        assertEquals("saavn_2", combined[1].id)
        assertTrue(combined.any { it.id == "yt_1" })
        assertTrue(combined.any { it.id == "yt_2" })
    }

    @Test
    fun youtubeDataApiClient_prefersOfficialMusicVideoOverTopicAudioAndLyrics() {
        val topicAudio = Song(
            id = "topic_id",
            title = "Kesariya",
            artist = "Arijit Singh - Topic",
            durationMs = 268_000L,
            source = MusicSource.YOUTUBE,
        )
        val lyricUpload = Song(
            id = "lyric_id",
            title = "Kesariya (Lyrical Video)",
            artist = "Random Lyrics Channel",
            durationMs = 268_000L,
            source = MusicSource.YOUTUBE,
        )
        val unrelatedMv = Song(
            id = "other_id",
            title = "Deva Deva (Official Music Video)",
            artist = "Sony Music India",
            durationMs = 172_000L,
            source = MusicSource.YOUTUBE,
        )
        // Edited music video is 96s shorter than album audio — should STILL win easily!
        val officialMv = Song(
            id = "mv_id",
            title = "Kesariya (Official Video) | Brahmastra | Arijit Singh",
            artist = "Sony Music India",
            durationMs = 172_000L,
            source = MusicSource.YOUTUBE,
        )

        val mvScore = YouTubeDataApiClient.scoreMusicVideoCandidate(officialMv, 268_000L, "Kesariya", "Arijit Singh")
        val topicScore = YouTubeDataApiClient.scoreMusicVideoCandidate(topicAudio, 268_000L, "Kesariya", "Arijit Singh")
        val lyricScore = YouTubeDataApiClient.scoreMusicVideoCandidate(lyricUpload, 268_000L, "Kesariya", "Arijit Singh")
        val unrelatedScore = YouTubeDataApiClient.scoreMusicVideoCandidate(unrelatedMv, 268_000L, "Kesariya", "Arijit Singh")

        assertTrue(mvScore > topicScore)
        assertTrue(mvScore > lyricScore)
        assertTrue(mvScore > unrelatedScore)
        assertTrue(mvScore > 150)
        assertTrue(topicScore < 0)
        assertTrue(unrelatedScore < 0)
    }

    @Test
    fun youtubeDataApiClient_extractsYtInitialDataAndParsesLengthText() {
        val html = """
            <html><head></head><body>
            <script>var ytInitialData = {"contents":{"nested":"ok"}};</script>
            </body></html>
        """.trimIndent()
        val extracted = YouTubeDataApiClient.extractYtInitialDataJson(html)
        assertEquals("""{"contents":{"nested":"ok"}}""", extracted)
        assertEquals(204_000L, YouTubeDataApiClient.parseLengthTextMs("3:24"))
        assertEquals(3_725_000L, YouTubeDataApiClient.parseLengthTextMs("1:02:05"))
    }

    @Test
    fun youtubeDataApiClient_separatesSequelMoviesReleaseYearsAndFullLengthVideos() {
        val bhoolOriginalMv = Song(
            id = "orig_bb",
            title = "Mere Dholna Full Video | Bhool Bhulaiyaa | Vidya Balan | Shreya Ghoshal",
            artist = "T-Series",
            durationMs = 315_000L,
            source = MusicSource.YOUTUBE,
        )
        val bhool3RemakeMv = Song(
            id = "remake_bb3",
            title = "Mere Dholna 3.0 (Official Video) | Bhool Bhulaiyaa 3 | Kartik Aaryan, Vidya Balan",
            artist = "T-Series",
            durationMs = 240_000L,
            source = MusicSource.YOUTUBE,
        )

        val origScore = YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = bhoolOriginalMv,
            targetDurationMs = 310_000L,
            targetTitle = "Mere Dholna",
            targetArtist = "Shreya Ghoshal",
            targetAlbum = "Bhool Bhulaiyaa",
            targetYear = "2007",
        )
        val remakeScore = YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = bhool3RemakeMv,
            targetDurationMs = 310_000L,
            targetTitle = "Mere Dholna",
            targetArtist = "Shreya Ghoshal",
            targetAlbum = "Bhool Bhulaiyaa",
            targetYear = "2007",
        )
        assertTrue(origScore > remakeScore)
        assertTrue(origScore > 200)
        assertTrue(remakeScore < 60)

        // Reverse: Bhool Bhulaiyaa 3 target selects 3.0 and rejects 2007 edition
        val remakeScoreForBb3 = YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = bhool3RemakeMv,
            targetDurationMs = 242_000L,
            targetTitle = "Mere Dholna 3.0",
            targetArtist = "Sonu Nigam",
            targetAlbum = "Bhool Bhulaiyaa 3",
            targetYear = "2024",
        )
        val origScoreForBb3 = YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = bhoolOriginalMv,
            targetDurationMs = 242_000L,
            targetTitle = "Mere Dholna 3.0",
            targetArtist = "Sonu Nigam",
            targetAlbum = "Bhool Bhulaiyaa 3",
            targetYear = "2024",
        )
        assertTrue(remakeScoreForBb3 > origScoreForBb3)

        // Full video matching duration beats short edited promo cut
        val fullVideo = Song(
            id = "full_len",
            title = "Tauba Tauba Full Video | Bad Newz (2024)",
            artist = "T-Series",
            durationMs = 210_000L,
            source = MusicSource.YOUTUBE,
        )
        val shortVideo = Song(
            id = "short_cut",
            title = "Tauba Tauba Official Video",
            artist = "T-Series",
            durationMs = 120_000L,
            source = MusicSource.YOUTUBE,
        )
        val fullScore = YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = fullVideo,
            targetDurationMs = 207_000L,
            targetTitle = "Tauba Tauba",
            targetYear = "2024",
        )
        val shortScore = YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = shortVideo,
            targetDurationMs = 207_000L,
            targetTitle = "Tauba Tauba",
            targetYear = "2024",
        )
        assertTrue(fullScore > shortScore)
    }

    @Test
    fun remoteServerAndClient_exchangeFullscreenToggleAction() = runBlocking {
        var fullscreen = false
        val server = TvRemoteServer(
            onStatusRequest = { RemoteTvState(deviceName = "Test TV", playerMode = "VIDEO", isVideoFullscreen = fullscreen) },
            onCommand = { cmd ->
                if (cmd.action == RemoteAction.TOGGLE_FULLSCREEN) {
                    fullscreen = !fullscreen
                }
                RemoteTvState(deviceName = "Test TV", playerMode = "VIDEO", isVideoFullscreen = fullscreen)
            },
        )
        val port = server.start()
        try {
            val client = TvRemoteClient()
            val afterEnter = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.TOGGLE_FULLSCREEN))
            assertTrue(afterEnter?.isVideoFullscreen == true)

            val afterExit = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.TOGGLE_FULLSCREEN))
            assertFalse(afterExit?.isVideoFullscreen == true)
        } finally {
            server.release()
        }
    }

    @Test
    fun songDownloader_formatsLrcAndSelectsPreferredQuality() {
        val synced = com.example.data.model.LyricsResult(
            syncedLines = listOf(
                com.example.data.model.LyricLine(timeMs = 12_340L, text = "Line one"),
                com.example.data.model.LyricLine(timeMs = 65_500L, text = "Line two"),
            ),
        )
        val lrcPair = com.example.data.repository.SongDownloader.formatLyricsPayload(synced)
        assertNotNull(lrcPair)
        assertEquals("lrc", lrcPair?.first)
        assertTrue(lrcPair?.second?.contains("[00:12.34]Line one") == true)
        assertTrue(lrcPair?.second?.contains("[01:05.50]Line two") == true)

        val plainOnly = com.example.data.model.LyricsResult(plainLyrics = "Plain verse")
        val txtPair = com.example.data.repository.SongDownloader.formatLyricsPayload(plainOnly)
        assertEquals("txt", txtPair?.first)
        assertEquals("Plain verse", txtPair?.second)

        val candidates = listOf(
            com.example.data.api.StreamCandidate(url = "https://aac.saavncdn.com/1/song_96.mp4"),
            com.example.data.api.StreamCandidate(url = "https://aac.saavncdn.com/1/song_320.mp4"),
            com.example.data.api.StreamCandidate(url = "https://aac.saavncdn.com/1/song_160.mp4"),
        )
        val ordered160 = com.example.data.repository.SongDownloader.selectPreferredDownloadCandidates(candidates, 160)
        assertEquals("https://aac.saavncdn.com/1/song_160.mp4", ordered160.first().url)
        val ordered320 = com.example.data.repository.SongDownloader.selectPreferredDownloadCandidates(candidates, 320)
        assertEquals("https://aac.saavncdn.com/1/song_320.mp4", ordered320.first().url)
    }

    @Test
    fun remoteServerAndClient_exchangeDownloadShuffleRepeatAndSpeedActions() = runBlocking {
        val downloaded = mutableSetOf<String>()
        var shuffle = false
        var repeat = "OFF"
        var speed = 1.0f
        var notice: String? = null
        val server = TvRemoteServer(
            onStatusRequest = {
                RemoteTvState(
                    deviceName = "Test TV",
                    downloadedSongIds = downloaded.toSet(),
                    isShuffleEnabled = shuffle,
                    repeatMode = repeat,
                    playbackSpeed = speed,
                    lastNotice = notice,
                )
            },
            onCommand = { cmd ->
                when (cmd.action) {
                    RemoteAction.DOWNLOAD_SONG -> {
                        cmd.song?.id?.let { downloaded.add(it) }
                        notice = "Downloaded ${cmd.song?.title}"
                    }
                    RemoteAction.TOGGLE_SHUFFLE -> shuffle = !shuffle
                    RemoteAction.CYCLE_REPEAT -> {
                        repeat = when (repeat) {
                            "OFF" -> "ALL"
                            "ALL" -> "ONE"
                            else -> "OFF"
                        }
                    }
                    RemoteAction.SET_SPEED -> speed = cmd.playbackSpeed ?: 1.0f
                    else -> Unit
                }
                RemoteTvState(
                    deviceName = "Test TV",
                    downloadedSongIds = downloaded.toSet(),
                    isShuffleEnabled = shuffle,
                    repeatMode = repeat,
                    playbackSpeed = speed,
                    lastNotice = notice,
                )
            },
        )
        val port = server.start()
        try {
            val client = TvRemoteClient()
            val song = Song(id = "saavn_dl_1", title = "Apna Bana Le", artist = "Arijit Singh")
            val afterDl = client.sendCommand(
                "127.0.0.1",
                port,
                RemoteCommand(action = RemoteAction.DOWNLOAD_SONG, song = song),
            )
            assertTrue(afterDl?.downloadedSongIds?.contains("saavn_dl_1") == true)
            assertEquals("Downloaded Apna Bana Le", afterDl?.lastNotice)

            val afterShuffle = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.TOGGLE_SHUFFLE))
            assertTrue(afterShuffle?.isShuffleEnabled == true)

            val afterRepeatAll = client.sendCommand("127.0.0.1", port, RemoteCommand(RemoteAction.CYCLE_REPEAT))
            assertEquals("ALL", afterRepeatAll?.repeatMode)

            val afterSpeed = client.sendCommand(
                "127.0.0.1",
                port,
                RemoteCommand(action = RemoteAction.SET_SPEED, playbackSpeed = 1.25f),
            )
            assertEquals(1.25f, afterSpeed?.playbackSpeed ?: 0f, 0.01f)
        } finally {
            server.release()
        }
    }

    @Test
    fun youtubeDataApiClient_penalizesLiveAndTeaserInFavorOfOfficialVideo() {
        val official = Song(
            id = "mv_real",
            title = "Aaj Ki Raat (Full Video) | Stree 2 | Tamannaah Bhatia",
            artist = "Saregama Music",
            durationMs = 225_000L,
            source = MusicSource.YOUTUBE,
        )
        val liveStage = Song(
            id = "mv_live",
            title = "Aaj Ki Raat Live Concert Performance Stage Show",
            artist = "Event Channel",
            durationMs = 225_000L,
            source = MusicSource.YOUTUBE,
        )
        val teaser = Song(
            id = "mv_teaser",
            title = "Aaj Ki Raat Official Teaser Promo",
            artist = "Saregama Music",
            durationMs = 75_000L,
            source = MusicSource.YOUTUBE,
        )
        val scoreOfficial = YouTubeDataApiClient.scoreMusicVideoCandidate(official, 225_000L, "Aaj Ki Raat", "Madhubanti Bagchi")
        val scoreLive = YouTubeDataApiClient.scoreMusicVideoCandidate(liveStage, 225_000L, "Aaj Ki Raat", "Madhubanti Bagchi")
        val scoreTeaser = YouTubeDataApiClient.scoreMusicVideoCandidate(teaser, 225_000L, "Aaj Ki Raat", "Madhubanti Bagchi")
        assertTrue(scoreOfficial > scoreLive)
        assertTrue(scoreOfficial > scoreTeaser)
    }

    @Test
    fun ruleBasedRecommendationEngine_ranksAffinityAndBuildsArtistsAlbums() {
        val engine = com.example.data.repository.RuleBasedRecommendationEngine()
        val songs = listOf(
            Song(
                id = "s_pop",
                title = "Sunset Beats",
                artist = "Nova",
                album = "Midnight",
                genre = "Synthwave",
                language = "english",
                releaseYear = "2025",
            ),
            Song(
                id = "s_followed",
                title = "Tum Hi Ho",
                artist = "Arijit Singh",
                album = "Aashiqui 2",
                genre = "Romantic",
                language = "hindi",
                releaseYear = "2013",
            ),
        )
        val platformSong = com.example.data.model.PlatformSong(
            id = "p_feat",
            title = "Kishanfy Exclusive",
            artistName = "Arijit Singh",
            albumName = "Signature",
            genre = "Romantic",
            language = "hindi",
            audioUrl = "https://cdn.example.com/exclusive.mp3",
            featured = true,
            trending = true,
            published = true,
        )
        val snapshot = engine.buildRecommendations(
            candidateSongs = songs,
            platformSongs = listOf(platformSong),
            artists = emptyList(),
            albums = emptyList(),
            publicPlaylists = emptyList(),
            likedSongs = listOf(songs[1]),
            history = listOf(
                com.example.data.model.ListeningHistoryRecord(
                    id = "s_followed",
                    userId = "u1",
                    songId = "s_followed",
                    title = "Tum Hi Ho",
                    artistName = "Arijit Singh",
                    genre = "Romantic",
                    language = "hindi",
                    playCount = 6L,
                ),
            ),
            followedArtists = listOf(
                com.example.data.model.FollowedArtistRecord(
                    id = "art_arijit",
                    userId = "u1",
                    artistId = "art_arijit",
                    artistName = "Arijit Singh",
                ),
            ),
            preferences = com.example.data.model.UserPreferencesRecord(
                userId = "u1",
                favoriteGenres = listOf("Romantic"),
                favoriteLanguages = listOf("hindi"),
            ),
            recentLocalSongs = listOf(songs[0]),
        )

        assertTrue(snapshot.personalizedSongs.isNotEmpty())
        assertEquals("Arijit Singh", snapshot.personalizedSongs.first().artist)
        assertTrue(snapshot.trendingSongs.any { it.id == "kf_p_feat" })
        assertTrue(snapshot.continueListening.any { it.id == "s_followed" })
        assertTrue(snapshot.featuredArtists.any { it.name == "Arijit Singh" })
        assertTrue(snapshot.newReleases.any { it.title == "Midnight" })
    }
}

