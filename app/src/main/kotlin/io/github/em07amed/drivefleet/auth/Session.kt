package io.github.em07amed.drivefleet.auth

import android.content.Context
import android.os.Build
import io.github.em07amed.drivefleet.BuildConfig
import io.github.em07amed.drivefleet.sync.ApiClient
import io.github.em07amed.drivefleet.sync.ApiJson
import io.github.em07amed.drivefleet.sync.AuthedCaller
import io.github.em07amed.drivefleet.sync.ConsentRequest
import io.github.em07amed.drivefleet.sync.DeviceInfo
import io.github.em07amed.drivefleet.sync.DriverConfig
import io.github.em07amed.drivefleet.sync.LoginRequest
import io.github.em07amed.drivefleet.sync.Outcome
import io.github.em07amed.drivefleet.sync.RefreshRequest
import io.github.em07amed.drivefleet.sync.TokenResponse
import java.util.UUID

/** How a sign-in went. */
enum class LoginResult { OK, BAD_CREDENTIALS, LOCKED, DISABLED, NO_SERVER, NETWORK, SERVER_ERROR }

/**
 * The signed-in driver: tokens (sealed with [TokenVault]), the config from the server, and the
 * calls that need them (DRIVE-26, DRIVE-186). Blocking calls: use them off the main thread.
 */
object Session {
    private const val FILE = "fleet_session"
    /** Refresh this long before the access token runs out. */
    private const val EARLY_MS = 60_000L

    val api: ApiClient by lazy { ApiClient(BuildConfig.API_URL) }

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun signedIn(ctx: Context): Boolean = p(ctx).contains("refresh")

    /** Set when the server turned this driver off; the app goes back to sign-in. */
    fun disabled(ctx: Context): Boolean = p(ctx).getBoolean("disabled", false)

