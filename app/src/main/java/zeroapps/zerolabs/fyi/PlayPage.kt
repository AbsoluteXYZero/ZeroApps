package zeroapps.zerolabs.fyi

/** One visible element of the Play Store screen. */
internal data class PageItem(
    val text: String,
    /** Distance from the top of the screen. */
    val top: Int,
    val enabled: Boolean = true,
)

/** What the button run does next on a Play page. */
internal sealed interface PageStep {
    /** The page of the right app is not on the screen yet. */
    data object Loading : PageStep
    /** Press the element at [index]. */
    data class Press(val index: Int, val enable: Boolean) : PageStep
    /** The app already downloads or waits in Play's queue. */
    data object AlreadyRunning : PageStep
    /** The page is there, but it has no Update button. */
    data object NoButton : PageStep
}

/** Reads a Play page. No Android dependencies, so the unit tests cover it. */
internal object PlayPage {
    /* [ZeroLabs] 2026-12-20 11:07 PM - edited: button texts in the languages of the app */
    // All languages count at the same time, because the Play Store follows the phone and not the language of this app.
    // The order in each set: English, German, Spanish, French, Portuguese, Russian. Spanish has two words for "enable".
    private val UPDATE = setOf("update", "aktualisieren", "actualizar", "mettre à jour", "atualizar", "обновить")
    private val ENABLE = setOf("enable", "aktivieren", "habilitar", "activar", "activer", "ativar", "включить")
    private val RUNNING = setOf(
        "cancel", "abbrechen", "cancelar", "annuler", "отмена", "отменить",
        "pending", "pending…", "ausstehend", "ausstehend…", "pendiente", "pendiente…", "en attente", "en attente…",
        "pendente", "pendente…", "ожидание", "ожидание…",
        "installing", "installing…", "wird installiert…", "instalando…", "installation…", "установка…",
    )

    /**
     * [names]: the app's name on Play and on the phone. One of them must be on the page. Without this rule, the run could
     * press a button on the page of the previous app, which stays on the screen until the next page opens.
     */
    fun read(items: List<PageItem>, names: List<String>, enablePressed: Boolean): PageStep {
        val title = items.firstOrNull { item -> names.any { isName(item.text, it) } } ?: return PageStep.Loading
        // Buttons of this app are below its name. Other apps on the page are farther down, so the first match counts.
        fun find(words: Set<String>) = items.withIndex()
            .filter { (_, item) -> item.enabled && item.top >= title.top && item.text.trim().lowercase() in words }
            .minByOrNull { (_, item) -> item.top }
            ?.index

        find(UPDATE)?.let { return PageStep.Press(it, enable = false) }
        if (items.any { it.top >= title.top && it.text.trim().lowercase() in RUNNING }) return PageStep.AlreadyRunning
        if (!enablePressed) find(ENABLE)?.let { return PageStep.Press(it, enable = true) }
        return PageStep.NoButton
    }

    private fun isName(text: String, name: String) = name.isNotBlank() && text.trim().equals(name.trim(), ignoreCase = true)
}
