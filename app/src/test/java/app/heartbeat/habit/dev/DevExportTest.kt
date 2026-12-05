package app.heartbeat.habit.dev

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/** Developer mode: a saved comment ends up in the exported report zip with its screenshot, note and state. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DevExportTest {
    @Test
    fun exportHoldsCommentsScreenshotsAndState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CommentStore.clear(context)
        val png = File(CommentStore.dir(context), "c1.png")
        FileOutputStream(png).use { Bitmap.createBitmap(10, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        CommentStore.save(context, DevComment("c1", "Orbit home", "Button \"too\" bright\nsecond line", mapOf("gap" to "3"), png))
        CommentStore.save(context, DevComment("c2", "Stats", "no shot", emptyMap(), null))

        val zip = CommentStore.export(context, mapOf("screen" to "Orbit home", "today" to "2026-12-03"))
        ZipFile(zip).use { z ->
            val names = z.entries().toList().map { it.name }.toSet()
            assertEquals(setOf("README.txt", "comments/c1.json", "comments/c1.png", "comments/c2.json"), names)
            val readme = z.getInputStream(z.getEntry("README.txt")).bufferedReader().readText()
            assertTrue(readme.contains("today: 2026-12-03"))
            assertTrue(readme.contains("Comments: 2"))
            val json = z.getInputStream(z.getEntry("comments/c1.json")).bufferedReader().readText()
            // Quotes and newlines in the note are escaped, so the JSON stays valid.
            val obj = org.json.JSONObject(json)
            assertEquals("Button \"too\" bright\nsecond line", obj.getString("note"))
            assertEquals("c1.png", obj.getString("screenshot"))
            assertEquals("3", obj.getJSONObject("state").getString("gap"))
            assertTrue(org.json.JSONObject(z.getInputStream(z.getEntry("comments/c2.json")).bufferedReader().readText()).isNull("screenshot"))
        }
    }

    @Test
    fun devModeIsOffByDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(DevToolsFactory.create().available)
        assertEquals(false, DevToolsFactory.create().isOn(context))
    }
}
