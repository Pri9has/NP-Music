package com.resono.player.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TranslateTest {
    private val table = mapOf("Songs" to "গান", "{0} songs" to "{0}টি গান", "Added {0} to {1}" to "{1}-এ {0} যোগ হয়েছে", "· not synced" to "· সিঙ্ক নয়", "Tap to update." to "আপডেট করতে ট্যাপ করুন।")

    @Test
    fun looksUpAndKeepsSurroundingSpace() {
        assertEquals("গান", translate(table, "Songs"))
        assertEquals(" · সিঙ্ক নয়", translate(table, " · not synced"))
        assertEquals("\n\nআপডেট করতে ট্যাপ করুন।", translate(table, "\n\nTap to update."))
        assertEquals("Albums", translate(table, "Albums"))
        assertEquals("Songs", translate(emptyMap(), "Songs"))
    }

    @Test
    fun placeholdersCanMove() {
        assertEquals("আমার তালিকা-এ 3টি গান যোগ হয়েছে", fill(translate(table, "Added {0} to {1}"), arrayOf(fill(translate(table, "{0} songs"), arrayOf(3)), "আমার তালিকা")))
    }

    /** Every translation keeps the placeholders of its English text, so no value goes missing. */
    @Test
    fun translationsKeepTheirPlaceholders() {
        val dir = listOf(File("src/main/assets/i18n"), File("Resono/app/src/main/assets/i18n"), File("/home/claude/np-music/Resono/app/src/main/assets/i18n"))
            .firstOrNull { it.isDirectory } ?: return
        val placeholder = Regex("\\{\\d+\\}")
        for (file in dir.listFiles().orEmpty().filter { it.extension == "json" }) {
            val entries = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(file.readText())
            for (m in entries) {
                val (key, value) = m.destructured
                val need = placeholder.findAll(key).map { it.value }.toSet()
                val have = placeholder.findAll(value).map { it.value }.toSet()
                assertTrue("${file.name}: \"$key\" → \"$value\" changes placeholders", need == have)
            }
        }
    }
}
