package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.remote.ApiEndpointValidator
import com.example.di.NetworkModule
import com.example.domain.model.AuthSession
import com.example.domain.model.VideoItem
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors
import com.example.ui.theme.talatioTvFocusable
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * TopAppBar strictly starting at the top without any brown/amber banner above it.
 * Never displays the 1-click activation button (reserved exclusively for HomeScreen Hero).
 */
@Composable
fun TalatioTopBar(
    session: AuthSession?,
    onSearchClick: () -> Unit,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = TalatioColors.Background.copy(alpha = 0.94f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_talatio_xt_monogram),
                    contentDescription = "Monogramme TALATIO FILM",
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column {
                    Text(
                        text = "TALATIO",
                        fontFamily = CinzelDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 2.sp,
                        color = TalatioColors.GoldPrimary
                    )
                    Text(
                        text = "FILM • STREAMING",
                        fontSize = 9.sp,
                        letterSpacing = 2.4.sp,
                        color = TalatioColors.TextMuted
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (session?.user?.subscriptionActive == true) {
                    Surface(
                        color = TalatioColors.SuccessSubtle,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, TalatioColors.Success.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "ABONNÉ",
                            color = TalatioColors.Success,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onSearchClick,
                    modifier = Modifier
                        .size(48.dp)
                        .talatioTvFocusable(CircleShape)
                        .testTag("topbar_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Rechercher dans le catalogue",
                        tint = TalatioColors.TextPrimary
                    )
                }
                IconButton(
                    onClick = onProfileClick,
                    modifier = Modifier
                        .size(48.dp)
                        .talatioTvFocusable(CircleShape)
                        .testTag("topbar_profile_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = "Mon espace",
                        tint = if (session != null) TalatioColors.GoldPrimary else TalatioColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun VideoPosterCard(
    video: VideoItem,
    isFavorite: Boolean,
    progressMs: Long,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(14.dp)
    Surface(
        color = TalatioColors.Surface,
        shape = cardShape,
        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
        modifier = modifier
            .width(164.dp)
            .talatioTvFocusable(cardShape)
            .clickable(onClick = onClick)
            .testTag("video_card_${video.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(TalatioColors.SurfaceElevated)
            ) {
                DynamicPosterArtwork(
                    video = video,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-start badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    if (video.isLiveStream) {
                        Surface(
                            color = TalatioColors.CrimsonX,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "DIRECT",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Surface(
                            color = TalatioColors.Background.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, TalatioColors.GoldPrimary.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = video.releaseYear.toString(),
                                color = TalatioColors.GoldPrimary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Top-end yellow star favorite toggle with 48dp accessible hit area
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                        .testTag("favorite_star_${video.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(TalatioColors.Background.copy(alpha = 0.78f))
                            .border(
                                width = 1.dp,
                                color = if (isFavorite) TalatioColors.FavoriteStarYellow else TalatioColors.SurfaceBorder,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Default.StarBorder,
                            contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                            tint = if (isFavorite) TalatioColors.FavoriteStarYellow else TalatioColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Play badge bottom-right
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(TalatioColors.GoldPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = TalatioColors.Background,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (!video.isLiveStream && progressMs > 0L && video.durationSec > 0) {
                    val ratio = (progressMs.toFloat() / (video.durationSec * 1000f)).coerceIn(0.03f, 1f)
                    LinearProgressIndicator(
                        progress = { ratio },
                        color = TalatioColors.GoldPrimary,
                        trackColor = TalatioColors.SurfaceBorder,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }

            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TalatioColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${video.originRegion} • ${video.formattedDuration}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TalatioColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DynamicPosterArtwork(
    video: VideoItem,
    modifier: Modifier = Modifier
) {
    val resolvedPosterUrl = remember(video.thumbnailUrl) {
        val raw = video.thumbnailUrl.trim()
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            raw
        } else {
            ApiEndpointValidator.resolveMediaUrl(raw, NetworkModule.provideBaseUrl())
        }
    }
    if (resolvedPosterUrl.isNotBlank()) {
        val context = LocalContext.current
        var imageLoaded by remember(resolvedPosterUrl) { mutableStateOf(false) }
        val request = remember(context, resolvedPosterUrl) {
            ImageRequest.Builder(context)
                .data(resolvedPosterUrl)
                .size(320, 200)
                .allowRgb565(true)
                .crossfade(false)
                .build()
        }
        Box(modifier = modifier) {
            if (!imageLoaded) {
                GeneratedCinemaFallbackPoster(video, Modifier.fillMaxSize())
            }
            AsyncImage(
                model = request,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                onSuccess = { imageLoaded = true },
                onError = { imageLoaded = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        GeneratedCinemaFallbackPoster(video, modifier)
    }
}

@Composable
fun GeneratedCinemaFallbackPoster(
    video: VideoItem,
    modifier: Modifier = Modifier
) {
    val palettePair = remember(video.id) {
        when (kotlin.math.abs(video.id.hashCode()) % 4) {
            0 -> TalatioColors.CrimsonX.copy(alpha = 0.35f) to TalatioColors.SurfaceElevated
            1 -> TalatioColors.RoyalBlueT.copy(alpha = 0.38f) to TalatioColors.SurfaceElevated
            2 -> TalatioColors.GoldPrimary.copy(alpha = 0.28f) to TalatioColors.Surface
            else -> Color(0xFF334155) to TalatioColors.Background
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(palettePair.first, palettePair.second, TalatioColors.Background)
                )
            )
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (video.isLiveStream) Icons.Default.LiveTv else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = TalatioColors.GoldPrimary.copy(alpha = 0.8f),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = video.title,
                style = MaterialTheme.typography.labelMedium,
                color = TalatioColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun VideoHorizontalRail(
    title: String,
    badge: String? = null,
    videos: List<VideoItem>,
    favoriteIds: Set<String>,
    watchProgressMap: Map<String, Long>,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSeeAllClick: (() -> Unit)? = null
) {
    if (videos.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (badge != null) {
                    Surface(
                        color = TalatioColors.GoldSubtle,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badge,
                            color = TalatioColors.AmberSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TalatioColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onSeeAllClick != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSeeAllClick)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Voir tout",
                        style = MaterialTheme.typography.labelMedium,
                        color = TalatioColors.GoldPrimary
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = TalatioColors.GoldPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(videos, key = { it.id }) { video ->
                VideoPosterCard(
                    video = video,
                    isFavorite = video.id in favoriteIds,
                    progressMs = watchProgressMap[video.id] ?: 0L,
                    onClick = { onVideoClick(video) },
                    onToggleFavorite = { onToggleFavorite(video.id) }
                )
            }
        }
    }
}

@Composable
fun QrCodeBitmapImage(
    content: String,
    modifier: Modifier = Modifier
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, content) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val size = 512
                val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
                val pixels = IntArray(size * size)
                for (y in 0 until size) {
                    val rowOffset = y * size
                    for (x in 0 until size) {
                        pixels[rowOffset + x] = if (bitMatrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
                    }
                }
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                    setPixels(pixels, 0, size, 0, 0, size, size)
                }
            }.getOrNull()
        }
    }

    bitmap?.let { bmp ->
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .border(2.dp, TalatioColors.GoldPrimary, RoundedCornerShape(16.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "QR Code de configuration 2FA TOTP",
                modifier = Modifier.size(190.dp)
            )
        }
    }
}
