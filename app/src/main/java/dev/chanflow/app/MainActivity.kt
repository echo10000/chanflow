package dev.chanflow.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(17, 18, 16))
        )
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent {
            val vm: FlowViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            FlowTheme(vm.theme) { FlowUi(vm) }
        }
    }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
    }
}

@Composable
private fun FlowUi(vm: FlowViewModel = viewModel()) {
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val panes = rememberSaveableStateHolder()
    var boards by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(vm.lockEnabled) }
    var backgroundAt by remember { mutableLongStateOf(0L) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(vm.lockEnabled, vm.lockAfterSeconds) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) backgroundAt = android.os.SystemClock.elapsedRealtime()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START && vm.lockEnabled && backgroundAt != 0L) {
                if (android.os.SystemClock.elapsedRealtime() - backgroundAt >= vm.lockAfterSeconds * 1000L) locked = true
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (locked) {
        LockScreen(onUnlock = { locked = false }, onUnavailable = {
            vm.setLock(false); locked = false
            vm.notify("App lock needs a screen lock, so it was turned off. Your files are still here.")
        })
        return
    }

    var saveBatch by remember { mutableStateOf<List<MediaPost>?>(null) }
    var deletion by remember { mutableStateOf<Pair<List<MediaPost>, Boolean>?>(null) }
    val work = remember { WorkManager.getInstance(context) }
    val jobs by work.getWorkInfosByTagFlow("downloads").collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(vm.message, vm.lastHidden) {
        val text = vm.message ?: return@LaunchedEffect
        val hidden = vm.lastHidden.takeIf { text == "Thread hidden." }
        if (snack.showSnackbar(text, actionLabel = hidden?.let { "Undo" }, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed && hidden != null) vm.restore(hidden)
        vm.lastHidden = null
        if (vm.message == text) vm.dismissMessage()
    }
    fun save(items: List<MediaPost>) { (context as? MainActivity)?.askNotifications(); vm.save(items) }
    BackHandler(enabled = vm.feed != null) { vm.navigate(vm.tab) }
    Scaffold(containerColor = Ink, contentWindowInsets = WindowInsets(0, 0, 0, 0), snackbarHost = {
        SnackbarHost(snack, Modifier.safeBottom()) { data ->
            Snackbar(snackbarData = data, containerColor = Masthead, contentColor = PaperInk, actionColor = SageInk, shape = RoundedCornerShape(14.dp))
        }
    }, topBar = {
        if (vm.feed == null) Column(Modifier.fillMaxWidth().safeTop()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { vm.navigate("browse") }, verticalAlignment = Alignment.CenterVertically) {
                    Text("//", color = Sage, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp)
                    Text("chanflow", fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp))
                }
                DestinationTab("Explore", vm.tab == "browse") { vm.navigate("browse") }
                DestinationTab("Library", vm.tab == "saved") { vm.navigate("saved") }
                IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Settings, "Settings", tint = Gray) }
            }
            HorizontalDivider(color = Line)
        }
    }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset)) {
            val media = vm.feed
            if (media != null) {
                Feed(vm, media, onBack = { vm.navigate(vm.tab) }, onSave = { save(listOf(it)) },
                    onSaveThread = { saveBatch = media }, onPost = { vm.discussion = DiscussionTarget(it.board, it.thread, it.post) },
                    onDelete = { deletion = listOf(it) to false }, onBoards = { boards = true })
            } else Column(Modifier.fillMaxSize().safeBottom()) {
                if (vm.tab == "saved") panes.SaveableStateProvider("library") { Library(vm, jobs, onDelete = { items, historyOnly -> deletion = items to historyOnly }) }
                else panes.SaveableStateProvider("board:${vm.board}") { Browse(vm, onBoards = { boards = true }) }
            }
        }
    }
    if (boards) BoardDialog(vm, onClose = { boards = false })
    if (settings) SettingsDialog(vm, onClose = { settings = false })
    vm.discussion?.let { target -> DiscussionDialog(vm, target) { vm.discussion = null } }
    saveBatch?.let { items -> AlertDialog(onDismissRequest = { saveBatch = null }, containerColor = SurfaceRaised,
        title = { Text("Save this thread?", style = MaterialTheme.typography.headlineSmall) },
        text = { Text("Save ${items.size} files (${size(items.sumOf { it.bytes })}) inside ChanFlow. Already saved files are skipped. Track or cancel the queue in Library.", style = MaterialTheme.typography.bodyMedium, color = Gray) },
        confirmButton = { Button(onClick = { save(items); saveBatch = null }) { Text("Save ${items.size} files") } },
        dismissButton = { TextButton(onClick = { saveBatch = null }) { Text("Cancel") } }) }
    deletion?.let { (items, historyOnly) -> AlertDialog(onDismissRequest = { deletion = null }, containerColor = SurfaceRaised,
        title = { Text(if (historyOnly) "Remove from history?" else "Delete ${items.size} files?", style = MaterialTheme.typography.headlineSmall) },
        text = { Text(if (historyOnly) "Remove these playback records and resume positions. Downloaded files stay in your library."
            else "Remove ${size(items.sumOf { it.bytes })} from this device. This cannot be undone.", style = MaterialTheme.typography.bodyMedium, color = Gray) },
        confirmButton = { TextButton(onClick = { vm.remove(items, historyOnly); deletion = null }) { Text(if (historyOnly) "Remove history" else "Delete files", color = Danger) } },
        dismissButton = { TextButton(onClick = { deletion = null }) { Text("Cancel") } }) }
}

