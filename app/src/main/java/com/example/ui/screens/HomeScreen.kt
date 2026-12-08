package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.BackendConnectionState
import com.example.data.remote.NetworkFailureKind
import com.example.domain.model.AuthSession
import com.example.domain.model.SourcePlaylistFilter
import com.example.domain.model.VideoItem
import com.example.ui.components.DynamicPosterArtwork
import com.example.ui.components.TalatioTopBar
import com.example.ui.components.VideoHorizontalRail
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors
import com.example.ui.theme.talatioTvFocusable
import com.example.ui.viewmodel.HomeRailsUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: HomeRailsUiState,
    session: AuthSession?,
    favoriteIds: Set<String>,
    watchProgressMap: Map<String, Long>,
    isActivatingStreams: Boolean,
    bannerMessage: String?,
    backendState: BackendConnectionState = BackendConnectionState(),
    onRetryBackend: () -> Unit = {},
    onOpenNetworkError: () -> Unit = {},
    onActivateAllStreams: () -> Unit,
    onDismissBanner: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenCatalogueSource: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uiState.totalCatalogCount == 0 &&
        backendState.failureKind != NetworkFailureKind.NONE &&
        !backendState.isChecking
    ) {
        NetworkErrorScreen(
            backendState = backendState,
            onRetry = onRetryBackend,
            onUseOfflineFallback = null,
            modifier = modifier
        )
        return
    }

    val isSubscriptionActive = session?.user?.subscriptionActive == true || session?.user?.isAdmin == true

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

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("home_lazy_column"),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (bannerMessage != null) {
                item(key = "home_status_banner") {
                    Surface(
                        color = TalatioColors.SuccessSubtle,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TalatioColors.Success.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = bannerMessage,
                                color = TalatioColors.TextPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = onDismissBanner,
                                border = BorderStroke(1.dp, TalatioColors.Success.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                            ) {
                                Text("OK", color = TalatioColors.Success)
                            }
                        }
                    }
                }
            }

            // Immersive Cinema Hero Card
            item(key = "hero_section") {
                val hero = uiState.heroVideo
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, TalatioColors.SurfaceBorder, RoundedCornerShape(22.dp))
                        .background(TalatioColors.Surface)
                ) {
                    if (hero != null) {
                        DynamicPosterArtwork(
                            video = hero,
                            modifier = Modifier
                                .matchParentSize()
                        )
                    }

                    // Deep #06070A cinematic gradient overlay
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        TalatioColors.Background.copy(alpha = 0.52f),
                                        TalatioColors.Background.copy(alpha = 0.85f),
                                        TalatioColors.Background.copy(alpha = 0.98f)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Top Row: Badges + Official Logo Medallion
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            FlowRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HeroChipBadge(
                                    text = "Cinémathèque Open Source",
                                    accent = TalatioColors.GoldPrimary
                                )
                                HeroChipBadge(
                                    text = "${uiState.vodCount} VOD + ${uiState.liveCount} Chaînes 24/7",
                                    accent = TalatioColors.RoyalBlueT
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Official Logo Medallion (logo_talatio_official.png)
                            Surface(
                                shape = CircleShape,
                                color = TalatioColors.Background,
                                border = BorderStroke(1.5.dp, TalatioColors.GoldPrimary.copy(alpha = 0.7f)),
                                modifier = Modifier.size(64.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.logo_talatio_official),
                                    contentDescription = "Médaillon officiel TALATIO FILM",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }

                        Text(
                            text = hero?.title ?: "TALATIO FILM",
                            fontFamily = CinzelDisplayFont,
                            style = MaterialTheme.typography.displayMedium,
                            color = TalatioColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = hero?.description
                                ?: "Plateforme indépendante de cinéma restauré et bouquets TV en direct.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TalatioColors.TextMuted,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (hero != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Public,
                                        contentDescription = null,
                                        tint = TalatioColors.GoldPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = hero.originRegion,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TalatioColors.TextPrimary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = TalatioColors.GoldPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${hero.formattedDuration} • ${hero.releaseYear}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TalatioColors.TextPrimary
                                    )
                                }
                            }
                        }

                        // Action Buttons: Launch Film + UNIQUE 1-click activator (or emerald badge when active)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (hero != null) {
                                Button(
                                    onClick = { onPlayVideo(hero) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TalatioColors.GoldPrimary,
                                        contentColor = TalatioColors.Background
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .talatioTvFocusable(RoundedCornerShape(12.dp))
                                        .testTag("hero_launch_film_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Lancer le film",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (!isSubscriptionActive) {
                                Button(
                                    onClick = onActivateAllStreams,
                                    enabled = !isActivatingStreams,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TalatioColors.CrimsonX,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .talatioTvFocusable(RoundedCornerShape(12.dp))
                                        .testTag("hero_activate_all_streams_button")
                                ) {
                                    if (isActivatingStreams) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Bolt,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Activer tous les flux en 1 clic",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            } else {
                                Surface(
                                    color = TalatioColors.SuccessSubtle,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, TalatioColors.Success.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("hero_all_streams_active_badge")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = TalatioColors.Success,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Tous les flux sont activés",
                                            color = TalatioColors.Success,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (backendState.failureKind != NetworkFailureKind.NONE && !backendState.isReachable) {
                item(key = "backend_error_card") {
                    BackendOfflineFallbackCard(
                        backendState = backendState,
                        totalLocalItems = uiState.totalCatalogCount,
                        onRetry = onRetryBackend,
                        onOpenDetails = onOpenNetworkError,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (uiState.favoriteChannelsRow.isNotEmpty()) {
                item(key = "rail_favorites") {
                    VideoHorizontalRail(
                        title = stringResource(id = com.example.R.string.favorites_home_rail_title),
                        badge = "★ ${uiState.favoriteChannelsRow.size}",
                        videos = uiState.favoriteChannelsRow,
                        favoriteIds = favoriteIds,
                        watchProgressMap = watchProgressMap,
                        onVideoClick = onPlayVideo,
                        onToggleFavorite = onToggleFavorite,
                        onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.FAVORITES.key) }
                    )
                }
            }

            // 1. Nouveau · Bouquet Pluto TV France (149 chaînes)
            item(key = "rail_pluto_fr") {
                VideoHorizontalRail(
                    title = "Bouquet Pluto TV France (149 chaînes)",
                    badge = "NOUVEAU",
                    videos = uiState.plutoFrRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.PLUTO_TV_FR.key) }
                )
            }

            // 2. Nouveau · Chaînes Cinéma Internationales (IPTV-Org Movies)
            item(key = "rail_iptv_movies") {
                VideoHorizontalRail(
                    title = "Chaînes Cinéma Internationales",
                    badge = "NOUVEAU",
                    videos = uiState.iptvMoviesRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.IPTV_ORG_MOVIES.key) }
                )
            }

            // 3. Bouquet TV Français en Direct (streams/fr.m3u)
            item(key = "rail_streams_fr") {
                VideoHorizontalRail(
                    title = "Bouquet TV Français en Direct",
                    badge = "TNT FR",
                    videos = uiState.streamsFrRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.STREAMS_FR.key) }
                )
            }

            // 4. Bouquet International Free-TV IPTV (Monde 24/7)
            item(key = "rail_free_tv") {
                VideoHorizontalRail(
                    title = "Bouquet International Free-TV IPTV",
                    badge = "MONDE 24/7",
                    videos = uiState.freeTvRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.FREE_TV_IPTV.key) }
                )
            }

            // 4b. Bouquet Free-TV Cinéma (playlist_zz_movies.m3u8)
            item(key = "rail_free_tv_movies") {
                VideoHorizontalRail(
                    title = "Bouquet Free-TV Cinéma",
                    badge = "MOVIES M3U8",
                    videos = uiState.freeTvMoviesRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.FREE_TV_MOVIES.key) }
                )
            }

            // 5. Grands Films Intégraux Open Cinema
            item(key = "rail_vod_open") {
                VideoHorizontalRail(
                    title = "Grands Films Intégraux Open Cinema",
                    badge = "VOD HD",
                    videos = uiState.openCinemaVodRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.VOD_FILMS.key) }
                )
            }

            // 6. Thriller, Espionnage & Film Noir
            item(key = "rail_thriller") {
                VideoHorizontalRail(
                    title = "Thriller, Espionnage & Film Noir",
                    videos = uiState.thrillerNoirRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite,
                    onSeeAllClick = { onOpenCatalogueSource(SourcePlaylistFilter.ALL.key) }
                )
            }

            // 7. Action, Arts Martiaux & Western
            item(key = "rail_action_western") {
                VideoHorizontalRail(
                    title = "Action, Arts Martiaux & Western",
                    videos = uiState.actionWesternRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite
                )
            }

            // 8. Science-Fiction, Horreur & Fantastique
            item(key = "rail_scifi_horror") {
                VideoHorizontalRail(
                    title = "Science-Fiction, Horreur & Fantastique",
                    videos = uiState.sciFiHorrorRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite
                )
            }

            // 9. Animation & Open Movies
            item(key = "rail_animation") {
                VideoHorizontalRail(
                    title = "Animation & Open Movies",
                    videos = uiState.animationOpenRow,
                    favoriteIds = favoriteIds,
                    watchProgressMap = watchProgressMap,
                    onVideoClick = onPlayVideo,
                    onToggleFavorite = onToggleFavorite
                )
            }
        }

        Surface(
            color = TalatioColors.Surface.copy(alpha = 0.96f),
            border = BorderStroke(0.5.dp, TalatioColors.SurfaceBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_fixed_credits_bar")
        ) {
            Text(
                text = stringResource(id = R.string.home_credits_mention),
                style = MaterialTheme.typography.labelSmall,
                color = TalatioColors.GoldPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun HeroChipBadge(
    text: String,
    accent: Color
) {
    Surface(
        color = TalatioColors.Background.copy(alpha = 0.78f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
