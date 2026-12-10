package com.resono.player.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {

    /** A release body exactly as .github/scripts/release_notes.py writes it. */
    private val body = """
        Download **N-Music.apk** below and install it (Android 8.0 or newer). Your playlists, lyrics and settings are kept.

        ## What's new in 1.4.1

        <!-- release-notes -->
        ### Added
        - **Parametric EQ** (Sound → Equalizer → Parametric):
          - Up to 8 bands, each a Bell, Low shelf, High shelf, Low cut or High cut.
          - Shape the sound right on the graph: drag a numbered point, tap empty space to add a
            band, or double-tap a point to flatten it.
        - The live spectrum also shows behind the graphic EQ curve.

        ### Fixed
        - Widgets no longer flicker while a song plays. The background faded out and back in
          every second because the launcher replayed the fade on each progress update.

        ### Changed
        - Widget progress moves every 2 seconds instead of every second.
        <!-- /release-notes -->

        Full history: [changelog](https://github.com/Pri9has/NP-Music/blob/main/CHANGELOG.md)
    """.trimIndent()

    @Test
    fun readsSectionsInOrderWithFriendlyTitles() {
        val sections = ReleaseNotesParser.parse(body)
        assertEquals(listOf(NoteKind.NEW, NoteKind.FIXED, NoteKind.IMPROVED), sections.map { it.kind })
        assertEquals(listOf("What's new", "Bug fixes", "Improvements"), sections.map { it.title })
    }

    @Test
    fun nestedBulletsBecomeDetailsAndIndentedLinesContinue() {
        val added = ReleaseNotesParser.parse(body).first()
        assertEquals(2, added.items.size)
        val eq = added.items[0]
        assertEquals("**Parametric EQ** (Sound → Equalizer → Parametric):", eq.text)
        assertEquals(2, eq.details.size)
        assertEquals(
            "Shape the sound right on the graph: drag a numbered point, tap empty space to add a band, or double-tap a point to flatten it.",
            eq.details[1],
        )
        val fix = ReleaseNotesParser.parse(body)[1].items.single()
        assertTrue(fix.text.endsWith("replayed the fade on each progress update."))
        assertTrue(fix.details.isEmpty())
    }

    @Test
    fun ignoresTheDownloadLineAndLinksOutsideTheMarkers() {
        val all = ReleaseNotesParser.parse(body).flatMap { s -> s.items.map { it.text } + s.items.flatMap { it.details } }
        assertTrue(all.none { "N-Music.apk" in it || "changelog" in it.lowercase() })
    }

    @Test
    fun bodyWithoutMarkersStartsAtTheFirstHeading() {
        val old = "Download N-Music.apk and install it.\n\n### Fixed\n- Search keeps every keystroke.\n"
        val sections = ReleaseNotesParser.parse(old)
        assertEquals(1, sections.size)
        assertEquals(NoteKind.FIXED, sections[0].kind)
        assertEquals("Search keeps every keystroke.", sections[0].items.single().text)
    }

    @Test
    fun oldPlainBodiesHaveNoNotes() {
        assertTrue(ReleaseNotesParser.parse("Download N-Music.apk and install it (Android 8.0 or newer).").isEmpty())
        assertTrue(ReleaseNotesParser.parse(null).isEmpty())
        assertTrue(ReleaseNotesParser.parse("").isEmpty())
    }

    @Test
    fun headingsMapToKinds() {
        val text = "<!-- release-notes -->\n### New\n- A\n### Improved\n- B\n### Bug fixes\n- C\n### Removed\n- D\n### Added\n- E\n<!-- /release-notes -->"
        val sections = ReleaseNotesParser.parse(text)
        assertEquals(listOf(NoteKind.NEW, NoteKind.IMPROVED, NoteKind.FIXED, NoteKind.OTHER), sections.map { it.kind })
        // "New" and "Added" are the same group.
        assertEquals(listOf("A", "E"), sections[0].items.map { it.text })
        assertEquals("Removed", sections[3].title)
    }

    @Test
    fun highlightsPreferNewFeaturesAndBoldLeads() {
        val notes = ReleaseNotes("1.4.1", 28, ReleaseNotesParser.parse(body))
        assertEquals(
            listOf("Parametric EQ", "The live spectrum also shows behind the graphic EQ curve", "Widget progress moves every 2 seconds instead of every second"),
            notes.highlights(3),
        )
    }

    @Test
    fun inlineMarkdownKeepsBoldAndDropsOtherMarkup() {
        assertEquals(
            listOf(InlineMarkdown.Span("Open "), InlineMarkdown.Span("Sound", bold = true), InlineMarkdown.Span(" in the app settings")),
            InlineMarkdown.spans("Open **Sound** in the [app](https://x.y) `settings`"),
        )
        assertEquals("Use the new mode", InlineMarkdown.plain("Use the *new* mode"))
        assertEquals("file_name stays", InlineMarkdown.plain("file_name stays"))
    }

    @Test
    fun headlineShortensLongSentences() {
        val long = "A " + "very ".repeat(30) + "long change"
        val headline = InlineMarkdown.headline(long)
        assertTrue(headline.length <= 72)
        assertTrue(headline.endsWith("…"))
        assertEquals("Compressor", InlineMarkdown.headline("**Compressor**:"))
    }
}
