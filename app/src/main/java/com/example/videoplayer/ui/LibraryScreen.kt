package com.example.videoplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import com.example.videoplayer.data.PowerMode
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.example.videoplayer.data.PlaybackInfo
import com.example.videoplayer.data.VideoItem
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor

enum class ViewMode(val label: String) {
    ALL_FOLDERS("All folders"),
    FILES("Files"),
    FOLDERS("Folders")
}

enum class LayoutMode(val label: String) {
    LIST("List"),
    GRID("Grid")
}

enum class SortKey(val label: String) {
    TITLE("Title"),
    DATE("Date"),
    PLAYED("Played time"),
    STATUS("Status"),
    LENGTH("Length"),
    SIZE("Size"),
    RESOLUTION("Resolution")
}

// প্রতি সারিতে নতুন animation spec বানানো এড়াতে একবারই তৈরি
private val NormalFadeIn: FiniteAnimationSpec<Float> = smoothTween(250)
private val NormalPlacement: FiniteAnimationSpec<IntOffset> = smoothTween(300)
private val NormalFadeOut: FiniteAnimationSpec<Float> = smoothTween(200)

// Battery Saver চালু থাকলে সারির animation ছাড়াই বদলায়
private val ItemFadeIn: FiniteAnimationSpec<Float>
    get() = if (PowerMode.saver) snap() else NormalFadeIn
private val ItemPlacement: FiniteAnimationSpec<IntOffset>
    get() = if (PowerMode.saver) snap() else NormalPlacement
private val ItemFadeOut: FiniteAnimationSpec<Float>
    get() = if (PowerMode.saver) snap() else NormalFadeOut

// তথ্য না থাকলে প্রতিবার নতুন PlaybackInfo না বানিয়ে এটিই ব্যবহার হয়
private val EmptyPlaybackInfo = PlaybackInfo(0L, false, 0L)

/** তালিকার প্রতিটি সারি: হয় ফোল্ডার, নয়তো ভিডিও। */
/** ফোল্ডারের সারসংক্ষেপ ও সবার শেষে চালানো ভিডিও (ব্যাকগ্রাউন্ডে তৈরি)। */
private class LibraryModel(val folders: List<FolderSummary>, val lastPlayed: VideoItem?)

/** পর্দায় দেখানোর সারির তালিকা, সাথে ফোল্ডার-হেডার পুরো প্রস্থে হবে কিনা। */
private class EntryList(val entries: List<Entry>, val headersFullWidth: Boolean)

private sealed interface Entry {
    val key: String

    data class FolderEntry(val folder: FolderSummary) : Entry {
        override val key: String = "folder_${folder.name}"
    }

    data class VideoEntry(val item: VideoItem) : Entry {
        override val key: String = "video_${item.id}"
    }
}

