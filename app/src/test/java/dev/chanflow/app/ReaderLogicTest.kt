package dev.chanflow.app

import org.junit.Assert.*
import org.junit.Test

class ReaderLogicTest {
    @Test fun addedBoardSurvivesRestartAndSwitchingAway() {
        val saved = BoardList.format(BoardList.add(BoardList.defaults(), "fit"))
        val restored = BoardList.parse(saved)
        assertTrue(restored.contains("fit"))
        assertTrue(restored.contains("w"))
        assertEquals(restored, BoardList.parse(BoardList.format(restored)))
        assertFalse(BoardList.remove(restored, "fit").contains("fit"))
    }

    @Test fun emptyBoardListIsDistinctFromAFirstLaunch() {
        assertEquals(BoardList.defaults(), BoardList.parse(null))
        assertTrue(BoardList.parse(BoardList.format(emptyList())).isEmpty())
        assertEquals(listOf("g", "w"), BoardList.move(listOf("w", "g"), "g", -1))
        assertEquals(listOf("w"), BoardList.add(listOf("w"), "not a board"))
    }

    @Test fun topicSearchMatchesPartialWordsAndRemembersRecentQueries() {
        assertTrue(TopicSearch.matches("Wallpaper", "a blue sky", "wall"))
        assertTrue(TopicSearch.matches("Cats", "wallpaper dump", "WALL"))
        assertFalse(TopicSearch.matches("Cats", "hello", "wall"))
        assertEquals(listOf(0 until 4), TopicSearch.ranges("Wallpaper", "wall"))
        assertEquals(listOf("sky", "wall"), TopicSearch.remember(listOf("wall", "sky"), "sky"))
    }

    @Test fun watchingBaselinesTheFirstCheckThenBadgesNewRepliesAndDeadThreads() {
        val fresh = WatchedThread("w", 7, "Cats", 0, 0, -1, -1)
        val baseline = WatchedThreads.applyPulse(fresh, ThreadPulse("Cats", 4, 2, false), false)
        assertFalse(baseline.unseen)
        val updated = WatchedThreads.applyPulse(baseline, ThreadPulse("Cats", 6, 2, false), false)
        assertTrue(updated.unseen)
        assertFalse(WatchedThreads.markSeen(updated).unseen)
        val dead = WatchedThreads.applyPulse(updated, null, true)
        assertTrue(dead.dead)
        assertFalse(dead.unseen)
        assertEquals(dead.key, WatchedThreads.parse(WatchedThreads.format(listOf(dead))).single().key)
    }
}