@Composable
private fun DestinationTab(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(48.dp), contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = if (selected) Paper else Gray)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Box(Modifier.padding(top = 4.dp).height(2.dp).width(if (selected) 24.dp else 0.dp).background(if (selected) Sage else Color.Transparent, CircleShape))
        }
    }
}

@Composable
private fun Browse(vm: FlowViewModel, onBoards: () -> Unit) {
    val scroll = rememberLazyStaggeredGridState()
    var filter by rememberSaveable(vm.board) { mutableStateOf("") }
    val rows = if (vm.loading || vm.error != null) emptyList() else vm.threads.filter {
        "${it.board}_${it.id}" !in vm.hidden && "${it.title} ${it.caption}".contains(filter, ignoreCase = true)
    }
    var searching by rememberSaveable(vm.board) { mutableStateOf(false) }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    fun closeSearch() {
        searching = false
        filter = ""
        vm.clearCross()
    }
    BackHandler(enabled = searching) { closeSearch() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(onClickLabel = "Choose board", onClick = onBoards).padding(vertical = 6.dp)) {
                    Text(vm.boards.firstOrNull { it.id == vm.board }?.title ?: "/${vm.board}/",
                        fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 27.sp,
                        letterSpacing = (-.8).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (vm.browsingArchive) "Archived threads" else "${vm.threads.size} active threads",
                        color = Gray, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { if (searching) closeSearch() else searching = true }) {
                    Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, if (searching) "Close search" else "Search topics")
                }
                IconButton(onClick = vm::toggleCatalogView) {
                    Icon(if (vm.listView) Icons.Outlined.GridView else Icons.Outlined.ViewList,
                        if (vm.listView) "Show gallery" else "Show list")
                }
                IconButton(onClick = { vm.chooseBoard(vm.board, refresh = true) }) {
                    Icon(Icons.Outlined.Refresh, "Refresh threads", tint = Gray)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(vm.shortcuts()) { id ->
                        val selected = id == vm.board
                        Text("/$id/", color = if (selected) SageInk else Gray, fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (selected) Sage else SurfaceRaised)
                                .clickable { vm.chooseBoard(id) }.padding(horizontal = 13.dp, vertical = 10.dp))
                    }
                }
                if (vm.hasArchive == true) IconButton(onClick = {
                    if (vm.browsingArchive) vm.chooseBoard(vm.board, refresh = true) else vm.openArchive()
                }) {
                    Icon(Icons.Outlined.Archive, if (vm.browsingArchive) "Live threads" else "Archive",
                        tint = if (vm.browsingArchive) Sage else Gray)
                }
                IconButton(onClick = onBoards) { Icon(Icons.Outlined.Add, "Find a board", tint = Paper) }
            }
            Spacer(Modifier.height(6.dp))
            if (searching) {
                LaunchedEffect(Unit) { searchFocus.requestFocus() }
                OutlinedTextField(value = filter, onValueChange = { filter = it; if (it.isBlank()) vm.clearCross() },
                    placeholder = { Text(if (vm.browsingArchive) "Search the archive…" else "Search topics…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Gray) },
                    trailingIcon = { if (filter.isNotBlank()) IconButton(onClick = { filter = ""; vm.clearCross() }) { Icon(Icons.Outlined.Close, "Clear search") } },
                    singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { vm.rememberSearch(filter); if (!vm.browsingArchive && filter.isNotBlank()) vm.searchAcrossBoards(filter) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                    shape = RoundedCornerShape(12.dp), textStyle = MaterialTheme.typography.bodyMedium,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Sage, unfocusedBorderColor = Line,
                        focusedContainerColor = SurfaceRaised, unfocusedContainerColor = SurfaceRaised, cursorColor = Sage,
                        focusedTextColor = Paper, unfocusedTextColor = Paper))
                if (!vm.browsingArchive && filter.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { vm.searchAcrossBoards(filter) }) { Text(if (vm.crossLoading) "Searching my boards…" else "Search my boards") }
                }
                if (filter.isBlank() && vm.recentSearches.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                    items(vm.recentSearches) { term ->
                        Text(term, color = Paper, fontSize = 13.sp, modifier = Modifier.clip(CircleShape).background(SurfaceRaised).clickable { filter = term }.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                } else Spacer(Modifier.height(12.dp))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val archiveRows = vm.archiveCards.filter { TopicSearch.matches(it.title, it.caption, filter) || it.id.toString().contains(filter.trim()) }
            val shown = when {
                vm.browsingArchive -> archiveRows
                vm.crossHits.isNotEmpty() && filter.isNotBlank() -> vm.crossHits
                else -> rows
            }
            when {
                vm.chosen.isEmpty() -> Empty("Add a board to start browsing.", "Find a board", icon = Icons.Outlined.Add, onAction = onBoards)
                vm.browsingArchive && vm.archiveLoading && vm.archiveCards.isEmpty() -> Loading("Opening the archive…")
                vm.crossLoading && shown.isEmpty() -> Loading("Searching your boards…")
                vm.loading && !vm.browsingArchive -> Loading("Opening 4chan…")
                vm.error != null -> Empty(vm.error!!, "Try again", icon = Icons.Outlined.CloudOff) { vm.chooseBoard(vm.board) }
                shown.isEmpty() -> Empty(if (filter.isNotBlank()) "No threads mention “${filter.trim()}”." else if (vm.browsingArchive) "This archive is empty." else "No matching threads. Try a different filter.",
                    if (filter.isNotBlank()) "Clear search" else null, icon = Icons.Outlined.SearchOff) { filter = "" ; vm.clearCross() }
                else -> LazyVerticalStaggeredGrid(columns = if (vm.listView) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(144.dp), state = scroll,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalItemSpacing = 7.dp,
                    contentPadding = PaddingValues(bottom = 28.dp)) {
                    items(shown, key = { "${it.board}_${it.id}" }) { row -> ThreadCard(vm, row, filter) }
                }
            }
        }
    }
}

@Composable
private fun ThreadCard(vm: FlowViewModel, row: dev.chanflow.app.ThreadCard, query: String = "") {
    var menuOpen by remember(row.id) { mutableStateOf(false) }
    val count = row.images + if (row.thumbnail != null) 1 else 0
    val gallery = !vm.listView && row.thumbnail != null
    val ratio = if (row.thumbWidth > 0 && row.thumbHeight > 0)
        (row.thumbWidth.toFloat() / row.thumbHeight).coerceIn(.72f, 1.08f) else .9f
    val foreground = if (gallery) Color.White else Paper
    val accent = if (gallery) Color(0xFFFFB092) else Sage
    val open = {
        if (count == 0) vm.discussion = DiscussionTarget(row.board, row.id) else vm.openThread(row)
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceRaised).clickable(onClick = open)) {
        if (gallery) {
            AsyncImage(model = row.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(ratio))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent, .32f to Color.Transparent, .8f to Color(0xCC08090D), 1f to Color(0xF508090D))))
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (vm.listView && row.thumbnail != null) {
                AsyncImage(model = row.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 10.dp).size(96.dp).clip(RoundedCornerShape(8.dp)))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp, top = 12.dp)) {
                val label = when {
                    vm.watchFor(row.board, row.id)?.unseen == true -> "New replies"
                    row.board != vm.board -> "/${row.board}/"
                    count == 0 -> "Text thread"
                    else -> null
                }
                if (label != null) Text(label, color = accent, style = MaterialTheme.typography.labelMedium)
                Highlighted(row.title, query, MaterialTheme.typography.titleMedium.copy(color = foreground, lineHeight = 19.sp),
                    if (gallery) 2 else 3, Modifier.padding(end = 8.dp))
                if (vm.listView && row.caption.isNotBlank() && row.caption != row.title)
                    Highlighted(row.caption, query, MaterialTheme.typography.bodySmall.copy(color = Gray), 2, Modifier.padding(top = 4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.discussion = DiscussionTarget(row.board, row.id) },
                        contentPadding = PaddingValues(0.dp), modifier = Modifier.defaultMinSize(minWidth = 44.dp)) {
                        Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(15.dp), tint = foreground)
                        Text(" ${row.replies}", color = foreground, fontSize = 12.sp,
                            modifier = Modifier.semantics { contentDescription = "${row.replies} replies" })
                    }
                    if (count > 0) {
                        Icon(Icons.Outlined.Collections, "Files", Modifier.padding(start = 4.dp).size(15.dp), tint = foreground)
                        Text(" $count", color = foreground, fontSize = 12.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreHoriz, "Thread options", tint = foreground) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = SurfaceRaised) {
                            val watching = vm.watchFor(row.board, row.id) != null
                            DropdownMenuItem(text = { Text(if (watching) "Stop watching" else "Watch thread") }, onClick = {
                                menuOpen = false
                                if (watching) vm.unwatch(row.board, row.id)
                                else vm.watchThread(row.board, row.id, row.title, row.replies, row.images)
                            })
                            DropdownMenuItem(text = { Text("Hide thread") }, onClick = { menuOpen = false; vm.hide("${row.board}_${row.id}") })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardDialog(vm: FlowViewModel, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val mine = vm.chosen.map { id -> vm.boards.firstOrNull { it.id == id } ?: Board(id, id, true) }
        .filter { (it.safe || vm.allowAdult) && "${it.id} ${it.title}".contains(query, true) }
    val catalog = vm.boards.filter { (it.safe || vm.allowAdult) && "${it.id} ${it.title}".contains(query, true) && it.id !in vm.chosen }
    val shown = if (query.isBlank()) mine else catalog.ifEmpty { mine }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFF1B1C18), modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Your boards", style = MaterialTheme.typography.headlineSmall)
                Text("Only these boards appear in the shortcuts. Search to add another.", color = Gray, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("Search boards…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Sage, unfocusedBorderColor = Line,
                        focusedContainerColor = Ink, unfocusedContainerColor = Ink, cursorColor = Sage, focusedTextColor = Paper, unfocusedTextColor = Paper))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = vm.allowAdult, onCheckedChange = vm::adult)
                    Text("Show adult boards (18+)", fontSize = 14.sp)
                }
                if (shown.isEmpty()) Text(if (vm.chosen.isEmpty()) "You have no boards yet. Search above to add one." else "No boards match that search.", color = Gray, modifier = Modifier.padding(vertical = 16.dp))
                LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp)) {
                    items(shown, key = { it.id }) { board ->
                        val kept = board.id in vm.chosen
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { vm.chooseBoard(board.id); onClose() }.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("/${board.id}/", fontFamily = FontFamily.Monospace, color = Sage, fontSize = 15.sp, modifier = Modifier.width(72.dp))
                                Text(board.title + if (board.safe) "" else " (18+)", fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (kept && query.isBlank()) {
                                IconButton(onClick = { vm.moveChosen(board.id, -1) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.KeyboardArrowUp, "Move /${board.id}/ up", tint = Gray) }
                                IconButton(onClick = { vm.moveChosen(board.id, 1) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.KeyboardArrowDown, "Move /${board.id}/ down", tint = Gray) }
                                IconButton(onClick = { vm.removeChosen(board.id) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.Close, "Remove /${board.id}/", tint = Danger) }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
                }
            }
        }
    }
}

