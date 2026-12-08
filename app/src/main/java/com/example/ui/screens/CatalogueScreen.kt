package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.remote.BackendConnectionState
import com.example.data.remote.NetworkFailureKind
import com.example.domain.model.AuthSession
import com.example.domain.model.CatalogueSortOrder
import com.example.domain.model.SourcePlaylistFilter
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import com.example.ui.components.TalatioTopBar
import com.example.ui.components.VideoPosterCard
import com.example.ui.theme.TalatioColors
import com.example.ui.theme.talatioTvFocusable
import com.example.ui.viewmodel.CatalogueFilterState

@Composable
fun CatalogueScreen(
    videos: List<VideoItem>,
    filterState: CatalogueFilterState,
    session: AuthSession?,
    favoriteIds: Set<String>,
    watchProgressMap: Map<String, Long>,
    isSyncingPlaylists: Boolean,
    backendState: BackendConnectionState = BackendConnectionState(),
    onRetryBackend: () -> Unit = {},
    onOpenNetworkError: () -> Unit = {},
    onQueryChange: (String) -> Unit,
    onSourceSelect: (SourcePlaylistFilter) -> Unit,
    onRegionSelect: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onSortSelect: (CatalogueSortOrder) -> Unit,
    onSyncLiveM3u: () -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
    ) {
        TalatioTopBar(
            session = session,
            onSearchClick = {},
            onProfileClick = onOpenProfile
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = filterState.query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text("Rechercher un film, réalisateur, chaîne...")
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = TalatioColors.GoldPrimary
                        )
                    },
                    trailingIcon = {
                        if (filterState.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Effacer la recherche",
                                    tint = TalatioColors.TextMuted
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TalatioColors.GoldPrimary,
                        unfocusedBorderColor = TalatioColors.SurfaceBorder,
                        focusedContainerColor = TalatioColors.Surface,
                        unfocusedContainerColor = TalatioColors.Surface,
                        focusedTextColor = TalatioColors.TextPrimary,
                        unfocusedTextColor = TalatioColors.TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("catalogue_search_input")
                )

                Surface(
                    color = TalatioColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder)
                ) {
                    IconButton(
                        onClick = onSyncLiveM3u,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("catalogue_sync_m3u_button")
                    ) {
                        if (isSyncingPlaylists) {
                            CircularProgressIndicator(
                                color = TalatioColors.GoldPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Synchroniser les playlists M3U/M3U8",
                                tint = TalatioColors.GoldPrimary
                            )
                        }
                    }
                }
            }

            // 8 Source/Playlist Filter Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("catalogue_source_row")
            ) {
                items(SourcePlaylistFilter.entries) { source ->
                    val selected = filterState.sourceFilter == source
                    val chipLabel = if (source == SourcePlaylistFilter.FAVORITES && favoriteIds.isNotEmpty()) {
                        "${source.label} (${favoriteIds.size})"
                    } else {
                        source.label
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { onSourceSelect(source) },
                        leadingIcon = if (source == SourcePlaylistFilter.FAVORITES) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = TalatioColors.FavoriteStarYellow,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        },
                        label = { Text(chipLabel) },
                        colors = if (source == SourcePlaylistFilter.FAVORITES) {
                            talatioFilterChipColors(accent = TalatioColors.FavoriteStarYellow)
                        } else {
                            talatioFilterChipColors()
                        },
                        modifier = Modifier
                            .talatioTvFocusable(RoundedCornerShape(10.dp))
                            .testTag("filter_source_${source.key}")
                    )
                }
            }

            // 9 Regions (+ Monde entier)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TalatioConstants.REGIONS) { region ->
                    FilterChip(
                        selected = filterState.selectedRegion == region,
                        onClick = { onRegionSelect(region) },
                        label = { Text(region) },
                        colors = talatioFilterChipColors(accent = TalatioColors.RoyalBlueT),
                        modifier = Modifier.talatioTvFocusable(RoundedCornerShape(10.dp))
                    )
                }
            }

            // 10 Categories (+ Toutes)
            val categories = listOf("Toutes") + TalatioConstants.CATEGORIES
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = filterState.selectedCategory == cat,
                        onClick = { onCategorySelect(cat) },
                        label = { Text(cat) },
                        colors = talatioFilterChipColors(accent = TalatioColors.CrimsonX),
                        modifier = Modifier.talatioTvFocusable(RoundedCornerShape(10.dp))
                    )
                }
            }

            // Sort + Count bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${videos.size} programmes disponibles",
                    style = MaterialTheme.typography.labelMedium,
                    color = TalatioColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CatalogueSortOrder.entries.forEach { order ->
                        FilterChip(
                            selected = filterState.sortOrder == order,
                            onClick = { onSortSelect(order) },
                            label = { Text(order.label, style = MaterialTheme.typography.labelSmall) },
                            colors = talatioFilterChipColors()
                        )
                    }
                }
            }
        }

        if (videos.isEmpty()) {
            if (backendState.failureKind != NetworkFailureKind.NONE && !backendState.hasLocalCatalog) {
                NetworkErrorScreen(
                    backendState = backendState,
                    onRetry = onRetryBackend,
                    onUseOfflineFallback = null,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.MovieFilter,
                            contentDescription = null,
                            tint = TalatioColors.GoldPrimary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Aucun programme ne correspond aux filtres sélectionnés.",
                            style = MaterialTheme.typography.titleMedium,
                            color = TalatioColors.TextPrimary
                        )
                        if (backendState.failureKind != NetworkFailureKind.NONE) {
                            Spacer(modifier = Modifier.height(14.dp))
                            BackendOfflineFallbackCard(
                                backendState = backendState,
                                totalLocalItems = videos.size,
                                onRetry = onRetryBackend,
                                onOpenDetails = onOpenNetworkError
                            )
                        }
                    }
                }
            }
        } else {
            val pageSize = 40
            var visibleCount by remember(filterState) { mutableIntStateOf(pageSize) }
            val listState = rememberLazyListState()

            val displayedVideos = remember(videos, visibleCount) {
                videos.take(visibleCount.coerceAtMost(videos.size))
            }
            val hasMore = displayedVideos.size < videos.size

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = when {
                    maxWidth >= 900.dp -> 4
                    maxWidth >= 600.dp -> 3
                    else -> 2
                }
                val videoRows = remember(displayedVideos, columns) {
                    displayedVideos.chunked(columns)
                }

                val shouldLoadMore by remember(videoRows.size, hasMore) {
                    derivedStateOf {
                        if (!hasMore || videoRows.isEmpty()) return@derivedStateOf false
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        lastVisible >= (videoRows.lastIndex - 3).coerceAtLeast(0)
                    }
                }

                LaunchedEffect(shouldLoadMore, videos.size) {
                    if (shouldLoadMore && visibleCount < videos.size) {
                        visibleCount = (visibleCount + pageSize).coerceAtMost(videos.size)
                    }
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("catalogue_lazy_column")
                ) {
                    items(
                        items = videoRows,
                        key = { row -> row.firstOrNull()?.id ?: "" }
                    ) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { video ->
                                VideoPosterCard(
                                    video = video,
                                    isFavorite = video.id in favoriteIds,
                                    progressMs = watchProgressMap[video.id] ?: 0L,
                                    onClick = { onVideoClick(video) },
                                    onToggleFavorite = { onToggleFavorite(video.id) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat((columns - rowItems.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    if (hasMore) {
                        item(key = "catalogue_load_more") {
                            val remaining = videos.size - displayedVideos.size
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        visibleCount = (visibleCount + pageSize).coerceAtMost(videos.size)
                                    },
                                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.6f)),
                                    modifier = Modifier.testTag("catalogue_load_more_button")
                                ) {
                                    Text(
                                        text = "Charger plus ($remaining restants)",
                                        color = TalatioColors.GoldPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun talatioFilterChipColors(
    accent: androidx.compose.ui.graphics.Color = TalatioColors.GoldPrimary
) = FilterChipDefaults.filterChipColors(
    containerColor = TalatioColors.Surface,
    labelColor = TalatioColors.TextMuted,
    selectedContainerColor = accent.copy(alpha = 0.2f),
    selectedLabelColor = TalatioColors.TextPrimary
)
