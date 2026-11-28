package com.verve.browser.presentation.history

import android.content.ClipData
import android.content.Context
import android.text.format.DateUtils
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Arrow_back
import com.composables.icons.materialsymbols.rounded.Calendar_month
import com.composables.icons.materialsymbols.rounded.Check
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Date_range
import com.composables.icons.materialsymbols.rounded.Delete
import com.composables.icons.materialsymbols.rounded.Delete_sweep
import com.composables.icons.materialsymbols.rounded.Filter_list
import com.composables.icons.materialsymbols.rounded.History
import com.composables.icons.materialsymbols.rounded.Link
import com.composables.icons.materialsymbols.rounded.More_vert
import com.composables.icons.materialsymbols.rounded.Open_in_new
import com.composables.icons.materialsymbols.rounded.Public
import com.composables.icons.materialsymbols.rounded.Search
import com.composables.icons.materialsymbols.rounded.Today
import com.verve.browser.data.local.BrowsingHistoryStorage
import com.verve.browser.data.local.HistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private object HistorySymbols {
    val ArrowBack: ImageVector get() = MaterialSymbols.Rounded.Arrow_back
    val CalendarMonth: ImageVector get() = MaterialSymbols.Rounded.Calendar_month
    val Check: ImageVector get() = MaterialSymbols.Rounded.Check
    val Close: ImageVector get() = MaterialSymbols.Rounded.Close
    val DateRange: ImageVector get() = MaterialSymbols.Rounded.Date_range
    val Delete: ImageVector get() = MaterialSymbols.Rounded.Delete
    val DeleteSweep: ImageVector get() = MaterialSymbols.Rounded.Delete_sweep
    val FilterList: ImageVector get() = MaterialSymbols.Rounded.Filter_list
    val History: ImageVector get() = MaterialSymbols.Rounded.History
    val Link: ImageVector get() = MaterialSymbols.Rounded.Link
    val MoreVert: ImageVector get() = MaterialSymbols.Rounded.More_vert
    val OpenInNew: ImageVector get() = MaterialSymbols.Rounded.Open_in_new
    val Public: ImageVector get() = MaterialSymbols.Rounded.Public
    val Search: ImageVector get() = MaterialSymbols.Rounded.Search
    val Today: ImageVector get() = MaterialSymbols.Rounded.Today
}

enum class HistoryViewFilter(val label: String) {
    ALL("All history"),
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_7_DAYS("Last 7 days")
}

enum class BrowsingDataTimeRange(
    val label: String,
    val durationMillis: Long?
) {
    LAST_HOUR("Last hour", 60L * 60L * 1000L),
    LAST_24_HOURS("Last 24 hours", 24L * 60L * 60L * 1000L),
    LAST_7_DAYS("Last 7 days", 7L * 24L * 60L * 60L * 1000L),
    ALL_TIME("All time", null)
}

private data class HistoryDateGroup(
    val title: String,
    val items: List<HistoryEntry>
)

@Composable
fun HistoryRoute(
    onNavigateBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenUrlInNewTab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    BrowsingHistoryStorage.initialize(context)
    val entries by BrowsingHistoryStorage.entries.collectAsState()

    HistoryScreen(
        entries = entries,
        onNavigateBack = onNavigateBack,
        onOpenUrl = onOpenUrl,
        onOpenUrlInNewTab = onOpenUrlInNewTab,
        onDeleteEntry = { entry ->
            BrowsingHistoryStorage.deleteEntry(entry.id)
        },
        onDeleteBrowsingData = { timeRange, clearHistory, clearCookies, clearCache ->
            performDeleteBrowsingData(
                context = context,
                currentEntries = entries,
                timeRange = timeRange,
                clearHistory = clearHistory,
                clearCookies = clearCookies,
                clearCache = clearCache
            )
            Toast.makeText(
                context,
                "Browsing data deleted",
                Toast.LENGTH_SHORT
            ).show()
        },
        modifier = modifier
    )
}

