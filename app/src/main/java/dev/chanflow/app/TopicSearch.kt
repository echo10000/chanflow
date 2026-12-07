package dev.chanflow.app

/** Catalog search over subject and opening-post text. Matching is case-insensitive and allows partial words. */
internal object TopicSearch {
    fun matches(title: String, body: String, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        return "$title\n$body".contains(needle, ignoreCase = true)
    }

    fun ranges(text: String, query: String): List<IntRange> {
        val needle = query.trim()
        if (needle.isEmpty() || text.isEmpty()) return emptyList()
        val haystack = text.lowercase()
        val token = needle.lowercase()
        val found = mutableListOf<IntRange>()
        var from = 0
        while (from <= haystack.length - token.length) {
            val at = haystack.indexOf(token, from)
            if (at < 0) break
            found += at until (at + token.length)
            from = at + token.length
        }
        return found
    }

    fun remember(existing: List<String>, query: String, limit: Int = 8): List<String> {
        val needle = query.trim()
        if (needle.isEmpty()) return existing
        return (listOf(needle) + existing.filterNot { it.equals(needle, ignoreCase = true) }).take(limit)
    }
}
