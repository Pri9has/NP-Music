package com.resono.player.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseTagTest {

    @Test
    fun readsCurrentTagFormat() {
        assertEquals(25, ReleaseTag.buildNumber("v1.2.0-build.25"))
        assertEquals("1.2.0", ReleaseTag.versionName("v1.2.0-build.25"))
    }

    @Test
    fun readsOldTagFormat() {
        assertEquals(24, ReleaseTag.buildNumber("build-24"))
        assertNull(ReleaseTag.versionName("build-24"))
    }

    @Test
    fun largeBuildNumbersCompareNumerically() {
        assertEquals(1234, ReleaseTag.buildNumber("v2.10.3-build.1234"))
        assertEquals("2.10.3", ReleaseTag.versionName("v2.10.3-build.1234"))
    }

    @Test
    fun versionOnlyTagHasNoBuildNumber() {
        // The last digit of the version must not be mistaken for a build number.
        assertNull(ReleaseTag.buildNumber("v1.3.0"))
        assertEquals("1.3.0", ReleaseTag.versionName("v1.3.0"))
    }

    @Test
    fun ignoresUnrelatedTags() {
        assertNull(ReleaseTag.buildNumber(""))
        assertNull(ReleaseTag.buildNumber("nightly"))
        assertNull(ReleaseTag.versionName("nightly"))
    }
}
