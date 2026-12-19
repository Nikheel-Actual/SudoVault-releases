package app.sudopersona

import app.sudopersona.ui.Brand
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** The phone app's icon is a separate drawing file. This test checks it still matches Brand.kt. */
class BrandTest {
    private fun hex(c: Long) = "#" + c.toString(16).uppercase().padStart(8, '0')

    @Test
    fun androidLauncherIconMatchesTheLogo() {
        val res = File("src/androidMain/res/drawable")
        val bg = File(res, "ic_launcher_background.xml").readText()
        val fg = File(res, "ic_launcher_foreground.xml").readText()
        assertTrue(hex(Brand.LAVENDER) in bg && hex(Brand.TEAL) in bg, "launcher background colours differ from Brand")
        assertTrue(hex(Brand.INK) in fg, "launcher shield colour differs from Brand")
        assertTrue(Brand.SHIELD_PATH in fg, "launcher shield path differs from Brand")
    }

    @Test
    fun desktopIconsExist() {
        listOf("packaging/icon.png", "packaging/icon.ico", "src/desktopMain/resources/icon.png").forEach {
            assertTrue(File(it).length() > 1000, "$it missing")
        }
    }
}
