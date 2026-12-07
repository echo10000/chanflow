package dev.chanflow.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CancellationException

data class DiscussionPost(
    val id: Long, val name: String, val body: String, val quotes: List<Long>,
    val cross: List<String> = emptyList(), val thumb: String? = null,
)
data class DiscussionTarget(val board: String, val thread: Long, val post: Long? = null)

@Composable
internal fun ImmersiveBars() {
    val activity = LocalActivity.current ?: return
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
    var preview by remember(target) { mutableStateOf<List<Long>>(emptyList()) }
    val scroll = rememberLazyListState()
    BackHandler(enabled = preview.isNotEmpty()) { preview = preview.dropLast(1) }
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
    ModalBottomSheet(onDismissRequest = close, containerColor = SurfaceRaised, dragHandle = { BottomSheetDefaults.DragHandle(color = Gray) }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(horizontal = 20.dp)) {
            Text("Discussion", style = MaterialTheme.typography.headlineSmall)
            Text("/${target.board}/  #${target.thread}", color = Gray, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (target.post != null) DiscussionChip("Replies to post", !full) { full = false }
                DiscussionChip("Full thread", full) { full = true }
                TextButton(onClick = { refresh++ }, modifier = Modifier.heightIn(min = 40.dp)) { Text("Refresh") }
            }
            error?.let { Text(it, color = Danger, modifier = Modifier.padding(top = 12.dp)) }
            if (posts.isEmpty() && error == null) Row(Modifier.padding(vertical = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Sage, strokeWidth = 2.dp)
                Text("Loading discussion…", color = Gray, modifier = Modifier.padding(start = 12.dp))
            }
            if (!full && posts.isNotEmpty() && visible.none { it.id != target.post }) Text("No replies quote this post.", color = Gray, modifier = Modifier.padding(top = 16.dp))
            LazyColumn(state = scroll, modifier = Modifier.weight(1f), contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visible, key = { it.id }) { post ->
                    Surface(color = androidx.compose.ui.graphics.Color(0xFF141513), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("${post.name}  #${post.id}", color = Sage, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            if (post.body.isNotBlank()) Text(post.body, color = Paper, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp))
                            val op = posts.firstOrNull()?.id
                            post.quotes.forEach { quote ->
                                val exists = posts.any { it.id == quote }
                                TextButton(onClick = { preview = preview + quote }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                                    Text(buildString {
                                        append(if (exists) ">>$quote" else ">>$quote unavailable")
                                        if (quote == op) append("  · OP")
                                    })
                                }
                            }
                            post.cross.forEach { link -> Text("Cross-thread $link", color = Gray, fontSize = 13.sp) }
                            val replies = posts.filter { post.id in it.quotes }.map { it.id }
                            if (replies.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Replies:", color = Sage, fontSize = 13.sp)
                                replies.forEach { reply -> TextButton(onClick = { preview = preview + reply }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(">>$reply") } }
                            }
                        }
                    }
                }
            }
            preview.lastOrNull()?.let { id ->
                val quoted = posts.firstOrNull { it.id == id }
                val op = posts.firstOrNull()?.id
                Surface(color = Color(0xFF10110E), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (id == op) "OP  >>$id" else ">>$id", color = Sage, fontWeight = FontWeight.SemiBold)
                        if (quoted == null) Text("This post is unavailable. It may have been deleted.", color = Gray, modifier = Modifier.padding(top = 8.dp))
                        else {
                            quoted.thumb?.let { AsyncImage(model = it, contentDescription = null, modifier = Modifier.padding(top = 8.dp).height(120.dp).clip(RoundedCornerShape(8.dp))) }
                            if (quoted.body.isNotBlank()) Text(quoted.body, color = Paper, modifier = Modifier.padding(top = 8.dp))
                            quoted.quotes.forEach { nested ->
                                TextButton(onClick = { preview = preview + nested }) { Text(if (nested == op) ">>$nested  · OP" else ">>$nested") }
                            }
                            quoted.cross.forEach { link -> Text("Cross-thread $link", color = Gray, fontSize = 13.sp) }
                            val replies = posts.filter { id in it.quotes }.map { it.id }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (replies.isEmpty()) "Replies: none" else "Replies:", color = Sage, fontSize = 13.sp)
                                replies.forEach { reply -> TextButton(onClick = { preview = preview + reply }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(">>$reply") } }
                            }
                        }
                        TextButton(onClick = { preview = preview.dropLast(1) }) { Text(if (preview.size > 1) "Back" else "Close preview") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscussionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, shape = CircleShape, modifier = Modifier.heightIn(min = 40.dp),
        colors = ButtonDefaults.textButtonColors(containerColor = if (selected) Sage else androidx.compose.ui.graphics.Color(0xFF242622),
            contentColor = if (selected) SageInk else Gray)) {
        Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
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
    AlertDialog(onDismissRequest = close, containerColor = SurfaceRaised, title = { Text("Update saved thread", style = MaterialTheme.typography.headlineSmall) }, text = {
        Column {
            Text(error ?: if (media == null) "Checking thread…" else "${folder.files.size} saved · ${missing.count { it.key !in excluded }} new · $unavailable unavailable online",
                style = MaterialTheme.typography.bodyMedium, color = if (error != null) Danger else Paper)
            if (missing.any { it.key in excluded }) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = restore, onCheckedChange = { restore = it })
                    Text("Restore previously deleted files", fontSize = 14.sp)
                }
            }
        }
    }, confirmButton = {
        if (pending.isNotEmpty()) Button(onClick = { vm.save(pending); close() }) { Text(if (pending.size == 1) "Download 1 file" else "Download ${pending.size} files") }
    }, dismissButton = { TextButton(onClick = close) { Text("Close") } })
}
