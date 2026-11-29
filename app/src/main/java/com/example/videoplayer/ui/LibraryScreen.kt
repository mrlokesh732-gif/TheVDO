package com.example.videoplayer.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.unit.dp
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

/** তালিকার প্রতিটি সারি: হয় ফোল্ডার, নয়তো ভিডিও। */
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
    onOpenVideo: (VideoItem) -> Unit,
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

    // Back চাপলে: আগে সার্চ বন্ধ, তারপর ফোল্ডার থেকে বের হওয়া
    BackHandler(enabled = openFolder != null) { openFolder = null }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        query = ""
    }

    val info: (VideoItem) -> PlaybackInfo = { item ->
        playback[item.uri.toString()] ?: PlaybackInfo(0L, false, 0L)
    }

    val folders = remember(videos, playback) { buildFolders(videos, info) }
    val entries = remember(videos, folders, playback, viewMode, sortKey, ascending, query, openFolder) {
        buildEntries(videos, folders, info, viewMode, sortKey, ascending, query, openFolder)
    }

    // FOLDERS মোডে ফোল্ডারের নাম পুরো সারি জুড়ে হেডার হিসেবে দেখাবে
    val headersFullWidth = viewMode == ViewMode.FOLDERS && query.isBlank() && openFolder == null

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
    val inFolder = openFolder != null

    LaunchedEffect(openFolder) {
        if (openFolder != null) {
            folderListState.scrollToItem(0)
            folderGridState.scrollToItem(0)
        }
    }

    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        if (layout == LayoutMode.LIST) {
            LazyColumn(
                state = if (inFolder) folderListState else rootListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = headerPadding, bottom = 16.dp)
            ) {
                if (entries.isEmpty()) {
                    item { EmptyText() }
                }
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is Entry.FolderEntry -> FolderListItem(
                            folder = entry.folder,
                            onClick = { openFolder = entry.folder.name }
                        )
                        is Entry.VideoEntry -> VideoListItem(
                            item = entry.item,
                            info = info(entry.item),
                            onClick = { onOpenVideo(entry.item) }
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
                                    onClick = { openFolder = entry.folder.name }
                                )
                            } else {
                                FolderGridCard(
                                    folder = entry.folder,
                                    onClick = { openFolder = entry.folder.name }
                                )
                            }
                        }
                        is Entry.VideoEntry -> VideoGridCard(
                            item = entry.item,
                            info = info(entry.item),
                            onClick = { onOpenVideo(entry.item) }
                        )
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
        if (showBack) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        } else if (!searchOpen) {
            Spacer(Modifier.width(12.dp))
        }

        if (searchOpen) {
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onCloseSearch) {
                Icon(Icons.Filled.Close, contentDescription = "Close search")
            }
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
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

        ViewMode.FOLDERS -> sortFolders(folders, sortKey, ascending).forEach { folder ->
            add(Entry.FolderEntry(folder))
            sortVideos(videos.filter { it.folder == folder.name }, sortKey, ascending, info)
                .forEach { add(Entry.VideoEntry(it)) }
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
