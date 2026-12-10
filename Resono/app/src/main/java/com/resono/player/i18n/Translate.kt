package com.resono.player.i18n

/**
 * [english] looked up in [table]. Leading and trailing spaces or line breaks are kept as they
 * are, so " · not synced" and "Tap here.\n" share a translation with their trimmed text.
 */
internal fun translate(table: Map<String, String>, english: String): String {
    if (table.isEmpty()) return english
    table[english]?.let { return it }
    val core = english.trim()
    if (core.isEmpty() || core.length == english.length) return english
    val translated = table[core] ?: return english
    val start = english.indexOf(core)
    return english.substring(0, start) + translated + english.substring(start + core.length)
}

/** Replaces "{0}", "{1}"… in [text] by [args]; a placeholder without an argument stays. */
internal fun fill(text: String, args: Array<out Any?>): String {
    var out = text
    args.forEachIndexed { i, arg -> out = out.replace("{$i}", arg.toString()) }
    return out
}