    fun deviceId(ctx: Context): String {
        val prefs = p(ctx)
        prefs.getString("device", null)?.let { return it }
        return UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }
    }

    fun config(ctx: Context): DriverConfig? = p(ctx).getString("config", null)?.let {
        runCatching { ApiJson.decodeFromString(DriverConfig.serializer(), it) }.getOrNull()
    }

    /** True once the driver accepted the tracking notice in the version the server asks for. */
    fun consented(ctx: Context): Boolean {
        val c = config(ctx)?.consent ?: return false
        return c.accepted || p(ctx).getString("consent", null) == c.version
    }

    fun login(ctx: Context, username: String, password: String): LoginResult {
        if (!api.configured) return LoginResult.NO_SERVER
        val device = DeviceInfo(deviceId(ctx), "${Build.MANUFACTURER} ${Build.MODEL}", "Android ${Build.VERSION.RELEASE}", BuildConfig.VERSION_NAME)
        val body = ApiJson.encodeToString(LoginRequest.serializer(), LoginRequest(username.trim(), password, device))
        return when (val o = api.call("POST", "/auth/driver/login", body, null)) {
            is Outcome.Sent -> {
                val t = runCatching { ApiJson.decodeFromString(TokenResponse.serializer(), o.body) }.getOrNull()
                    ?: return LoginResult.SERVER_ERROR
                save(ctx, t)
                p(ctx).edit().putBoolean("disabled", false).putBoolean("expired", false).putString("username", username.trim()).apply()
                if (refreshConfig(ctx) == null) LoginResult.NETWORK else LoginResult.OK
            }
            is Outcome.Unauthorized -> LoginResult.BAD_CREDENTIALS
            is Outcome.Disabled -> LoginResult.DISABLED
            is Outcome.Rejected -> when {
                o.error == "ACCOUNT_LOCKED" || o.error == "TOO_MANY_ATTEMPTS" -> LoginResult.LOCKED
                o.code == 400 || o.code == 404 -> LoginResult.BAD_CREDENTIALS
                else -> LoginResult.SERVER_ERROR
            }
            is Outcome.RetryLater -> LoginResult.NETWORK
        }
    }

    fun username(ctx: Context): String = p(ctx).getString("username", "").orEmpty()

    private fun save(ctx: Context, t: TokenResponse) {
        p(ctx).edit()
            .putString("access", TokenVault.seal(t.accessToken))
            .putString("refresh", TokenVault.seal(t.refreshToken))
            .putLong("access_until", System.currentTimeMillis() + t.expiresIn * 1000)
            .apply()
    }

    /** A usable access token, refreshed when it is about to run out; null when signed out. */
    @Synchronized
    private fun access(ctx: Context, force: Boolean): String? {
        val prefs = p(ctx)
        val until = prefs.getLong("access_until", 0)
        if (!force && System.currentTimeMillis() < until - EARLY_MS) {
            prefs.getString("access", null)?.let(TokenVault::open)?.let { return it }
        }
        val refresh = prefs.getString("refresh", null)?.let(TokenVault::open) ?: return null
        val body = ApiJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(refresh))
        return when (val o = api.call("POST", "/auth/driver/refresh", body, null)) {
            is Outcome.Sent -> runCatching { ApiJson.decodeFromString(TokenResponse.serializer(), o.body) }.getOrNull()
                ?.also { save(ctx, it) }?.accessToken
            is Outcome.Disabled -> { signedOut(ctx, disabled = true); null }
            // The refresh token itself is no good any more (each works once): the driver has to sign in again.
            is Outcome.Unauthorized, is Outcome.Rejected -> { signedOut(ctx, disabled = false); null }
            is Outcome.RetryLater -> null
        }
    }

    private fun signedOut(ctx: Context, disabled: Boolean) {
        p(ctx).edit().remove("access").remove("refresh").putBoolean("disabled", disabled).putBoolean("expired", !disabled).apply()
    }

    /** Set when the sign-in ran out (or was used on another phone) and the driver must sign in again. */
    fun expired(ctx: Context): Boolean = p(ctx).getBoolean("expired", false)

    /** Calls with the driver's token: one refresh and one more try on a 401. */
    fun caller(ctx: Context): AuthedCaller = object : AuthedCaller {
        override fun call(method: String, path: String, json: String?): Outcome {
            val token = access(ctx, force = false) ?: return if (!signedIn(ctx)) Outcome.Disabled else Outcome.RetryLater("no token")
            val first = api.call(method, path, json, token)
            if (first !is Outcome.Unauthorized) return first
            val fresh = access(ctx, force = true) ?: return if (!signedIn(ctx)) Outcome.Disabled else Outcome.RetryLater("refresh failed")
            return api.call(method, path, json, fresh)
        }
    }

    /** Reads the vehicle, work hours, speed limit and consent from the server; null when it could not. */
    fun refreshConfig(ctx: Context): DriverConfig? {
        val o = caller(ctx).call("GET", "/me/config", null) as? Outcome.Sent ?: return null
        val c = runCatching { ApiJson.decodeFromString(DriverConfig.serializer(), o.body) }.getOrNull() ?: return null
        p(ctx).edit().putString("config", o.body).putLong("config_at", System.currentTimeMillis()).apply()
        return c
    }

    fun configAge(ctx: Context): Long = System.currentTimeMillis() - p(ctx).getLong("config_at", 0)

    /** Records the driver's yes to the tracking notice, here at once and on the server through the outbox. */
    fun acceptConsent(ctx: Context, version: String): String {
        p(ctx).edit().putString("consent", version).apply()
        return ApiJson.encodeToString(ConsentRequest.serializer(), ConsentRequest(version, System.currentTimeMillis()))
    }

    /** Forgets the driver on this phone. The caller stops the shift first. */
    fun signOut(ctx: Context) {
        val refresh = p(ctx).getString("refresh", null)?.let(TokenVault::open)
        p(ctx).edit().remove("access").remove("refresh").remove("access_until").remove("config").remove("consent")
            .putBoolean("disabled", false).apply()
        if (refresh != null) Thread {
            api.call("POST", "/auth/driver/logout", ApiJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(refresh)), null)
        }.start()
    }
}
