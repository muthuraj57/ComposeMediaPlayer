package io.github.kdroidfilter.composemediaplayer.linux

import io.github.kdroidfilter.composemediaplayer.InitialPlayerState
import io.github.kdroidfilter.composemediaplayer.util.CurrentPlatform
import io.github.kdroidfilter.composemediaplayer.util.HlsVodServer
import io.github.kdroidfilter.composemediaplayer.util.shownColor
import io.github.kdroidfilter.composemediaplayer.util.waitUntil
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Before
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A paused HLS video shows its picture, also when it was never played. Linux only. */
class LinuxPausedFrameTest {
    @Before
    fun setup() {
        Assume.assumeTrue(
            "Skipping Linux-specific test on non-Linux platform",
            CurrentPlatform.os == CurrentPlatform.OS.LINUX,
        )
        try {
            LinuxNativeBridge.nCreatePlayer().let { ptr ->
                if (ptr != 0L) LinuxNativeBridge.nDisposePlayer(ptr)
            }
        } catch (e: Throwable) {
            Assume.assumeTrue("Native video player library not available: ${e.message}", false)
        }
    }

    @Test
    fun aVideoOpenedPausedShowsItsFirstPicture() =
        withVideo(InitialPlayerState.PAUSE) { state ->
            state.assertShows("red")
        }

    @Test
    fun aPausedSeekShowsTheSoughtPicture() =
        withVideo(InitialPlayerState.PAUSE) { state ->
            state.seekTo(HlsVodServer.sliderPos(9f))
            state.assertShows("blue")
        }

    @Test
    fun aPausedSeekAfterPlayingShowsTheSoughtPicture() =
        withVideo(InitialPlayerState.PLAY) { state ->
            state.assertShows("red")
            state.pause()
            assertTrue(waitUntil(5_000) { !state.isPlaying })
            state.seekTo(HlsVodServer.sliderPos(9f))
            state.assertShows("blue")
        }

    @Test
    fun aPausedSeekAfterPlayingMovesTheTimeLabel() =
        withVideo(InitialPlayerState.PLAY) { state ->
            state.assertShows("red")
            state.pause()
            assertTrue(waitUntil(5_000) { !state.isPlaying })
            state.seekTo(HlsVodServer.sliderPos(9f))
            waitUntil(5_000) { state.positionText == "00:09" }
            assertEquals("00:09", state.positionText)
        }

    private suspend fun LinuxVideoPlayerState.assertShows(color: String) {
        waitUntil(10_000) { currentFrameState.value.shownColor() == color }
        assertEquals(color, currentFrameState.value.shownColor())
    }

    private fun withVideo(
        initialState: InitialPlayerState,
        block: suspend (LinuxVideoPlayerState) -> Unit,
    ) {
        HlsVodServer().use { server ->
            val state = LinuxVideoPlayerState()
            state.volume = 0f
            try {
                runBlocking {
                    // The constructor makes the native player in the background; it can replace the one of an earlier open.
                    delay(500)
                    state.openUri(server.url, initialState)
                    assertTrue(waitUntil(15_000) { state.hasMedia && !state.isLoading }, "did not open: ${state.error}")
                    block(state)
                    if (initialState == InitialPlayerState.PAUSE) assertFalse(state.isPlaying)
                    assertTrue(waitUntil(2_000) { !state.isLoading })
                }
            } finally {
                state.dispose()
            }
        }
    }
}