private fun performDeleteBrowsingData(
    context: Context,
    currentEntries: List<HistoryEntry>,
    timeRange: BrowsingDataTimeRange,
    clearHistory: Boolean,
    clearCookies: Boolean,
    clearCache: Boolean
) {
    if (clearHistory) {
        val windowMillis = timeRange.durationMillis
        if (windowMillis == null) {
            BrowsingHistoryStorage.clearAll()
        } else {
            val cutoff = System.currentTimeMillis() - windowMillis
            currentEntries
                .filter { it.visitedAtMillis >= cutoff }
                .forEach { BrowsingHistoryStorage.deleteEntry(it.id) }
        }
    }

    if (clearCookies) {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    if (clearCache) {
        runCatching {
            WebView(context.applicationContext).apply {
                clearCache(true)
                clearFormData()
                destroy()
            }
            @Suppress("DEPRECATION")
            WebViewDatabase.getInstance(context.applicationContext).clearFormData()
            WebViewDatabase.getInstance(context.applicationContext).clearHttpAuthUsernamePassword()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>,
    onNavigateBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenUrlInNewTab: (String) -> Unit,
    onDeleteEntry: (HistoryEntry) -> Unit,
    onDeleteBrowsingData: (
        timeRange: BrowsingDataTimeRange,
        clearHistory: Boolean,
        clearCookies: Boolean,
        clearCache: Boolean
    ) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(HistoryViewFilter.ALL) }
    var isDeleteDataSheetOpen by remember { mutableStateOf(false) }

    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val opaqueBackground = MaterialTheme.colorScheme.background.copy(alpha = 1f)
    val bottomNavInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)

    BackHandler {
        when {
            isSearchActive -> {
                searchQuery = ""
                isSearchActive = false
            }
            selectedFilter != HistoryViewFilter.ALL -> {
                selectedFilter = HistoryViewFilter.ALL
            }
            else -> onNavigateBack()
        }
    }

    val filteredEntries = remember(entries, searchQuery, selectedFilter) {
        val now = System.currentTimeMillis()
        entries.filter { entry ->
            val matchesFilter = when (selectedFilter) {
                HistoryViewFilter.ALL -> true
                HistoryViewFilter.TODAY -> DateUtils.isToday(entry.visitedAtMillis)
                HistoryViewFilter.YESTERDAY -> DateUtils.isToday(entry.visitedAtMillis + DateUtils.DAY_IN_MILLIS)
                HistoryViewFilter.LAST_7_DAYS -> entry.visitedAtMillis >= (now - 7L * DateUtils.DAY_IN_MILLIS)
            }
            val matchesQuery = searchQuery.isBlank() ||
                    entry.title.contains(searchQuery, ignoreCase = true) ||
                    entry.url.contains(searchQuery, ignoreCase = true)

            matchesFilter && matchesQuery
        }
    }

    val groupedHistory = remember(filteredEntries) {
        filteredEntries
            .groupBy { entry -> formatHistoryDateGroup(entry.visitedAtMillis) }
            .map { (title, items) -> HistoryDateGroup(title = title, items = items) }
    }

    if (isDeleteDataSheetOpen) {
        DeleteBrowsingDataSheet(
            onDismissRequest = { isDeleteDataSheetOpen = false },
            onConfirmDelete = { range, history, cookies, cache ->
                isDeleteDataSheetOpen = false
                onDeleteBrowsingData(range, history, cookies, cache)
            }
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = opaqueBackground
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = opaqueBackground,
                topBar = {
                    HistoryTopBar(
                        isSearchActive = isSearchActive,
                        searchQuery = searchQuery,
                        selectedFilter = selectedFilter,
                        onNavigateBack = onNavigateBack,
                        onSearchActiveChange = { isSearchActive = it },
                        onSearchQueryChange = { searchQuery = it },
                        onFilterSelected = { filter ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedFilter = filter
                        }
                    )
                }
            ) { innerPadding ->
                if (groupedHistory.isEmpty()) {
                    EmptyHistoryState(
                        hasSearchQuery = searchQuery.isNotBlank(),
                        selectedFilter = selectedFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(bottom = 96.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 116.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        items(
                            items = groupedHistory,
                            key = { it.title }
                        ) { group ->
                            HistoryGroupSection(
                                group = group,
                                onItemClick = { onOpenUrl(it.url) },
                                onOpenInNewTab = { onOpenUrlInNewTab(it.url) },
                                onCopyLink = { entry ->
                                    coroutineScope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(ClipData.newPlainText("url", entry.url))
                                        )
                                    }
                                },
                                onDeleteItem = onDeleteEntry
                            )
                        }
                    }
                }
            }

            // Floating Pill Toolbar: "Delete browsing data"
            AnimatedVisibility(
                visible = !isSearchActive,
                enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 2 } +
                        scaleIn(initialScale = 0.94f, animationSpec = tween(220)),
                exit = fadeOut(tween(140)) +
                        slideOutVertically(tween(160)) { it / 2 } +
                        scaleOut(targetScale = 0.94f, animationSpec = tween(140)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(bottomNavInsets)
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                DeleteBrowsingDataFloatingToolbar(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isDeleteDataSheetOpen = true
                    }
                )
            }
        }
    }
}

