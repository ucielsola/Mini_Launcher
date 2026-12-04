package com.minimal.launcher

import java.text.Normalizer
import java.util.Locale

/** Fold accents for matching while keeping the original labels for display. */
internal object SearchText {
    private val marks = Regex("\\p{M}+")

    fun normalize(text: String): String = marks.replace(
        Normalizer.normalize(text, Normalizer.Form.NFD), ""
    ).lowercase(Locale.ROOT)

    /** Maps the first normalized match back to UTF-16 offsets in the displayed label. */
    fun matchRange(label: String, query: String): IntRange? {
        val needle = normalize(query)
        if (needle.isEmpty()) return null
        val matchStart = normalize(label).indexOf(needle)
        if (matchStart < 0) return null
        val matchEnd = matchStart + needle.length
        var offset = 0
        var normalizedOffset = 0
        var start = -1
        var end = -1
        while (offset < label.length && normalizedOffset < matchEnd) {
            val clusterStart = offset
            offset += Character.charCount(label.codePointAt(offset))
            // Include combining accents in the highlighted span, even though matching ignores them.
            while (offset < label.length && isMark(label.codePointAt(offset))) {
                offset += Character.charCount(label.codePointAt(offset))
            }
            val length = normalize(label.substring(clusterStart, offset)).length
            if (normalizedOffset + length > matchStart && normalizedOffset < matchEnd) {
                if (start < 0) start = clusterStart
                end = offset
            }
            normalizedOffset += length
        }
        return if (start >= 0 && end > start) start until end else null
    }

    private fun isMark(codePoint: Int) = when (Character.getType(codePoint)) {
        Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }
}
