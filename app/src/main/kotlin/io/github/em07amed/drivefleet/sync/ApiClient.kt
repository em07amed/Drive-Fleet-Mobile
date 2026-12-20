package io.github.em07amed.drivefleet.sync

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

/** What came of one call to the server. */
sealed class Outcome {
    /** Stored, or already stored before (a repeat of the same id). */
    data class Sent(val body: String, val duplicate: Boolean = false) : Outcome()
    /** The access token is out of date: refresh it and try once more. */
    data object Unauthorized : Outcome()
    /** The manager turned the driver off: stop tracking and sign out. */
    data object Disabled : Outcome()
    /** The server will never take this as it is (4xx): park it so it does not block the queue. */
    data class Rejected(val code: Int, val error: String) : Outcome()
    /** No network, a timeout or a 5xx: try again later. */
    data class RetryLater(val reason: String) : Outcome()
}

/**
 * Plain HTTPS calls to the Drive Fleet server. Blocking: call it off the main thread.
 * [baseUrl] is like "https://fleet.example.com/api/v1"; empty means the server is not set up in this build.
 */
class ApiClient(
    baseUrl: String,
    private val http: OkHttpClient = defaultHttp(),
) {
    private val base = baseUrl.trimEnd('/')
    val configured: Boolean get() = base.isNotEmpty()

    fun call(method: String, path: String, json: String?, accessToken: String?): Outcome {
        if (!configured) return Outcome.RetryLater("server not set up")
        val req = Request.Builder().url(base + path).header("Accept", "application/json")
        accessToken?.let { req.header("Authorization", "Bearer $it") }
        req.method(method, json?.let { body(it, req) })
        return try {
            http.newCall(req.build()).execute().use { outcome(it) }
        } catch (e: IOException) {
            Outcome.RetryLater(e.javaClass.simpleName + ": " + e.message)
        } catch (e: IllegalArgumentException) {
            Outcome.Rejected(0, "bad url")
        }
    }

    private fun body(json: String, req: Request.Builder): RequestBody {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (bytes.size < GZIP_FROM) return bytes.toRequestBody(JSON)
        req.header("Content-Encoding", "gzip")
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray().toRequestBody(JSON)
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val GZIP_FROM = 1024

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        /** How an HTTP answer maps to what the app does next. */
        fun outcome(code: Int, text: String): Outcome {
            val err by lazy { runCatching { ApiJson.decodeFromString(ApiError.serializer(), text).message }.getOrDefault("") }
            return when {
                code in 200..299 -> Outcome.Sent(text, duplicate = text.contains("\"duplicate\":true"))
                code == 401 && err == "ACCOUNT_LOCKED" -> Outcome.Rejected(401, err)
                code == 401 -> Outcome.Unauthorized
                code == 403 && err == "DRIVER_DISABLED" -> Outcome.Disabled
                code == 429 && err == "TOO_MANY_ATTEMPTS" -> Outcome.Rejected(429, err)
                code == 408 || code == 429 || code >= 500 -> Outcome.RetryLater("HTTP $code")
                else -> Outcome.Rejected(code, err.ifEmpty { "HTTP $code" })
            }
        }

        private fun outcome(r: Response): Outcome = outcome(r.code, r.body?.string().orEmpty())
    }
}
