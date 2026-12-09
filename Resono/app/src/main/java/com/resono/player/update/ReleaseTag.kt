package com.resono.player.update

/**
 * Reads the release tags CI creates. Current tags look like `v1.3.0-build.26`,
 * older ones like `build-24`. The build number is the GitHub Actions run number,
 * which CI also uses as the app's versionCode, so the two compare directly.
 */
internal object ReleaseTag {
    private val build = Regex("""build[.\-_]?(\d+)$""", RegexOption.IGNORE_CASE)
    private val version = Regex("""^v?(\d+(?:\.\d+)+)""")

    /** `v1.3.0-build.26` → 26, `build-24` → 24; null for tags without a build number. */
    fun buildNumber(tag: String): Int? = build.find(tag.trim())?.groupValues?.get(1)?.toIntOrNull()

    /** `v1.3.0-build.26` → `1.3.0`; null when the tag has no version. */
    fun versionName(tag: String): String? = version.find(tag.trim())?.groupValues?.get(1)
}
