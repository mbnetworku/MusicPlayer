package com.musicplayer.lite

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** A tiny local web server that plays the part of GitHub in the updater tests. */
class TestServer : AutoCloseable {
    private class Reply(val code: Int, val body: ByteArray, val chunkDelayMs: Int)

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val routes = ConcurrentHashMap<String, Reply>()
    @Volatile private var closed = false
    @JvmField val requests = AtomicInteger()

    init {
        val acceptor = Thread({ acceptLoop() }, "test-server")
        acceptor.isDaemon = true
        acceptor.start()
    }

    fun base(): String = "http://127.0.0.1:" + socket.localPort

    fun text(path: String, code: Int, body: String) {
        routes[path] = Reply(code, body.toByteArray(StandardCharsets.UTF_8), 0)
    }

    fun bytes(path: String, body: ByteArray) {
        routes[path] = Reply(200, body, 0)
    }

    /** Sends the body in 32 KB pieces with a pause between them, so a download can be cancelled. */
    fun slowBytes(path: String, body: ByteArray, delayMs: Int) {
        routes[path] = Reply(200, body, delayMs)
    }

    private fun acceptLoop() {
        while (!closed) {
            try {
                val client = socket.accept()
                val t = Thread({ serve(client) }, "test-server-client")
                t.isDaemon = true
                t.start()
            } catch (e: IOException) {
                return
            }
        }
    }

    private fun serve(client: Socket) {
        try {
            client.use { c ->
                val input = BufferedReader(InputStreamReader(c.getInputStream(), StandardCharsets.ISO_8859_1))
                val request = input.readLine() ?: return // "GET /path HTTP/1.1"
                while (true) {
                    val line = input.readLine()
                    if (line == null || line.isEmpty()) break   // headers are not needed
                }
                requests.incrementAndGet()
                var path = request.split(" ")[1]
                val query = path.indexOf('?')
                if (query >= 0) path = path.substring(0, query)
                val r = routes[path] ?: Reply(404, "{}".toByteArray(StandardCharsets.UTF_8), 0)

                val out = c.getOutputStream()
                val head = "HTTP/1.1 " + r.code + " " + reason(r.code) + "\r\nContent-Length: " + r.body.size +
                    "\r\nConnection: close\r\n\r\n"
                out.write(head.toByteArray(StandardCharsets.ISO_8859_1))
                if (r.chunkDelayMs == 0) {
                    out.write(r.body)
                } else {
                    var i = 0
                    while (i < r.body.size) {
                        out.write(r.body, i, minOf(32 * 1024, r.body.size - i))
                        out.flush()
                        Thread.sleep(r.chunkDelayMs.toLong())
                        i += 32 * 1024
                    }
                }
                out.flush()
            }
        } catch (ignored: IOException) {
            // The client hung up (a cancelled download), or the test is over.
        } catch (ignored: InterruptedException) {
        }
    }

    override fun close() {
        closed = true
        try {
            socket.close()
        } catch (ignored: IOException) {
            // already closed
        }
    }

    private companion object {
        fun reason(code: Int): String = when (code) {
            200 -> "OK"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
    }
}
