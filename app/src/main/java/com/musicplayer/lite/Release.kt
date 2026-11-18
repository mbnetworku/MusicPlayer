package com.musicplayer.lite

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/**
 * A published version of the app, read from GitHub's "latest release" answer.
 * This class only reads text and compares versions, so it runs on the plain JVM in tests.
 */
class Release private constructor(
    /** "1.2.0", without a leading "v". */
    @JvmField val version: String,
    @JvmField val notes: String,
    @JvmField val pageUrl: String,
    @JvmField val apkName: String,
    @JvmField val apkUrl: String,
    @JvmField val apkSize: Long,
    /** Lower-case hex SHA-256 published by GitHub for the file, or null. */
    @JvmField val sha256: String?,
    /** Address of a "<file>.sha256" text file in the same release, or null. */
    @JvmField val sha256Url: String?,
    /** The answer this was read from, kept so it can be remembered without asking again. */
    @JvmField val raw: String,
) {
    /** Why a release could not be used. */
    class ParseException(@JvmField val kind: Int, message: String) : Exception(message) {
        companion object {
            const val BAD_RESPONSE = 1
            const val NO_FILE = 2
        }
    }

    companion object {
        @JvmStatic
        @Throws(JSONException::class, ParseException::class)
        fun parse(json: String): Release {
            val o = JSONObject(json)
            val tag = text(o, "tag_name")
            if (tag.isEmpty()) throw ParseException(ParseException.BAD_RESPONSE, "no tag")

            var apkName: String? = null
            var apkUrl: String? = null
            var sha: String? = null
            var size = 0L
            val assets = o.optJSONArray("assets") ?: JSONArray()
            var i = 0
            while (i < assets.length() && apkUrl == null) {
                val a = assets.optJSONObject(i)
                i++
                if (a == null) continue
                val name = text(a, "name")
                if (name.lowercase(Locale.ROOT).endsWith(".apk") && text(a, "browser_download_url").isNotEmpty()) {
                    apkName = name
                    apkUrl = text(a, "browser_download_url")
                    size = a.optLong("size", 0)
                    val digest = text(a, "digest")
                    if (digest.startsWith("sha256:")) sha = digest.substring(7).trim().lowercase(Locale.ROOT)
                }
            }
            if (apkUrl == null || apkName == null) throw ParseException(ParseException.NO_FILE, "no apk")

            var shaUrl = ""
            for (k in 0 until assets.length()) {
                val a = assets.optJSONObject(k)
                if (a != null && "$apkName.sha256" == text(a, "name")) {
                    shaUrl = text(a, "browser_download_url")
                }
            }
            return Release(
                stripV(tag), text(o, "body"), text(o, "html_url"), apkName, apkUrl,
                size, sha, if (shaUrl.isEmpty()) null else shaUrl, json,
            )
        }

        /** org.json turns JSON null into the string "null"; treat it as missing instead. */
        private fun text(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key, "")

        private fun stripV(tag: String): String {
            val t = tag.trim()
            return if (t.startsWith("v") || t.startsWith("V")) t.substring(1) else t
        }

        // ---- versions ------------------------------------------------------------------------

        /** "v1.2.3-beta" becomes {1, 2, 3}; missing or unreadable parts are 0. */
        @JvmStatic
        fun parseVersion(version: String?): IntArray {
            val out = IntArray(3)
            val parts = stripV(version ?: "").split(".")
            var i = 0
            while (i < 3 && i < parts.size) {
                var n = 0
                for (ch in parts[i]) {
                    if (ch < '0' || ch > '9') break
                    n = minOf(n * 10 + (ch - '0'), 1_000_000)
                }
                out[i] = n
                i++
            }
            return out
        }

        @JvmStatic
        fun compare(a: String?, b: String?): Int {
            val x = parseVersion(a)
            val y = parseVersion(b)
            for (i in 0 until 3) {
                if (x[i] != y[i]) return if (x[i] < y[i]) -1 else 1
            }
            return 0
        }

        @JvmStatic
        fun isNewer(candidate: String?, current: String?): Boolean = compare(candidate, current) > 0
    }
}
