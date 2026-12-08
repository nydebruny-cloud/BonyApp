package com.example.ui.screens

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AuthSession
import com.example.domain.model.VideoItem
import com.example.ui.components.DynamicPosterArtwork
import com.example.ui.components.TalatioTopBar
import com.example.ui.theme.TalatioColors
import com.example.ui.theme.talatioTvFocusable

private enum class LiveBouquetTab(val label: String, val key: String) {
    TNT_FRANCE("TNT France", "streams_fr"),
    FAVORITES("Favoris", "favorites"),
    PLUTO_FR("Pluto TV FR", "plutotv_fr"),
    CINEMA_MONDE("Cinéma Monde", "iptv_movies"),
    FREE_TV_MOVIES("Free-TV Cinéma", "free_tv_movies"),
    INTERNATIONAL("International", "free_tv"),
    IPTV_NEWS("Actualités", "iptv_news"),
    IPTV_MUSIC("Musique", "iptv_music"),
    IPTV_KIDS("Enfants", "iptv_kids"),
    IPTV_DOCS("Documentaires", "iptv_docs"),
    IPTV_ENTERTAINMENT("Divertissement", "iptv_entertainment"),
    IPTV_GENERAL("Général", "iptv_general")
}

@Composable
fun LiveTvGuideScreen(
    allVideos: List<VideoItem>,
    session: AuthSession?,
    favoriteIds: Set<String> = emptySet(),
    channelReachability: Map<String, Boolean> = emptyMap(),
    onProbeVisibleChannels: (List<VideoItem>) -> Unit = {},
    onToggleFavorite: (String) -> Unit = {},
    onMoveFavoriteUp: (String) -> Unit = {},
    onPlayChannel: (VideoItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedBouquet by rememberSaveable { mutableStateOf(LiveBouquetTab.TNT_FRANCE) }
    val favoriteLiveCount = remember(allVideos, favoriteIds) {
        allVideos.count { it.published && it.isLiveStream && it.id in favoriteIds }
    }
    val bouquetChannels = remember(allVideos, selectedBouquet, favoriteIds) {
        if (selectedBouquet == LiveBouquetTab.FAVORITES) {
            val rankMap = favoriteIds.withIndex().associate { it.value to it.index }
            allVideos
                .filter { it.published && it.isLiveStream && it.id in favoriteIds }
                .sortedBy { rankMap[it.id] ?: Int.MAX_VALUE }
        } else {
            allVideos.filter { it.published && it.isLiveStream && it.sourcePlaylist == selectedBouquet.key }
        }
    }
    var manualPreviewChannelId by remember(selectedBouquet) {
        mutableStateOf<String?>(null)
    }
    val previewChannel = remember(bouquetChannels, manualPreviewChannelId) {
        bouquetChannels.firstOrNull { it.id == manualPreviewChannelId } ?: bouquetChannels.firstOrNull()
    }

    val pulseTransition = rememberInfiniteTransition(label = "live_pulse")
    val pulseColor by pulseTransition.animateColor(
        initialValue = TalatioColors.CrimsonX,
        targetValue = Color(0xFFEF4444).copy(alpha = 0.45f),
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "live_dot_color"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
    ) {
        TalatioTopBar(
            session = session,
            onSearchClick = onOpenSearch,
            onProfileClick = onOpenProfile
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = null,
                    tint = TalatioColors.GoldPrimary
                )
                Text(
                    text = "Guide TV & Zapping Direct",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TalatioColors.TextPrimary
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("live_bouquet_row")
            ) {
                items(LiveBouquetTab.entries) { tab ->
                    val isFavTab = tab == LiveBouquetTab.FAVORITES
                    val chipText = if (isFavTab) "${tab.label} ($favoriteLiveCount)" else tab.label
                    FilterChip(
                        selected = selectedBouquet == tab,
                        onClick = { selectedBouquet = tab },
                        leadingIcon = if (isFavTab) {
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
                        label = { Text(chipText) },
                        colors = if (isFavTab) {
                            FilterChipDefaults.filterChipColors(
                                containerColor = TalatioColors.Surface,
                                labelColor = TalatioColors.TextMuted,
                                selectedContainerColor = TalatioColors.FavoriteStarYellowSubtle,
                                selectedLabelColor = TalatioColors.FavoriteStarYellow
                            )
                        } else {
                            FilterChipDefaults.filterChipColors(
                                containerColor = TalatioColors.Surface,
                                labelColor = TalatioColors.TextMuted,
                                selectedContainerColor = TalatioColors.GoldSubtle,
                                selectedLabelColor = TalatioColors.GoldPrimary
                            )
                        },
                        modifier = Modifier
                            .talatioTvFocusable(RoundedCornerShape(10.dp))
                            .testTag("live_bouquet_${tab.key}")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val pageSize = 40
        var visibleCount by remember(selectedBouquet) { mutableIntStateOf(pageSize) }
        val channelListState = rememberLazyListState()
        val displayedChannels = remember(bouquetChannels, visibleCount) {
            bouquetChannels.take(visibleCount.coerceAtMost(bouquetChannels.size))
        }
        val hasMoreChannels = displayedChannels.size < bouquetChannels.size
        val shouldLoadMoreChannels by remember(displayedChannels.size, hasMoreChannels) {
            derivedStateOf {
                if (!hasMoreChannels || displayedChannels.isEmpty()) return@derivedStateOf false
                val lastVisible = channelListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (displayedChannels.lastIndex - 5).coerceAtLeast(0)
            }
        }
        LaunchedEffect(shouldLoadMoreChannels, bouquetChannels.size) {
            if (shouldLoadMoreChannels && visibleCount < bouquetChannels.size) {
                visibleCount = (visibleCount + pageSize).coerceAtMost(bouquetChannels.size)
            }
        }

        LaunchedEffect(channelListState.firstVisibleItemIndex, displayedChannels) {
            val visibleIndices = channelListState.layoutInfo.visibleItemsInfo.map { it.index }
            val visibleItems = visibleIndices.mapNotNull { idx -> displayedChannels.getOrNull(idx) }
                .ifEmpty { displayedChannels.take(4) }
            if (visibleItems.isNotEmpty()) {
                onProbeVisibleChannels(visibleItems)
            }
        }

        LazyColumn(
            state = channelListState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("live_channels_lazy_column")
        ) {
            previewChannel?.let { channel ->
                item(key = "live_preview_card") {
                    val isPreviewFavorite = channel.id in favoriteIds
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 176.dp)
                        ) {
                            DynamicPosterArtwork(
                                video = channel,
                                modifier = Modifier.matchParentSize()
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                TalatioColors.Background.copy(alpha = 0.95f),
                                                TalatioColors.Background.copy(alpha = 0.65f),
                                                TalatioColors.Background.copy(alpha = 0.25f)
                                            )
                                        )
                                    )
                            )

                            IconButton(
                                onClick = { onToggleFavorite(channel.id) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(TalatioColors.Background.copy(alpha = 0.7f))
                                    .testTag("live_preview_favorite_button")
                            ) {
                                Icon(
                                    imageVector = if (isPreviewFavorite) Icons.Filled.Star else Icons.Default.StarBorder,
                                    contentDescription = stringResource(
                                        if (isPreviewFavorite) R.string.favorites_remove_desc else R.string.favorites_add_desc
                                    ),
                                    tint = if (isPreviewFavorite) TalatioColors.FavoriteStarYellow else TalatioColors.TextPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = pulseColor,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(Color.White)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "EN DIRECT 24/7",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }

                                Column {
                                    Text(
                                        text = channel.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TalatioColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${channel.category} • ${channel.originRegion}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TalatioColors.TextMuted
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(
                                        onClick = { onPlayChannel(channel) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TalatioColors.GoldPrimary,
                                            contentColor = TalatioColors.Background
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("live_preview_play_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Regarder en direct", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (selectedBouquet == LiveBouquetTab.FAVORITES && bouquetChannels.isEmpty()) {
                item(key = "live_favorites_empty") {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, TalatioColors.FavoriteStarYellow.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                            .testTag("live_favorites_empty_state")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = TalatioColors.FavoriteStarYellow,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = stringResource(R.string.favorites_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TalatioColors.TextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.favorites_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TalatioColors.TextMuted,
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(
                                onClick = { selectedBouquet = LiveBouquetTab.TNT_FRANCE },
                                border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
                                modifier = Modifier.testTag("live_favorites_browse_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.favorites_browse_channels),
                                    color = TalatioColors.GoldPrimary
                                )
                            }
                        }
                    }
                }
            }

            itemsIndexed(displayedChannels, key = { _, ch -> ch.id }) { index, channel ->
                val isSelected = previewChannel?.id == channel.id
                val isChannelFavorite = channel.id in favoriteIds
                Surface(
                    color = if (isSelected) TalatioColors.SurfaceElevated else TalatioColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) TalatioColors.GoldPrimary else TalatioColors.SurfaceBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .talatioTvFocusable(RoundedCornerShape(14.dp))
                        .clickable {
                            if (isSelected) {
                                onPlayChannel(channel)
                            } else {
                                manualPreviewChannelId = channel.id
                            }
                        }
                        .testTag("live_channel_row_${channel.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selectedBouquet == LiveBouquetTab.FAVORITES) {
                            Surface(
                                color = TalatioColors.FavoriteStarYellowSubtle,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TalatioColors.FavoriteStarYellow.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "#${index + 1}",
                                    color = TalatioColors.FavoriteStarYellow,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(68.dp, 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            DynamicPosterArtwork(channel, Modifier.fillMaxSize())
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = channel.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TalatioColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val reachableStatus = channelReachability[channel.id]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (reachableStatus != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (reachableStatus) TalatioColors.Success else TalatioColors.CrimsonX
                                            )
                                    )
                                }
                                Text(
                                    text = "${channel.category} • ${channel.audioLanguage}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TalatioColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (selectedBouquet == LiveBouquetTab.FAVORITES && index > 0) {
                            IconButton(
                                onClick = { onMoveFavoriteUp(channel.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("live_favorite_move_up_${channel.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = stringResource(R.string.favorites_move_up_desc),
                                    tint = TalatioColors.GoldPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onToggleFavorite(channel.id) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("live_favorite_star_${channel.id}")
                        ) {
                            Icon(
                                imageVector = if (isChannelFavorite) Icons.Filled.Star else Icons.Default.StarBorder,
                                contentDescription = stringResource(
                                    if (isChannelFavorite) R.string.favorites_remove_desc else R.string.favorites_add_desc
                                ),
                                tint = if (isChannelFavorite) TalatioColors.FavoriteStarYellow else TalatioColors.TextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Button(
                            onClick = { onPlayChannel(channel) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TalatioColors.GoldSubtle,
                                contentColor = TalatioColors.GoldPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Lire ${channel.title}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (hasMoreChannels) {
                item(key = "live_load_more") {
                    val remaining = bouquetChannels.size - displayedChannels.size
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = {
                                visibleCount = (visibleCount + pageSize).coerceAtMost(bouquetChannels.size)
                            },
                            border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "Charger plus de chaînes ($remaining restantes)",
                                color = TalatioColors.GoldPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}
