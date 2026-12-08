package com.example.ui.screens

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.GoogleSignInButton
import com.example.data.remote.BackendConnectionState
import com.example.data.remote.NetworkFailureKind
import com.example.domain.model.ActiveDeviceSession
import com.example.domain.model.AdminOverview
import com.example.domain.model.AuthSession
import com.example.domain.model.InvoiceRecord
import com.example.domain.model.PlaylistImportProgress
import com.example.domain.model.PlaylistSource
import com.example.domain.model.PlaylistStates
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.TalatioConstants
import com.example.domain.model.VideoItem
import com.example.ui.components.TalatioTopBar
import com.example.ui.theme.CinzelDisplayFont
import com.example.ui.theme.TalatioColors
import com.example.ui.viewmodel.CloudSyncSummary
import com.example.ui.viewmodel.CloudUiState
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PricingScreen(
    plans: List<SubscriptionPlan>,
    session: AuthSession?,
    statusMessage: String?,
    onSelectPlan: (planId: String, openStripeUrl: (String) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TalatioColors.TextPrimary)
            }
            Text(
                text = "Abonnements TALATIO FILM",
                fontFamily = CinzelDisplayFont,
                style = MaterialTheme.typography.titleLarge,
                color = TalatioColors.GoldPrimary
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (statusMessage != null) {
                item {
                    Surface(
                        color = TalatioColors.SuccessSubtle,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TalatioColors.Success)
                    ) {
                        Text(statusMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (session?.user?.subscriptionActive == true) {
                item {
                    Surface(
                        color = TalatioColors.SurfaceElevated,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TalatioColors.Success.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Subscriptions, contentDescription = null, tint = TalatioColors.Success)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Formule active : ${session.user.subscriptionPlan}",
                                color = TalatioColors.TextPrimary,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }

            items(plans, key = { it.id }) { plan ->
                Surface(
                    color = if (plan.highlighted) TalatioColors.SurfaceElevated else TalatioColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        width = if (plan.highlighted) 1.5.dp else 1.dp,
                        color = if (plan.highlighted) TalatioColors.GoldPrimary else TalatioColors.SurfaceBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = plan.name,
                                fontFamily = CinzelDisplayFont,
                                style = MaterialTheme.typography.titleLarge,
                                color = TalatioColors.TextPrimary
                            )
                            Surface(
                                color = if (plan.highlighted) TalatioColors.GoldSubtle else TalatioColors.SurfaceElevated,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = plan.badge,
                                    color = if (plan.highlighted) TalatioColors.GoldPrimary else TalatioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = plan.priceLabel,
                                style = MaterialTheme.typography.displayMedium,
                                color = TalatioColors.GoldPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = plan.periodLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TalatioColors.TextMuted,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }

                        Text(
                            text = plan.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TalatioColors.TextMuted
                        )

                        plan.features.forEach { feature ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = TalatioColors.Success,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = feature,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TalatioColors.TextPrimary
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onSelectPlan(plan.id) { url ->
                                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (plan.highlighted) TalatioColors.GoldPrimary else TalatioColors.RoyalBlueT,
                                contentColor = if (plan.highlighted) TalatioColors.Background else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("plan_checkout_${plan.id}")
                        ) {
                            Text("Activer ${plan.name}", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileScreen(
    session: AuthSession?,
    activeSessions: List<ActiveDeviceSession>,
    invoices: List<InvoiceRecord>,
    statusMessage: String?,
    backendState: BackendConnectionState = BackendConnectionState(),
    castingEnabled: Boolean = true,
    onToggleCasting: (Boolean) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenHealth: () -> Unit = {},
    onRetryBackend: () -> Unit = {},
    onOpenNetworkError: () -> Unit = {},
    onLoadData: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenRegister: () -> Unit,
    onOpenPricing: () -> Unit,
    onOpenSetup2FA: () -> Unit,
    onDisable2FA: (String) -> Unit,
    onRevokeSession: (String) -> Unit,
    onRegisterCastScreen: (deviceName: String, platform: String, mediaProtocol: String) -> Unit = { _, _, _ -> },
    onOpenAdminDashboard: () -> Unit,
    onLogout: () -> Unit,
    onOpenSearch: () -> Unit,
    firebaseUser: FirebaseUser? = null,
    cloudSyncState: CloudUiState<CloudSyncSummary>? = null,
    onGoogleSignOut: () -> Unit = {}
) {
    LaunchedEffect(session?.user?.id) {
        if (session != null) onLoadData()
    }

    var editedName by remember(session?.user?.displayName) {
        mutableStateOf(session?.user?.displayName.orEmpty())
    }
    var googleError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
    ) {
        TalatioTopBar(
            session = session,
            onSearchClick = onOpenSearch,
            onProfileClick = {}
        )

        if (session == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Mon Espace TALATIO",
                    fontFamily = CinzelDisplayFont,
                    style = MaterialTheme.typography.headlineLarge,
                    color = TalatioColors.GoldPrimary
                )
                Text(
                    text = "Connectez-vous pour gérer jusqu'à ${TalatioConstants.MAX_SIMULTANEOUS_SESSIONS} écrans simultanés (Mobile, Chromecast, TV), la sécurité 2FA TOTP, vos factures et vos favoris.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TalatioColors.TextMuted
                )
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onOpenLogin,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TalatioColors.GoldPrimary,
                        contentColor = TalatioColors.Background
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("profile_login_button")
                ) {
                    Text("Se connecter", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenRegister,
                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("Créer un compte", color = TalatioColors.GoldPrimary)
                }
                OutlinedButton(
                    onClick = onOpenPricing,
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Découvrir les abonnements", color = TalatioColors.TextPrimary)
                }
                FirebaseCloudSyncCard(
                    firebaseUser = firebaseUser,
                    cloudSyncState = cloudSyncState,
                    googleError = googleError,
                    onGoogleSignInSuccess = { googleError = null },
                    onGoogleSignInError = { googleError = it },
                    onGoogleSignOut = onGoogleSignOut
                )
                ProfileDiagnosticsHealthCard(
                    castingEnabled = castingEnabled,
                    onToggleCasting = onToggleCasting,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onOpenHealth = onOpenHealth
                )
            }
        } else {
            val user = session.user
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (statusMessage != null) {
                    item {
                        Surface(
                            color = TalatioColors.SurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TalatioColors.GoldPrimary)
                        ) {
                            Text(statusMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
                        }
                    }
                }

                // Identity Card
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = user.email,
                                style = MaterialTheme.typography.labelMedium,
                                color = TalatioColors.GoldPrimary
                            )
                            OutlinedTextField(
                                value = editedName,
                                onValueChange = { editedName = it },
                                label = { Text("Nom d'affichage") },
                                singleLine = true,
                                colors = talatioFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onUpdateDisplayName(editedName) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TalatioColors.GoldPrimary,
                                        contentColor = TalatioColors.Background
                                    )
                                ) {
                                    Text("Enregistrer", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(onClick = onLogout) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = TalatioColors.CrimsonX)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Déconnexion", color = TalatioColors.CrimsonX)
                                }
                            }
                        }
                    }
                }

                // Admin Studio Entry (only for role == "admin")
                if (user.isAdmin) {
                    item {
                        Surface(
                            color = TalatioColors.GoldSubtle,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text("Studio Admin TALATIO", style = MaterialTheme.typography.titleSmall, color = TalatioColors.GoldPrimary)
                                        Text("KPIs, journaux d'accès & gestion du catalogue", style = MaterialTheme.typography.labelSmall, color = TalatioColors.TextPrimary)
                                    }
                                }
                                Button(
                                    onClick = onOpenAdminDashboard,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TalatioColors.GoldPrimary,
                                        contentColor = TalatioColors.Background
                                    ),
                                    modifier = Modifier.testTag("open_admin_dashboard_button")
                                ) {
                                    Text("Ouvrir", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Subscription Card
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Subscriptions, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Abonnement", style = MaterialTheme.typography.titleMedium, color = TalatioColors.TextPrimary)
                            }
                            Text(
                                text = if (user.subscriptionActive) {
                                    "Actif — ${user.subscriptionPlan} (échéance : ${user.subscriptionExpiresAt ?: "Illimité"})"
                                } else {
                                    "Compte Découverte (flux chiffrés verrouillés)"
                                },
                                color = if (user.subscriptionActive) TalatioColors.Success else TalatioColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            OutlinedButton(onClick = onOpenPricing) {
                                Text("Gérer ou changer de formule", color = TalatioColors.GoldPrimary)
                            }
                        }
                    }
                }

                // 2FA TOTP Card
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Double authentification 2FA", style = MaterialTheme.typography.titleSmall, color = TalatioColors.TextPrimary)
                                    Text(
                                        text = if (user.twoFactorEnabled) "Activée (TOTP + 8 codes secours)" else "Désactivée",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (user.twoFactorEnabled) TalatioColors.Success else TalatioColors.TextMuted
                                    )
                                }
                            }
                            if (user.twoFactorEnabled) {
                                OutlinedButton(onClick = { onDisable2FA("424242") }) {
                                    Text("Désactiver", color = TalatioColors.CrimsonX)
                                }
                            } else {
                                Button(
                                    onClick = onOpenSetup2FA,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TalatioColors.RoyalBlueT,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("profile_setup_2fa_button")
                                ) {
                                    Text("Configurer")
                                }
                            }
                        }
                    }
                }

                // Active Device Sessions (Max 5 screens including Chromecast / DLNA)
                item {
                    val maxScreens = TalatioConstants.MAX_SIMULTANEOUS_SESSIONS
                    val remainingSlots = (maxScreens - activeSessions.size).coerceAtLeast(0)
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("active_screens_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Devices, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Écrans actifs (${activeSessions.size}/$maxScreens)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TalatioColors.TextPrimary,
                                        modifier = Modifier.testTag("active_screens_title")
                                    )
                                }
                                Surface(
                                    color = if (activeSessions.size >= maxScreens) TalatioColors.SuccessSubtle else TalatioColors.GoldSubtle,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(
                                        1.dp,
                                        if (activeSessions.size >= maxScreens) TalatioColors.Success else TalatioColors.GoldPrimary
                                    )
                                ) {
                                    Text(
                                        text = "${activeSessions.size}/$maxScreens actifs",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeSessions.size >= maxScreens) TalatioColors.Success else TalatioColors.GoldPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            LinearProgressIndicator(
                                progress = { (activeSessions.size.toFloat() / maxScreens.toFloat()).coerceIn(0f, 1f) },
                                color = if (activeSessions.size >= maxScreens) TalatioColors.Success else TalatioColors.GoldPrimary,
                                trackColor = TalatioColors.SurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )

                            Text(
                                text = if (remainingSlots > 0) {
                                    "Multi-écrans & Cast : $remainingSlots emplacement(s) libre(s) pour Chromecast, Google TV, DLNA ou tablette."
                                } else {
                                    "Capacité maximale 5/5 active. Révoquez un appareil si vous souhaitez diffuser sur un nouvel écran."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TalatioColors.TextMuted
                            )

                            activeSessions.forEach { dev ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = when {
                                                dev.isCastTarget && dev.mediaProtocol.contains("Cast", ignoreCase = true) -> Icons.Default.CastConnected
                                                dev.isCastTarget -> Icons.Default.Tv
                                                else -> Icons.Default.Devices
                                            },
                                            contentDescription = null,
                                            tint = if (dev.isCurrent || dev.isCastTarget) TalatioColors.GoldPrimary else TalatioColors.TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column {
                                            Text(
                                                text = dev.deviceName + if (dev.isCurrent) " (Cet appareil)" else "",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TalatioColors.TextPrimary
                                            )
                                            Text(
                                                text = "${dev.platform} • ${dev.mediaProtocol} • ${dev.lastActiveAt}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TalatioColors.TextMuted
                                            )
                                        }
                                    }
                                    if (!dev.isCurrent) {
                                        IconButton(
                                            onClick = { onRevokeSession(dev.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("revoke_session_${dev.id}")
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Révoquer cet appareil",
                                                tint = TalatioColors.CrimsonX
                                            )
                                        }
                                    }
                                }
                            }

                            if (remainingSlots > 0) {
                                val castPresets = listOf(
                                    Triple("Chromecast Salon", "Chromecast / Google TV", "Chromecast"),
                                    Triple("Chromecast Chambre", "Chromecast HD / 4K", "Chromecast"),
                                    Triple("Smart TV DLNA", "TV / Box DLNA", "DLNA / UPnP"),
                                    Triple("Tablette / Web", "Android Tablet / Cast", "Google Cast")
                                ).filter { (name, _, _) ->
                                    activeSessions.none { it.deviceName.equals(name, ignoreCase = true) }
                                }

                                if (castPresets.isNotEmpty()) {
                                    @OptIn(ExperimentalLayoutApi::class)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        castPresets.forEach { (presetName, presetPlatform, presetProtocol) ->
                                            OutlinedButton(
                                                onClick = {
                                                    onRegisterCastScreen(presetName, presetPlatform, presetProtocol)
                                                },
                                                border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.5f)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("add_cast_preset_${presetName.lowercase().replace(" ", "_")}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = null,
                                                    tint = TalatioColors.GoldPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = presetName,
                                                    style = MaterialTheme.typography.labelSmall,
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

                // API Status & Fallback Diagnostics
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Serveur API TALATIO",
                                style = MaterialTheme.typography.titleMedium,
                                color = TalatioColors.TextPrimary
                            )
                            Text(
                                text = "URL : ${backendState.configuredUrl.ifBlank { "(non configurée)" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TalatioColors.TextMuted
                            )
                            Text(
                                text = if (backendState.isReachable) {
                                    "Connecté"
                                } else {
                                    "${backendState.errorTitle ?: "Mode autonome actif"} • Fallback local Room"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (backendState.isReachable) TalatioColors.Success else TalatioColors.AmberSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onRetryBackend) {
                                    Text("Réessayer API", color = TalatioColors.GoldPrimary)
                                }
                                if (backendState.failureKind != NetworkFailureKind.NONE) {
                                    OutlinedButton(onClick = onOpenNetworkError) {
                                        Text("Diagnostic", color = TalatioColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Firebase Cloud Sync & Google Sign-In
                item {
                    FirebaseCloudSyncCard(
                        firebaseUser = firebaseUser,
                        cloudSyncState = cloudSyncState,
                        googleError = googleError,
                        onGoogleSignInSuccess = { googleError = null },
                        onGoogleSignInError = { googleError = it },
                        onGoogleSignOut = onGoogleSignOut
                    )
                }

                // Diagnostics, Santé Applicative & Casting DLNA/UPnP
                item {
                    ProfileDiagnosticsHealthCard(
                        castingEnabled = castingEnabled,
                        onToggleCasting = onToggleCasting,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onOpenHealth = onOpenHealth
                    )
                }

                // Invoices
                if (invoices.isNotEmpty()) {
                    item {
                        Surface(
                            color = TalatioColors.Surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Receipt, contentDescription = null, tint = TalatioColors.GoldPrimary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Historique des factures", style = MaterialTheme.typography.titleMedium, color = TalatioColors.TextPrimary)
                                }
                                invoices.forEach { inv ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("${inv.date} • ${inv.planName}", style = MaterialTheme.typography.bodyMedium, color = TalatioColors.TextPrimary)
                                        Text("${inv.amountLabel} (${inv.status})", style = MaterialTheme.typography.labelMedium, color = TalatioColors.Success)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminDashboardScreen(
    overview: AdminOverview?,
    videos: List<VideoItem>,
    savedPlaylists: List<PlaylistSource>,
    importProgress: PlaylistImportProgress = PlaylistImportProgress(),
    statusMessage: String?,
    onLoadOverview: () -> Unit,
    onExecuteAllPlaylists: () -> Unit,
    onCancelPlaylistImport: () -> Unit = {},
    onRefreshSinglePlaylist: (String) -> Unit = {},
    onTogglePlaylistEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onRestorePlaylist: (String) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenHealth: () -> Unit = {},
    onAddOrUpdatePlaylist: (name: String, url: String, category: String) -> Unit,
    onAddVideo: (
        title: String,
        description: String,
        category: String,
        streamUrl: String,
        thumbnailUrl: String,
        director: String,
        region: String,
        releaseYear: Int,
        durationSec: Int,
        isLiveStream: Boolean,
        drmPolicy: String
    ) -> Unit,
    onTogglePublish: (videoId: String, published: Boolean) -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) { onLoadOverview() }

    var title by remember { mutableStateOf("") }
    var streamUrl by remember { mutableStateOf("") }
    var director by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(TalatioConstants.CATEGORIES.first()) }
    var selectedRegion by remember { mutableStateOf("France") }
    var isLiveStream by remember { mutableStateOf(false) }
    var playlistNameInput by remember { mutableStateOf("") }
    var playlistCategoryInput by remember { mutableStateOf("Personnalisée") }
    var playlistUrlInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TalatioColors.TextPrimary)
            }
            Text(
                text = "Studio Admin TALATIO",
                fontFamily = CinzelDisplayFont,
                style = MaterialTheme.typography.titleLarge,
                color = TalatioColors.GoldPrimary
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("admin_dashboard_list")
        ) {
            if (statusMessage != null) {
                item {
                    Surface(
                        color = TalatioColors.SuccessSubtle,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TalatioColors.Success)
                    ) {
                        Text(statusMessage, color = TalatioColors.TextPrimary, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (overview != null) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        KpiBadge("Programmes", overview.totalVideos.toString())
                        KpiBadge("Chaînes Live", overview.liveChannels.toString())
                        KpiBadge("Films VOD", overview.vodFilms.toString())
                        KpiBadge("Abonnés Actifs", overview.activeSubscribers.toString())
                        KpiBadge("Flux 24h", overview.streamsLast24h.toString())
                    }
                }

                // Stream Access Logs
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Journaux d'accès streaming (stream_access_log)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TalatioColors.GoldPrimary
                            )
                            overview.recentLogs.take(6).forEach { log ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${log.videoTitle} • ${log.userEmail}", style = MaterialTheme.typography.labelMedium, color = TalatioColors.TextPrimary)
                                        Text("${log.platform} (${log.ipAddress}) • ${log.timestamp}", style = MaterialTheme.typography.labelSmall, color = TalatioColors.TextMuted)
                                    }
                                    Text(
                                        text = log.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (log.status.startsWith("200")) TalatioColors.Success else TalatioColors.CrimsonX
                                    )
                                }
                            }
                        }
                    }
                }
                // Persisted Room M3U/M3U8 Playlists linked to streams
                item {
                    Surface(
                        color = TalatioColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_playlists_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                        contentDescription = null,
                                        tint = TalatioColors.GoldPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Playlists M3U/M3U8 (${savedPlaylists.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TalatioColors.GoldPrimary
                                    )
                                }
                                OutlinedButton(
                                    onClick = onExecuteAllPlaylists,
                                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_execute_playlists_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = TalatioColors.GoldPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Exécuter", color = TalatioColors.GoldPrimary)
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenDiagnostics,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_open_diagnostics_button")
                                ) {
                                    Icon(Icons.Default.History, contentDescription = null, tint = TalatioColors.GoldPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Diagnostics", color = TalatioColors.GoldPrimary)
                                }
                                OutlinedButton(
                                    onClick = onOpenHealth,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("admin_open_health_button")
                                ) {
                                    Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = TalatioColors.Success, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Santé", color = TalatioColors.Success)
                                }
                            }

                            if (importProgress.isRunning) {
                                Surface(
                                    color = TalatioColors.SurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, TalatioColors.GoldPrimary.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Import : ${importProgress.currentPlaylistName} (${importProgress.completedCount}/${importProgress.totalCount})",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TalatioColors.TextPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedButton(
                                                onClick = onCancelPlaylistImport,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("admin_cancel_import_button")
                                            ) {
                                                Icon(Icons.Default.Cancel, contentDescription = "Annuler l'import", tint = TalatioColors.CrimsonX, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Annuler", color = TalatioColors.CrimsonX)
                                            }
                                        }
                                        val frac = if (importProgress.totalCount > 0) {
                                            importProgress.completedCount.toFloat() / importProgress.totalCount.toFloat()
                                        } else 0f
                                        LinearProgressIndicator(
                                            progress = { frac },
                                            color = TalatioColors.GoldPrimary,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }

                            savedPlaylists.forEach { pl ->
                                val isMerged = PlaylistStates.isMerged(pl.state)
                                Surface(
                                    color = TalatioColors.SurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isMerged -> TalatioColors.AmberSecondary.copy(alpha = 0.5f)
                                            pl.state == PlaylistStates.ERROR -> TalatioColors.CrimsonX.copy(alpha = 0.5f)
                                            !pl.enabled -> TalatioColors.SurfaceBorder
                                            else -> TalatioColors.GoldPrimary.copy(alpha = 0.25f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_playlist_card_${pl.sourceKey}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${pl.name} • ${pl.category}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = TalatioColors.TextPrimary
                                                )
                                                Text(
                                                    text = "État : ${pl.state} • MàJ : ${formatPlaylistDate(pl.lastSyncedAtEpochMs)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isMerged) TalatioColors.AmberSecondary else TalatioColors.TextMuted
                                                )
                                            }
                                            Text(
                                                text = "${pl.channelCount} ch.",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TalatioColors.Success
                                            )
                                        }
                                        Text(
                                            text = pl.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TalatioColors.TextMuted
                                        )
                                        if (!pl.epgUrl.isNullOrBlank()) {
                                            Text(
                                                text = "EPG (x-tvg-url) lié",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TalatioColors.GoldPrimary
                                            )
                                        }
                                        Text(
                                            text = pl.lastSyncStatus,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TalatioColors.AmberSecondary
                                        )

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (isMerged) {
                                                OutlinedButton(
                                                    onClick = { onRestorePlaylist(pl.id) },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(Icons.Default.Restore, contentDescription = "Restaurer", tint = TalatioColors.GoldPrimary, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Restaurer", color = TalatioColors.GoldPrimary)
                                                }
                                            } else {
                                                OutlinedButton(
                                                    onClick = { onRefreshSinglePlaylist(pl.sourceKey) },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(Icons.Default.Refresh, contentDescription = "Rafraîchir ${pl.name}", tint = TalatioColors.GoldPrimary, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Rafraîchir", color = TalatioColors.GoldPrimary)
                                                }
                                                OutlinedButton(
                                                    onClick = { onTogglePlaylistEnabled(pl.sourceKey, !pl.enabled) },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Text(
                                                        text = if (pl.enabled) "Désactiver" else "Réactiver",
                                                        color = if (pl.enabled) TalatioColors.AmberSecondary else TalatioColors.Success
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onDeletePlaylist(pl.sourceKey) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Supprimer ${pl.name}",
                                                    tint = TalatioColors.CrimsonX
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = playlistNameInput,
                                onValueChange = { playlistNameInput = it },
                                label = { Text("Nom de la playlist") },
                                singleLine = true,
                                colors = talatioFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = playlistCategoryInput,
                                onValueChange = { playlistCategoryInput = it },
                                label = { Text("Catégorie (ex. Information, Cinéma)") },
                                singleLine = true,
                                colors = talatioFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = playlistUrlInput,
                                onValueChange = { playlistUrlInput = it },
                                label = { Text("URL playlist (.m3u / .m3u8)") },
                                singleLine = true,
                                colors = talatioFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onAddOrUpdatePlaylist(playlistNameInput, playlistUrlInput, playlistCategoryInput)
                                    playlistNameInput = ""
                                    playlistUrlInput = ""
                                },
                                enabled = playlistUrlInput.startsWith("http"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TalatioColors.RoyalBlueT,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                            ) {
                                Text("Enregistrer, lier et exécuter la playlist", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Add Film / Channel Form
            item {
                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = TalatioColors.GoldPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Ajouter un Film VOD ou Chaîne M3U8/MP4", style = MaterialTheme.typography.titleSmall, color = TalatioColors.TextPrimary)
                        }
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Titre") },
                            singleLine = true,
                            colors = talatioFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = streamUrl,
                            onValueChange = { streamUrl = it },
                            label = { Text("URL HLS (.m3u8) ou MP4 (.mp4)") },
                            singleLine = true,
                            colors = talatioFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = director,
                            onValueChange = { director = it },
                            label = { Text("Réalisateur ou Éditeur") },
                            singleLine = true,
                            colors = talatioFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Flux TV en direct (Live 24/7)", color = TalatioColors.TextPrimary)
                            Switch(
                                checked = isLiveStream,
                                onCheckedChange = { isLiveStream = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = TalatioColors.GoldPrimary)
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TalatioConstants.CATEGORIES.take(4).forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                onAddVideo(
                                    title,
                                    "Ajouté via Studio Admin TALATIO FILM",
                                    selectedCategory,
                                    streamUrl,
                                    "",
                                    director,
                                    selectedRegion,
                                    2026,
                                    if (isLiveStream) 0 else 5400,
                                    isLiveStream,
                                    TalatioConstants.DRM_SIGNED_HLS
                                )
                                title = ""
                                streamUrl = ""
                                director = ""
                            },
                            enabled = title.isNotBlank() && streamUrl.startsWith("http"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TalatioColors.GoldPrimary,
                                contentColor = TalatioColors.Background
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Publier dans le catalogue", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Instant Publish/Unpublish List
            items(videos.take(15), key = { it.id }) { item ->
                Surface(
                    color = TalatioColors.Surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, color = TalatioColors.TextPrimary)
                            Text("${item.category} • ${item.originRegion}", style = MaterialTheme.typography.labelSmall, color = TalatioColors.TextMuted)
                        }
                        Switch(
                            checked = item.published,
                            onCheckedChange = { onTogglePublish(item.id, it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = TalatioColors.Success)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiBadge(label: String, value: String) {
    Surface(
        color = TalatioColors.SurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = TalatioColors.GoldPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = TalatioColors.TextMuted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileDiagnosticsHealthCard(
    castingEnabled: Boolean,
    onToggleCasting: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenHealth: () -> Unit
) {
    Surface(
        color = TalatioColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, TalatioColors.SurfaceBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = TalatioColors.GoldPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Diagnostics, Santé & Casting DLNA",
                    style = MaterialTheme.typography.titleMedium,
                    color = TalatioColors.TextPrimary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Cast, contentDescription = null, tint = TalatioColors.GoldPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Casting Wi-Fi DLNA/UPnP", style = MaterialTheme.typography.bodyMedium, color = TalatioColors.TextPrimary)
                        Text(
                            text = if (castingEnabled) "Activé sur réseau local" else "Désactivé",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (castingEnabled) TalatioColors.Success else TalatioColors.TextMuted
                        )
                    }
                }
                Switch(
                    checked = castingEnabled,
                    onCheckedChange = onToggleCasting,
                    colors = SwitchDefaults.colors(checkedThumbColor = TalatioColors.GoldPrimary),
                    modifier = Modifier.testTag("profile_cast_toggle")
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("profile_open_diagnostics_button")
                ) {
                    Icon(Icons.Default.History, contentDescription = null, tint = TalatioColors.GoldPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Diagnostics doublons", color = TalatioColors.GoldPrimary)
                }
                OutlinedButton(
                    onClick = onOpenHealth,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("profile_open_health_button")
                ) {
                    Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = TalatioColors.Success, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Santé de l'app", color = TalatioColors.Success)
                }
            }
        }
    }
}

@Composable
private fun FirebaseCloudSyncCard(
    firebaseUser: FirebaseUser?,
    cloudSyncState: CloudUiState<CloudSyncSummary>?,
    googleError: String?,
    onGoogleSignInSuccess: () -> Unit,
    onGoogleSignInError: (String) -> Unit,
    onGoogleSignOut: () -> Unit
) {
    Surface(
        color = TalatioColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (firebaseUser != null) TalatioColors.Success.copy(alpha = 0.5f) else TalatioColors.SurfaceBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("firebase_cloud_sync_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (firebaseUser != null) Icons.Default.CloudDone else Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = if (firebaseUser != null) TalatioColors.Success else TalatioColors.GoldPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.firebase_cloud_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TalatioColors.TextPrimary
                )
            }

            if (googleError != null) {
                Surface(
                    color = TalatioColors.CrimsonSubtle,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TalatioColors.CrimsonX)
                ) {
                    Text(
                        text = googleError,
                        style = MaterialTheme.typography.bodySmall,
                        color = TalatioColors.TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (firebaseUser == null) {
                Text(
                    text = stringResource(R.string.firebase_cloud_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TalatioColors.TextMuted
                )
                GoogleSignInButton(
                    onAuthSuccess = onGoogleSignInSuccess,
                    onAuthError = onGoogleSignInError,
                    testTag = "profile_google_signin_button"
                )
            } else {
                Text(
                    text = "${firebaseUser.displayName ?: "Compte Google"} • ${firebaseUser.email.orEmpty()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TalatioColors.TextPrimary
                )
                when (cloudSyncState) {
                    is CloudUiState.Success -> {
                        val s = cloudSyncState.data
                        Text(
                            text = "Synchronisé • ${s.favoritesCount} favoris • ${s.watchProgressCount} reprises • ${s.playlistsCount} playlists",
                            style = MaterialTheme.typography.labelMedium,
                            color = TalatioColors.Success
                        )
                    }
                    is CloudUiState.Error -> {
                        Text(
                            text = "Sync en attente : ${cloudSyncState.message}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TalatioColors.AmberSecondary
                        )
                    }
                    else -> {
                        Text(
                            text = "Synchronisation Firestore en cours…",
                            style = MaterialTheme.typography.labelMedium,
                            color = TalatioColors.GoldPrimary
                        )
                    }
                }
                OutlinedButton(
                    onClick = onGoogleSignOut,
                    border = BorderStroke(1.dp, TalatioColors.CrimsonX.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("profile_google_signout_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        tint = TalatioColors.CrimsonX,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.google_signout_cta),
                        color = TalatioColors.CrimsonX
                    )
                }
            }
        }
    }
}

private fun formatPlaylistDate(epochMs: Long): String {
    if (epochMs <= 0L) return "Jamais"
    return SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(epochMs))
}
