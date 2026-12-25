package io.github.kdroidfilter.composemediaplayer.util

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import java.net.InetSocketAddress
import java.util.zip.ZipInputStream

/** A 12 second HLS video on a local server: 4 s of red, 4 s of green, 4 s of blue. */
internal class HlsVodServer : AutoCloseable {
    private val files: Map<String, ByteArray> =
        ZipInputStream(checkNotNull(javaClass.getResourceAsStream("/vod_segments.zip"))).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
        }

    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val file = exchange.requestURI.path.trim('/')
                val body = files[file]
                if (body == null) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return@createContext
                }
                val type = if (file.endsWith(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t"
                exchange.responseHeaders.set("Content-Type", type)
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }

    val url = "http://127.0.0.1:${server.address.port}/vod.m3u8"

    override fun close() = server.stop(0)

    companion object {
        /** The seekTo() value for [seconds] into the video. */
        fun sliderPos(seconds: Float) = seconds / 12f * 1000f
    }
}

/** "red", "green" or "blue": the picture shown, or null while there is none. */
internal fun ImageBitmap?.shownColor(): String? {
    val color = this?.toPixelMap()?.let { it[it.width / 2, it.height / 2] } ?: return null
    return listOf("red" to color.red, "green" to color.green, "blue" to color.blue).maxBy { it.second }.first
}

/** Waits until [condition] is met; false when it isn't in time. */
internal suspend fun waitUntil(
    timeoutMs: Long,
    condition: () -> Boolean,
): Boolean {
    val deadline = System.nanoTime() + timeoutMs * 1_000_000
    while (!condition()) {
        if (System.nanoTime() > deadline) return false
        delay(50)
    }
    return true
}
