package dev.chanflow.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import coil.compose.AsyncImage
import java.io.File

@Composable
internal fun Library(vm: FlowViewModel, jobs: List<WorkInfo>, onDelete: (List<MediaPost>, Boolean) -> Unit) {
    var updating by remember { mutableStateOf<SavedThread?>(null) }
    updating?.let { UpdateThreadDialog(vm, it) { updating = null } }
    var recent by rememberSaveable { mutableStateOf(false) }
    var watching by rememberSaveable { mutableStateOf(false) }
    var queries by rememberSaveable { mutableStateOf(mapOf<String, String>()) }
    var filter by rememberSaveable { mutableStateOf("All") }
    var oldest by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val groups = groupSavedThreads(vm.saved)
    val folder = groups.firstOrNull { it.key == vm.libraryThread }.takeUnless { recent }
    val root = !recent && folder == null
    val scope = if (recent) "history" else folder?.key ?: "threads"
    var toolsOpen by rememberSaveable(scope) { mutableStateOf(false) }
    val query = queries[scope].orEmpty()
    val watched = vm.history.associateBy { it.post.key }
    val foldersScroll = rememberLazyStaggeredGridState()
    val fileStates = rememberSaveableStateHolder()
    LaunchedEffect(groups.map { it.key }, vm.libraryThread) {
        if (vm.libraryThread.isNotBlank() && groups.none { it.key == vm.libraryThread }) vm.libraryThread = ""
    }
    fun up() { vm.libraryThread = ""; selecting = false; selected = emptySet() }
    BackHandler(enabled = !recent && folder != null) { up() }
    fun matches(p: MediaPost) = "${p.title} ${p.filename} ${p.board} ${p.thread}".contains(query, true)
    val visibleGroups = groups.filter { g ->
        g.files.any(::matches) && when (filter) {
            "Unwatched" -> g.files.any { it.key !in watched }
            "Watched" -> g.files.all { it.key in watched }
            else -> true
        }
    }.let { if (oldest) it.reversed() else it }
    val source = if (recent) vm.history.map { h -> vm.saved.firstOrNull { it.key == h.post.key } ?: h.post } else folder?.files ?: vm.saved
    val files = source.filter { matches(it) && (recent || filter == "All" || (watched.containsKey(it.key) == (filter == "Watched"))) }
    val visible = if (root) visibleGroups.flatMap { it.files } else files

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Library", style = MaterialTheme.typography.headlineLarge)
                Text("${groups.size} threads / ${vm.saved.size} files / ${size(vm.saved.sumOf { it.bytes })}", fontSize = 13.sp, color = Gray, modifier = Modifier.padding(top = 4.dp))
            }
            if (folder != null) FilledTonalButton(onClick = { vm.openSaved(folder.files) }) {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (folder.files.any { it.key in watched }) "Resume thread" else "Play thread")
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Downloads", "Recently watched", "Watching").forEachIndexed { index, label ->
                val badge = if (index == 2) vm.watches.count { it.unseen } else 0
                SegmentedButton(selected = if (watching) index == 2 else recent == (index == 1) && index != 2, shape = SegmentedButtonDefaults.itemShape(index, 3),
                    colors = SegmentedButtonDefaults.colors(activeContainerColor = Sage, activeContentColor = SageInk, activeBorderColor = Sage,
                        inactiveContainerColor = Color.Transparent, inactiveContentColor = Gray, inactiveBorderColor = Line),
                    onClick = {
                        watching = index == 2; recent = index == 1
                        if (index == 0) up()
                        if (watching) vm.refreshWatches()
                        selected = emptySet(); selecting = false
                    },
                    icon = {}) { Text(if (badge > 0) "$label $badge" else label, fontSize = 13.sp) }
            }
        }
        if (folder != null && !watching) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = ::up, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("All threads", fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { updating = folder }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Update thread", fontSize = 14.sp) }
                IconButton(onClick = { onDelete(folder.files, false) }) { Icon(Icons.Outlined.DeleteOutline, "Delete saved thread ${folder.key}", tint = Danger) }
            }
            Text(folder.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("/${folder.board}/  #${folder.thread} / ${folder.files.size} files / ${size(folder.bytes)}", color = Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
        }
        if (source.isNotEmpty() && !watching) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (root) "Saved threads" else if (recent) "Watch history" else "Saved files",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { toolsOpen = !toolsOpen }, modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = if (toolsOpen) Sage else Paper)) {
                Text(if (toolsOpen) "Close filters" else if (query.isNotBlank() || (!recent && filter != "All") || selecting || (root && oldest)) "Filters •" else "Filter & select")
            }
        }
        if (toolsOpen && source.isNotEmpty()) {
            OutlinedTextField(value = query, onValueChange = { queries = queries + (scope to it) },
                placeholder = { Text(if (root) "Search saved threads…" else "Search files…") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Gray) },
                modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Sage, unfocusedBorderColor = Line,
                    focusedContainerColor = SurfaceRaised, unfocusedContainerColor = SurfaceRaised, cursorColor = Sage,
                    focusedTextColor = Paper, unfocusedTextColor = Paper))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { selecting = !selecting; selected = emptySet() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (selecting) "Done" else if (root) "Select threads" else "Select files", fontSize = 14.sp)
                }
                if (selecting) {
                    TextButton(onClick = { selected = if (visible.isNotEmpty() && visible.all { it.key in selected }) emptySet() else visible.map { it.key }.toSet() },
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Select visible", fontSize = 13.sp) }
                    Spacer(Modifier.weight(1f))
                    TextButton(enabled = selected.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp),
                        onClick = { onDelete(vm.saved.filter { it.key in selected }.takeUnless { recent } ?: source.filter { it.key in selected }, recent); selected = emptySet(); selecting = false }) {
                        Text("Delete (${if (root) visibleGroups.count { it.files.all { p -> p.key in selected } } else selected.size})", fontSize = 13.sp, color = Danger)
                    }
                } else {
                    if (root) TextButton(onClick = { oldest = !oldest }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (oldest) "Oldest threads" else "Newest threads", fontSize = 13.sp) }
                    Spacer(Modifier.weight(1f))
                    if (recent) TextButton(onClick = { onDelete(source, true) }, enabled = source.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear history", fontSize = 13.sp, color = Gray) }
                }
            }
            if (!recent && !selecting) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                listOf("All", "Unwatched", "Watched").forEach { label ->
                    FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Sage, selectedLabelColor = SageInk, labelColor = Gray, containerColor = Color.Transparent))
                }
            }
        }
        DownloadStatus(jobs, vm)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        if (watching) WatchingList(vm)
        else if (visible.isEmpty()) Empty(if (recent) "Media you watch will appear here with its resume position."
            else if (vm.saved.isEmpty()) "Save a file or a whole thread. Your downloads will be organized here by thread." else "Nothing matches this filter.",
            if (!recent && vm.saved.isEmpty()) "Explore threads" else null,
            icon = if (recent) Icons.Outlined.History else if (vm.saved.isEmpty()) Icons.Outlined.BookmarkBorder else Icons.Outlined.SearchOff) { vm.navigate("browse") }
        else if (root) LazyVerticalStaggeredGrid(columns = StaggeredGridCells.Adaptive(168.dp), state = foldersScroll,
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalItemSpacing = 20.dp, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Saved threads" }) {
            items(visibleGroups, key = { it.key }) { group ->
                SavedThreadCard(group, group.files.count { it.key in watched }, selecting, group.files.all { it.key in selected },
                    onClick = {
                        if (selecting) selected = if (group.files.all { it.key in selected }) selected - group.files.map { it.key }.toSet() else selected + group.files.map { it.key }
                        else vm.libraryThread = group.key
                    }, onDelete = { onDelete(group.files, false) })
            }
        } else fileStates.SaveableStateProvider(scope) {
            val scroll = rememberLazyStaggeredGridState()
            LazyVerticalStaggeredGrid(columns = StaggeredGridCells.Adaptive(160.dp), state = scroll,
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalItemSpacing = 18.dp,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "Saved files" }) {
                items(files, key = { it.key }) { p ->
                    Column(Modifier.clickable {
                        if (selecting) selected = if (p.key in selected) selected - p.key else selected + p.key
                        else if (recent) vm.openHistory(p)
                        else vm.openSaved(folder!!.files, folder.files.indexOfFirst { it.key == p.key })
                    }) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1C18))) {
                            AsyncImage(model = if (p.localPath.isNotBlank()) File(p.localPath) else p.thumbnail, contentDescription = p.filename,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio((p.width.toFloat() / p.height.coerceAtLeast(1)).coerceIn(.7f, 1.8f)))
                            if (selecting) Checkbox(checked = p.key in selected, onCheckedChange = null, modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
                            if (p.video) Icon(Icons.Outlined.PlayArrow, "Video", tint = Paper,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp).background(Color(0xCC111210), CircleShape).padding(4.dp))
                            watched[p.key]?.let { h -> if (h.duration > 0) LinearProgressIndicator(progress = { (h.position.toFloat() / h.duration).coerceIn(0f, 1f) },
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp), color = Sage, trackColor = Line) }
                        }
                        Text(p.filename + p.extension, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                        Text("/${p.board}/  ${if (p.localPath.isNotBlank()) "Offline" else "Stream"}${if (p.key in watched) "  / Watched" else ""}", fontSize = 12.sp, color = Gray)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun WatchingList(vm: FlowViewModel) {
    if (vm.watches.isEmpty()) Empty("Threads you watch show up here, with a count when they get new replies or files.", "Explore threads", icon = Icons.Outlined.Visibility) { vm.navigate("browse") }
    else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(vm.watches, key = { it.key }) { item ->
            Surface(color = SurfaceRaised, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable {
                vm.chooseBoard(item.board)
                vm.openThread(ThreadCard(item.board, item.thread, item.title, "", null, item.replies, item.images))
            }) {
                Column(Modifier.padding(14.dp)) {
                    Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("/${item.board}/  #${item.thread}" + when {
                        item.dead -> "  / Unavailable"
                        item.archived -> "  / Archived"
                        item.unseen -> "  / ${item.replies - item.seenReplies} new replies"
                        else -> ""
                    }, color = if (item.unseen) Sage else Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    TextButton(onClick = { vm.unwatch(item.board, item.thread) }) { Text("Stop watching") }
                }
            }
        }
    }
}

@Composable
private fun SavedThreadCard(group: SavedThread, watched: Int, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).semantics { contentDescription = "Open saved thread ${group.key}" }) {
        Box(Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1A1C18))) {
            val covers = group.files.take(4)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0 until if (covers.size == 1) 1 else 2) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    covers.filterIndexed { index, _ -> if (covers.size == 1) true else index % 2 == column }.forEach { p ->
                        AsyncImage(model = File(p.localPath), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(52.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC111210)))))
            if (selecting) Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
            else IconButton(onClick = onDelete, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Outlined.DeleteOutline, "Delete saved thread ${group.key}", Modifier.size(34.dp).background(Color(0xCC111210), CircleShape).padding(7.dp), tint = Color.White)
            }
            Text("${group.files.size} files", color = Color.White, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color(0xE6121210), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Text(group.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        Text("/${group.board}/  #${group.thread} / ${size(group.bytes)}", color = Gray, fontSize = 13.sp)
        LinearProgressIndicator(progress = { watched.toFloat() / group.files.size.coerceAtLeast(1) },
            color = Sage, trackColor = Line, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp))
        Text("$watched / ${group.files.size} watched", color = Sage, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
