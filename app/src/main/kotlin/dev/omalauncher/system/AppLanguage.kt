package dev.omalauncher.system

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.os.LocaleList
import android.view.ContextThemeWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.omalauncher.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import dev.omalauncher.storage.LauncherData

/**
 * Widgets' strings { } and lang() read the default Locale.
 *
 * Not Android's own per-app language: changing that while a settings or files task is alive crashes Android's Settings
 * for a home app ("Can't change activity type once set").
 */
object AppLanguage {
    val supported = listOf("en", "id", "es", "pt", "de", "zh", "zh-TW", "ru", "ja", "uk", "fr", "tr", "it", "vi", "ar", "fa", "ko", "pl", "th", "cs", "hu")

    private val ownDigits = setOf("ar", "fa")

    internal fun latinDigits(locale: Locale): Locale =
        if (locale.language in ownDigits && locale.getUnicodeLocaleType("nu") == null) {
            Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("nu", "latn").build()
        } else {
            locale
        }

    private fun latinDigits(locales: LocaleList): LocaleList {
        if ((0 until locales.size()).all { latinDigits(locales[it]) === locales[it] }) return locales
        return LocaleList(*Array(locales.size()) { latinDigits(locales[it]) })
    }

    private const val KEY = "language"

    fun forAgents(): String? {
        val phone: LocaleList? = LocaleList.getDefault()
        val languages = phone?.let { list -> (0 until list.size()).map { list[it].language } } ?: listOf(Locale.getDefault().language)
        return forAgents(picked.value, languages)
    }

    internal fun forAgents(
        picked: String?,
        phone: List<String>,
    ): String? {
        val code = picked ?: phone.map { if (it == "in") "id" else it }.firstOrNull { it in supported }
        if (code == null || code == "en") return null
        return Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
    }

    /** res/values-ar and values-fa set R.bool.rtl. A Hebrew phone gets English, left to right. */
    var rightToLeft by mutableStateOf(false)
        private set

    private var app: Application? = null

    private val picked = MutableStateFlow<String?>(null)

    val language: StateFlow<String?> get() = picked

    private var localized: Pair<String, Resources>? = null

    private val activities = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())

    fun load(
        app: Application,
        base: Context,
    ) {
        picked.value = LauncherData.prefs(base).getString(KEY, null)?.takeIf { it in supported }
        this.app = app
        applyDefault()
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) {
                    activities += activity
                }

                override fun onActivityDestroyed(activity: Activity) {
                    activities -= activity
                }

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit
            },
        )
    }

    fun pick(
        context: Context,
        language: String?,
    ) {
        if (language == picked.value) return
        LauncherData.prefs(context).edit { putString(KEY, language) }
        picked.value = language
        if (language == null) phoneDefault()
        applyDefault()
        activities.toList().forEach(Activity::recreate)
    }

    /** Android sets the default Locale back to the phone's on every configuration change (turning the phone, dark mode). */
    fun applyDefault() {
        val now = LocaleList.getDefault()
        val wanted = picked.value?.let { LocaleList(latinDigits(Locale.forLanguageTag(it))) } ?: latinDigits(now)
        if (now != wanted) LocaleList.setDefault(wanted)
        app?.let { rightToLeft = it.resources.getBoolean(R.bool.rtl) }
    }

    /** Android itself sets the default Locale only on a configuration change. */
    private fun phoneDefault() = LocaleList.setDefault(Resources.getSystem().configuration.locales)

    fun resources(
        context: Context,
        base: Resources,
    ): Resources {
        val locales = locales(base.configuration.locales) ?: return base
        val tag = locales.toLanguageTags()
        localized?.takeIf { it.first == tag }?.let { return it.second }
        return context.createConfigurationContext(Configuration().apply { setLocales(locales) }).resources.also { localized = tag to it }
    }

    fun applyTo(activity: ContextThemeWrapper) {
        locales(Resources.getSystem().configuration.locales)?.let { activity.applyOverrideConfiguration(Configuration().apply { setLocales(it) }) }
    }

    private fun locales(phone: LocaleList): LocaleList? =
        picked.value?.let { LocaleList(latinDigits(Locale.forLanguageTag(it))) } ?: latinDigits(phone).takeIf { it !== phone }

    /** Some text-to-speech engines name languages in three letters. */
    fun short(code: String): String = threeLetters[code.lowercase(Locale.ROOT)] ?: code

    private val threeLetters by lazy {
        Locale.getISOLanguages().mapNotNull { l -> runCatching { Locale(l).isO3Language to l }.getOrNull() }.toMap()
    }

    fun stringIn(
        context: Context,
        locale: Locale,
        id: Int,
        vararg args: Any,
    ): String? {
        if (supported.none { Locale.forLanguageTag(it).language == locale.language }) return null
        val config = Configuration(context.resources.configuration).apply { setLocale(latinDigits(locale)) }
        return context.createConfigurationContext(config).getString(id, *args)
    }

    fun offeredName(tag: String): String = chineseNames[tag] ?: name(tag)

    private val chineseNames = mapOf("zh" to "简体中文", "zh-TW" to "繁體中文")

    fun name(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    }
}
