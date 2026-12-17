package com.example

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.layout.size
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.data.api.AudiusClient
import com.example.data.api.SaavnClient
import com.example.data.model.HomeSection
import com.example.data.model.MusicSource
import com.example.data.model.Song
import com.example.data.repository.LocalMusicPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Kishanfy", appName)
    }

    @Test
    fun `decryptMediaUrl upgrades to https and 320kbps`() {
        val sampleUrl = "http://aac.saavncdn.com/123/sample_track_96.mp4"
        val keySpec = SecretKeySpec("38346591".toByteArray(Charsets.UTF_8), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = Base64.encodeToString(cipher.doFinal(sampleUrl.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

        val decrypted = SaavnClient().decryptMediaUrl(encrypted, prefer320kbps = true)
        assertEquals("https://aac.saavncdn.com/123/sample_track_320.mp4", decrypted)
    }

    @Test
    fun `home sections cache round trip succeeds`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LocalMusicPrefs(context)
        val sections = listOf(
            HomeSection(
                id = "viral_india",
                title = "Viral 50 India",
                songs = listOf(
                    Song(
                        id = "saavn_1",
                        title = "Test Song",
                        artist = "Test Artist",
                        source = MusicSource.JIOSAAVN,
                        language = "hindi",
                    ),
                ),
            ),
        )
        prefs.saveHomeSections(sections, savedAtMs = 123_456L)
        val loaded = prefs.loadHomeSections()
        assertNotNull(loaded)
        assertEquals(123_456L, loaded?.savedAtMs)
        assertEquals(1, loaded?.sections?.size)
        assertEquals("Test Song", loaded?.sections?.firstOrNull()?.songs?.firstOrNull()?.title)
    }

    @Test
    fun `connected tv device persistence round trip and clear`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LocalMusicPrefs(context)
        val device = com.example.remote.DiscoveredTvDevice(
            serviceName = "Kishanfy TV",
            host = "192.168.1.42",
            port = 8765,
        )
        prefs.saveConnectedTvDevice(device)
        assertEquals(device, prefs.loadConnectedTvDevice())
        prefs.saveConnectedTvDevice(null)
        assertEquals(null, prefs.loadConnectedTvDevice())
    }

    @Test
    fun `youTubePlayerController reuses single WebView instance and preserves displaySong with startPosition`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = com.example.player.YouTubePlayerController(onRequestNextTrack = {})
        val first = controller.getOrCreateWebView(context) as android.webkit.WebView
        val second = controller.getOrCreateWebView(context)
        assertEquals(first, second)
        assertEquals(false, first.settings.userAgentString.contains("; wv)"))

        val displaySong = Song(
            id = "saavn_555",
            title = "Kesariya",
            artist = "Arijit Singh",
            durationMs = 268_000L,
            source = MusicSource.JIOSAAVN,
        )
        controller.playSong(
            displaySong = displaySong,
            videoId = "BddP6PYo2gs",
            queue = listOf(displaySong),
            index = 0,
            startPositionMs = 42_000L,
        )
        assertEquals("saavn_555", controller.state.value.currentSong?.id)
        assertEquals(42_000L, controller.state.value.positionMs)
        assertEquals(true, controller.state.value.isBuffering)

        controller.setVolume(0.65f)
        assertEquals(0.65f, controller.state.value.volume, 0.01f)

        controller.seekTo(45_000L)
        assertEquals(45_000L, controller.state.value.positionMs)

        controller.release()
    }

    @Test
    fun `musicRepository returns youtube video id directly for YOUTUBE songs`() = kotlinx.coroutines.runBlocking {
        val repo = com.example.data.repository.MusicRepository()
        val ytSong = Song(
            id = "BddP6PYo2gs",
            title = "Kesariya",
            artist = "Sony Music India",
            source = MusicSource.YOUTUBE,
        )
        val result = repo.findYouTubeVideoCandidates(ytSong)
        assertEquals(
            com.example.data.repository.YouTubeVideoLookupResult.Found(listOf("BddP6PYo2gs")),
            result,
        )
    }

    @Test
    fun `youtubeDataApiClient parses search snippets and video details`() {
        val searchJson = """
            {
              "items": [
                {
                  "id": { "videoId": "dQw4w9WgXcQ" },
                  "snippet": {
                    "title": "Tum Hi Ho &amp; Live &#39;Acoustic&#39;",
                    "channelTitle": "T-Series",
                    "thumbnails": {
                      "medium": { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg" },
                      "high": { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val detailsJson = """
            {
              "items": [
                {
                  "id": "dQw4w9WgXcQ",
                  "contentDetails": { "duration": "PT4M22S" },
                  "status": { "embeddable": true }
                },
                {
                  "id": "blocked123",
                  "contentDetails": { "duration": "PT1H2M5S" },
                  "status": { "embeddable": false }
                }
              ]
            }
        """.trimIndent()

        val client = com.example.data.api.YouTubeDataApiClient(apiKeyProvider = { "MY_YOUTUBE_API_KEY" })
        val parsedSongs = client.parseSearchSnippetItems(searchJson)
        assertEquals(1, parsedSongs.size)
        assertEquals("dQw4w9WgXcQ", parsedSongs[0].id)
        assertEquals("Tum Hi Ho & Live 'Acoustic'", parsedSongs[0].title)
        assertEquals("T-Series", parsedSongs[0].artist)
        assertEquals(MusicSource.YOUTUBE, parsedSongs[0].source)

        val details = client.parseVideoDetails(detailsJson)
        assertEquals(262_000L, details["dQw4w9WgXcQ"]?.durationMs)
        assertEquals(true, details["dQw4w9WgXcQ"]?.embeddable)
        assertEquals(3_725_000L, details["blocked123"]?.durationMs)
        assertEquals(false, details["blocked123"]?.embeddable)

        val trendingJson = """
            {
              "items": [
                {
                  "id": "ytTrack01",
                  "contentDetails": { "duration": "PT3M40S" },
                  "status": { "embeddable": true },
                  "snippet": {
                    "title": "Aaj Ki Raat | Stree 2",
                    "channelTitle": "Saregama Music",
                    "thumbnails": {
                      "medium": { "url": "https://i.ytimg.com/vi/ytTrack01/mqdefault.jpg" }
                    }
                  }
                },
                {
                  "id": "ytShort99",
                  "contentDetails": { "duration": "PT28S" },
                  "status": { "embeddable": true },
                  "snippet": {
                    "title": "Short Teaser",
                    "channelTitle": "T-Series"
                  }
                },
                {
                  "id": "ytBlocked",
                  "contentDetails": { "duration": "PT4M10S" },
                  "status": { "embeddable": false },
                  "snippet": {
                    "title": "Blocked Track",
                    "channelTitle": "Label"
                  }
                }
              ]
            }
        """.trimIndent()
        val trending = client.parseTrendingVideosResponse(trendingJson)
        assertEquals(1, trending.size)
        assertEquals("ytTrack01", trending[0].id)
        assertEquals(220_000L, trending[0].durationMs)

        val itunesJson = """
            {
              "results": [
                {
                  "trackName": "Aaj Ki Raat",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/100x100bb.jpg"
                }
              ]
            }
        """.trimIndent()
        val art = com.example.data.api.ItunesArtworkClient().parseBestArtworkUrl(itunesJson, "Aaj Ki Raat | Stree 2")
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/v4/600x600bb.jpg", art)
    }

    @Test
    fun `localMusicPrefs persists rotationTick and videoIdCache`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LocalMusicPrefs(context)
        prefs.saveRotationTick(7)
        assertEquals(7, prefs.loadRotationTick())

        val map = mapOf(
            "saavn_1" to listOf("vidA", "vidB"),
            "title::kesariya" to listOf("BddP6PYo2gs"),
        )
        prefs.saveVideoIdCache(map)
        val restored = prefs.loadVideoIdCache()
        assertEquals(listOf("vidA", "vidB"), restored["saavn_1"])
        assertEquals(listOf("BddP6PYo2gs"), restored["title::kesariya"])
    }

    @Test
    fun `youtubeDataApiClient activates quota cooldown on 403 quotaExceeded`() {
        var fakeClockMs = 1_000_000L
        val client = com.example.data.api.YouTubeDataApiClient(
            apiKeyProvider = { "AIzaSyDummyTestKey123456" },
            clockMs = { fakeClockMs },
        )
        assertEquals(false, client.isQuotaCooldownActive())

        val quotaJson = """
            {
              "error": {
                "code": 403,
                "message": "The request cannot be completed because you have exceeded your quota.",
                "errors": [{ "reason": "quotaExceeded" }]
              }
            }
        """.trimIndent()
        val err = client.recordApiError(quotaJson, 403)
        assertEquals(true, err.isQuotaExceeded)
        assertEquals(true, client.isQuotaCooldownActive())

        // Short-circuits immediately while in cooldown
        val blockedSearch = kotlinx.coroutines.runBlocking { client.searchSongs("Kesariya") }
        assertEquals(true, blockedSearch is com.example.data.api.YouTubeSearchResult.Error && blockedSearch.isQuotaExceeded)

        // Cooldown expires after 10 minutes
        fakeClockMs += 11 * 60 * 1000L
        assertEquals(false, client.isQuotaCooldownActive())
    }

    @Test
    fun `musicRepository resolves persisted title videoId with zero quota and keeps search variants`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LocalMusicPrefs(context)
        // Api client with missing key guarantees zero network calls can succeed
        val noKeyYt = com.example.data.api.YouTubeDataApiClient(apiKeyProvider = { "MY_YOUTUBE_API_KEY" })
        val repo = com.example.data.repository.MusicRepository(
            youtubeApi = noKeyYt,
            localPrefs = prefs,
        )

        repo.indexYouTubeSongs(
            listOf(
                Song(
                    id = "BddP6PYo2gs",
                    title = "Kesariya (Full Video) | Brahmastra | Arijit Singh",
                    artist = "Sony Music India",
                    source = MusicSource.YOUTUBE,
                ),
            ),
        )

        val saavnSong = Song(
            id = "saavn_kesariya_99",
            title = "Kesariya",
            artist = "Arijit Singh, Pritam",
            source = MusicSource.JIOSAAVN,
        )
        val lookup = repo.findYouTubeVideoCandidates(saavnSong)
        assertEquals(
            com.example.data.repository.YouTubeVideoLookupResult.Found(listOf("BddP6PYo2gs")),
            lookup,
        )

        // Re-instantiate repository with persisted prefs: still resolves with zero API calls
        val repoReloaded = com.example.data.repository.MusicRepository(
            youtubeApi = noKeyYt,
            localPrefs = prefs,
        )
        val reloadedLookup = repoReloaded.findYouTubeVideoCandidates(saavnSong)
        assertEquals(
            com.example.data.repository.YouTubeVideoLookupResult.Found(listOf("BddP6PYo2gs")),
            reloadedLookup,
        )

        // - Topic and Official Audio uploads must NOT pollute title video cache
        repo.indexYouTubeSongs(
            listOf(
                Song(
                    id = "topic_kesariya_audio",
                    title = "Kesariya",
                    artist = "Arijit Singh - Topic",
                    source = MusicSource.YOUTUBE,
                ),
                Song(
                    id = "lyric_apna_audio",
                    title = "Apna Bana Le (Official Audio)",
                    artist = "Zee Music Company",
                    source = MusicSource.YOUTUBE,
                ),
            ),
        )
        assertEquals(
            true,
            repo.isYouTubeNonVideoUpload(
                Song(id = "topic_kesariya_audio", title = "Kesariya", artist = "Arijit Singh", source = MusicSource.YOUTUBE),
            ),
        )

        // Variant-preserving search deduplication keeps Original + Lofi + Unplugged
        val variants = listOf(
            Song(id = "s1", title = "Kesariya", artist = "Arijit Singh"),
            Song(id = "s1", title = "Kesariya", artist = "Arijit Singh"),
            Song(id = "s2", title = "Kesariya (Lofi Mix)", artist = "Arijit Singh"),
            Song(id = "s3", title = "Kesariya (Unplugged)", artist = "Arijit Singh"),
        )
        val deduped = repo.deduplicateSearchResults(variants, limit = 40)
        assertEquals(3, deduped.size)
    }

    @get:org.junit.Rule
    val composeTestRule = androidx.compose.ui.test.junit4.createComposeRule()

    @Test
    fun `mainViewModel and homeSearchScreen start cleanly with dirty cached prefs`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(
            android.content.ComponentName(app, com.example.player.PlaybackService::class.java),
        )
        val prefs = LocalMusicPrefs(app)
        // Intentionally inject duplicate section IDs and duplicate song IDs to verify crash-proof sanitization
        prefs.saveHomeSections(
            listOf(
                HomeSection(
                    id = "yt_trending_in",
                    title = "YouTube Music India",
                    songs = listOf(
                        Song(id = "short_drop", title = "Dropped Track", artist = "Channel", source = MusicSource.YOUTUBE),
                    ),
                ),
                HomeSection(
                    id = "yt_trending_global",
                    title = "YouTube Global Hits",
                    songs = listOf(
                        Song(id = "BddP6PYo2gs", title = "Kesariya", artist = "Arijit Singh", source = MusicSource.YOUTUBE),
                        Song(id = "BddP6PYo2gs", title = "Kesariya", artist = "Arijit Singh", source = MusicSource.YOUTUBE),
                    ),
                ),
                HomeSection(
                    id = "recent_playing",
                    title = "Recently Played",
                    songs = listOf(
                        Song(id = "saavn_1", title = "Tum Hi Ho", artist = "Arijit Singh"),
                    ),
                ),
            ),
            savedAtMs = System.currentTimeMillis() - 600_000L,
        )
        prefs.saveRecentSongs(
            listOf(
                Song(id = "saavn_1", title = "Tum Hi Ho", artist = "Arijit Singh"),
                Song(id = "saavn_1", title = "Tum Hi Ho", artist = "Arijit Singh"),
            ),
        )

        val loadedHome = prefs.loadHomeSections()
        assertNotNull(loadedHome)
        assertEquals(0, loadedHome?.sections?.count { it.id == "yt_trending_in" })
        assertEquals(1, loadedHome?.sections?.first { it.id == "yt_trending_global" }?.songs?.size)
        assertEquals(1, prefs.loadRecentSongs().size)
        prefs.flushPendingWrites()

        val viewModel = com.example.ui.MainViewModel(app)
        viewModel.onAppForegrounded()
        val sections = viewModel.homeState.value.sections
        assertEquals(1, sections.count { it.id == "recent_playing" })
        assertEquals(0, sections.count { it.id == "yt_trending_in" })
        assertEquals(1, sections.count { it.id == "yt_trending_global" })

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.HomeSearchScreen(
                    homeTab = com.example.ui.HomeTab.HOME,
                    homeState = viewModel.homeState.value,
                    searchState = viewModel.searchState.value,
                    likedSongs = viewModel.likedSongs.value,
                    playerState = viewModel.playerState.value,
                    remoteState = viewModel.remoteState.value,
                    imageLoader = viewModel.imageLoader,
                    onSelectHomeTab = {},
                    onSearchQueryChange = {},
                    onSearchSubmit = {},
                    onVoiceInput = {},
                    onClearSearch = {},
                    onRetryHome = {},
                    onRefreshHome = {},
                    onSongClick = { _, _ -> },
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onOpenNowPlaying = {},
                    onOpenCastDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `mainActivity launches and resumes cleanly without crash`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(
            android.content.ComponentName(app, com.example.player.PlaybackService::class.java),
        )
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        composeTestRule.waitForIdle()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    fun `audiusClient parses track array and skips short clips`() {
        val sampleJson = org.json.JSONArray(
            """
            [
              {
                "id": "track123",
                "title": "Midnight Drive",
                "duration": 215,
                "is_streamable": true,
                "genre": "Electronic",
                "user": { "name": "Neon Pulse" },
                "artwork": {
                  "150x150": "http://cdn.audius.co/150.jpg",
                  "480x480": "https://cdn.audius.co/480.jpg"
                }
              },
              {
                "id": "shortclip",
                "title": "Teaser",
                "duration": 15,
                "is_streamable": true,
                "user": { "name": "Tester" }
              }
            ]
            """.trimIndent(),
        )
        val songs = AudiusClient().parseTrackArray(sampleJson, "https://discoveryprovider.audius.co")
        assertEquals(1, songs.size)
        assertEquals("audius_track123", songs.first().id)
        assertEquals(MusicSource.AUDIUS, songs.first().source)
        assertEquals(
            "https://discoveryprovider.audius.co/v1/tracks/track123/stream?app_name=Kishanfy",
            songs.first().directStreamUrl,
        )
    }

    @Test
    fun `youTubePlayerController detaches parent safely before reattaching`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = com.example.player.YouTubePlayerController(onRequestNextTrack = {})
        val firstParent = android.widget.FrameLayout(context)
        val secondParent = android.widget.FrameLayout(context)

        val view1 = controller.getOrCreateWebView(context)
        firstParent.addView(view1)
        assertEquals(firstParent, view1.parent)

        val view2 = controller.getOrCreateWebView(context)
        assertTrue(view2.parent == null)
        secondParent.addView(view2)
        assertEquals(secondParent, view2.parent)
        controller.release()
    }

    @Test
    fun `nowPlayingScreen clicking Video mode triggers switch without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_demo_1",
            title = "Kesariya",
            artist = "Arijit Singh",
            durationMs = 240_000L,
            source = MusicSource.JIOSAAVN,
        )
        var selectedMode = com.example.ui.PlayerMode.SONG
        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.NowPlayingScreen(
                    playerState = com.example.player.PlayerState(
                        currentSong = sampleSong,
                        queue = listOf(sampleSong),
                        currentIndex = 0,
                        isPlaying = true,
                    ),
                    lyricsState = com.example.ui.LyricsUiState(),
                    likedSongIds = emptySet(),
                    imageLoader = coil.ImageLoader(context),
                    onBack = {},
                    onGoHome = {},
                    onToggleLike = {},
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekTo = {},
                    onSeekBy = {},
                    playerMode = selectedMode,
                    activeEngine = com.example.ui.PlaybackEngine.YOUTUBE,
                    onSelectPlayerMode = { selectedMode = it },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_mode_video_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(com.example.ui.PlayerMode.VIDEO, selectedMode)
    }

    @Test
    fun `youTubeTitleCleaner strips curly square and round brackets safely`() {
        val cleaned = com.example.data.api.YouTubeTitleCleaner.extractPrimaryTitle(
            "Kesariya {Official} [4K Video] (From Brahmastra) | Arijit Singh",
        )
        assertEquals("kesariya", cleaned)

        val queries = com.example.data.api.YouTubeTitleCleaner.buildSearchQueries(
            "Apna Bana Le {Lyrics} [Full Video] (Bhediya)",
            "Zee Music Company",
        )
        assertTrue(queries.any { it.contains("Apna Bana Le", ignoreCase = true) })
    }

    @Test
    fun `youTubePlayerController hostContainer enables autoplay and reattaches cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = com.example.player.YouTubePlayerController(onRequestNextTrack = {})
        assertTrue(com.example.player.YouTubePlayerController.IFRAME_PLAYER_HTML.contains("autoplay: 1"))
        assertTrue(com.example.player.YouTubePlayerController.IFRAME_PLAYER_HTML.contains("hd1080"))

        val host1 = controller.getOrCreateHostContainer(context, cornerRadiusDp = 20f)
        assertEquals(1, host1.childCount)
        assertEquals(true, host1.clipToOutline)

        val host2 = controller.getOrCreateHostContainer(context, cornerRadiusDp = 0f)
        assertEquals(host1, host2)
        assertEquals(false, host2.clipToOutline)
        controller.updateHostContainer(host2, cornerRadiusDp = 0f, visible = true)
        assertEquals(android.view.View.VISIBLE, host2.visibility)
        controller.release()
    }

    @Test
    fun `nowPlaying shows fullscreen and TV volume buttons when connected to TV and hides TV volume locally`() {
        val mismatchedJson = """
            {
              "results": [
                {
                  "trackName": "Completely Unrelated Song",
                  "artistName": "Random Artist",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/100x100bb.jpg"
                }
              ]
            }
        """.trimIndent()
        val rejected = com.example.data.api.ItunesArtworkClient().parseBestArtworkUrl(
            jsonBody = mismatchedJson,
            targetTitle = "Kesariya | Brahmastra",
            targetArtist = "Arijit Singh",
        )
        assertEquals(null, rejected)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_demo_2",
            title = "Kesariya",
            artist = "Arijit Singh",
            durationMs = 240_000L,
            source = MusicSource.JIOSAAVN,
        )
        val modeState = androidx.compose.runtime.mutableStateOf(com.example.ui.PlayerMode.SONG)
        val remoteState = androidx.compose.runtime.mutableStateOf(false)
        var fullscreenClicks = 0
        var volDownClicks = 0
        var volUpClicks = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.NowPlayingScreen(
                    playerState = com.example.player.PlayerState(
                        currentSong = sampleSong,
                        queue = listOf(sampleSong),
                        currentIndex = 0,
                        isPlaying = true,
                    ),
                    lyricsState = com.example.ui.LyricsUiState(),
                    likedSongIds = emptySet(),
                    imageLoader = coil.ImageLoader(context),
                    onBack = {},
                    onGoHome = {},
                    onToggleLike = {},
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekTo = {},
                    onSeekBy = {},
                    playerMode = modeState.value,
                    activeEngine = if (modeState.value == com.example.ui.PlayerMode.VIDEO) com.example.ui.PlaybackEngine.YOUTUBE else com.example.ui.PlaybackEngine.EXO,
                    isRemoteConnected = remoteState.value,
                    onSelectPlayerMode = { modeState.value = it },
                    onToggleVideoFullscreen = { fullscreenClicks++ },
                    onVolumeDown = { volDownClicks++ },
                    onVolumeUp = { volUpClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        // Locally in SONG mode: fullscreen & TV volume buttons are hidden
        composeTestRule.onNodeWithTag("video_fullscreen_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("now_playing_vol_down_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("now_playing_vol_up_button").assertDoesNotExist()

        // Switch to VIDEO mode -> fullscreen icon appears locally
        modeState.value = com.example.ui.PlayerMode.VIDEO
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("video_fullscreen_button").performClick()
        assertEquals(1, fullscreenClicks)

        // When remote-connected, Song | Video switcher, Fullscreen button, AND TV volume buttons appear
        remoteState.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_mode_toggle").assertExists()
        composeTestRule.onNodeWithTag("player_mode_song_button").assertExists()
        composeTestRule.onNodeWithTag("player_mode_video_button").assertExists()
        composeTestRule.onNodeWithTag("video_fullscreen_button").performClick()
        assertEquals(2, fullscreenClicks)
        composeTestRule.onNodeWithTag("now_playing_vol_down_button").performClick()
        composeTestRule.onNodeWithTag("now_playing_vol_up_button").performClick()
        assertEquals(1, volDownClicks)
        assertEquals(1, volUpClicks)
    }

    @Test
    fun `youtubeDataApiClient parses ytInitialData videoRenderers and filters Shorts`() {
        val html = """
            <html><head></head><body>
            <script>var ytInitialData = {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "videoRenderer": {
                                  "videoId": "mv123abc",
                                  "title": { "runs": [{ "text": "Apna Bana Le (Official Video)" }] },
                                  "ownerText": { "runs": [{ "text": "Zee Music Company" }] },
                                  "lengthText": { "simpleText": "3:24" }
                                }
                              },
                              {
                                "videoRenderer": {
                                  "videoId": "short999",
                                  "title": { "runs": [{ "text": "Apna Bana Le #shorts" }] },
                                  "ownerText": { "runs": [{ "text": "Random" }] },
                                  "lengthText": { "simpleText": "0:32" }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            };</script></body></html>
        """.trimIndent()

        val extracted = com.example.data.api.YouTubeDataApiClient.extractYtInitialDataJson(html)
        assertNotNull(extracted)
        val parsed = com.example.data.api.YouTubeDataApiClient().parseWebSearchInitialData(extracted!!)
        assertEquals(1, parsed.size)
        assertEquals("mv123abc", parsed[0].id)
        assertEquals("Zee Music Company", parsed[0].artist)
        assertEquals(204_000L, parsed[0].durationMs)
    }

    @Test
    fun `localMusicPrefs and musicRepository prioritize downloaded audio and lyrics offline`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LocalMusicPrefs(context)

        val settings = com.example.data.model.AppSettingsState(
            storageType = com.example.data.model.DownloadStorageType.SD_CARD,
            downloadQualityKbps = 160,
            autoDownloadLyrics = false,
            eqPreset = com.example.data.model.EqualizerPreset.BASS_BOOST,
        )
        prefs.saveAppSettings(settings)
        assertEquals(settings, prefs.loadAppSettings())

        val tempAudio = java.io.File(context.filesDir, "offline_test_track.mp4")
        tempAudio.writeBytes(byteArrayOf(1, 2, 3, 4))

        val offlineSong = Song(
            id = "saavn_offline_1",
            title = "Apna Bana Le",
            artist = "Arijit Singh",
            durationMs = 200_000L,
            source = MusicSource.JIOSAAVN,
        )
        val syncedLyrics = listOf(com.example.data.model.LyricLine(timeMs = 5_000L, text = "Tu mera koi na hoke bhi"))
        val record = com.example.data.model.DownloadedSong(
            song = offlineSong,
            localAudioPath = tempAudio.absolutePath,
            localLyricsPath = "",
            syncedLines = syncedLyrics,
            fileSizeBytes = 4L,
            storageType = com.example.data.model.DownloadStorageType.INTERNAL,
        )
        prefs.saveDownloadedSongs(listOf(record))
        val loadedRecords = prefs.loadDownloadedSongs()
        assertEquals(1, loadedRecords.size)
        assertEquals("saavn_offline_1", loadedRecords[0].song.id)
        assertEquals(1, loadedRecords[0].syncedLines.size)

        val repo = com.example.data.repository.MusicRepository(localPrefs = prefs, appContext = context)
        val candidates = repo.resolveStreamCandidates(offlineSong)
        assertTrue(candidates.first().url.startsWith("file://"))
        assertTrue(candidates.first().url.contains("offline_test_track.mp4"))

        val fetchedLyrics = repo.fetchSyncedLyrics(offlineSong)
        assertEquals("Tu mera koi na hoke bhi", fetchedLyrics.syncedLines.firstOrNull()?.text)
    }

    @Test
    fun `settingsDialog renders storage options phone tv connect and callbacks work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = com.example.data.model.AppSettingsState()
        val volumes = com.example.data.repository.SongDownloader.inspectAvailableStorages(context, settings)
        assertTrue(volumes.any { it.type == com.example.data.model.DownloadStorageType.INTERNAL && it.available })

        var pickedStorage: com.example.data.model.DownloadStorageType? = null
        var pickedQuality = 0
        var phoneConnectClicks = 0
        var downloadsTabClicks = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.components.SettingsDialog(
                    settings = settings,
                    storageVolumes = volumes,
                    downloadedCount = 2,
                    downloadedTotalBytes = 6_400_000L,
                    remoteState = com.example.ui.RemoteUiState(),
                    onDismiss = {},
                    onSelectStorageType = { pickedStorage = it },
                    onPickCustomFolder = {},
                    onSelectQuality = { pickedQuality = it },
                    onToggleAutoLyrics = {},
                    onSelectEqPreset = {},
                    onOpenPhoneConnect = { phoneConnectClicks++ },
                    onOpenDownloadsTab = { downloadsTabClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("storage_option_internal").performScrollTo().performClick()
        assertEquals(com.example.data.model.DownloadStorageType.INTERNAL, pickedStorage)
        composeTestRule.onNodeWithTag("quality_160").performScrollTo().performClick()
        assertEquals(160, pickedQuality)
        composeTestRule.onNodeWithTag("settings_open_downloads_button").performScrollTo().performClick()
        assertEquals(1, downloadsTabClicks)
        composeTestRule.onNodeWithTag("settings_tv_connect_button").performScrollTo().performClick()
        assertEquals(1, phoneConnectClicks)
    }

    @Test
    fun `homeSearchScreen settings and downloads tabs plus remoteDownloadButton trigger actions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_dl_ui",
            title = "Tum Hi Ho",
            artist = "Arijit Singh",
            durationMs = 260_000L,
            source = MusicSource.JIOSAAVN,
        )
        val downloadedItem = com.example.data.model.DownloadedSong(
            song = sampleSong,
            localAudioPath = "/tmp/fake.mp4",
            fileSizeBytes = 3_200_000L,
            syncedLines = listOf(com.example.data.model.LyricLine(0L, "Hum tere bin")),
        )
        var openedSettings = 0
        var selectedTab = com.example.ui.HomeTab.HOME
        var deletedId = ""
        var remoteDownloadClicks = 0

        val tabState = androidx.compose.runtime.mutableStateOf(com.example.ui.HomeTab.HOME)
        val showRemotePopup = androidx.compose.runtime.mutableStateOf(false)
        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                if (!showRemotePopup.value) {
                    com.example.ui.screens.HomeSearchScreen(
                        homeTab = tabState.value,
                        homeState = com.example.ui.HomeUiState(isLoading = false),
                        searchState = com.example.ui.SearchUiState(),
                        likedSongs = emptyList(),
                        playerState = com.example.player.PlayerState(currentSong = sampleSong, queue = listOf(sampleSong), currentIndex = 0),
                        remoteState = com.example.ui.RemoteUiState(
                            connectedDevice = com.example.remote.DiscoveredTvDevice("Living Room TV", "192.168.1.5", 8765),
                        ),
                        imageLoader = coil.ImageLoader(context),
                        onSelectHomeTab = {
                            selectedTab = it
                            tabState.value = it
                        },
                        onSearchQueryChange = {},
                        onSearchSubmit = {},
                        onVoiceInput = {},
                        onClearSearch = {},
                        onRetryHome = {},
                        onRefreshHome = {},
                        onSongClick = { _, _ -> },
                        onTogglePlayPause = {},
                        onNext = {},
                        onPrevious = {},
                        onOpenNowPlaying = {},
                        onOpenCastDialog = {},
                        downloadedSongs = listOf(downloadedItem),
                        downloadedSongIds = setOf(sampleSong.id),
                        onDeleteDownloadedSong = { deletedId = it },
                        onOpenSettings = { openedSettings++ },
                    )
                } else {
                    com.example.ui.components.TvRemoteDialog(
                        remoteState = com.example.ui.RemoteUiState(
                            connectedDevice = com.example.remote.DiscoveredTvDevice("Living Room TV", "192.168.1.5", 8765),
                        ),
                        playerState = com.example.player.PlayerState(currentSong = sampleSong, queue = listOf(sampleSong), currentIndex = 0),
                        onDismiss = {},
                        onDisconnect = {},
                        onAction = {},
                        onVoiceInput = {},
                        isCurrentDownloaded = false,
                        isCurrentDownloading = false,
                        onDownloadSong = { remoteDownloadClicks++ },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings_button").performClick()
        assertEquals(1, openedSettings)
        composeTestRule.onNodeWithTag("nav_downloads_button").performClick()
        assertEquals(com.example.ui.HomeTab.DOWNLOADS, selectedTab)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("delete_download_${sampleSong.id}").performClick()
        assertEquals(sampleSong.id, deletedId)

        showRemotePopup.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("remote_download_button").performClick()
        assertEquals(1, remoteDownloadClicks)
    }

    @Test
    fun `nowPlaying secondary actions and queueAndToolsDialog respond properly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_np_test",
            title = "Channa Mereya",
            artist = "Arijit Singh",
            durationMs = 280_000L,
            source = MusicSource.JIOSAAVN,
        )
        var shuffleClicks = 0
        var downloadClicks = 0
        var repeatClicks = 0
        var toolsClicks = 0
        var selectedSpeed = 1.0f
        var selectedTimerMins = 0
        var selectedEq = com.example.data.model.EqualizerPreset.NORMAL
        val showQueueTools = androidx.compose.runtime.mutableStateOf(false)

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                if (!showQueueTools.value) {
                    com.example.ui.screens.NowPlayingScreen(
                        playerState = com.example.player.PlayerState(
                            currentSong = sampleSong,
                            queue = listOf(sampleSong),
                            currentIndex = 0,
                            isPlaying = true,
                        ),
                        lyricsState = com.example.ui.LyricsUiState(),
                        likedSongIds = emptySet(),
                        imageLoader = coil.ImageLoader(context),
                        onBack = {},
                        onGoHome = {},
                        onToggleLike = {},
                        onTogglePlayPause = {},
                        onNext = {},
                        onPrevious = {},
                        onSeekTo = {},
                        onSeekBy = {},
                        sleepTimerRemainingMs = 120_000L,
                        onDownloadSong = { downloadClicks++ },
                        onToggleShuffle = { shuffleClicks++ },
                        onCycleRepeat = { repeatClicks++ },
                        onOpenQueueAndTools = { toolsClicks++ },
                    )
                } else {
                    com.example.ui.components.QueueAndToolsDialog(
                        queue = listOf(sampleSong),
                        currentIndex = 0,
                        playbackSpeed = 1.0f,
                        sleepTimerRemainingMs = 0L,
                        sleepEndOfTrack = false,
                        eqPreset = com.example.data.model.EqualizerPreset.NORMAL,
                        onDismiss = {},
                        onJumpToIndex = {},
                        onSelectSpeed = { selectedSpeed = it },
                        onSetSleepTimerMinutes = { selectedTimerMins = it },
                        onSetSleepEndOfTrack = {},
                        onCancelSleepTimer = {},
                        onSelectEqPreset = { selectedEq = it },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shuffle_button").performClick()
        composeTestRule.onNodeWithTag("now_playing_download_button").performClick()
        composeTestRule.onNodeWithTag("repeat_button").performClick()
        composeTestRule.onNodeWithTag("queue_tools_button").performClick()
        composeTestRule.onNodeWithTag("sleep_timer_badge").performClick()
        assertEquals(1, shuffleClicks)
        assertEquals(1, downloadClicks)
        assertEquals(1, repeatClicks)
        assertEquals(2, toolsClicks)

        showQueueTools.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_chip_1.25").performClick()
        composeTestRule.onNodeWithTag("timer_chip_15m").performClick()
        composeTestRule.onNodeWithTag("queue_eq_VOCAL").performClick()
        assertEquals(1.25f, selectedSpeed, 0.01f)
        assertEquals(15, selectedTimerMins)
        assertEquals(com.example.data.model.EqualizerPreset.VOCAL, selectedEq)
    }

    @Test
    fun `audioCacheProvider opens local file URI without OkHttp Malformed URL error`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val payload = byteArrayOf(11, 22, 33, 44, 55)
        val localFile = java.io.File(context.filesDir, "offline playback test.m4a")
        localFile.writeBytes(payload)

        val fileUriString = com.example.data.repository.SongDownloader.toPlayableUriString(localFile.absolutePath)
        assertEquals(fileUriString, com.example.player.AudioCacheProvider.sanitizePlayableUrl(fileUriString))
        assertEquals(null, com.example.player.AudioCacheProvider.sanitizePlayableUrl("not a url"))
        assertEquals(
            "https://aac.saavncdn.com/track.mp4",
            com.example.player.AudioCacheProvider.sanitizePlayableUrl("  //aac.saavncdn.com/track.mp4  "),
        )

        val ds = com.example.player.AudioCacheProvider.createDataSourceFactory(context).createDataSource()
        val dataSpec = androidx.media3.datasource.DataSpec(android.net.Uri.parse(fileUriString))
        try {
            ds.open(dataSpec)
            val buffer = ByteArray(16)
            val read = ds.read(buffer, 0, buffer.size)
            assertEquals(payload.size, read)
            for (i in payload.indices) {
                assertEquals(payload[i], buffer[i])
            }
        } finally {
            ds.close()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h892dp")
    fun `homeSearchScreen uses phone bottom dock on compact screen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_resp_phone",
            title = "Kesariya",
            artist = "Arijit Singh",
            durationMs = 240_000L,
            source = MusicSource.JIOSAAVN,
        )
        var pickedTab = com.example.ui.HomeTab.HOME

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.HomeSearchScreen(
                    homeTab = pickedTab,
                    homeState = com.example.ui.HomeUiState(isLoading = false),
                    searchState = com.example.ui.SearchUiState(),
                    likedSongs = emptyList(),
                    playerState = com.example.player.PlayerState(
                        currentSong = sampleSong,
                        queue = listOf(sampleSong),
                        currentIndex = 0,
                    ),
                    remoteState = com.example.ui.RemoteUiState(),
                    imageLoader = coil.ImageLoader(context),
                    onSelectHomeTab = { pickedTab = it },
                    onSearchQueryChange = {},
                    onSearchSubmit = {},
                    onVoiceInput = {},
                    onClearSearch = {},
                    onRetryHome = {},
                    onRefreshHome = {},
                    onSongClick = { _, _ -> },
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onOpenNowPlaying = {},
                    onOpenCastDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_bottom_nav_bar").assertExists()
        composeTestRule.onNodeWithTag("nav_settings_button").assertExists()
        composeTestRule.onNodeWithTag("nav_downloads_button").assertExists()
        composeTestRule.onNodeWithTag("nav_tv_connect_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("nav_liked_button").performClick()
        assertEquals(com.example.ui.HomeTab.LIKED, pickedTab)
        composeTestRule.onNodeWithTag("mini_previous_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("mini_play_pause_button").assertExists()
        composeTestRule.onNodeWithTag("mini_next_button").assertExists()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h720dp-land")
    fun `homeSearchScreen uses top nav bar on wide tv screen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_resp_tv",
            title = "Kesariya",
            artist = "Arijit Singh",
            durationMs = 240_000L,
            source = MusicSource.JIOSAAVN,
        )
        var pickedTab = com.example.ui.HomeTab.HOME

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.HomeSearchScreen(
                    homeTab = pickedTab,
                    homeState = com.example.ui.HomeUiState(isLoading = false),
                    searchState = com.example.ui.SearchUiState(),
                    likedSongs = emptyList(),
                    playerState = com.example.player.PlayerState(
                        currentSong = sampleSong,
                        queue = listOf(sampleSong),
                        currentIndex = 0,
                    ),
                    remoteState = com.example.ui.RemoteUiState(),
                    imageLoader = coil.ImageLoader(context),
                    onSelectHomeTab = { pickedTab = it },
                    onSearchQueryChange = {},
                    onSearchSubmit = {},
                    onVoiceInput = {},
                    onClearSearch = {},
                    onRetryHome = {},
                    onRefreshHome = {},
                    onSongClick = { _, _ -> },
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onOpenNowPlaying = {},
                    onOpenCastDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_bottom_nav_bar").assertDoesNotExist()
        composeTestRule.onNodeWithTag("nav_home_button").assertExists()
        composeTestRule.onNodeWithTag("nav_tv_connect_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("nav_downloads_button").performClick()
        assertEquals(com.example.ui.HomeTab.DOWNLOADS, pickedTab)
        composeTestRule.onNodeWithTag("mini_previous_button").assertExists()
        composeTestRule.onNodeWithTag("mini_play_pause_button").assertExists()
        composeTestRule.onNodeWithTag("mini_next_button").assertExists()
    }

    @Test
    fun `clicking lyrics box expands full screen lyrics and close returns to now playing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleSong = Song(
            id = "saavn_lyrics_fs",
            title = "Zohra Jabeen",
            artist = "Nakash Aziz",
            durationMs = 204_000L,
            source = MusicSource.JIOSAAVN,
        )
        val lyrics = com.example.data.model.LyricsResult(
            syncedLines = listOf(
                com.example.data.model.LyricLine(0L, "Husn ki tere yaara"),
                com.example.data.model.LyricLine(5_000L, "Jo hua mujhe tujhse ishq"),
            ),
        )

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.NowPlayingScreen(
                    playerState = com.example.player.PlayerState(
                        currentSong = sampleSong,
                        queue = listOf(sampleSong),
                        currentIndex = 0,
                        isPlaying = true,
                        positionMs = 5_200L,
                        durationMs = 204_000L,
                    ),
                    lyricsState = com.example.ui.LyricsUiState(lyrics = lyrics),
                    likedSongIds = emptySet(),
                    imageLoader = coil.ImageLoader(context),
                    onBack = {},
                    onToggleLike = {},
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekTo = {},
                    onSeekBy = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_fullscreen_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_pane_box").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_fullscreen_overlay").assertExists()
        composeTestRule.onNodeWithTag("lyrics_fullscreen_play_pause").assertExists()
        composeTestRule.onNodeWithTag("lyrics_fullscreen_close_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_fullscreen_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_pane_box").assertExists()
    }

    @Test
    fun `settingsDialog music customization controls and cache clear fire callbacks`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = com.example.data.model.AppSettingsState()
        val volumes = com.example.data.repository.SongDownloader.inspectAvailableStorages(context, settings)

        var pickedCrossfade = -1
        var pickedBass = -1
        var pickedFont: com.example.data.model.LyricsFontStyle? = null
        var pickedAnim: com.example.data.model.LyricsAnimationStyle? = null
        var pickedSize: com.example.data.model.LyricsTextSize? = null
        var toggledOfficialVideo = true
        var toggledAutoPlay = true
        var toggledLoudness = false
        var clearCacheClicks = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.components.SettingsDialog(
                    settings = settings,
                    storageVolumes = volumes,
                    downloadedCount = 1,
                    downloadedTotalBytes = 2_000_000L,
                    remoteState = com.example.ui.RemoteUiState(),
                    onDismiss = {},
                    onSelectStorageType = {},
                    onPickCustomFolder = {},
                    onSelectQuality = {},
                    onToggleAutoLyrics = {},
                    onSelectEqPreset = {},
                    onOpenPhoneConnect = {},
                    onOpenDownloadsTab = {},
                    cacheBytes = 5_242_880L,
                    onSelectCrossfadeSeconds = { pickedCrossfade = it },
                    onSelectBassBoost = { pickedBass = it },
                    onToggleLoudness = { toggledLoudness = it },
                    onToggleAutoPlayQueue = { toggledAutoPlay = it },
                    onToggleOfficialVideoOnly = { toggledOfficialVideo = it },
                    onSelectLyricsFont = { pickedFont = it },
                    onSelectLyricsAnimation = { pickedAnim = it },
                    onSelectLyricsTextSize = { pickedSize = it },
                    onClearCache = { clearCacheClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_crossfade_6").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("settings_autoplay_switch").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("settings_official_video_switch").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("settings_bass_650").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("settings_loudness_switch").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("lyrics_font_SERIF").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("lyrics_anim_WAVE").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("lyrics_size_LARGE").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("settings_clear_cache_button").performScrollTo().performClick()

        assertEquals(6, pickedCrossfade)
        assertEquals(650, pickedBass)
        assertEquals(com.example.data.model.LyricsFontStyle.SERIF, pickedFont)
        assertEquals(com.example.data.model.LyricsAnimationStyle.WAVE, pickedAnim)
        assertEquals(com.example.data.model.LyricsTextSize.LARGE, pickedSize)
        assertEquals(false, toggledOfficialVideo)
        assertEquals(false, toggledAutoPlay)
        assertEquals(true, toggledLoudness)
        assertEquals(1, clearCacheClicks)
    }

    @Test
    fun `youTubeDataApiClient strictly rejects lyric and audio uploads even with official video label`() {
        assertEquals(
            true,
            com.example.data.api.YouTubeDataApiClient.isNonVideoMusicUpload("Kesariya (Official Lyric Video) | Arijit Singh"),
        )
        assertEquals(
            true,
            com.example.data.api.YouTubeDataApiClient.isNonVideoMusicUpload("Apna Bana Le Official Video With Lyrics"),
        )
        assertEquals(
            true,
            com.example.data.api.YouTubeDataApiClient.isNonVideoMusicUpload("Tum Hi Ho - Official Audio"),
        )
        assertEquals(
            false,
            com.example.data.api.YouTubeDataApiClient.isNonVideoMusicUpload("Kesariya (Official Music Video) | Brahmastra"),
        )

        val officialVideo = Song(
            id = "vid_official",
            title = "Kesariya (Official Music Video) | Brahmastra",
            artist = "Sony Music India",
            durationMs = 268_000L,
            source = MusicSource.YOUTUBE,
        )
        val lyricVideo = Song(
            id = "vid_lyric",
            title = "Kesariya (Official Lyric Video) | Brahmastra",
            artist = "Sony Music India",
            durationMs = 268_000L,
            source = MusicSource.YOUTUBE,
        )
        val officialScore = com.example.data.api.YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = officialVideo,
            targetDurationMs = 268_000L,
            targetTitle = "Kesariya",
            targetArtist = "Arijit Singh",
            targetAlbum = "Brahmastra",
        )
        val lyricScore = com.example.data.api.YouTubeDataApiClient.scoreMusicVideoCandidate(
            song = lyricVideo,
            targetDurationMs = 268_000L,
            targetTitle = "Kesariya",
            targetArtist = "Arijit Singh",
            targetAlbum = "Brahmastra",
        )
        assertTrue(officialScore > 150)
        assertTrue(lyricScore < 0)
    }

    @Test
    fun `libraryHubScreen switches subTabs and triggers createPlaylist dialog`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val selectedSubTab = androidx.compose.runtime.mutableStateOf(com.example.data.model.LibrarySubTab.LIKED)
        var createdName = ""
        var createdPublic = false

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.LibraryHubScreen(
                    selectedSubTab = selectedSubTab.value,
                    onSelectSubTab = { selectedSubTab.value = it },
                    likedSongs = listOf(
                        Song(id = "liked_1", title = "Kesariya", artist = "Arijit Singh"),
                    ),
                    ownedPlaylists = emptyList(),
                    publicPlaylists = emptyList(),
                    savedAlbums = emptyList(),
                    followedArtists = emptyList(),
                    listeningHistory = emptyList(),
                    recentLocalSongs = emptyList(),
                    allKnownArtists = emptyList(),
                    allKnownAlbums = emptyList(),
                    imageLoader = coil.ImageLoader(context),
                    cardWidth = 150.dp,
                    horizontalPadding = 16.dp,
                    bottomPadding = 80.dp,
                    onSongClick = { _, _ -> },
                    onOpenPlaylist = {},
                    onCreatePlaylist = { name, _, _, isPub ->
                        createdName = name
                        createdPublic = isPub
                    },
                    onOpenAlbum = {},
                    onOpenArtist = {},
                    onSongOptions = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("library_tab_PLAYLISTS").performClick()
        composeTestRule.waitForIdle()
        assertEquals(com.example.data.model.LibrarySubTab.PLAYLISTS, selectedSubTab.value)
        composeTestRule.onNodeWithTag("create_playlist_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("playlist_editor_dialog").assertExists()
    }

    @Test
    fun `adminDashboardScreen enforces nonAdmin guard and renders tabs for admin`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val isAdminState = androidx.compose.runtime.mutableStateOf(false)
        var closedCount = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.AdminDashboardScreen(
                    isAdmin = isAdminState.value,
                    currentUserId = "uid_1",
                    adminEmail = "kishanparihar8528@gmail.com",
                    stats = com.example.data.model.AdminStatsSummary(totalUsers = 4, totalSongs = 12, totalPlays = 99L),
                    songs = emptyList(),
                    artists = emptyList(),
                    albums = emptyList(),
                    playlists = emptyList(),
                    users = emptyList(),
                    imageLoader = coil.ImageLoader(context),
                    onClose = { closedCount++ },
                    onUpsertSong = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onDeleteSong = {},
                    onUpsertArtist = { _, _, _, _, _, _, _ -> },
                    onDeleteArtist = {},
                    onUpsertAlbum = { _, _, _, _, _, _, _, _, _ -> },
                    onDeleteAlbum = {},
                    onTogglePlaylistFeatured = {},
                    onSetUserAdmin = { _, _ -> },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_access_denied_card").assertExists()
        composeTestRule.onNodeWithTag("admin_tab_SONGS").assertDoesNotExist()
        composeTestRule.onNodeWithTag("admin_denied_back_button").performClick()
        assertEquals(1, closedCount)

        isAdminState.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_access_denied_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("admin_tab_SONGS").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_add_song_button").assertExists()
    }

    @Test
    fun `settingsDialog shows adminDashboard button only for admins and triggers signOut`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = com.example.data.model.AppSettingsState()
        val volumes = com.example.data.repository.SongDownloader.inspectAvailableStorages(context, settings)
        val isAdminState = androidx.compose.runtime.mutableStateOf(false)
        var openAdminClicks = 0
        var signOutClicks = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.components.SettingsDialog(
                    settings = settings,
                    storageVolumes = volumes,
                    downloadedCount = 0,
                    downloadedTotalBytes = 0L,
                    remoteState = com.example.ui.RemoteUiState(),
                    onDismiss = {},
                    onSelectStorageType = {},
                    onPickCustomFolder = {},
                    onSelectQuality = {},
                    onToggleAutoLyrics = {},
                    onSelectEqPreset = {},
                    onOpenPhoneConnect = {},
                    onOpenDownloadsTab = {},
                    userDisplayName = "Kishan",
                    userEmail = "kishanparihar8528@gmail.com",
                    isAdmin = isAdminState.value,
                    onOpenAdminDashboard = { openAdminClicks++ },
                    onSignOut = { signOutClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_admin_dashboard_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("settings_sign_out_button").performClick()
        assertEquals(1, signOutClicks)

        isAdminState.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_admin_dashboard_button").performClick()
        assertEquals(1, openAdminClicks)
    }

    @Test
    fun `queueAndToolsDialog triggers move remove clear and playlist callbacks`() {
        val songs = listOf(
            Song(id = "q0", title = "Track 0", artist = "Artist 0"),
            Song(id = "q1", title = "Track 1", artist = "Artist 1"),
            Song(id = "q2", title = "Track 2", artist = "Artist 2"),
        )
        var movedPair: Pair<Int, Int>? = null
        var removedIdx = -1
        var cleared = 0
        var playlistSongId = ""

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.components.QueueAndToolsDialog(
                    queue = songs,
                    currentIndex = 0,
                    playbackSpeed = 1.0f,
                    sleepTimerRemainingMs = 0L,
                    sleepEndOfTrack = false,
                    eqPreset = com.example.data.model.EqualizerPreset.NORMAL,
                    onDismiss = {},
                    onJumpToIndex = {},
                    onSelectSpeed = {},
                    onSetSleepTimerMinutes = {},
                    onSetSleepEndOfTrack = {},
                    onCancelSleepTimer = {},
                    onSelectEqPreset = {},
                    onRemoveFromQueue = { removedIdx = it },
                    onMoveQueueItem = { f, t -> movedPair = f to t },
                    onClearUpcoming = { cleared++ },
                    onAddCurrentToPlaylist = { playlistSongId = it.id },
                )
            }
        }
        composeTestRule.waitForIdle()
        val lazyList = composeTestRule.onNode(hasScrollToIndexAction())
        lazyList.performScrollToNode(hasTestTag("queue_add_to_playlist_button"))
        composeTestRule.onNodeWithTag("queue_add_to_playlist_button").performClick()
        assertEquals("q0", playlistSongId)

        lazyList.performScrollToNode(hasTestTag("queue_clear_upcoming_button"))
        composeTestRule.onNodeWithTag("queue_clear_upcoming_button").performClick()
        assertEquals(1, cleared)

        lazyList.performScrollToNode(hasTestTag("queue_move_down_1"))
        composeTestRule.onNodeWithTag("queue_move_down_1").performClick()
        assertEquals(1 to 2, movedPair)

        lazyList.performScrollToNode(hasTestTag("queue_remove_2"))
        composeTestRule.onNodeWithTag("queue_remove_2").performClick()
        assertEquals(2, removedIdx)
    }

    @Test
    fun `kishanfyAuthScreen displays Continue as Guest button and invokes callback`() {
        var guestClicks = 0
        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.auth.KishanfyAuthScreen(
                    onAuthSuccess = {},
                    onContinueAsGuest = { guestClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("google_sign_in_button").assertExists()
        composeTestRule.onNodeWithTag("continue_as_guest_button").performClick()
        assertEquals(1, guestClicks)
    }

    @Test
    fun `localMusicPrefs guest persistence round trips playlists savedAlbums followedArtists and searchHistory`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LocalMusicPrefs(context)

        prefs.saveGuestMode(true)
        assertEquals(true, prefs.loadGuestMode())

        val playlist = com.example.data.repository.GuestPlaylistEntry(
            id = "guest_pl_1",
            name = "Late Night Vibes",
            description = "Offline chill",
            songCount = 1L,
            songs = listOf(
                com.example.data.repository.GuestPlaylistSongEntry(
                    itemId = "guest_pl_1_s1",
                    songId = "s1",
                    title = "Kesariya",
                    artistName = "Arijit Singh",
                    durationMs = 240_000L,
                ),
            ),
        )
        prefs.saveGuestPlaylists(listOf(playlist))
        assertEquals(1, prefs.loadGuestPlaylists().size)
        assertEquals("Late Night Vibes", prefs.loadGuestPlaylists().first().name)
        assertEquals(1, prefs.loadGuestPlaylists().first().songs.size)

        val album = com.example.data.repository.GuestSavedAlbumEntry(
            albumId = "alb_1",
            albumName = "Brahmastra",
            artistName = "Pritam",
        )
        prefs.saveGuestSavedAlbums(listOf(album))
        assertEquals("Brahmastra", prefs.loadGuestSavedAlbums().first().albumName)

        val artist = com.example.data.repository.GuestFollowedArtistEntry(
            artistId = "art_1",
            artistName = "Arijit Singh",
        )
        prefs.saveGuestFollowedArtists(listOf(artist))
        assertEquals("Arijit Singh", prefs.loadGuestFollowedArtists().first().artistName)

        prefs.saveGuestSearchHistory(listOf("Kesariya", "Apna Bana Le"))
        assertEquals(listOf("Kesariya", "Apna Bana Le"), prefs.loadGuestSearchHistory())

        prefs.saveGuestMode(false)
        assertEquals(false, prefs.loadGuestMode())
    }

    @Test
    fun `platformViewModel in guest mode manages playlists albums artists and search history offline`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(context)
        }
        val prefs = LocalMusicPrefs(context)
        prefs.saveGuestPlaylists(emptyList())
        prefs.saveGuestSavedAlbums(emptyList())
        prefs.saveGuestFollowedArtists(emptyList())
        prefs.saveGuestSearchHistory(emptyList())

        val cloudRepo = com.example.data.repository.KishanfyCloudRepository(context)
        val vm = com.example.ui.PlatformViewModel(
            cloudRepo = cloudRepo,
            adminRepo = com.example.data.repository.AdminCatalogRepository(cloudRepo),
            recommender = com.example.data.repository.RuleBasedRecommendationEngine(),
            currentUserId = "",
            currentUserEmail = "",
            isEmailVerified = false,
            userDisplayName = "Guest",
            userPhotoUrl = "",
            isGuest = true,
            localPrefs = prefs,
        )

        assertEquals(false, vm.isAdmin.value)

        val song = Song(id = "guest_track_1", title = "Tum Hi Ho", artist = "Arijit Singh", durationMs = 250_000L)
        vm.createPlaylist(name = "Road Trip", description = "Highway", coverUrl = "", isPublic = false, initialSong = song)
        val savedPlaylists = prefs.loadGuestPlaylists()
        assertEquals(1, savedPlaylists.size)
        assertEquals("Road Trip", savedPlaylists.first().name)
        assertEquals("Tum Hi Ho", savedPlaylists.first().songs.first().title)

        val extraSong = Song(id = "guest_track_2", title = "Ilahi", artist = "Arijit Singh", durationMs = 210_000L)
        vm.addSongToPlaylist(savedPlaylists.first().toUserPlaylist(), extraSong)
        assertEquals(2, prefs.loadGuestPlaylists().first().songs.size)

        val album = com.example.data.model.AlbumModel(id = "alb_guest_1", title = "Aashiqui 2", artistName = "Mithoon")
        vm.toggleSaveAlbum(album)
        assertEquals(1, prefs.loadGuestSavedAlbums().size)

        val artist = com.example.data.model.ArtistProfile(id = "art_guest_1", name = "Arijit Singh")
        vm.toggleFollowArtist(artist)
        assertEquals(1, prefs.loadGuestFollowedArtists().size)

        vm.recordSearchQuery("Aashiqui 2")
        assertEquals(listOf("Aashiqui 2"), prefs.loadGuestSearchHistory())
    }

    @Test
    fun `settingsDialog in guest mode displays Guest Listener and Sign In button and hides Sign Out`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = com.example.data.model.AppSettingsState()
        val volumes = com.example.data.repository.SongDownloader.inspectAvailableStorages(context, settings)
        var signInClicks = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.components.SettingsDialog(
                    settings = settings,
                    storageVolumes = volumes,
                    downloadedCount = 0,
                    downloadedTotalBytes = 0L,
                    remoteState = com.example.ui.RemoteUiState(),
                    onDismiss = {},
                    onSelectStorageType = {},
                    onPickCustomFolder = {},
                    onSelectQuality = {},
                    onToggleAutoLyrics = {},
                    onSelectEqPreset = {},
                    onOpenPhoneConnect = {},
                    onOpenDownloadsTab = {},
                    isGuest = true,
                    onSignIn = { signInClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_admin_dashboard_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("settings_sign_out_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("settings_guest_sign_in_button").performClick()
        assertEquals(1, signInClicks)
    }

    @Test
    fun `homeSearchScreen in guest mode displays profile and Sign In action triggering callback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var signInRequests = 0
        var openedSettings = 0

        composeTestRule.setContent {
            com.example.ui.theme.AetherTheme {
                com.example.ui.screens.HomeSearchScreen(
                    homeTab = com.example.ui.HomeTab.HOME,
                    homeState = com.example.ui.HomeUiState(isLoading = false),
                    searchState = com.example.ui.SearchUiState(),
                    likedSongs = emptyList(),
                    playerState = com.example.player.PlayerState(),
                    remoteState = com.example.ui.RemoteUiState(),
                    imageLoader = coil.ImageLoader(context),
                    onSelectHomeTab = {},
                    onSearchQueryChange = {},
                    onSearchSubmit = {},
                    onVoiceInput = {},
                    onClearSearch = {},
                    onRetryHome = {},
                    onRefreshHome = {},
                    onSongClick = { _, _ -> },
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onOpenNowPlaying = {},
                    onOpenCastDialog = {},
                    onOpenSettings = { openedSettings++ },
                    isGuest = true,
                    onRequestSignIn = { signInRequests++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_sign_in_button").performClick()
        assertEquals(1, signInRequests)
        composeTestRule.onNodeWithTag("home_profile_button").performClick()
        assertEquals(1, openedSettings)
    }
}


