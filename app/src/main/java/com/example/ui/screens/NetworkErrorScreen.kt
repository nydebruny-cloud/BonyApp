package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.remote.BackendConnectionState
import com.example.data.remote.NetworkFailureKind
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors

@Composable
fun NetworkErrorScreen(
    backendState: BackendConnectionState,
    onRetry: () -> Unit,
    onUseOfflineFallback: (() -> Unit)?,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (onBack != null) {
        BackHandler { onBack() }
    }

    val badgeLabel = when (backendState.failureKind) {
        NetworkFailureKind.DNS_RESOLUTION -> "ERREUR DNS • HÔTE INTROUVABLE"
        NetworkFailureKind.TIMEOUT -> "TIMEOUT • DÉLAI DÉPASSÉ"
        NetworkFailureKind.INVALID_CONFIG -> "CONFIGURATION BUILDCONFIG INVALIDE"
        NetworkFailureKind.ENDPOINT_NOT_FOUND -> "ERREUR CONFIG ROUTE API • HTTP 404"
        NetworkFailureKind.UNAUTHORIZED -> "AUTHENTIFICATION API REQUISE • HTTP 401/403"
        NetworkFailureKind.SERVER_UNAVAILABLE -> "SERVEUR API INDISPONIBLE"
        NetworkFailureKind.NETWORK_IO -> "ERREUR RÉSEAU"
        NetworkFailureKind.NONE -> "CONNEXION API ACTIVE"
    }

    val title = backendState.errorTitle ?: "Connexion au serveur TALATIO interrompue"
    val message = backendState.errorMessage
        ?: "Le serveur distant n'a pas pu être joint pour le moment."

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
            .testTag("network_error_screen")
    ) {
        if (onBack != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = TalatioColors.TextPrimary
                    )
                }
                Text(
                    text = "Diagnostic Réseau",
                    fontFamily = CinzelDisplayFont,
                    style = MaterialTheme.typography.titleLarge,
                    color = TalatioColors.GoldPrimary
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(TalatioColors.CrimsonX.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (
                            backendState.failureKind == NetworkFailureKind.INVALID_CONFIG ||
                            backendState.failureKind == NetworkFailureKind.ENDPOINT_NOT_FOUND ||
                            backendState.failureKind == NetworkFailureKind.UNAUTHORIZED
                        ) {
                            Icons.Default.WarningAmber
                        } else {
                            Icons.Default.CloudOff
                        },
                        contentDescription = null,
                        tint = TalatioColors.CrimsonX,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Surface(
                    color = TalatioColors.CrimsonX.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, TalatioColors.CrimsonX.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = badgeLabel,
                        color = TalatioColors.CrimsonX,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Text(
                    text = title,
                    fontFamily = CinzelDisplayFont,
                    style = MaterialTheme.typography.headlineLarge,
                    color = TalatioColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("network_error_title")
                )

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TalatioColors.TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("network_error_message")
                )

                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "URL API REST configurée (Secret API_REST)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TalatioColors.GoldPrimary
                        )
                        Text(
                            text = backendState.configuredUrl.ifBlank { "(non renseignée)" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TalatioColors.TextPrimary
                        )
                        if (!backendState.technicalDetail.isNullOrBlank()) {
                            Text(
                                text = "Détail : ${backendState.technicalDetail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TalatioColors.TextMuted
                            )
                        }
                        if (backendState.retryCount > 0) {
                            Text(
                                text = "Tentatives effectuées : ${backendState.retryCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TalatioColors.AmberSecondary
                            )
                        }
                    }
                }

                Button(
                    onClick = onRetry,
                    enabled = !backendState.isChecking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TalatioColors.GoldPrimary,
                        contentColor = TalatioColors.Background
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("error_retry_button")
                ) {
                    if (backendState.isChecking) {
                        CircularProgressIndicator(
                            color = TalatioColors.Background,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (backendState.isChecking) "Vérification en cours..." else "Réessayer la connexion",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (onUseOfflineFallback != null && backendState.hasLocalCatalog) {
                    OutlinedButton(
                        onClick = onUseOfflineFallback,
                        border = BorderStroke(1.dp, TalatioColors.Success.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("error_fallback_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.OfflinePin,
                            contentDescription = null,
                            tint = TalatioColors.Success
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Continuer en mode hors-ligne (Fallback)",
                            color = TalatioColors.Success,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BackendOfflineFallbackCard(
    backendState: BackendConnectionState,
    totalLocalItems: Int,
    onRetry: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (backendState.failureKind == NetworkFailureKind.NONE || backendState.isReachable) return

    Surface(
        color = TalatioColors.SurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, TalatioColors.CrimsonX.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("backend_error_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = TalatioColors.CrimsonX,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = backendState.errorTitle ?: "API distante hors ligne",
                    style = MaterialTheme.typography.titleSmall,
                    color = TalatioColors.TextPrimary
                )
            }
            Text(
                text = "Fallback local actif ($totalLocalItems titres en cache Room). ${backendState.errorMessage.orEmpty()}",
                style = MaterialTheme.typography.labelMedium,
                color = TalatioColors.TextMuted
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRetry,
                    enabled = !backendState.isChecking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TalatioColors.GoldPrimary,
                        contentColor = TalatioColors.Background
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("backend_retry_button")
                ) {
                    Text(
                        text = if (backendState.isChecking) "Test..." else "Réessayer",
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = onOpenDetails,
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("backend_open_error_screen_button")
                ) {
                    Text("Écran d'erreur", color = Color.White)
                }
            }
        }
    }
}
