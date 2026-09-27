package com.softreminders.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The widget picker entry is metadata a test CAN see: the description, and the
 * choice of preview, neither of which needs Android in the loop.
 *
 * The preview is the interesting half. She was shown a rendered preview - a 2x2
 * grid of real tiles, via previewLayout on API 31+ with a vector for older
 * devices - and rejected it in favour of the launcher icon, which is more
 * identifiable in a picker. So the icon is pinned, and so is the ABSENCE of
 * previewLayout: on Android 12+ a layout preview takes precedence over
 * previewImage, so one left in place would silently undo her choice instead of
 * failing.
 *
 * Resource files are read as text, pure JVM, like the rest of the suite.
 */
class WidgetPickerTest {

    private val res = File("src/main/res")

    private fun text(path: String): String {
        val file = File(res, path)
        assertTrue(
            "missing ${file.path} - the test expects to run with the module dir as cwd",
            file.isFile,
        )
        return file.readText()
    }

    private fun widgetInfo() = text("xml/soft_reminder_widget_info.xml")

    @Test
    fun pickerMetadata_declaresTheDescription() {
        assertTrue(
            "the picker entry has no description",
            widgetInfo().contains("""android:description="@string/widget_description""""),
        )
    }

    @Test
    fun pickerMetadata_usesTheAppIconAsThePreview() {
        assertTrue(
            "previewImage is no longer the app icon she chose",
            widgetInfo().contains("""android:previewImage="@mipmap/ic_launcher""""),
        )
    }

    @Test
    fun pickerMetadata_hasNoLayoutPreviewToOverrideTheIcon() {
        assertFalse(
            "previewLayout is back: on Android 12+ it takes precedence over " +
                "previewImage, so the app icon would stop showing in the picker",
            widgetInfo().contains("android:previewLayout"),
        )
    }

    @Test
    fun widgetDescription_existsAndSaysSomething() {
        val match = Regex("""<string name="widget_description">([^<]+)</string>""")
            .find(text("values/strings.xml"))
        assertNotNull("no widget_description string", match)
        assertTrue("the description is empty", match!!.groupValues[1].isNotBlank())
    }
}