@Composable
internal fun DownloadStatus(jobs: List<WorkInfo>, vm: FlowViewModel) {
    val pending = jobs.filter { !it.state.isFinished }
    val failed = jobs.filter { it.state == WorkInfo.State.FAILED }
    if (pending.isNotEmpty()) {
        val running = pending.firstOrNull { it.state == WorkInfo.State.RUNNING }
        val bytes = running?.progress?.getLong("bytes", 0) ?: 0
        val total = running?.progress?.getLong("total", 0) ?: 0
        Surface(color = Color(0xFF1D241A), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Sage, strokeWidth = 2.dp)
                    Text("${pending.size} saving${if (total > 0) " · ${bytes * 100 / total}%" else ""}", fontSize = 14.sp, color = Sage,
                        modifier = Modifier.weight(1f).padding(start = 10.dp))
                    TextButton(onClick = { WorkManager.getInstance(vm.app).cancelAllWorkByTag("downloads") }) { Text("Cancel") }
                }
                if (total > 0) LinearProgressIndicator(progress = { (bytes.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(4.dp).clip(CircleShape), color = Sage, trackColor = Line)
            }
        }
    }
    if (failed.isNotEmpty()) Surface(color = Color(0xFF2A211C), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${failed.size} saves failed. ${failed.last().outputData.getString("error").orEmpty()}", fontSize = 13.sp,
                color = Danger, maxLines = 3, modifier = Modifier.weight(1f))
            TextButton(onClick = { WorkManager.getInstance(vm.app).pruneWork() }) { Text("Dismiss") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun Feed(vm: FlowViewModel, posts: List<MediaPost>, onBack: () -> Unit, onSave: (MediaPost) -> Unit,
                 onSaveThread: () -> Unit, onPost: (MediaPost) -> Unit, onDelete: (MediaPost) -> Unit, onBoards: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val sources by produceState<CacheDataSource.Factory?>(null) { value = withContext(Dispatchers.IO) { vm.app.mediaSources } }
    if (sources == null) { Loading("Preparing playback…"); return }
    val player = remember { ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(sources!!)).build().apply { repeatMode = Player.REPEAT_MODE_ONE } }
    val pager = key(vm.feedToken) { rememberPagerState(initialPage = vm.feedStart.coerceIn(posts.indices)) { posts.size } }
    var muted by rememberSaveable { mutableStateOf(true) }
    var fill by rememberSaveable { mutableStateOf(false) }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var nextReady by remember { mutableStateOf(false) }
    var holdAutoplay by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var pulse by remember { mutableStateOf<String?>(null) }
    var quick by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val current = posts[pager.settledPage.coerceIn(posts.indices)]
    fun switchThread(direction: Int) {
        if (current.video && player.currentPosition >= 2000) vm.watched(current, player.currentPosition, player.duration.coerceAtLeast(0))
        vm.switchThread(current, direction)
    }
    val active by rememberUpdatedState(current)
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(player, owner) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { ready = state == Player.STATE_READY || state == Player.STATE_ENDED; ended = state == Player.STATE_ENDED }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayerError(error: PlaybackException) { playbackError = "This video could not play on this device. Try again or swipe to another file." }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                resumed = false
                holdAutoplay = true
                countdown = 0
                if (active.video && player.currentPosition >= 2000) vm.watched(active, player.currentPosition, player.duration.coerceAtLeast(0))
                player.pause()
            } else if (event == Lifecycle.Event.ON_START) resumed = true
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            if (active.video && player.currentPosition >= 2000) vm.watched(active, player.currentPosition, player.duration.coerceAtLeast(0))
            owner.lifecycle.removeObserver(observer); player.removeListener(listener); player.release()
        }
    }
    LaunchedEffect(current.key) {
        vm.rememberPosition(current)
        ready = false; playbackError = null
        if (current.video) {
            val uri = if (current.localPath.isNotBlank()) android.net.Uri.fromFile(vm.app.vault.file(current)).toString() else current.url
            val position = vm.history.firstOrNull { it.post.key == current.key }?.let { h -> if (h.duration > h.position + 2000) h.position else 0 } ?: 0
            player.setMediaItem(MediaItem.fromUri(uri), position); player.prepare()
        } else { player.stop(); player.clearMediaItems() }
    }
    LaunchedEffect(muted) { player.volume = if (muted) 0f else 1f }
    LaunchedEffect(vm.autoplay, holdAutoplay) { player.repeatMode = if (vm.autoplay && !holdAutoplay) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE }
    LaunchedEffect(current.key, vm.autoplay, holdAutoplay, resumed, ended) {
        countdown = 0
        if (!vm.autoplay || holdAutoplay || !resumed) return@LaunchedEffect
        if (current.video) { if (!ended) return@LaunchedEffect }
        else { delay(2500); if (!vm.autoplay || holdAutoplay || !resumed) return@LaunchedEffect }
        for (sec in 3 downTo 1) {
            countdown = sec
            delay(1000)
            if (!vm.autoplay || holdAutoplay || !resumed) { countdown = 0; return@LaunchedEffect }
        }
        countdown = 0
        val page = pager.settledPage
        if (page < posts.lastIndex) pager.scrollToPage(page + 1)
        else if (vm.autoplayThreads) switchThread(1)
    }
    fun confirmSave(post: MediaPost) {
        if (vm.saved.any { it.key == post.key }) pulse = "Already saved"
        else { onSave(post); pulse = "Saved"; haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) }
    }
    var holdPlayback by remember(current.key) { mutableStateOf(false) }
    LaunchedEffect(current.key, resumed, pager.isScrollInProgress, vm.loading, holdPlayback) {
        if (holdPlayback) player.pause()
        else player.playWhenReady = current.video && resumed && !pager.isScrollInProgress && !vm.loading
    }
    LaunchedEffect(current.key, vm.preload) {
        nextReady = false
        val next = posts.getOrNull(pager.settledPage + 1)
        if (vm.preload && next != null && next.localPath.isBlank()) {
            nextReady = if (next.video) LookAhead.prepare(vm.app, next)
            else vm.app.imageLoader.execute(ImageRequest.Builder(context).data(next.url).size(1440, 2400).build()) is coil.request.SuccessResult
        }
    }
    LaunchedEffect(current.key, resumed) {
        if (current.video && resumed) while (true) {
            delay(5000)
            if (player.currentPosition >= 2000 && player.isPlaying) vm.watched(current, player.currentPosition, player.duration.coerceAtLeast(0))
        }
    }
    if (vm.discussion != null) DisposableEffect(player) {
        val resume = player.playWhenReady
        player.pause()
        onDispose { if (resume) player.play() }
    }
    BackHandler(enabled = vm.immersive) { vm.immersive = false }
    if (vm.immersive || !chrome) ImmersiveBars()
    Column(Modifier.fillMaxSize()) {
        if (!vm.immersive && chrome) Column(Modifier.safeTop()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Column(Modifier.weight(1f).padding(end = 4.dp)) {
                    Text(current.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text("/${current.board}/  #${current.thread}${if (current.localPath.isNotBlank()) "  / Offline" else ""}", fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp, color = Sage, modifier = Modifier.clickable(onClickLabel = "Choose board", onClick = onBoards).padding(top = 2.dp))
                }
                IconButton(onClick = { grid = !grid; picking = false }) { Icon(if (grid) Icons.Outlined.ViewDay else Icons.Outlined.GridView, if (grid) "Show feed" else "Show grid") }
                IconButton(onClick = { val next = !vm.autoplay; vm.enableAutoplay(next); holdAutoplay = !next }) { Icon(Icons.Outlined.PlayCircle, if (vm.autoplay && !holdAutoplay) "Turn autoplay off" else "Turn autoplay on", tint = if (vm.autoplay && !holdAutoplay) Sage else Gray) }
                if (current.video) IconButton(onClick = { vm.immersive = true }) { Icon(Icons.Outlined.Fullscreen, "Expand") }
                FilledTonalIconButton(onClick = onSaveThread) { Icon(Icons.Outlined.Download, "Save whole thread") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { switchThread(-1) }, enabled = !vm.loading) {
                    Icon(Icons.Outlined.ChevronLeft, "Previous thread", Modifier.size(20.dp))
                    Text("Previous")
                }
                Text("Thread", color = Gray, fontSize = 12.sp, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { switchThread(1) }, enabled = !vm.loading) {
                    Text("Next")
                    Icon(Icons.Outlined.ChevronRight, "Next thread", Modifier.size(20.dp))
                }
            }
        }
        // Reset the lazy layout as well as its pager state when the thread changes.
        // The player remains outside this key and is reused between threads.
        key(vm.feedToken) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
        VerticalPager(state = pager, userScrollEnabled = !vm.immersive && !zoomed && !grid, beyondViewportPageCount = 1, key = { posts[it].key }, modifier = Modifier.fillMaxSize().background(Color.Black).semantics { contentDescription = "Media feed" }) { index ->
            val p = posts[index]
            val isActive = index == pager.settledPage
            var imageError by remember(p.key) { mutableStateOf(false) }
            var thumbnailError by remember(p.key) { mutableStateOf(false) }
            var imageLoaded by remember(p.key) { mutableStateOf(false) }
            LaunchedEffect(p.key, isActive, imageLoaded, resumed) {
                if (isActive && !p.video && imageLoaded && resumed) { delay(2000); vm.watched(p) }
            }
            var scale by remember(p.key) { mutableFloatStateOf(1f) }
            var pan by remember(p.key) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
            val taps = rememberCoroutineScope()
            var pendingTap by remember(p.key) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            var lastUp by remember(p.key) { mutableLongStateOf(0L) }
            val chromeNow = rememberUpdatedState(chrome)
            val activeNow = rememberUpdatedState(isActive)
            val scaleNow = rememberUpdatedState(scale)
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }
                .pointerInput(p.key, p.video) {
                val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
                val width = size.width
                detectTapGestures(onLongPress = { if (activeNow.value) quick = true }, onTap = { offset ->
                    val now = android.os.SystemClock.uptimeMillis()
                    holdAutoplay = true; countdown = 0
                    if (now - lastUp < doubleTapTimeout) {
                        pendingTap?.cancel(); lastUp = 0
                        if (scaleNow.value > 1.05f) { scale = 1f; pan = androidx.compose.ui.geometry.Offset.Zero; zoomed = false }
                        else if (p.video && offset.x < width / 3f) { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); pulse = "−10s" }
                        else if (p.video && offset.x > width * 2f / 3f) {
                            val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                            player.seekTo((player.currentPosition + 10_000).coerceAtMost(end)); pulse = "+10s"
                        } else if (activeNow.value) confirmSave(p)
                    } else {
                        lastUp = now
                        if (p.video) {
                            if (player.isPlaying) { holdPlayback = true; player.pause() }
                            else { holdPlayback = false; player.play() }
                        }
                        pendingTap?.cancel()
                        pendingTap = taps.launch {
                            delay(doubleTapTimeout)
                            chrome = !chromeNow.value
                        }
                    }
                })
            }.pointerInput(p.key, p.video) {
                if (p.video) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            scale = (scale * zoom).coerceIn(1f, 4f)
                            pan = if (scale <= 1.02f) androidx.compose.ui.geometry.Offset.Zero else pan + event.calculatePan()
                            zoomed = scale > 1.05f
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }.pointerInput(p.key, isActive, vm.loading) {
                var distance = 0f
                detectHorizontalDragGestures(onDragStart = { distance = 0f },
                    onHorizontalDrag = { change, amount -> if (isActive && !zoomed) { distance += amount; change.consume() } },
                    onDragEnd = { holdAutoplay = true; countdown = 0; if (isActive && !vm.immersive && !vm.loading && !zoomed && kotlin.math.abs(distance) > 64.dp.toPx()) switchThread(if (distance < 0) 1 else -1) })
            }) {
                if (isActive && p.video) AndroidView(factory = { PlayerView(it).apply {
                    useController = false; this.player = player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                } }, update = { it.player = player; it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT },
                    onRelease = { it.player = null }, modifier = Modifier.fillMaxSize())
                else AsyncImage(model = ImageRequest.Builder(context).data(when {
                    p.localPath.isNotBlank() -> vm.app.vault.file(p)
                    isActive -> if (imageError) p.thumbnail else p.url
                    else -> p.thumbnail
                }).size(1440, 2400).build(), contentDescription = p.filename,
                    contentScale = if (fill) ContentScale.Crop else ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                    onSuccess = { imageLoaded = true }, onError = { if (imageError) thumbnailError = true; imageError = true })
                if (isActive && vm.immersive) {
                    IconButton(onClick = { vm.immersive = false }, modifier = Modifier.align(Alignment.TopEnd).safeTop().padding(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = .6f))) {
                        Icon(Icons.Outlined.Close, "Exit fullscreen", tint = Color.White)
                    }
                }
                if (isActive && !vm.immersive) {
                    if (vm.loading) CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), color = Sage, strokeWidth = 3.dp)
                    if (p.video && !ready && playbackError == null || !p.video && !imageLoaded && !imageError)
                        CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), color = Sage, strokeWidth = 3.dp)
                    if (p.video && ready && !playing && playbackError == null)
                        Icon(Icons.Outlined.PlayArrow, "Play video", Modifier.align(Alignment.Center).size(56.dp).background(Color(0x99111210), CircleShape).padding(8.dp), tint = Paper)
                    playbackError?.let { error -> Column(Modifier.align(Alignment.Center).padding(32.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xF01B1C18)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
                        TextButton(onClick = { playbackError = null; player.prepare(); player.play() }) { Text("Retry") }
                    } }
                    if (!p.video && thumbnailError) Column(Modifier.align(Alignment.Center).padding(32.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xF01B1C18)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("This image could not be opened. It may have expired.", fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
                        TextButton(onClick = { imageError = false; thumbnailError = false; imageLoaded = false }) { Text("Retry image") }
                    }
                    if (chrome) Column(Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End)).padding(end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (p.video) Rail(if (muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp, if (muted) "Unmute" else "Mute") { muted = !muted }
                        val saved = vm.saved.any { it.key == p.key }
                        Rail(if (saved) Icons.Outlined.Check else Icons.Outlined.Download, if (saved) "Saved" else "Save") { onSave(p) }
                        Rail(Icons.Outlined.ChatBubbleOutline, "Discussion") { onPost(p) }
                    }
                    pulse?.let { label ->
                        Text(label, color = SageInk, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center).background(Sage, CircleShape).padding(horizontal = 18.dp, vertical = 10.dp))
                    }
                    if (countdown > 0) Text("Up next in $countdown. Tap to cancel.", color = Paper, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xE6121210)).clickable { holdAutoplay = true; countdown = 0 }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
        if (grid) MediaGrid(posts, picking, picked, vm, onToggle = { key -> picked = if (key in picked) picked - key else picked + key }, onOpen = { index ->
            grid = false; picking = false; scope.launch { pager.scrollToPage(index) }
        }, onStartPick = { key -> picking = true; picked = setOf(key) }, onSave = {
            vm.save(posts.filter { it.key in picked }); picking = false; picked = emptySet()
        })
        }
        }
        if (!vm.immersive) Column(Modifier.safeBottom()) {
        if (current.video) key(current.key) { VideoTimeline(player) }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(current.filename + current.extension, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(current.caption.ifBlank { "${current.width} × ${current.height} / ${size(current.bytes)}" }, fontSize = 13.sp,
                    color = Gray, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                if (nextReady) Text("Next ready", color = Sage, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            }
            Text("${pager.settledPage + 1} / ${posts.size}", fontSize = 13.sp, color = Sage,
                modifier = Modifier.padding(start = 12.dp))
            var showOptions by remember(current.key) { mutableStateOf(false) }
            Box {
                IconButton(onClick = { showOptions = true }) { Icon(Icons.Outlined.MoreHoriz, "Media options") }
                DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }, containerColor = SurfaceRaised) {
                    DropdownMenuItem(text = { Text(if (fill) "Fit to screen" else "Fill screen") },
                        onClick = { fill = !fill; showOptions = false })
                    if (current.localPath.isNotBlank()) DropdownMenuItem(text = { Text("Delete saved file", color = Danger) },
                        onClick = { showOptions = false; onDelete(current) })
                    val watched = vm.watchFor(current.board, current.thread)
                    DropdownMenuItem(text = { Text(if (watched == null) "Watch thread" else "Stop watching") }, onClick = {
                        showOptions = false
                        if (watched == null) vm.watchThread(current.board, current.thread, current.title, 0, posts.size) else vm.unwatch(current.board, current.thread)
                    })
                }
            }
        }
        if (!vm.gestureHintSeen && chrome) Surface(color = SurfaceRaised, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(16.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text("Swipe up and down for files, sideways for threads. Double-tap the middle to save, the sides of a video to skip 10 seconds. Long-press for more.", color = Paper, fontSize = 13.sp, lineHeight = 18.sp)
                TextButton(onClick = { vm.dismissGestureHint() }) { Text("Got it") }
            }
        }
        }
    }
    if (quick) {
        ModalBottomSheet(onDismissRequest = { quick = false }, containerColor = SurfaceRaised) {
            Column(Modifier.safeBottom().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Quick actions", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { confirmSave(current); quick = false }) { Text("Save file") }
                TextButton(onClick = { onSaveThread(); quick = false }) { Text("Save thread") }
                val watched = vm.watchFor(current.board, current.thread)
                TextButton(onClick = { if (watched == null) vm.watchThread(current.board, current.thread, current.title, 0, posts.size) else vm.unwatch(current.board, current.thread); quick = false }) { Text(if (watched == null) "Watch thread" else "Stop watching") }
                TextButton(onClick = { onPost(current); quick = false }) { Text("Open discussion") }
                TextButton(onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("thread", "https://boards.4chan.org/${current.board}/thread/${current.thread}"))
                    vm.notify("Link copied."); quick = false
                }) { Text("Copy link") }
            }
        }
    }
    LaunchedEffect(pulse) { if (pulse != null) { delay(800); pulse = null } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGrid(posts: List<MediaPost>, picking: Boolean, picked: Set<String>, vm: FlowViewModel, onToggle: (String) -> Unit, onOpen: (Int) -> Unit, onStartPick: (String) -> Unit, onSave: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Ink).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        if (picking) Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${picked.size} selected", modifier = Modifier.weight(1f))
            Button(onClick = onSave, enabled = picked.isNotEmpty()) { Text("Save selected") }
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(110.dp), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(posts, key = { _, post -> post.key }) { index, post ->
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(SurfaceRaised).combinedClickable(onClick = {
                    if (picking) onToggle(post.key) else onOpen(index)
                }, onLongClick = { onStartPick(post.key) })) {
                    AsyncImage(model = if (post.localPath.isNotBlank()) vm.app.vault.file(post) else post.thumbnail, contentDescription = post.filename, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    if (post.key in picked) Icon(Icons.Outlined.Check, "Selected", tint = SageInk, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Sage, CircleShape).padding(4.dp))
                    if (post.video) Icon(Icons.Outlined.PlayArrow, null, tint = Paper, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun VideoTimeline(player: ExoPlayer) {
    var position by remember { mutableLongStateOf(0) }
    var duration by remember { mutableLongStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var seekable by remember { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (true) {
            duration = player.duration.coerceAtLeast(0)
            seekable = duration > 0 && player.isCurrentMediaItemSeekable
            if (!scrubbing) position = player.currentPosition.coerceAtLeast(0)
            delay(300)
        }
    }
    Row(Modifier.fillMaxWidth().background(Ink).padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(playbackTime(position), fontSize = 12.sp, color = Gray)
        Slider(value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { scrubbing = true; position = (it * duration).toLong() },
            onValueChangeFinished = { if (seekable) player.seekTo(position); scrubbing = false },
            enabled = seekable, modifier = Modifier.weight(1f).height(40.dp).padding(horizontal = 8.dp)
                .semantics { contentDescription = "Video position" },
            colors = SliderDefaults.colors(thumbColor = Sage, activeTrackColor = Sage, inactiveTrackColor = Line))
        Text(if (duration > 0) playbackTime(duration) else "--:--", fontSize = 12.sp, color = Gray)
    }
}

private fun playbackTime(milliseconds: Long): String {
    val seconds = milliseconds / 1000
    return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
}

@Composable
private fun Rail(icon: ImageVector, label: String, action: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 48.dp).clickable(onClickLabel = label, onClick = action)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xE61C1E19)).border(1.dp, Color(0x55FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(22.dp), tint = Paper)
        }
        Text(label, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp), color = Paper, maxLines = 1)
    }
}

