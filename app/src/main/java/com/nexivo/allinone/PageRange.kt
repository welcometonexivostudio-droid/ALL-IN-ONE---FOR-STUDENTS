package com.nexivo.allinone

object PageRange {
    /**
     * Parses "1-3, 5, 8-" (1-based) into sorted zero-based page indexes.
     * Returns null when the text is not valid for a document with [pageCount] pages.
     */
    fun parse(text: String, pageCount: Int): List<Int>? {
        val cleaned = text.trim().lowercase()
        if (cleaned.isEmpty()) return null
        if (cleaned == "all") return (0 until pageCount).toList()
        val result = sortedSetOf<Int>()
        for (part in cleaned.split(',')) {
            val p = part.trim()
            if (p.isEmpty()) continue
            if (p.contains('-')) {
                val pieces = p.split('-')
                if (pieces.size != 2) return null
                val from = pieces[0].trim().toIntOrNull() ?: return null
                val to = if (pieces[1].isBlank()) pageCount else pieces[1].trim().toIntOrNull() ?: return null
                if (from < 1 || to < from || to > pageCount) return null
                for (n in from..to) result.add(n - 1)
            } else {
                val n = p.toIntOrNull() ?: return null
                if (n < 1 || n > pageCount) return null
                result.add(n - 1)
            }
        }
        return if (result.isEmpty()) null else result.toList()
    }
}
