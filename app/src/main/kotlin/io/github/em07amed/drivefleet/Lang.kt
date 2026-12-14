package io.github.em07amed.drivefleet

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/** The app's language: Arabic by default, or English, whatever the phone is set to. */
object Lang {
    private const val KEY = "lang"

    fun get(ctx: Context): String =
        ctx.getSharedPreferences("drive_fleet", Context.MODE_PRIVATE).getString(KEY, "ar") ?: "ar"

    fun set(ctx: Context, lang: String) {
        ctx.getSharedPreferences("drive_fleet", Context.MODE_PRIVATE).edit().putString(KEY, lang).apply()
    }

    /** [base] with the chosen language (and its text direction) applied; use it in attachBaseContext. */
    fun wrap(base: Context): Context {
        val locale = Locale(get(base))
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocales(LocaleList(locale))
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }
}
