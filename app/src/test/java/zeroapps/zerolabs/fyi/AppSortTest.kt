package zeroapps.zerolabs.fyi

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppSortTest {
    private val apps = listOf(
        AppInfo("Яндекс Музыка", "ru.yandex.music", installer = "com.android.vending"),
        AppInfo("DroidTop", "io.github.xtratter.droidtop", installer = "com.google.android.packageinstaller"),
        AppInfo("Ёлка", "ru.elka", installer = "org.fdroid.fdroid"),
        AppInfo("aurora", "com.example.q", installer = "com.aurora.store"),
        AppInfo("Camera", "com.android.camera", system = true),
    )

    @Test fun detectsSources() {
        val expected = listOf(Source.PLAY, Source.APK, Source.FDROID, Source.AURORA, Source.PREINSTALLED)
        assertEquals(expected, apps.map { it.source })
        assertEquals(Source.OTHER, AppInfo("x", "x", installer = "com.some.store").source)
        assertEquals(Source.UNKNOWN, AppInfo("x", "x").source)
        assertEquals(Source.PREINSTALLED, AppInfo("x", "x", installer = PRELOADED).source)
        assertEquals(Source.APK, AppInfo("x", "x", initiator = "com.android.chrome").source)
        // a system app that Google Play updated counts as Google Play
        assertEquals(Source.PLAY, AppInfo("x", "x", installer = "com.android.vending", system = true).source)
    }

    @Test fun sortsByDateAndSize() {
        val apps = listOf(
            AppInfo("c", "c", firstInstall = 1, lastUpdate = 9, size = 5),
            AppInfo("b", "b", firstInstall = 3, lastUpdate = 3, size = 5),
            AppInfo("a", "a", firstInstall = 2, lastUpdate = 4, size = 7),
        )
        fun names(order: AppOrder) = AppSort.sorted(apps, order).joinToString("") { it.label }
        assertEquals("abc", names(AppOrder.NAME))
        assertEquals("bac", names(AppOrder.INSTALLED))
        assertEquals("cab", names(AppOrder.UPDATED))
        // The same size: in the order of the names.
        assertEquals("abc", names(AppOrder.SIZE))
    }

    @Test fun sortsByNameLikeADictionary() {
        val names = AppSort.sorted(apps, Locale("ru")).map { it.label }
        assertEquals(listOf("aurora", "Camera", "DroidTop", "Ёлка", "Яндекс Музыка"), names)
        assertEquals("Е", AppSort.section("ёлка"))
        assertEquals("#", AppSort.section("4PDA"))
        assertEquals("D", AppSort.section("  droid"))
    }
}
