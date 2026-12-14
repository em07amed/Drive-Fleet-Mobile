package io.github.em07amed.drivefleet.update

import io.github.em07amed.drivefleet.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** What the latest GitHub release says: its build number, page and APK link. */
data class Release(val build: Int, val tag: String, val page: String, val apk: String?)

/** Asks GitHub for the latest release and compares its build number with this one. Pure parts are unit-tested. */
object UpdateCheck {
    const val REPO = "em07amed/Drive-Fleet-Mobile"

    /** "build-42" → 42; anything else → null. */
    fun buildOf(tag: String?): Int? = tag?.trim()?.removePrefix("build-")?.toIntOrNull()

    fun isNewer(latest: Int, current: Int?): Boolean = current != null && latest > current

    fun parse(json: String): Release? {
        val o = JSONObject(json)
        val tag = o.optString("tag_name")
        val build = buildOf(tag) ?: return null
        var apk: String? = null
        o.optJSONArray("assets")?.let { a ->
            for (i in 0 until a.length()) {
                val x = a.getJSONObject(i)
                if (x.optString("name").endsWith(".apk")) { apk = x.optString("browser_download_url"); break }
            }
        }
        return Release(build, tag, o.optString("html_url"), apk)
    }

    sealed class Result {
        data class Newer(val release: Release) : Result()
        object UpToDate : Result()
        /** No public release to read (a private repo answers 404), or no connection. */
        data class Failed(val why: String) : Result()
    }

    /** Blocking: call off the main thread. */
    fun check(): Result {
        val conn = (URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        return try {
            if (conn.responseCode !in 200..299) return Result.Failed("HTTP ${conn.responseCode}")
            val rel = parse(conn.inputStream.bufferedReader().readText()) ?: return Result.UpToDate
            if (isNewer(rel.build, buildOf(BuildConfig.VERSION_NAME))) Result.Newer(rel) else Result.UpToDate
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            conn.disconnect()
        }
    }
}
