package zeroapps.zerolabs.fyi

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayPageTest {
    private val names = listOf("zerotap: AI agent", "zerotap")

    private fun read(vararg texts: String, enablePressed: Boolean = false) =
        PlayPage.read(texts.mapIndexed { index, text -> PageItem(text, index * 100) }, names, enablePressed)

    @Test fun pressesUpdateOfTheRightApp() {
        assertEquals(PageStep.Press(3, enable = false), read("Search", "zerotap: AI agent", "Uninstall", "Update"))
    }

    /** The page of the previous app stays on the screen for a moment. */
    @Test fun waitsWhileAnotherPageIsOpen() {
        assertEquals(PageStep.Loading, read("AppMint", "Uninstall", "Update"))
        assertEquals(PageStep.Loading, read())
    }

    @Test fun ignoresOtherWordsWithUpdate() {
        assertEquals(PageStep.NoButton, read("zerotap", "Open", "Last updated", "Auto update", "Updates available"))
    }

    /* [ZeroLabs] 2026-12-20 11:07 PM - added: Play Store in other languages */
    @Test fun readsOtherLanguages() {
        for (word in listOf("Aktualisieren", "Actualizar", "Mettre à jour", "Atualizar", "Обновить"))
            assertEquals(PageStep.Press(1, enable = false), read("zerotap", word))
        assertEquals(PageStep.Press(1, enable = true), read("zerotap", "Aktivieren"))
        assertEquals(PageStep.AlreadyRunning, read("zerotap", "Отмена"))
    }

    @Test fun ignoresButtonsAboveTheName() {
        assertEquals(PageStep.NoButton, read("Update", "zerotap", "Open"))
    }

    @Test fun enablesFirstAndOnlyOnce() {
        assertEquals(PageStep.Press(1, enable = true), read("zerotap", "Enable"))
        assertEquals(PageStep.NoButton, read("zerotap", "Enable", enablePressed = true))
        assertEquals(PageStep.Press(1, enable = false), read("zerotap", "Update", "Enable", enablePressed = true))
    }

    @Test fun seesARunningDownload() {
        assertEquals(PageStep.AlreadyRunning, read("zerotap", "Cancel", "Open"))
    }

    @Test fun skipsADisabledButton() {
        val items = listOf(PageItem("zerotap", 0), PageItem("Update", 10, enabled = false))
        assertEquals(PageStep.NoButton, PlayPage.read(items, names, false))
    }
}