/**
 * মূল লাইব্রেরি স্ক্রিন।
 * উপরের বার (Back/নাম, সার্চ, View, Settings) সবসময় স্থির থাকে; নিচের তালিকা তার নিচে স্ক্রল হয়।
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    videos: List<VideoItem>,
    playback: Map<String, PlaybackInfo>,
    onOpenVideo: (VideoItem, List<VideoItem>) -> Unit,
    onFolderOpened: (List<VideoItem>) -> Unit,
    onRename: (VideoItem, String) -> Unit,
    onDelete: (VideoItem) -> Unit,
    onOpenSettings: () -> Unit
) {
    var viewMode by rememberSaveable { mutableStateOf(ViewMode.ALL_FOLDERS) }
    var layout by rememberSaveable { mutableStateOf(LayoutMode.LIST) }
    var sortKey by rememberSaveable { mutableStateOf(SortKey.DATE) }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var openFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var showSheet by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VideoItem?>(null) }
    var detailsTarget by remember { mutableStateOf<VideoItem?>(null) }
    var deleteTarget by remember { mutableStateOf<VideoItem?>(null) }

    // Back চাপলে: আগে সার্চ বন্ধ, তারপর ফোল্ডার থেকে বের হওয়া
    BackHandler(enabled = openFolder != null) { openFolder = null }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        query = ""
    }

    val info: (VideoItem) -> PlaybackInfo = remember(playback) {
        { item -> playback[item.uri.toString()] ?: EmptyPlaybackInfo }
    }

    // ফোল্ডার/শেষ-চালানো হিসাব ব্যাকগ্রাউন্ডে; প্রথমবার একবার সাথে সাথে (খালি ঝলক এড়াতে)
    val firstModel = remember { booleanArrayOf(true) }
    val model by produceState(
        initialValue = remember { buildModel(videos, playback) },
        videos,
        playback
    ) {
        if (firstModel[0]) {
            firstModel[0] = false
        } else {
            value = withContext(Dispatchers.Default) { buildModel(videos, playback) }
        }
    }

    // সার্চে প্রতি অক্ষরে নয়, টাইপ থামলে তালিকা বদলায়; মুছলে সাথে সাথে
    val debouncedQuery by produceState(initialValue = query, query) {
        if (query.isNotBlank()) delay(250)
        value = query
    }

    // সবার শেষে চালানো ভিডিও ও তার ফোল্ডার (accent রঙে দেখানো হয়)
    val lastPlayed: VideoItem? = model.lastPlayed
    val lastPlayedUri = lastPlayed?.uri?.toString()
    val lastPlayedFolder = lastPlayed?.folder

    val title = openFolder ?: when (viewMode) {
        ViewMode.ALL_FOLDERS -> "Folders"
        ViewMode.FILES -> "All videos"
        ViewMode.FOLDERS -> "Folders"
    }

    // উপরের বারের উচ্চতা মাপা হয়, যাতে তালিকা বারের নিচ থেকে শুরু হয়
    val density = LocalDensity.current
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerPadding = with(density) { headerHeightPx.toDp() }

    // রুট ও ফোল্ডারের স্ক্রল আলাদা: রুটে ফিরলে আগের অবস্থান থাকবে, ফোল্ডার সবসময় শুরু থেকে খুলবে
    val rootListState = rememberLazyListState()
    val folderListState = rememberLazyListState()
    val rootGridState = rememberLazyGridState()
    val folderGridState = rememberLazyGridState()

    LaunchedEffect(openFolder) {
        if (openFolder != null) {
            folderListState.scrollToItem(0)
            folderGridState.scrollToItem(0)
        }
    }

    // ফোল্ডারে ঢুকলেই সেই ফোল্ডারের সব ভিডিওর মাপ ব্যাকগ্রাউন্ডে মাপা শুরু
    LaunchedEffect(openFolder, videos) {
        val name = openFolder
        if (name != null) onFolderOpened(videos.filter { it.folder == name })
    }

    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        // ফোল্ডার খোলা/বন্ধে স্লাইড + ফেড; দুই অবস্থার স্ক্রল আলাদা থাকে
        AnimatedContent(
            targetState = openFolder,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val forward = targetState != null && initialState == null
                val backward = targetState == null && initialState != null
                when {
                    forward ->
                        (slideInHorizontally(smoothTween(280)) { it / 5 } + fadeIn(smoothTween(280))) togetherWith
                            (slideOutHorizontally(smoothTween(280)) { -it / 5 } + fadeOut(smoothTween(200)))
                    backward ->
                        (slideInHorizontally(smoothTween(280)) { -it / 5 } + fadeIn(smoothTween(280))) togetherWith
                            (slideOutHorizontally(smoothTween(280)) { it / 5 } + fadeOut(smoothTween(200)))
                    else -> fadeIn(smoothTween(200)) togetherWith fadeOut(smoothTween(200))
                }
            },
            label = "folderTransition"
        ) { folderName ->
            val inFolder = folderName != null
            val firstEntries = remember { booleanArrayOf(true) }
            val entryList by produceState(
                initialValue = remember {
                    buildEntryList(videos, model.folders, info, viewMode, sortKey, ascending, debouncedQuery, folderName)
                },
                videos, model, viewMode, sortKey, ascending, debouncedQuery
            ) {
                if (firstEntries[0]) {
                    firstEntries[0] = false
                } else {
                    value = withContext(Dispatchers.Default) {
                        buildEntryList(videos, model.folders, info, viewMode, sortKey, ascending, debouncedQuery, folderName)
                    }
                }
            }
            val entries = entryList.entries
            // FOLDERS মোডে ফোল্ডারের নাম পুরো সারি জুড়ে হেডার হিসেবে দেখাবে
            val headersFullWidth = entryList.headersFullWidth

            // ক্লিক করা ভিডিও থেকে শুরু করে লিস্টের ক্রমে পরের ভিডিওগুলো চলবে (ফোল্ডারের ভিতরেই)
            val playlistFor: (VideoItem) -> List<VideoItem> = { clicked ->
                val shown = entries.filterIsInstance<Entry.VideoEntry>().map { it.item }
                if (headersFullWidth) shown.filter { it.folder == clicked.folder } else shown
            }

            Crossfade(
                targetState = layout,
                modifier = Modifier.fillMaxSize(),
                animationSpec = smoothTween(220),
                label = "layoutTransition"
            ) { mode ->
                if (mode == LayoutMode.LIST) {
                    LazyColumn(
                        state = if (inFolder) folderListState else rootListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = headerPadding, bottom = 16.dp)
                    ) {
                        if (entries.isEmpty()) {
                            item { EmptyText() }
                        }
                        items(
                            entries,
                            key = { it.key },
                            contentType = { if (it is Entry.FolderEntry) "folder" else "video" }
                        ) { entry ->
                            when (entry) {
                                is Entry.FolderEntry -> FolderListItem(
                                    folder = entry.folder,
                                    highlight = entry.folder.name == lastPlayedFolder,
                                    onClick = { openFolder = entry.folder.name },
                                    modifier = Modifier.animateItem(fadeInSpec = ItemFadeIn, placementSpec = ItemPlacement, fadeOutSpec = ItemFadeOut)
                                )
                                is Entry.VideoEntry -> VideoListItem(
                                    item = entry.item,
                                    info = info(entry.item),
                                    isLast = entry.item.uri.toString() == lastPlayedUri,
                                    onClick = { onOpenVideo(entry.item, playlistFor(entry.item)) },
                                    onRename = { renameTarget = entry.item },
                                    onDetails = { detailsTarget = entry.item },
                                    onDelete = { deleteTarget = entry.item },
                                    modifier = Modifier.animateItem(fadeInSpec = ItemFadeIn, placementSpec = ItemPlacement, fadeOutSpec = ItemFadeOut)
                                )
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        state = if (inFolder) folderGridState else rootGridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = headerPadding, bottom = 16.dp)
                    ) {
                        if (entries.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { EmptyText() }
                        }
                        items(
                            entries,
                            key = { it.key },
                            contentType = { if (it is Entry.FolderEntry) "folder" else "video" },
                            span = { entry ->
                                if (entry is Entry.FolderEntry && headersFullWidth) {
                                    GridItemSpan(maxLineSpan)
                                } else {
                                    GridItemSpan(1)
                                }
                            }
                        ) { entry ->
                            when (entry) {
                                is Entry.FolderEntry -> {
                                    if (headersFullWidth) {
                                        FolderListItem(
                                            folder = entry.folder,
                                            highlight = entry.folder.name == lastPlayedFolder,
                                            onClick = { openFolder = entry.folder.name },
                                            modifier = Modifier.animateItem(fadeInSpec = ItemFadeIn, placementSpec = ItemPlacement, fadeOutSpec = ItemFadeOut)
                                        )
                                    } else {
                                        FolderGridCard(
                                            folder = entry.folder,
                                            highlight = entry.folder.name == lastPlayedFolder,
                                            onClick = { openFolder = entry.folder.name },
                                            modifier = Modifier.animateItem(fadeInSpec = ItemFadeIn, placementSpec = ItemPlacement, fadeOutSpec = ItemFadeOut)
                                        )
                                    }
                                }
                                is Entry.VideoEntry -> VideoGridCard(
                                    item = entry.item,
                                    info = info(entry.item),
                                    isLast = entry.item.uri.toString() == lastPlayedUri,
                                    onClick = { onOpenVideo(entry.item, playlistFor(entry.item)) },
                                    onRename = { renameTarget = entry.item },
                                    onDetails = { detailsTarget = entry.item },
                                    onDelete = { deleteTarget = entry.item },
                                    modifier = Modifier.animateItem(fadeInSpec = ItemFadeIn, placementSpec = ItemPlacement, fadeOutSpec = ItemFadeOut)
                                )
                            }
                        }
                    }
                }
            }
        }

        // স্থির উপরের বার: তালিকার উপরে থাকে, স্ক্রলে সরে না
        LibraryTopBar(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { headerHeightPx = it.height },
            title = title,
            showBack = openFolder != null,
            searchOpen = searchOpen,
            query = query,
            onBack = { openFolder = null },
            onQueryChange = { query = it },
            onSearchClick = { searchOpen = true },
            onCloseSearch = {
                searchOpen = false
                query = ""
            },
            onViewClick = { showSheet = true },
            onSettingsClick = onOpenSettings
        )
    }

    if (showSheet) {
        ViewOptionsSheet(
            viewMode = viewMode,
            onViewMode = { viewMode = it },
            layout = layout,
            onLayout = { layout = it },
            sortKey = sortKey,
            onSort = { sortKey = it },
            ascending = ascending,
            onAscending = { ascending = it },
            onDismiss = { showSheet = false }
        )
    }

    renameTarget?.let { target ->
        RenameDialog(
            item = target,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                onRename(target, newName)
            }
        )
    }
    detailsTarget?.let { target ->
        DetailsDialog(item = target, onDismiss = { detailsTarget = null })
    }
    deleteTarget?.let { target ->
        DeleteDialog(
            item = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                onDelete(target)
            }
        )
    }
}

// ---------- Top bar ----------

@Composable
private fun LibraryTopBar(
    modifier: Modifier,
    title: String,
    showBack: Boolean,
    searchOpen: Boolean,
    query: String,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchClick: () -> Unit,
    onCloseSearch: () -> Unit,
    onViewClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val style = LocalAppStyle.current
    val barShape = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomEnd = style.cornerDp.dp,
        bottomStart = style.cornerDp.dp
    )
    val surface = MaterialTheme.colorScheme.surface

    Row(
        modifier
            .fillMaxWidth()
            .clip(barShape)
            // Liquid Glass: উপরে হালকা, নিচে বেশি স্বচ্ছ রঙের ঢেউ — কাচের মতো ভাব
            .background(
                if (style.glass) {
                    Brush.verticalGradient(
                        listOf(
                            surface.copy(alpha = 0.85f),
                            surface.copy(alpha = 0.55f)
                        )
                    )
                } else {
                    SolidColor(surface.copy(alpha = style.barAlpha))
                }
            )
            .then(
                if (style.glass) Modifier.border(1.dp, Color.White.copy(alpha = 0.28f), barShape)
                else Modifier
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(visible = showBack) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        AnimatedVisibility(visible = !showBack && !searchOpen) {
            Spacer(Modifier.width(12.dp))
        }

        // সার্চ খোলা/বন্ধে এবং শিরোনাম বদলালে নরম ফেড
        AnimatedContent(
            targetState = searchOpen,
            modifier = Modifier.weight(1f),
            transitionSpec = { fadeIn(smoothTween(180)) togetherWith fadeOut(smoothTween(120)) },
            label = "searchSwap"
        ) { open ->
            if (open) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(
                        query = query,
                        onQueryChange = onQueryChange,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onCloseSearch) {
                        Icon(Icons.Filled.Close, contentDescription = "Close search")
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(
                        targetState = title,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                        transitionSpec = { fadeIn(smoothTween(200)) togetherWith fadeOut(smoothTween(120)) },
                        label = "titleSwap"
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onSearchClick) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = onViewClick) {
                        Icon(Icons.Filled.Dashboard, contentDescription = "View")
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Search videos & folders") },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = modifier.focusRequester(focusRequester)
    )
}

@Composable
private fun EmptyText() {
    Text(
        text = "No videos found",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp)
    )
}

// ---------- View options bottom sheet ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewOptionsSheet(
    viewMode: ViewMode,
    onViewMode: (ViewMode) -> Unit,
    layout: LayoutMode,
    onLayout: (LayoutMode) -> Unit,
    sortKey: SortKey,
    onSort: (SortKey) -> Unit,
    ascending: Boolean,
    onAscending: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val style = LocalAppStyle.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = style.barAlpha)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            SheetHeading("View Mode")
            OptionRow(
                options = ViewMode.entries,
                perRow = 3,
                label = { it.label },
                isSelected = { it == viewMode },
                onSelect = onViewMode
            )

            SheetHeading("Layout")
            OptionRow(
                options = LayoutMode.entries,
                perRow = 2,
                label = { it.label },
                isSelected = { it == layout },
                onSelect = onLayout
            )

            SheetHeading("Sort")
            OptionRow(
                options = SortKey.entries,
                perRow = 3,
                label = { it.label },
                isSelected = { it == sortKey },
                onSelect = onSort
            )
            OptionRow(
                options = listOf(true, false),
                perRow = 2,
                label = { if (it) "Oldest" else "Newest" },
                isSelected = { it == ascending },
                onSelect = onAscending
            )
        }
    }
}

@Composable
private fun SheetHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
    )
}

@Composable
private fun <T> OptionRow(
    options: List<T>,
    perRow: Int,
    label: (T) -> String,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit
) {
    options.chunked(perRow).forEach { rowItems ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rowItems.forEach { option ->
                FilterChip(
                    selected = isSelected(option),
                    onClick = { onSelect(option) },
                    label = {
                        Text(
                            text = label(option),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(perRow - rowItems.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ---------- Data building and sorting ----------

private fun buildModel(
    videos: List<VideoItem>,
    playback: Map<String, PlaybackInfo>
): LibraryModel {
    val info: (VideoItem) -> PlaybackInfo = { playback[it.uri.toString()] ?: EmptyPlaybackInfo }
    var last: VideoItem? = null
    var lastMs = 0L
    for (v in videos) {
        val ms = info(v).lastPlayedMs
        if (ms > lastMs) {
            lastMs = ms
            last = v
        }
    }
    return LibraryModel(buildFolders(videos, info), last)
}

private fun buildEntryList(
    videos: List<VideoItem>,
    folders: List<FolderSummary>,
    info: (VideoItem) -> PlaybackInfo,
    viewMode: ViewMode,
    sortKey: SortKey,
    ascending: Boolean,
    query: String,
    openFolder: String?
): EntryList = EntryList(
    entries = buildEntries(videos, folders, info, viewMode, sortKey, ascending, query, openFolder),
    headersFullWidth = viewMode == ViewMode.FOLDERS && query.isBlank() && openFolder == null
)

private fun buildFolders(
    videos: List<VideoItem>,
    info: (VideoItem) -> PlaybackInfo
): List<FolderSummary> =
    videos.groupBy { it.folder }.map { (name, list) ->
        FolderSummary(
            name = name,
            count = list.size,
            totalBytes = list.sumOf { it.sizeBytes },
            totalDurationMs = list.sumOf { it.durationMs },
            newestDateSec = list.maxOf { it.dateAddedSec },
            maxHeight = list.maxOf { it.height },
            lastPlayedMs = list.maxOf { info(it).lastPlayedMs },
            // এক সেকেন্ড চালালেও "চালানো" ধরা হয়; তখন আর গোনা হবে না
            unplayedCount = list.count { item ->
                val p = info(item)
                !p.watched && p.lastPlayedMs == 0L
            }
        )
    }

private fun buildEntries(
    videos: List<VideoItem>,
    folders: List<FolderSummary>,
    info: (VideoItem) -> PlaybackInfo,
    viewMode: ViewMode,
    sortKey: SortKey,
    ascending: Boolean,
    query: String,
    openFolder: String?
): List<Entry> = buildList<Entry> {
    val q = query.trim()

    // সার্চ চললে: মিলে যাওয়া ফোল্ডার ও ভিডিও
    if (q.isNotEmpty()) {
        sortFolders(folders.filter { it.name.contains(q, ignoreCase = true) }, sortKey, ascending)
            .forEach { add(Entry.FolderEntry(it)) }
        sortVideos(videos.filter { it.name.contains(q, ignoreCase = true) }, sortKey, ascending, info)
            .forEach { add(Entry.VideoEntry(it)) }
        return@buildList
    }

    // কোনো ফোল্ডারের ভিতরে থাকলে: শুধু সেই ফোল্ডারের ভিডিও
    if (openFolder != null) {
        sortVideos(videos.filter { it.folder == openFolder }, sortKey, ascending, info)
            .forEach { add(Entry.VideoEntry(it)) }
        return@buildList
    }

    when (viewMode) {
        ViewMode.ALL_FOLDERS -> sortFolders(folders, sortKey, ascending)
            .forEach { add(Entry.FolderEntry(it)) }

        ViewMode.FILES -> sortVideos(videos, sortKey, ascending, info)
            .forEach { add(Entry.VideoEntry(it)) }

        ViewMode.FOLDERS -> {
          val byFolder = videos.groupBy { it.folder }
          sortFolders(folders, sortKey, ascending).forEach { folder ->
            add(Entry.FolderEntry(folder))
            sortVideos(byFolder[folder.name].orEmpty(), sortKey, ascending, info)
                .forEach { add(Entry.VideoEntry(it)) }
          }
        }
    }
}

private fun sortVideos(
    list: List<VideoItem>,
    key: SortKey,
    ascending: Boolean,
    info: (VideoItem) -> PlaybackInfo
): List<VideoItem> {
    val sorted = when (key) {
        SortKey.TITLE -> list.sortedBy { it.name.lowercase() }
        SortKey.DATE -> list.sortedBy { it.dateAddedSec }
        SortKey.PLAYED -> list.sortedBy { info(it).lastPlayedMs }
        SortKey.STATUS -> list.sortedBy { info(it).status.ordinal }
        SortKey.LENGTH -> list.sortedBy { it.durationMs }
        SortKey.SIZE -> list.sortedBy { it.sizeBytes }
        SortKey.RESOLUTION -> list.sortedBy { it.height }
    }
    return if (ascending) sorted else sorted.reversed()
}

private fun sortFolders(
    list: List<FolderSummary>,
    key: SortKey,
    ascending: Boolean
): List<FolderSummary> {
    val sorted = when (key) {
        SortKey.TITLE, SortKey.STATUS -> list.sortedBy { it.name.lowercase() }
        SortKey.DATE -> list.sortedBy { it.newestDateSec }
        SortKey.PLAYED -> list.sortedBy { it.lastPlayedMs }
        SortKey.LENGTH -> list.sortedBy { it.totalDurationMs }
        SortKey.SIZE -> list.sortedBy { it.totalBytes }
        SortKey.RESOLUTION -> list.sortedBy { it.maxHeight }
    }
    return if (ascending) sorted else sorted.reversed()
}
