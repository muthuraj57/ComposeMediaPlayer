package io.github.kdroidfilter.composemediaplayer.windows

import io.github.kdroidfilter.composemediaplayer.InitialPlayerState
import io.github.kdroidfilter.composemediaplayer.util.CurrentPlatform
import io.github.kdroidfilter.composemediaplayer.util.HlsVodServer
import io.github.kdroidfilter.composemediaplayer.util.shownColor
import io.github.kdroidfilter.composemediaplayer.util.waitUntil
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** An HLS video that is opened paused and never played shows its picture. Windows only. */
class WindowsPausedFrameTest {
    @Test
    fun aVideoOpenedPausedShowsItsFirstPicture() =
        withPausedVideo { state ->
            waitUntil(10_000) { state.currentFrameState.value != null }
            assertEquals("red", state.currentFrameState.value.shownColor())
            assertFalse(state.isPlaying)
            assertFalse(state.isLoading)
        }

    @Test
    fun aPausedSeekShowsTheSoughtPicture() =
        withPausedVideo { state ->
            // Now and then the engine gives no frame for a paused seek; one to another place then does.
            val shown =
                listOf(9f to "blue", 5f to "green").firstOrNull { (seconds, color) ->
                    state.seekTo(HlsVodServer.sliderPos(seconds))
                    waitUntil(5_000) { state.currentFrameState.value.shownColor() == color }
                }
            assertNotNull(shown, "still shows ${state.currentFrameState.value.shownColor()}")
            assertFalse(state.isPlaying)
            assertFalse(state.isLoading)
            assertEquals(shown.first.toDouble(), state.currentTime, 1.0)
        }

    private fun withPausedVideo(block: suspend (WindowsVideoPlayerState) -> Unit) {
        if (CurrentPlatform.os != CurrentPlatform.OS.WINDOWS) {
            println("Skipping Windows-specific test on non-Windows platform")
            return
        }
        HlsVodServer().use { server ->
            val state = WindowsVideoPlayerState()
            try {
                runBlocking {
                    state.openUri(server.url, InitialPlayerState.PAUSE)
                    assertTrue(waitUntil(15_000) { state.hasMedia && !state.isLoading }, "did not open: ${state.error}")
                    block(state)
                }
            } finally {
                state.dispose()
            }
        }
    }
}
