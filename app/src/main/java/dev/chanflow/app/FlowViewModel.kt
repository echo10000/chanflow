package dev.chanflow.app

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class FlowViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as FlowApplication
    private val preferences = application.getSharedPreferences("settings", 0)
    var boards by mutableStateOf<List<Board>>(emptyList()); private set
    var threads by mutableStateOf<List<ThreadCard>>(emptyList()); private set
    var saved by mutableStateOf<List<MediaPost>>(emptyList()); private set
    var history by mutableStateOf<List<Watch>>(emptyList()); private set
    var chosen by mutableStateOf(BoardList.parse(preferences.getString("chosenBoards", null))); private set
    var board by mutableStateOf(preferences.getString("board", null) ?: chosen.firstOrNull() ?: ""); private set
    var hasArchive by mutableStateOf<Boolean?>(null); private set
    var archiveIds by mutableStateOf<List<Long>>(emptyList()); private set
    var archiveCards by mutableStateOf<List<ThreadCard>>(emptyList()); private set
    var archiveLoading by mutableStateOf(false); private set
    var browsingArchive by mutableStateOf(false); private set
    internal var watches by mutableStateOf(WatchedThreads.parse(preferences.getString("watchedThreads", null))); private set
    var theme by mutableStateOf(preferences.getString("theme", "dark") ?: "dark"); private set
    var listView by mutableStateOf(preferences.getBoolean("catalogList", false))
        private set

    fun toggleCatalogView() {
        listView = !listView
        preferences.edit().putBoolean("catalogList", listView).apply()
    }

    var autoplay by mutableStateOf(preferences.getBoolean("autoplay", false)); private set
    var autoplayThreads by mutableStateOf(preferences.getBoolean("autoplayThreads", false)); private set
    var lockEnabled by mutableStateOf(preferences.getBoolean("appLock", false)); private set
    var lockAfterSeconds by mutableIntStateOf(preferences.getInt("lockAfter", 60)); private set
    var gestureHintSeen by mutableStateOf(preferences.getBoolean("gestureHint", false)); private set
    var recentSearches by mutableStateOf(preferences.getString("recentSearches", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()); private set
    var crossHits by mutableStateOf<List<ThreadCard>>(emptyList()); private set
    var crossLoading by mutableStateOf(false); private set
    var tab by mutableStateOf("browse"); private set
    var feed by mutableStateOf<List<MediaPost>?>(null); private set
    var feedStart by mutableIntStateOf(0); private set
    var feedToken by mutableIntStateOf(0); private set
    var feedMode by mutableStateOf("live"); private set
    var libraryThread by mutableStateOf("")
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    var hidden by mutableStateOf(preferences.getStringSet("hiddenThreads", emptySet()).orEmpty().toSet())
        private set
    var lastHidden by mutableStateOf<String?>(null)
    var immersive by mutableStateOf(false)
    var discussion by mutableStateOf<DiscussionTarget?>(null)
    fun hide(id: String) {
        hidden = hidden + id
        preferences.edit().putStringSet("hiddenThreads", hidden).apply()
        lastHidden = id
        notify("Thread hidden.")
    }
    fun restore(id: String) {
        hidden = hidden - id
        preferences.edit().putStringSet("hiddenThreads", hidden).apply()
    }
    fun excluded() = preferences.getStringSet("excludedPosts", emptySet()).orEmpty().toSet()
    private var request: Job? = null
    private var generation = 0
    private var searchGen = 0
    private val catalogs = linkedMapOf<String, List<ThreadCard>>()
    private val positions = mutableMapOf<String, String>()
    private var threadOrder = emptyList<String>()
    var allowAdult by mutableStateOf(preferences.getBoolean("adult", false)); private set
    var preload by mutableStateOf(preferences.getBoolean("preload", true)); private set

    init {
        viewModelScope.launch { app.vault.revision.collect { saved = app.vault.list(); history = app.vault.history() } }
        viewModelScope.launch {
            try { boards = app.api.boards() } catch (e: Exception) { if (e is CancellationException) throw e }
        }
        if (chosen.isNotEmpty()) chooseBoard(if (board in chosen) board else chosen.first())
    }
    private fun saveChosen() { preferences.edit().putString("chosenBoards", BoardList.format(chosen)).apply() }
    private fun saveWatches() { preferences.edit().putString("watchedThreads", WatchedThreads.format(watches)).apply() }
    fun shortcuts(adult: Boolean = allowAdult): List<String> = chosen.filter { id ->
        val known = boards.firstOrNull { it.id == id } ?: return@filter true
        known.safe || adult
    }
    fun removeChosen(id: String) {
        chosen = BoardList.remove(chosen, id); saveChosen()
        if (board == id) {
            if (chosen.isEmpty()) { board = ""; threads = emptyList(); loading = false; browsingArchive = false; preferences.edit().remove("board").apply() }
            else chooseBoard(chosen.first())
        }
    }
    fun moveChosen(id: String, delta: Int) { chosen = BoardList.move(chosen, id, delta); saveChosen() }
    fun chooseTheme(value: String) { theme = value; preferences.edit().putString("theme", value).apply() }
    fun enableAutoplay(value: Boolean) { autoplay = value; preferences.edit().putBoolean("autoplay", value).apply() }
    fun enableAutoplayThreads(value: Boolean) { autoplayThreads = value; preferences.edit().putBoolean("autoplayThreads", value).apply() }
    fun setLock(enabled: Boolean, afterSeconds: Int = lockAfterSeconds) {
        lockEnabled = enabled; lockAfterSeconds = afterSeconds
        preferences.edit().putBoolean("appLock", enabled).putInt("lockAfter", afterSeconds).apply()
    }
    fun dismissGestureHint() { gestureHintSeen = true; preferences.edit().putBoolean("gestureHint", true).apply() }
    fun rememberSearch(query: String) {
        recentSearches = TopicSearch.remember(recentSearches, query)
        preferences.edit().putString("recentSearches", recentSearches.joinToString("\n")).apply()
    }
    internal fun watchFor(board: String, thread: Long) = watches.firstOrNull { it.board == board && it.thread == thread }
    fun watchThread(board: String, thread: Long, title: String, replies: Int, images: Int) {
        watches = WatchedThreads.pin(watches, WatchedThread(board, thread, title.ifBlank { "Thread #$thread" }, replies, images, replies, images))
        saveWatches(); message = "Watching this thread."
    }
    fun unwatch(board: String, thread: Long) { watches = WatchedThreads.drop(watches, "${board}_$thread"); saveWatches() }
    fun reloadWatches() { watches = WatchedThreads.parse(preferences.getString("watchedThreads", null)) }
    fun refreshWatches() {
        if (watches.none { !it.dead }) return
        viewModelScope.launch {
            val next = watches.map { item ->
                if (item.dead) item else try { WatchedThreads.applyPulse(item, app.api.pulse(item.board, item.thread), false) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { if (e.message?.contains("expired") == true) WatchedThreads.applyPulse(item, null, true) else item }
            }
            watches = next; saveWatches()
        }
    }
    fun adult(value: Boolean) { allowAdult = value; preferences.edit().putBoolean("adult", value).apply() }
    fun preloading(value: Boolean) { preload = value; preferences.edit().putBoolean("preload", value).apply() }
    fun navigate(value: String) { generation++; request?.cancel(); loading = false; error = null; feed = null; tab = value }
    fun chooseBoard(value: String, refresh: Boolean = false) {
        if (!MediaRules.board(value)) return
        chosen = BoardList.add(chosen, value); saveChosen()
        preferences.edit().putString("board", value).apply()
        request?.cancel(); board = value; tab = "browse"; browsingArchive = false; feed = null; threads = emptyList(); error = null; loading = true
        val issued = ++generation
        hasArchive = null
        viewModelScope.launch {
            val supported = try { app.api.archive(value) != null } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            if (board == value) hasArchive = supported
        }
        catalogs[value]?.takeIf { !refresh }?.let { threads = it; loading = false; return }
        request = viewModelScope.launch {
            try { threads = app.api.catalog(value); catalogs[value] = threads }
            catch (e: Exception) { if (e is CancellationException) throw e; error = e.message ?: "Could not connect to 4chan." }
            finally { if (issued == generation) loading = false }
        }
    }
    fun openArchive() {
        if (!MediaRules.board(board)) return
        browsingArchive = true; archiveLoading = true; archiveCards = emptyList(); error = null
        val target = board
        viewModelScope.launch {
            try {
                val ids = app.api.archive(target)
                hasArchive = ids != null
                archiveIds = ids.orEmpty()
                if (ids == null) { browsingArchive = false; message = "This board has no archive." }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Could not open the archive."; browsingArchive = false }
            finally { archiveLoading = false }
            loadArchiveDetails(target, archiveIds.take(20))
        }
    }
    fun closeArchive() { browsingArchive = false }
    private fun loadArchiveDetails(target: String, ids: List<Long>) {
        viewModelScope.launch {
            val cards = archiveCards.toMutableList()
            for (id in ids) {
                if (board != target || !browsingArchive) return@launch
                if (cards.any { it.id == id }) continue
                try { cards += app.api.threadCard(target, id); archiveCards = cards.toList() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { cards += ThreadCard(target, id, "Thread #$id", "", null, 0, 0); archiveCards = cards.toList() }
            }
        }
    }
    fun clearCross() { crossHits = emptyList(); crossLoading = false }
    fun searchAcrossBoards(query: String) {
        val needle = query.trim()
        if (needle.isEmpty()) { crossHits = emptyList(); crossLoading = false; return }
        rememberSearch(needle)
        crossLoading = true
        val issued = ++searchGen
        viewModelScope.launch {
            val hits = mutableListOf<ThreadCard>()
            for (id in chosen) {
                if (issued != searchGen) return@launch
                val cards = catalogs[id] ?: try { app.api.catalog(id).also { catalogs[id] = it } } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                hits += cards.filter { TopicSearch.matches(it.title, it.caption, needle) }
            }
            if (issued == searchGen) { crossHits = hits; crossLoading = false }
        }
    }
    fun openThread(thread: ThreadCard) {
        request?.cancel(); loading = true; error = null
        val issued = ++generation
        request = viewModelScope.launch {
            try {
                val media = app.api.thread(thread.board, thread.id)
                if (media.isEmpty()) message = "This thread has no supported media."
                else {
                    watches = watches.map { if (it.board == thread.board && it.thread == thread.id) WatchedThreads.markSeen(it.copy(replies = maxOf(it.replies, thread.replies), images = maxOf(it.images, thread.images))) else it }
                    saveWatches()
                    setFeed(media, resumeIndex(media), "live")
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (feed != null) message = e.message ?: "Could not open this thread."
                else error = e.message ?: "Could not open this thread."
            }
            finally { if (issued == generation) loading = false }
        }
    }
    private fun setFeed(items: List<MediaPost>, at: Int, mode: String) {
        if (items.isEmpty()) return
        if (feed == null || feedMode != mode || feed?.firstOrNull()?.board != items.first().board) {
            threadOrder = groupSavedThreads(if (mode == "saved") saved else history.map { it.post })
                .filter { it.board == items.first().board }.map { it.key }
        }
        feedStart = at.coerceIn(items.indices); feedMode = mode; feedToken++; feed = items
    }
    fun rememberPosition(post: MediaPost) { positions["${post.board}_${post.thread}"] = post.key }
    fun resumeIndex(items: List<MediaPost>): Int {
        val first = items.firstOrNull() ?: return 0
        val last = positions["${first.board}_${first.thread}"] ?: history.firstOrNull { it.post.board == first.board && it.post.thread == first.thread }?.post?.key
        return items.indexOfFirst { it.key == last }.coerceAtLeast(0)
    }
    fun openSaved(items: List<MediaPost>, at: Int = resumeIndex(items)) { setFeed(items, at, "saved") }
    fun openHistory(post: MediaPost) {
        val items = history.filter { it.post.board == post.board && it.post.thread == post.thread }
            .map { h -> saved.firstOrNull { it.key == h.post.key } ?: h.post }.sortedBy { it.post }
        setFeed(items, items.indexOfFirst { it.key == post.key }, "history")
    }
    fun switchThread(current: MediaPost, direction: Int) {
        if (loading) return
        rememberPosition(current)
        if (feedMode == "live") {
            val candidates = threads.filter { "${it.board}_${it.id}" !in hidden && it.board == current.board && (it.thumbnail != null || it.images > 0) }
            val at = candidates.indexOfFirst { it.id == current.thread }
            val next = if (at >= 0) candidates.getOrNull(at + direction) else null
            if (next == null) { message = "${if (direction > 0) "Last" else "First"} thread on /${current.board}/."; return }
            openThread(next)
        } else {
            val available = groupSavedThreads(if (feedMode == "saved") saved else history.map { it.post }).associateBy { it.key }
            val candidates = threadOrder.mapNotNull { available[it] }.filter { it.board == current.board }
            val at = candidates.indexOfFirst { it.thread == current.thread }
            val next = if (at >= 0) candidates.getOrNull(at + direction) else null
            if (next == null) { message = "${if (direction > 0) "Last" else "First"} saved thread on /${current.board}/."; return }
            val items = next.files.map { p -> saved.firstOrNull { it.key == p.key } ?: p }
            if (feedMode == "saved") libraryThread = next.key
            setFeed(items, resumeIndex(items), feedMode)
        }
    }
    fun dismissMessage() { message = null }
    fun notify(value: String) { message = value }
    fun save(posts: List<MediaPost>) {
        val new = posts.filter { p -> saved.none { it.key == p.key } }
        if (new.isEmpty()) { message = "Already saved in your library."; return }
        DownloadWorker.enqueue(app, new)
        message = "${new.size} file${if (new.size == 1) "" else "s"} queued. See Library for progress."
    }
    fun watched(post: MediaPost, position: Long = 0, duration: Long = 0) {
        viewModelScope.launch { app.vault.watched(post, position, duration) }
    }
    fun remove(posts: List<MediaPost>, historyOnly: Boolean) {
        viewModelScope.launch {
            try {
                if (historyOnly) app.vault.removeHistory(posts.map { it.key }.toSet())
                else posts.forEach {
                    WorkManager.getInstance(app).cancelUniqueWork("save-${it.key}")
                    app.vault.delete(it)
                    preferences.edit().putStringSet("excludedPosts", excluded() + it.key).apply()
                }
                if (!historyOnly && feed != null) { feed = null; tab = "saved" }
                message = if (historyOnly) "History removed." else "${posts.size} saved files deleted."
            } catch (e: Exception) { if (e is CancellationException) throw e; message = e.message ?: "Could not delete these files." }
        }
    }
}
