package com.resono.player.i18n

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import org.json.JSONObject
import java.util.Locale

/** The languages N Music speaks. Stored by name. */
enum class AppLanguage(val tag: String, val nativeName: String) {
    SYSTEM("", "System default"),
    ENGLISH("en", "English"),
    BANGLA("bn", "বাংলা"),
    HINDI("hi", "हिन्दी"),
}

/**
 * Translations of the app's text. The English text is the key: each language has a table
 * (assets/i18n/<tag>.json) from English to its own words, and anything missing stays English.
 * The language is chosen once at start-up and on a change, which restarts the screen.
 */
object I18n {
    @Volatile private var table: Map<String, String> = emptyMap()
    @Volatile var current: AppLanguage = AppLanguage.ENGLISH
        private set

    private const val PREFS = "language"
    private const val KEY = "app_language"

    /** The language the user picked (SYSTEM unless they chose one). */
    fun chosen(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ keeps a per-app language in its own settings, which the user can change there too.
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (locales != null && !locales.isEmpty) return fromTag(locales[0].language) ?: AppLanguage.SYSTEM
            return AppLanguage.SYSTEM
        }
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return AppLanguage.entries.firstOrNull { it.name == stored } ?: AppLanguage.SYSTEM
    }

    /** Loads the table for the chosen language (falls back to English). Call at start-up. */
    fun init(context: Context) {
        val choice = chosen(context)
        val language = if (choice == AppLanguage.SYSTEM) fromTag(Locale.getDefault().language) ?: AppLanguage.ENGLISH else choice
        current = language
        table = if (language == AppLanguage.ENGLISH) emptyMap() else load(context, language.tag)
    }

    /** Saves [language] and loads it. On Android 13+ the system then restarts the activity itself. */
    fun set(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.name).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (language == AppLanguage.SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
        }
        init(context)
    }

    private fun fromTag(tag: String): AppLanguage? = AppLanguage.entries.firstOrNull { it.tag.isNotEmpty() && it.tag == tag }

    private fun load(context: Context, tag: String): Map<String, String> = try {
        val json = context.assets.open("i18n/$tag.json").bufferedReader().use { it.readText() }
        val obj = JSONObject(json)
        val map = HashMap<String, String>(obj.length() * 2)
        obj.keys().forEach { key -> obj.optString(key).takeIf { it.isNotEmpty() }?.let { map[key] = it } }
        map
    } catch (e: Exception) {
        emptyMap()
    }

    fun lookup(english: String): String = table[english] ?: english
}

/**
 * [english] in the app's language. "{0}", "{1}"… are replaced by [args], so a translation can
 * put them in its own order.
 */
fun t(english: String, vararg args: Any?): String {
    val text = I18n.lookup(english)
    if (args.isEmpty()) return text
    var out = text
    args.forEachIndexed { i, arg -> out = out.replace("{$i}", arg.toString()) }
    return out
}
