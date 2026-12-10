package com.resono.player.update

/** What a group of notes is about; decides the group's title, icon and colour in the update dialog. */
enum class NoteKind { NEW, IMPROVED, FIXED, OTHER }

/**
 * One change. [text] and [details] keep their inline markdown (`**bold**`, links, code),
 * which [InlineMarkdown] turns into styled or plain text.
 */
data class NoteItem(val text: String, val details: List<String> = emptyList())

data class NoteSection(val kind: NoteKind, val title: String, val items: List<NoteItem>)

/** The notes of one release. */
data class ReleaseNotes(
    val versionName: String?,
    val build: Int,
    val sections: List<NoteSection>,
) {
    val isEmpty: Boolean get() = sections.none { it.items.isNotEmpty() }

    /**
     * Short plain-text lines for a notification: new features first, then improvements and fixes.
     * A bold lead such as `**Parametric EQ** (Sound → …):` becomes just "Parametric EQ".
     */
    fun highlights(max: Int): List<String> =
        sections.sortedBy { it.kind.ordinal }
            .flatMap { section -> section.items.map { InlineMarkdown.headline(it.text) } }
            .filter { it.isNotBlank() }
            .take(max)
}

/**
 * Reads the notes the release workflow copies from CHANGELOG.md into each GitHub release:
 * `### Added` / `### Changed` / `### Fixed` headings with `-` bullets, nested bullets as details,
 * and indented lines continuing the bullet above. Only the part between the marker comments is
 * read when they are there; without them, everything from the first `###` heading.
 */
object ReleaseNotesParser {
    private const val START = "<!-- release-notes -->"
    private const val END = "<!-- /release-notes -->"
    private val bullet = Regex("""^(\s*)[-*+]\s+(.*)$""")
    private val heading = Regex("""^#{2,6}\s+(.+?)\s*#*\s*$""")

    fun parse(body: String?): List<NoteSection> {
        if (body.isNullOrBlank()) return emptyList()
        val start = body.indexOf(START)
        val text = if (start >= 0) {
            val from = start + START.length
            val end = body.indexOf(END, from)
            if (end >= 0) body.substring(from, end) else body.substring(from)
        } else {
            body
        }
        // Without markers, skip the download line and anything else before the first heading.
        val requireHeading = start < 0

        val sections = mutableListOf<NoteSection>()
        var title: String? = null
        var kind = NoteKind.NEW
        var items = mutableListOf<Builder>()
        var seenHeading = false

        fun flush() {
            val built = items.map { it.build() }.filter { it.text.isNotBlank() }
            if (built.isNotEmpty()) sections += NoteSection(kind, title ?: "What's new", built)
            items = mutableListOf()
        }

        for (raw in text.lineSequence()) {
            val line = raw.trimEnd().replace("\t", "    ")
            if (line.isBlank() || line.trimStart().startsWith("<!--")) continue
            val headingMatch = heading.find(line.trimStart())
            if (headingMatch != null && line.trimStart().startsWith("###")) {
                flush()
                val name = InlineMarkdown.plain(headingMatch.groupValues[1])
                kind = kindOf(name)
                title = titleOf(kind, name)
                seenHeading = true
                continue
            }
            if (headingMatch != null) continue // "## What's new in 1.5.0" and other larger headings
            if (requireHeading && !seenHeading) continue

            val bulletMatch = bullet.find(line)
            if (bulletMatch != null) {
                val indent = bulletMatch.groupValues[1].length
                val content = bulletMatch.groupValues[2].trim()
                val parent = items.lastOrNull()
                if (indent >= 2 && parent != null) parent.addDetail(content) else items += Builder(content)
            } else {
                val content = line.trim()
                val last = items.lastOrNull()
                if (last != null && raw.firstOrNull()?.isWhitespace() == true) last.continueWith(content) else items += Builder(content)
            }
        }
        flush()
        return mergeSameKind(sections)
    }

    private fun kindOf(heading: String): NoteKind {
        val h = heading.lowercase()
        return when {
            "fix" in h || "bug" in h || "security" in h -> NoteKind.FIXED
            "add" in h || "new" in h || "feature" in h -> NoteKind.NEW
            "change" in h || "improv" in h || "update" in h || "better" in h -> NoteKind.IMPROVED
            else -> NoteKind.OTHER
        }
    }

    private fun titleOf(kind: NoteKind, heading: String): String = when (kind) {
        NoteKind.NEW -> "What's new"
        NoteKind.IMPROVED -> "Improvements"
        NoteKind.FIXED -> if ("security" in heading.lowercase()) heading else "Bug fixes"
        NoteKind.OTHER -> heading.replaceFirstChar { it.uppercaseChar() }
    }

    /** Two headings that map to the same group (say "Added" and "New") become one group. */
    private fun mergeSameKind(sections: List<NoteSection>): List<NoteSection> {
        val merged = LinkedHashMap<Pair<NoteKind, String>, NoteSection>()
        for (section in sections) {
            val key = section.kind to section.title
            val existing = merged[key]
            merged[key] = existing?.copy(items = existing.items + section.items) ?: section
        }
        return merged.values.toList()
    }

    private class Builder(first: String) {
        private val text = StringBuilder(first)
        private val details = mutableListOf<StringBuilder>()
        private var lastWasDetail = false

        fun addDetail(content: String) {
            details += StringBuilder(content)
            lastWasDetail = true
        }

        fun continueWith(content: String) {
            val target = if (lastWasDetail) details.last() else text
            if (target.isNotEmpty()) target.append(' ')
            target.append(content)
        }

        fun build() = NoteItem(text.toString().trim(), details.map { it.toString().trim() }.filter { it.isNotEmpty() })
    }
}

/** The little markdown the notes use: `**bold**`, `*italic*`, `` `code` `` and `[links](url)`. */
object InlineMarkdown {
    data class Span(val text: String, val bold: Boolean = false)

    private val link = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val code = Regex("""`([^`]+)`""")
    private val italic = Regex("""(?<![*\w])[*_]([^*_]+)[*_](?![*\w])""")

    /** Text split into plain and bold runs, with the other markup removed. */
    fun spans(text: String): List<Span> {
        val clean = italic.replace(code.replace(link.replace(text, "$1"), "$1"), "$1")
        val spans = mutableListOf<Span>()
        var bold = false
        for (part in clean.split("**")) {
            if (part.isNotEmpty()) {
                val last = spans.lastOrNull()
                if (last != null && last.bold == bold) spans[spans.lastIndex] = last.copy(text = last.text + part) else spans += Span(part, bold)
            }
            bold = !bold
        }
        return spans
    }

    fun plain(text: String): String = spans(text).joinToString("") { it.text }.trim()

    /** A short label for an item: its bold lead when it starts with one, otherwise its first sentence. */
    fun headline(text: String, maxLength: Int = 72): String {
        val spans = spans(text.trim())
        val lead = spans.firstOrNull()?.takeIf { it.bold }?.text?.trim()?.trimEnd(':')
        if (!lead.isNullOrBlank()) return lead
        val sentence = plain(text).substringBefore(". ").trimEnd('.', ':').trim()
        return if (sentence.length <= maxLength) sentence else sentence.take(maxLength - 1).trimEnd() + "…"
    }
}
