package dev.chanflow.app

import org.json.JSONArray
import org.json.JSONObject

internal data class ThreadPulse(val title: String, val replies: Int, val images: Int, val archived: Boolean)

internal data class WatchedThread(
    val board: String,
    val thread: Long,
    val title: String,
    val replies: Int,
    val images: Int,
    val seenReplies: Int,
    val seenImages: Int,
    val dead: Boolean = false,
    val archived: Boolean = false,
) {
    val key: String get() = "${board}_$thread"
    val unseen: Boolean get() = !dead && seenReplies >= 0 && (replies > seenReplies || images > seenImages)
}

internal object WatchedThreads {
    fun parse(raw: String?): List<WatchedThread> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val board = o.optString("board")
                    val thread = o.optLong("thread")
                    if (!MediaRules.board(board) || thread <= 0) continue
                    add(WatchedThread(board, thread, o.optString("title").ifBlank { "Thread #$thread" },
                        o.optInt("replies"), o.optInt("images"), o.optInt("seenReplies", -1), o.optInt("seenImages", -1),
                        o.optBoolean("dead"), o.optBoolean("archived")))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun format(items: List<WatchedThread>): String = JSONArray().apply {
        items.forEach {
            put(JSONObject().put("board", it.board).put("thread", it.thread).put("title", it.title)
                .put("replies", it.replies).put("images", it.images).put("seenReplies", it.seenReplies)
                .put("seenImages", it.seenImages).put("dead", it.dead).put("archived", it.archived))
        }
    }.toString()

    fun pin(items: List<WatchedThread>, item: WatchedThread): List<WatchedThread> =
        listOf(item) + items.filterNot { it.key == item.key }

    fun drop(items: List<WatchedThread>, key: String): List<WatchedThread> = items.filterNot { it.key == key }

    fun applyPulse(item: WatchedThread, pulse: ThreadPulse?, missing: Boolean): WatchedThread {
        if (missing || pulse == null) return item.copy(dead = true)
        if (item.seenReplies < 0) return item.copy(title = pulse.title.ifBlank { item.title }, replies = pulse.replies,
            images = pulse.images, seenReplies = pulse.replies, seenImages = pulse.images, archived = pulse.archived, dead = false)
        return item.copy(title = pulse.title.ifBlank { item.title }, replies = pulse.replies, images = pulse.images,
            archived = pulse.archived, dead = false)
    }

    fun markSeen(item: WatchedThread): WatchedThread =
        item.copy(seenReplies = item.replies.coerceAtLeast(0), seenImages = item.images.coerceAtLeast(0))
}
