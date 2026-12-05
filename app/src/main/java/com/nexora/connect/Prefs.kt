package com.nexora.connect

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("nexora_prefs", Context.MODE_PRIVATE)

    fun getBool(c: Context, key: String, def: Boolean): Boolean = sp(c).getBoolean(key, def)
    fun putBool(c: Context, key: String, v: Boolean) { sp(c).edit().putBoolean(key, v).apply() }

    fun getString(c: Context, key: String, def: String): String = sp(c).getString(key, def) ?: def
    fun putString(c: Context, key: String, v: String) { sp(c).edit().putString(key, v).apply() }

    fun getInt(c: Context, key: String, def: Int): Int = sp(c).getInt(key, def)
    fun putInt(c: Context, key: String, v: Int) { sp(c).edit().putInt(key, v).apply() }
}

object LocaleHelper {
    fun wrap(base: Context): Context {
        val lang = Prefs.getString(base, "lang", "")
        if (lang.isEmpty()) return base
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }
}
