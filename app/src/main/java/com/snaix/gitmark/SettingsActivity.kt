package com.snaix.gitmark

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import okhttp3.HttpUrl.Companion.toHttpUrl

/** An active Samsung color overlay also changes switches and dialogs. */
@SuppressLint("PrivateResource")
internal fun Context.hasSamsungPalette(): Boolean {
    if (Build.VERSION.SDK_INT < 31 || !Build.MANUFACTURER.equals("samsung", true)) return false
    val value = TypedValue()
    resources.getValue(androidx.appcompat.R.color.sesl_switch_track_on_color_light, value, true)
    return value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT ||
        getColor(androidx.appcompat.R.color.sesl_primary_dark_color_light) !=
        getColor(androidx.appcompat.R.color.sesl_blue_dark_color_light)
}

class SettingsActivity : PageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle(getString(R.string.settings))
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.page_content, SettingsFragment()).commit()
        }
    }
}

private val modes = listOf(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
    AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES)
private val modeTitles = listOf(R.string.system, R.string.light, R.string.dark)

internal fun PageActivity.modeLabel() = getString(modeTitles[modes.indexOf(library.mode).coerceAtLeast(0)])

internal fun PageActivity.chooseMode(onSelected: () -> Unit = {}) {
    AlertDialog.Builder(this)
        .setTitle(R.string.theme)
        .setSingleChoiceItems(modeTitles.map { getString(it) }.toTypedArray(), modes.indexOf(library.mode)) { dialog, which ->
            dialog.dismiss()
            library.mode = modes[which]
            onSelected()
            AppCompatDelegate.setDefaultNightMode(library.mode)
        }
        .setNegativeButton(R.string.cancel, null).show()
}

class SettingsFragment : PreferenceFragmentCompat() {
    private val host get() = requireActivity() as SettingsActivity
    private val library get() = host.library

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext()).apply {
            group(R.string.appearance) {
                link("theme", R.string.theme, host.modeLabel()) { preference ->
                    host.chooseMode { preference.summary = host.modeLabel() }
                }
                if (Build.VERSION.SDK_INT >= 31 && !context.hasSamsungPalette()) {
                    toggle("palette", R.string.system_colors, R.string.palette_hint, library.usePalette) {
                        library.usePalette = it
                        host.recreate()
                    }
                }
                link("language", R.string.language, languages()[languageIndex()]) { chooseLanguage() }
            }
            group(R.string.reader_settings) {
                link("size", R.string.font_size, "${library.fontSize}") {
                    ReadingOptionsSheet.show(host, sizeOnly = true)
                }
                toggle("images", R.string.images, R.string.images_detail, library.images) { library.images = it }
            }
            group(R.string.data) {
                link("bookmarks", R.string.bookmarks) { host.openLibrary(true) }
                link("history", R.string.history) { host.openLibrary(false) }
                link("clear", R.string.clear_history) { confirmClear() }
            }
            group(R.string.about) {
                link("guide", R.string.reader_help) { host.read() }
                link("design", R.string.design_title) {
                    AlertDialog.Builder(host)
                        .setTitle(R.string.design_title)
                        .setMessage(R.string.design_body)
                        .setPositiveButton(R.string.close, null)
                        .show()
                }
                val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
                link("project", R.string.source_repo, getString(R.string.version, version)) {
                    host.visit("https://github.com/Bengerthelorf/gitmark".toHttpUrl())
                }
                link("notices", R.string.licenses) {
                    val text = resources.openRawResource(R.raw.notices).bufferedReader().use { it.readText() }
                    val notice = host.label(text, 14).apply {
                        setTextIsSelectable(true)
                        pad(22, 12)
                    }
                    AlertDialog.Builder(host)
                        .setTitle(R.string.licenses)
                        .setView(host.scrolling(notice).apply { isFillViewport = false })
                        .setPositiveButton(R.string.close, null).show()
                }
            }
        }
    }

    fun updateSize() {
        findPreference<Preference>("size")?.summary = library.fontSize.toString()
    }

    private fun PreferenceGroup.group(@StringRes name: Int, block: PreferenceGroup.() -> Unit) {
        val section = PreferenceCategory(context).apply { setTitle(name) }
        addPreference(section)
        section.block()
    }

    private fun PreferenceGroup.link(id: String, @StringRes name: Int, text: String? = null,
                                     action: (Preference) -> Unit) {
        addPreference(Preference(context).apply {
            key = id
            isPersistent = false
            isIconSpaceReserved = false
            setTitle(name)
            summary = text
            setOnPreferenceClickListener { action(it); true }
        })
    }

    private fun PreferenceGroup.toggle(id: String, @StringRes name: Int, @StringRes detail: Int,
                                       checked: Boolean, changed: (Boolean) -> Unit) {
        addPreference(SwitchPreferenceCompat(context).apply {
            key = id
            isPersistent = false
            isIconSpaceReserved = false
            setTitle(name)
            setSummary(detail)
            isChecked = checked
            setOnPreferenceChangeListener { _, value -> changed(value as Boolean); true }
        })
    }

    private fun languages() = arrayOf(getString(R.string.system), "简体中文", "繁體中文", "English")
    private fun languageIndex(): Int {
        val locale = AppCompatDelegate.getApplicationLocales()[0] ?: return 0
        if (locale.language == "en") return 3
        return if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) 2 else 1
    }

    private fun chooseLanguage() {
        AlertDialog.Builder(host)
            .setTitle(R.string.language)
            .setSingleChoiceItems(languages(), languageIndex()) { dialog, choice ->
                dialog.dismiss()
                val tags = listOf("", "zh-Hans", "zh-Hant", "en")
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[choice]))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(host)
            .setTitle(R.string.clear_history)
            .setMessage(R.string.confirm_clear)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear_history) { _, _ ->
                library.clearHistory()
                host.toast(R.string.history_cleared)
            }
            .show()
    }
}