@Composable
private fun DeleteBrowsingDataFloatingToolbar(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = modifier.height(72.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = HistorySymbols.DeleteSweep,
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = "Delete browsing data",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeleteBrowsingDataSheet(
    onDismissRequest: () -> Unit,
    onConfirmDelete: (
        timeRange: BrowsingDataTimeRange,
        clearHistory: Boolean,
        clearCookies: Boolean,
        clearCache: Boolean
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedRange by remember { mutableStateOf(BrowsingDataTimeRange.ALL_TIME) }
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(true) }
    var clearCache by remember { mutableStateOf(true) }

    val hasAnySelection = clearHistory || clearCookies || clearCache

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Delete browsing data",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            // Time range selector pills
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Time range",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrowsingDataTimeRange.entries.forEach { range ->
                        val isSelected = selectedRange == range
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedRange = range },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = HistorySymbols.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                Text(
                                    text = range.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Segmented checklist options
            val itemColors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                DeleteDataOptionRow(
                    title = "Browsing history",
                    subtitle = "Clears visited pages and autocomplete entries",
                    checked = clearHistory,
                    index = 0,
                    count = 3,
                    colors = itemColors,
                    onToggle = { clearHistory = !clearHistory }
                )
                DeleteDataOptionRow(
                    title = "Cookies & site data",
                    subtitle = "Signs you out of most websites",
                    checked = clearCookies,
                    index = 1,
                    count = 3,
                    colors = itemColors,
                    onToggle = { clearCookies = !clearCookies }
                )
                DeleteDataOptionRow(
                    title = "Cached images & files",
                    subtitle = "Frees up storage; pages may load slightly slower next visit",
                    checked = clearCache,
                    index = 2,
                    count = 3,
                    colors = itemColors,
                    onToggle = { clearCache = !clearCache }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = onDismissRequest,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        onConfirmDelete(selectedRange, clearHistory, clearCookies, clearCache)
                    },
                    enabled = hasAnySelection,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                ) {
                    Text(
                        text = "Delete data",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeleteDataOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    index: Int,
    count: Int,
    colors: ListItemColors,
    onToggle: () -> Unit
) {
    SegmentedListItem(
        onClick = onToggle,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = colors,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = Modifier.fillMaxWidth(),
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Checkbox(
                checked = checked,
                onCheckedChange = null
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryTopBar(
    isSearchActive: Boolean,
    searchQuery: String,
    selectedFilter: HistoryViewFilter,
    onNavigateBack: () -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterSelected: (HistoryViewFilter) -> Unit
) {
    var isFilterMenuExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            searchFocusRequester.requestFocus()
        }
    }

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background.copy(alpha = 1f),
            scrolledContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 1f),
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onBackground
        ),
        navigationIcon = {
            IconButton(
                onClick = {
                    if (isSearchActive) {
                        onSearchQueryChange("")
                        onSearchActiveChange(false)
                    } else {
                        onNavigateBack()
                    }
                }
            ) {
                Icon(
                    imageVector = HistorySymbols.ArrowBack,
                    contentDescription = if (isSearchActive) "Close search" else "Navigate back"
                )
            }
        },
        title = {
            if (isSearchActive) {
                TextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = "Search history",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester)
                )
            } else {
                Column {
                    Text(
                        text = "History",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Medium
                        )
                    )
                    if (selectedFilter != HistoryViewFilter.ALL) {
                        Text(
                            text = selectedFilter.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        actions = {
            if (isSearchActive) {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = HistorySymbols.Close,
                            contentDescription = "Clear search query"
                        )
                    }
                }
            } else {
                IconButton(onClick = { onSearchActiveChange(true) }) {
                    Icon(
                        imageVector = HistorySymbols.Search,
                        contentDescription = "Search history"
                    )
                }

                Box {
                    IconButton(onClick = { isFilterMenuExpanded = true }) {
                        Icon(
                            imageVector = HistorySymbols.FilterList,
                            contentDescription = "Filter history",
                            tint = if (selectedFilter != HistoryViewFilter.ALL) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            }
                        )
                    }

                    ExpressiveHistoryFilterMenu(
                        expanded = isFilterMenuExpanded,
                        selectedFilter = selectedFilter,
                        onDismissRequest = { isFilterMenuExpanded = false },
                        onFilterSelected = { filter ->
                            isFilterMenuExpanded = false
                            onFilterSelected(filter)
                        }
                    )
                }
            }
        }
    )
}

