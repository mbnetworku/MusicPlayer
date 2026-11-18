package com.musicplayer.lite

import android.annotation.SuppressLint
import org.json.JSONException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Talks to GitHub: asks for the latest release and downloads its app file. Everything here
 * blocks, so call it from a background thread. Only https addresses are used.
 */
object ReleaseApi {

    class ApiException(@JvmField val kind: Int, message: String?) : Exception(message) {
        companion object {
            const val NETWORK = 1
            const val RATE_LIMIT = 2
            const val NOT_FOUND = 3
            const val BAD_RESPONSE = 4
            const val INSECURE = 5
            const val NO_FILE = 6
            const val CHECKSUM = 7
            const val SPACE = 8
            const val CANCELLED = 9
        }
    }

    fun interface Progress {
        fun onProgress(done: Long, total: Long)
    }

    private const val CONNECT_MS = 10_000
    private const val READ_MS = 20_000
    private const val MAX_TEXT = 512 * 1024
    /** The most an update file may be when its size is not announced. */
    const val MAX_APK_BYTES = 150L * 1024 * 1024
    /** The longest a download may take in all, however slowly it comes. */
    const val MAX_DOWNLOAD_MS = 30L * 60 * 1000

    /** Asks GitHub for the newest published release of `repo` ("owner/name"). */
    @JvmStatic
    @Throws(ApiException::class)
    fun fetchLatest(apiBase: String, repo: String, userAgent: String, allowInsecure: Boolean): Release {
        val url = "$apiBase/repos/$repo/releases/latest"
        val json = fetchText(url, "application/vnd.github+json", userAgent, allowInsecure, true)
        try {
            return Release.parse(json)
        } catch (e: Release.ParseException) {
            throw ApiException(
                if (e.kind == Release.ParseException.NO_FILE) ApiException.NO_FILE else ApiException.BAD_RESPONSE,
                e.message,
            )
        } catch (e: JSONException) {
            throw ApiException(ApiException.BAD_RESPONSE, e.message)
        }
    }

    /** Downloads a small text file such as a ".sha256" asset. */
    @JvmStatic
    @Throws(ApiException::class)
    fun fetchText(url: String, accept: String, userAgent: String, allowInsecure: Boolean, isApi: Boolean): String {
        requireHttps(url, allowInsecure)
        var c: HttpURLConnection? = null
        try {
            c = open(url, accept, userAgent)
            val code = c.responseCode
            if (isApi && code == 404) throw ApiException(ApiException.NOT_FOUND, "no release")
            if (code == 403 || code == 429) throw ApiException(ApiException.RATE_LIMIT, "HTTP $code")
            if (code != 200) throw ApiException(ApiException.BAD_RESPONSE, "HTTP $code")
            return readText(c.inputStream)
        } catch (e: IOException) {
            throw ApiException(ApiException.NETWORK, e.message.toString())
        } finally {
            c?.disconnect()
        }
    }

    /**
     * Downloads `url` into `dest` and returns the SHA-256 (lower-case hex) of what
     * was written. Stops quietly with CANCELLED when `cancel` is set.
     */
    @JvmStatic
    @SuppressLint("UsableSpace")
    @Throws(ApiException::class)
    fun download(
        url: String, dest: File, expectedSize: Long, progress: Progress?,
        cancel: AtomicBoolean, userAgent: String, allowInsecure: Boolean,
    ): String {
        requireHttps(url, allowInsecure)
        var c: HttpURLConnection? = null
        try {
            c = open(url, "application/octet-stream", userAgent)
            val code = c.responseCode
            if (code == 403 || code == 429) throw ApiException(ApiException.RATE_LIMIT, "HTTP $code")
            if (code != 200) throw ApiException(ApiException.BAD_RESPONSE, "HTTP $code")
            var total = c.contentLengthLong
            if (total <= 0) total = expectedSize
            val dir = dest.parentFile
            if (dir != null && total > 0 && dir.usableSpace < total + 5L * 1024 * 1024) {
                throw ApiException(ApiException.SPACE, "low space")
            }
            val md = MessageDigest.getInstance("SHA-256")
            val limit = if (expectedSize > 0) expectedSize else if (total > 0) total else MAX_APK_BYTES
            val started = System.nanoTime()
            c.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(32 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (cancel.get()) throw ApiException(ApiException.CANCELLED, "cancelled")
                        if (done + n > limit) {
                            Diag.count(Diag.DOWNLOAD_STOPPED)
                            throw ApiException(ApiException.CHECKSUM, "more data than announced")
                        }
                        if (System.nanoTime() - started > MAX_DOWNLOAD_MS * 1_000_000L) {
                            Diag.count(Diag.DOWNLOAD_STOPPED)
                            throw ApiException(ApiException.NETWORK, "the download took too long")
                        }
                        out.write(buf, 0, n)
                        md.update(buf, 0, n)
                        done += n
                        progress?.onProgress(done, total)
                    }
                    out.fd.sync()
                }
            }
            if (expectedSize > 0 && dest.length() != expectedSize) {
                throw ApiException(ApiException.CHECKSUM, "size " + dest.length() + " != " + expectedSize)
            }
            return hex(md.digest())
        } catch (e: IOException) {
            throw ApiException(ApiException.NETWORK, e.message.toString())
        } catch (e: NoSuchAlgorithmException) {
            throw ApiException(ApiException.BAD_RESPONSE, "no SHA-256")
        } finally {
            c?.disconnect()
        }
    }

    // ---- helpers -----------------------------------------------------------------------------

    @Throws(ApiException::class)
    private fun requireHttps(url: String, allowInsecure: Boolean) {
        if (!allowInsecure && !url.lowercase(Locale.ROOT).startsWith("https://")) {
            throw ApiException(ApiException.INSECURE, url)
        }
    }

    @Throws(IOException::class)
    private fun open(url: String, accept: String, userAgent: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = CONNECT_MS
        c.readTimeout = READ_MS
        c.setRequestProperty("User-Agent", userAgent)
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return c
    }

    @Throws(IOException::class)
    private fun readText(input: InputStream): String {
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_TEXT) throw IOException("answer too large")
            }
            return out.toString("UTF-8")
        }
    }

    @JvmStatic
    fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format(Locale.ROOT, "%02x", b))
        return sb.toString()
    }
}
