package dev.chanflow.app

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CancellationException

data class DiscussionPost(val id: Long, val name: String, val body: String, val quotes: List<Long>)
data class DiscussionTarget(val board: String, val thread: Long, val post: Long? = null)

@Composable
internal fun ImmersiveBars() {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(activity) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscussionDialog(vm: FlowViewModel, target: DiscussionTarget, close: () -> Unit) {
    var posts by remember(target) { mutableStateOf<List<DiscussionPost>>(emptyList()) }
    var error by remember(target) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var full by remember(target) { mutableStateOf(target.post == null) }
    var jump by remember(target) { mutableStateOf<Long?>(null) }
    val scroll = rememberLazyListState()
    LaunchedEffect(target, refresh) {
        error = null
        try { posts = vm.app.api.discussion(target.board, target.thread) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Discussion unavailable." }
    }
    val visible = remember(posts, full, target) {
        if (full) posts else posts.filter { it.id == target.post || target.post in it.quotes }
    }
    LaunchedEffect(jump, full) {
        val index = visible.indexOfFirst { it.id == jump }
        if (index >= 0) scroll.scrollToItem(index)
        jump = null
    }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.85f).padding(horizontal = 16.dp)) {
            Text("Discussion", style = MaterialTheme.typography.titleLarge)
            Row {
                if (target.post != null) TextButton(onClick = { full = false }) { Text("Replies to post") }
                TextButton(onClick = { full = true }) { Text("Full thread") }
                TextButton(onClick = { refresh++ }) { Text("Refresh") }
            }
            error?.let { Text(it) }
            if (posts.isEmpty() && error == null) CircularProgressIndicator()
            if (!full && posts.isNotEmpty() && visible.none { it.id != target.post }) Text("No replies quote this post.")
            LazyColumn(state = scroll) {
                items(visible, key = { it.id }) { post ->
                    Text("${post.name}  #${post.id}", color = Sage, modifier = Modifier.padding(top = 14.dp))
                    Text(post.body)
                    post.quotes.forEach { quote ->
                        val exists = posts.any { it.id == quote }
                        TextButton(enabled = exists, onClick = { full = true; jump = quote }) {
                            Text(if (exists) "Go to >>$quote" else ">>$quote unavailable")
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
internal fun UpdateThreadDialog(vm: FlowViewModel, folder: SavedThread, close: () -> Unit) {
    var media by remember(folder.key) { mutableStateOf<List<MediaPost>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var restore by remember { mutableStateOf(false) }
    LaunchedEffect(folder.key) {
        try { media = vm.app.api.thread(folder.board, folder.thread) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Could not check this thread." }
    }
    val saved = vm.saved.mapTo(hashSetOf()) { it.key }
    val missing = media.orEmpty().filter { it.key !in saved }
    val excluded = vm.excluded()
    val liveKeys = media.orEmpty().mapTo(hashSetOf()) { it.key }
    val unavailable = folder.files.count { it.key !in liveKeys }
    val pending = missing.filter { restore || it.key !in excluded }
    AlertDialog(onDismissRequest = close, title = { Text("Update saved thread") }, text = {
        Column {
            Text(error ?: if (media == null) "Checking thread…" else "${folder.files.size} saved · ${missing.count { it.key !in excluded }} new · $unavailable unavailable online")
            if (missing.any { it.key in excluded }) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = restore, onCheckedChange = { restore = it })
                    Text("Restore previously deleted files")
                }
            }
        }
    }, confirmButton = {
        if (pending.isNotEmpty()) TextButton(onClick = { vm.save(pending); close() }) { Text(if (pending.size == 1) "Download 1 file" else "Download ${pending.size} files") }
    }, dismissButton = { TextButton(onClick = close) { Text("Close") } })
}
