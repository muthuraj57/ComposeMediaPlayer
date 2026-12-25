package io.github.kdroidfilter.composemediaplayer.windows

import com.sun.net.httpserver.HttpServer
import io.github.kdroidfilter.composemediaplayer.util.CurrentPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A live HLS stream is let go once it is closed. A media engine that runs on asks for its playlist without a pause once
 * that is gone (hundreds of requests a second, a core of CPU), and each open adds one. Windows only.
 */
class WindowsHlsCloseTest {
    private val requests = ConcurrentHashMap<String, AtomicInteger>()
    private val closed = ConcurrentHashMap.newKeySet<String>()
    private val startedAt = System.nanoTime()

    /** Two seconds of a black picture each. */
    private val segments: Map<String, ByteArray> =
        ZipInputStream(checkNotNull(javaClass.getResourceAsStream("/live_segments.zip"))).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
        }

    /** Every segment since the start, a new one every two seconds. */
    private fun playlist(): String {
        val count = (10 + (System.nanoTime() - startedAt) / 2_000_000_000L).toInt().coerceAtMost(segments.size)
        return "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n" +
            (0 until count).joinToString("") { "#EXTINF:2.0,\n$it.ts\n" }
    }

    @Test
    fun closedStreamsAreNotLoadedAnyMore() {
        if (CurrentPlatform.os != CurrentPlatform.OS.WINDOWS) {
            println("Skipping Windows-specific test on non-Windows platform")
            return
        }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val (stream, file) = exchange.requestURI.path.trim('/').split('/')
            requests.getOrPut(stream) { AtomicInteger() }.incrementAndGet()
            val body = if (file.endsWith(".m3u8")) playlist().toByteArray() else segments[file]
            if (stream in closed || body == null) {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.set("Content-Type", if (file.endsWith(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            runBlocking {
                val state = WindowsVideoPlayerState()
                state.volume = 0f
                // Closed by the next open, by stop() and by dispose().
                listOf("first", "second", "third").forEach { stream ->
                    state.openUri("http://127.0.0.1:${server.address.port}/$stream/live.m3u8")
                    repeat(150) { if (!state.hasMedia || state.isLoading) delay(100) }
                    assertTrue(state.hasMedia, "$stream did not open: ${state.error}")
                    delay(2_000)
                    if (stream == "second") {
                        state.stop()
                        delay(500)
                    }
                    if (stream != "third") {
                        closed += stream
                    }
                }
                state.dispose()
                closed += "third"
                delay(1_000)
                requests.clear()
                delay(10_000)
                assertEquals(emptyMap(), requests.mapValues { it.value.get() })
            }
        } finally {
            server.stop(0)
        }
    }
}