@Composable
private fun ExpressiveHistoryFilterMenu(
    expanded: Boolean,
    selectedFilter: HistoryViewFilter,
    onDismissRequest: () -> Unit,
    onFilterSelected: (HistoryViewFilter) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = DpOffset(x = (-8).dp, y = 4.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.Transparent,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 200.dp, max = 248.dp)
                .padding(horizontal = 4.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                HistoryViewFilter.entries.forEach { filter ->
                    ExpressiveFilterMenuRow(
                        label = filter.label,
                        selected = selectedFilter == filter,
                        onClick = { onFilterSelected(filter) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveFilterMenuRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val rowShape = RoundedCornerShape(18.dp)
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.onTertiary
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(rowShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selected) {
            Icon(
                imageVector = HistorySymbols.Check,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryGroupSection(
    group: HistoryDateGroup,
    onItemClick: (HistoryEntry) -> Unit,
    onOpenInNewTab: (HistoryEntry) -> Unit,
    onCopyLink: (HistoryEntry) -> Unit,
    onDeleteItem: (HistoryEntry) -> Unit
) {
    val itemColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = group.title,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            ),
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            group.items.forEachIndexed { index, entry ->
                HistorySegmentedRow(
                    entry = entry,
                    index = index,
                    count = group.items.size,
                    colors = itemColors,
                    onClick = { onItemClick(entry) },
                    onOpenInNewTabClick = { onOpenInNewTab(entry) },
                    onCopyLinkClick = { onCopyLink(entry) },
                    onDeleteClick = { onDeleteItem(entry) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistorySegmentedRow(
    entry: HistoryEntry,
    index: Int,
    count: Int,
    colors: ListItemColors,
    onClick: () -> Unit,
    onOpenInNewTabClick: () -> Unit,
    onCopyLinkClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    val displayTitle = entry.title.ifBlank { extractHost(entry.url) }
    val displaySubtitle = remember(entry.url, entry.visitedAtMillis) {
        val host = extractHost(entry.url)
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(entry.visitedAtMillis))
        "$host · $time"
    }

    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = colors,
        contentPadding = PaddingValues(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        modifier = Modifier.fillMaxWidth(),
        leadingContent = {
            Icon(
                imageVector = HistorySymbols.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        },
        content = {
            Text(
                text = displayTitle,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = displaySubtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { isMenuOpen = true }) {
                    Icon(
                        imageVector = HistorySymbols.MoreVert,
                        contentDescription = "History options for $displayTitle",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = isMenuOpen,
                    onDismissRequest = { isMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Open in new tab") },
                        leadingIcon = {
                            Icon(HistorySymbols.OpenInNew, contentDescription = null)
                        },
                        onClick = {
                            isMenuOpen = false
                            onOpenInNewTabClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy link") },
                        leadingIcon = {
                            Icon(HistorySymbols.Link, contentDescription = null)
                        },
                        onClick = {
                            isMenuOpen = false
                            onCopyLinkClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = {
                            Icon(HistorySymbols.Delete, contentDescription = null)
                        },
                        onClick = {
                            isMenuOpen = false
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    )
}

@Composable
private fun EmptyHistoryState(
    hasSearchQuery: Boolean,
    selectedFilter: HistoryViewFilter,
    modifier: Modifier = Modifier
) {
    val title = when {
        hasSearchQuery -> "No matching history"
        selectedFilter != HistoryViewFilter.ALL -> "No history for ${selectedFilter.label.lowercase()}"
        else -> "No browsing history yet"
    }
    val subtitle = when {
        hasSearchQuery -> "Try searching with a different page title or website."
        selectedFilter != HistoryViewFilter.ALL -> "Switch the filter back to All history to view older visits."
        else -> "Pages you visit in regular tabs will appear here."
    }

    Box(
        modifier = modifier.padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = HistorySymbols.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private fun formatHistoryDateGroup(timestampMillis: Long): String {
    return when {
        DateUtils.isToday(timestampMillis) -> "Today"
        DateUtils.isToday(timestampMillis + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
        else -> SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date(timestampMillis))
    }
}

private fun extractHost(url: String): String {
    return runCatching { url.toUri().host.orEmpty() }
        .getOrDefault("")
        .removePrefix("www.")
        .ifBlank { url }
}