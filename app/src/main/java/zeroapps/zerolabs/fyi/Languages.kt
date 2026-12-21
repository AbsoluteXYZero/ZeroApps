package zeroapps.zerolabs.fyi

import android.annotation.TargetApi
import android.app.Activity
import android.app.AlertDialog
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The language of the app. Android 13 and newer stores the choice, applies it to the whole app and draws the open
 * screens again. Older versions have no such setting, so the app follows the language of the phone there.
 */
object Languages {
    /** Keep the list equal to res/xml/locales_config.xml. */
    private val TAGS = listOf("en", "de", "es", "fr", "pt-BR", "ru")

    val canChoose: Boolean get() = Build.VERSION.SDK_INT >= 33

    /** The name of a language in that language, for example "Deutsch". */
    private fun nameOf(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }

    @TargetApi(33)
    fun showDialog(a: Activity) {
        val manager = a.getSystemService(LocaleManager::class.java)
        val chosen = manager.applicationLocales
        // The first entry follows the phone. Android's own settings can add a region, so only the language counts.
        val current = if (chosen.isEmpty) 0 else 1 + TAGS.indexOfFirst {
            Locale.forLanguageTag(it).language == chosen[0].language
        }
        val names = listOf(a.getString(R.string.lang_phone)) + TAGS.map { nameOf(it) }
        val dialog = AlertDialog.Builder(a)
            .setTitle(R.string.lang_title)
            .setSingleChoiceItems(names.toTypedArray(), current) { dialog, index ->
                dialog.dismiss()
                val choice = if (index == 0) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(TAGS[index - 1])
                manager.applicationLocales = choice
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        Ui.glassDialog(dialog)
    }
}
