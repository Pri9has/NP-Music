package com.resono.player.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSelectionTest {

    private fun release(tag: String, notes: String = "", draft: Boolean = false, pre: Boolean = false) = ReleaseInfo(
        tag = tag,
        draft = draft,
        prerelease = pre,
        body = "<!-- release-notes -->\n### Fixed\n- $notes\n<!-- /release-notes -->",
        pageUrl = "https://github.com/Pri9has/NP-Music/releases/tag/$tag",
        publishedAt = "2026-12-10T04:06:40Z",
        assets = listOf(
            ReleaseInfo.Asset("notes.txt", "https://example.com/notes.txt", 10),
            ReleaseInfo.Asset("N-Music.apk", "https://github.com/Pri9has/NP-Music/releases/download/$tag/N-Music.apk", 12_400_000),
        ),
    )

    private val releases = listOf(
        release("v1.5.1-build.31", "Fix C"),
        release("v1.6.0-build.32", "beta", pre = true),
        release("v1.5.0-build.30", "Fix B"),
        release("v1.4.1-build.28", "Fix A"),
        release("build-24", "old"),
    )

    @Test
    fun offersTheNewestReleaseWithItsApk() {
        val update = ReleaseSelector.select(releases, currentBuild = 28)!!
        assertEquals(31, update.build)
        assertEquals("1.5.1", update.versionLabel)
        assertEquals("https://github.com/Pri9has/NP-Music/releases/download/v1.5.1-build.31/N-Music.apk", update.downloadUrl)
        assertEquals(12_400_000L, update.sizeBytes)
        assertEquals("2026-12-10T04:06:40Z", update.publishedAt)
    }

    @Test
    fun gathersNotesOfEveryVersionSinceTheInstalledOneNewestFirst() {
        val update = ReleaseSelector.select(releases, currentBuild = 28)!!
        assertEquals(listOf("1.5.1", "1.5.0"), update.notes.map { it.versionName })
        assertEquals("Fix C", update.notes[0].sections.single().items.single().text)
    }

    @Test
    fun skipsPrereleasesAndDrafts() {
        val update = ReleaseSelector.select(releases + release("v2.0.0-build.40", draft = true), currentBuild = 28)!!
        assertEquals(31, update.build)
    }

    @Test
    fun nothingWhenUpToDate() {
        assertNull(ReleaseSelector.select(releases, currentBuild = 31))
        assertNull(ReleaseSelector.select(emptyList(), currentBuild = 1))
    }

    @Test
    fun missingApkFallsBackToTheReleasePage() {
        val bare = release("v1.5.1-build.31").copy(assets = emptyList())
        val update = ReleaseSelector.select(listOf(bare), currentBuild = 30)!!
        assertEquals(bare.pageUrl, update.downloadUrl)
        assertNull(update.sizeBytes)
    }

    @Test
    fun notesAreCapped() {
        val many = (100 downTo 90).map { release("v1.$it.0-build.$it", "Fix $it") }
        val update = ReleaseSelector.select(many, currentBuild = 1)!!
        assertEquals(AppUpdate.MAX_NOTES, update.notes.size)
        assertEquals(100, update.notes.first().build)
    }

    @Test
    fun laterWaitsADayForTheSameRelease() {
        val now = 1_000_000_000L
        val until = now + UpdatePolicy.SNOOZE_MS
        assertFalse(UpdatePolicy.shouldPrompt(31, snoozedBuild = 31, snoozedUntil = until, now = now))
        assertFalse(UpdatePolicy.shouldPrompt(31, snoozedBuild = 31, snoozedUntil = until, now = until - 1))
        assertTrue(UpdatePolicy.shouldPrompt(31, snoozedBuild = 31, snoozedUntil = until, now = until))
    }

    @Test
    fun newerReleaseAsksRightAwayAfterLater() {
        val now = 1_000_000_000L
        assertTrue(UpdatePolicy.shouldPrompt(32, snoozedBuild = 31, snoozedUntil = now + UpdatePolicy.SNOOZE_MS, now = now))
        assertTrue(UpdatePolicy.shouldPrompt(31, snoozedBuild = 0, snoozedUntil = 0, now = now))
    }

    @Test
    fun snoozeEndingFarAheadCountsAsOver() {
        // The phone's clock was moved back after "Update later".
        val now = 1_000_000_000L
        assertTrue(UpdatePolicy.shouldPrompt(31, snoozedBuild = 31, snoozedUntil = now + 3 * UpdatePolicy.SNOOZE_MS, now = now))
    }
}