@Composable
private fun SettingsDialog(vm: FlowViewModel, onClose: () -> Unit) {
    var showHidden by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var checking by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<AppUpdates.Release?>(null) }
    var updateFile by remember { mutableStateOf<File?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onClose, containerColor = SurfaceRaised, title = { Text("Settings", style = MaterialTheme.typography.headlineSmall) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Appearance", color = Sage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            listOf("dark" to "Dark", "amoled" to "Black", "light" to "Light", "system" to "System").forEach { (value, label) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { vm.chooseTheme(value) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = vm.theme == value, onClick = { vm.chooseTheme(value) })
                    Text(label, modifier = Modifier.padding(start = 8.dp))
                }
            }
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 12.dp))
            Text("Playback", color = Sage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Autoplay", fontSize = 15.sp); Text("Advance when a file ends. Off until you turn it on.", color = Gray, fontSize = 13.sp) }
                Switch(checked = vm.autoplay, onCheckedChange = vm::enableAutoplay)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Continue to the next thread", fontSize = 15.sp); Text("After the last file, open the next thread on this board.", color = Gray, fontSize = 13.sp) }
                Switch(checked = vm.autoplayThreads, onCheckedChange = vm::enableAutoplayThreads)
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Preload next media", fontSize = 15.sp)
                    Text("Prepare the next file while you watch.", color = Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Switch(checked = vm.preload, onCheckedChange = vm::preloading)
            }
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 16.dp))
            Text("Privacy", color = Sage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) { Text("App lock", fontSize = 15.sp); Text("Ask for biometrics or your PIN after you leave. Your files stay on the device.", color = Gray, fontSize = 13.sp, lineHeight = 18.sp) }
                Switch(checked = vm.lockEnabled, onCheckedChange = { enabled ->
                    if (!enabled) vm.setLock(false)
                    else if (context is MainActivity && deviceLockAvailable(context)) vm.setLock(true)
                    else vm.notify("Set a screen lock in Android settings first. ChanFlow will not lock you out.")
                })
            }
            if (vm.lockEnabled) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                listOf(0 to "Immediately", 60 to "1 minute", 300 to "5 minutes").forEach { (seconds, label) ->
                    FilterChip(selected = vm.lockAfterSeconds == seconds, onClick = { vm.setLock(true, seconds) }, label = { Text(label) })
                }
            }
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 16.dp))
            Text("Library", color = Sage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { showHidden = !showHidden }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Hidden threads (${vm.hidden.size})") }
            if (showHidden) vm.hidden.sorted().forEach { id ->
                TextButton(onClick = { vm.restore(id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Restore /${id.substringBefore('_')}/ #${id.substringAfter('_')}", modifier = Modifier.fillMaxWidth())
                }
            }
            Text("Downloads are stored privately inside ChanFlow. Uninstalling the app removes them. Install updates over the existing app to keep your library.", fontSize = 13.sp, color = Gray, lineHeight = 19.sp)
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 16.dp))
            Text("Updates", color = Sage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("ChanFlow ${BuildConfig.VERSION_NAME}", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            TextButton(enabled = !checking, onClick = {
                scope.launch { checking = true; status = "Checking GitHub Releases…"
                    try { update = AppUpdates.latest(vm.app); status = if (update == null) "You have the latest version." else "Version ${update!!.version} is available." }
                    catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; status = e.message ?: "Could not check for updates." }
                    finally { checking = false }
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (checking) "Working…" else "Check for updates", fontSize = 14.sp) }
            status?.let { Text(it, color = Gray, fontSize = 13.sp, lineHeight = 18.sp) }
            update?.let { release -> TextButton(enabled = !checking, onClick = {
                scope.launch { checking = true; status = "Downloading update…"
                    try { updateFile = AppUpdates.download(vm.app, release); status = "Update is ready to install. Your saved files will be kept." }
                    catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; status = e.message ?: "Could not download the update." }
                    finally { checking = false }
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Download update", fontSize = 14.sp) } }
            updateFile?.let { file -> TextButton(onClick = { AppUpdates.install(context, file) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Install downloaded update", fontSize = 14.sp) } }
        }
    }, confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") } })
}

internal fun size(bytes: Long): String = if (bytes >= 1048576) String.format(Locale.US, "%.1f MB", bytes / 1048576.0) else "${bytes / 1024} KB"

@Composable
private fun Highlighted(text: String, query: String, style: androidx.compose.ui.text.TextStyle, lines: Int, modifier: Modifier = Modifier) {
    val ranges = TopicSearch.ranges(text, query)
    if (ranges.isEmpty()) {
        Text(text, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val annotated = buildAnnotatedString {
        var cursor = 0
        for (range in ranges) {
            if (range.first > cursor) append(text.substring(cursor, range.first))
            withStyle(SpanStyle(background = Sage, color = SageInk)) {
                append(text.substring(range.first, range.last + 1))
            }
            cursor = range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
    Text(annotated, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}
