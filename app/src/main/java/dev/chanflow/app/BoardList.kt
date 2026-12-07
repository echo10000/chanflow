package dev.chanflow.app

import org.json.JSONArray

/** The user's ordered board list. A missing preference means the defaults; "[]" means they removed every board. */
internal object BoardList {
    fun defaults(): List<String> = listOf("wsg", "w", "g", "a", "v", "co", "lit")

    fun parse(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return defaults()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val id = array.optString(i)
                    if (MediaRules.board(id) && id !in this) add(id)
                }
            }
        }.getOrElse { defaults() }
    }

    fun format(ids: List<String>): String = JSONArray(ids).toString()

    fun add(ids: List<String>, id: String): List<String> =
        if (!MediaRules.board(id) || id in ids) ids else ids + id

    fun remove(ids: List<String>, id: String): List<String> = ids.filterNot { it == id }

    fun move(ids: List<String>, id: String, delta: Int): List<String> {
        val from = ids.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return ids
        val next = ids.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        return next
    }
}
