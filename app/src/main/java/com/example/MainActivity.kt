package com.example

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOutGoogle
import com.example.player.WindowSecurityHelper
import com.example.ui.navigation.AdminDashboardRoute
import com.example.ui.navigation.AppHealthRoute
import com.example.ui.navigation.CatalogueRoute
import com.example.ui.navigation.DiagnosticsRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.LiveTvRoute
import com.example.ui.navigation.LoginRoute
import com.example.ui.navigation.NetworkErrorRoute
import com.example.ui.navigation.PricingRoute
import com.example.ui.navigation.ProfileRoute
import com.example.ui.navigation.RegisterRoute
import com.example.ui.navigation.SetupTwoFactorRoute
import com.example.ui.navigation.VerifyTwoFactorRoute
import com.example.ui.navigation.VideoPlayerRoute
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AppHealthScreen
import com.example.ui.screens.CatalogueScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveTvGuideScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.NetworkErrorScreen
import com.example.ui.screens.PricingScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.SetupTwoFactorScreen
import com.example.ui.screens.VerifyTwoFactorScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.TalatioColors
import com.example.ui.theme.TalatioTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.CloudSyncSummary
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.FirebaseCloudSyncViewModel
import com.example.ui.viewmodel.HomeScreenViewModel
import com.example.ui.viewmodel.MainAppViewModel
import com.example.ui.viewmodel.PlayerViewModel
import com.example.ui.viewmodel.ProfileAdminViewModel
import com.example.ui.viewmodel.TalatioViewModelFactory
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class TalatioNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any
)

class MainActivity : AppCompatActivity() {

    private var isPlayerScreenActive by mutableStateOf(false)
    private var isInPictureInPicture by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        window.setFormat(PixelFormat.RGBA_8888)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets: WindowInsetsCompat ->
            insets
        }

        val appContainer = (application as TalatioApplication).container
        val vmFactory = TalatioViewModelFactory(
            repository = appContainer.repository,
            castSessionController = appContainer.castSessionController,
            castManager = appContainer.castManager
        )

        setContent {
            TalatioTheme {
                TalatioAppRoot(
                    vmFactory = vmFactory,
                    isInPictureInPicture = isInPictureInPicture,
                    onPlayerActiveChanged = { active -> isPlayerScreenActive = active }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlayerScreenActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowSecurityHelper.enterPictureInPicture(this)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPictureInPicture = isInPictureInPictureMode
    }
}

@Composable
private fun TalatioAppRoot(
    vmFactory: TalatioViewModelFactory,
    isInPictureInPicture: Boolean,
    onPlayerActiveChanged: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var credentialManagerRef by remember { mutableStateOf<CredentialManager?>(null) }
    var firebaseUser by remember { mutableStateOf<com.google.firebase.auth.FirebaseUser?>(null) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        val firebaseAuth = withContext(Dispatchers.IO) {
            val ready = FirebaseApp.getApps(context).isNotEmpty() ||
                runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
            if (!ready) return@withContext null
            if (credentialManagerRef == null) {
                credentialManagerRef = runCatching { CredentialManager.create(context) }.getOrNull()
            }
            runCatching { Firebase.auth }.getOrNull()
        }
        if (firebaseAuth != null) {
            firebaseUser = firebaseAuth.currentUser
            val cm = credentialManagerRef
            if (firebaseAuth.currentUser == null && cm != null) {
                delay(800L)
                attemptAutoSignIn(
                    context = context,
                    credentialManager = cm,
                    onAuthSuccess = {},
                    onUnauthenticated = {},
                    scope = scope
                )
            }
            firebaseAuth.authStateFlow().collect { user ->
                firebaseUser = user
            }
        }
    }

    var activeCloudSyncState: CloudUiState<CloudSyncSummary>? = null
    val signedInFirebaseUser = firebaseUser
    if (signedInFirebaseUser != null) {
        val uid = signedInFirebaseUser.uid
        key(uid) {
            val cloudSyncViewModel: FirebaseCloudSyncViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) as TalatioApplication
                        FirebaseCloudSyncViewModel(
                            cloudRepository = app.container.firebaseSyncRepository,
                            localRepository = app.container.repository,
                            currentUserId = uid
                        )
                    }
                }
            )
            val observedSyncState by cloudSyncViewModel.syncState.collectAsStateWithLifecycle()
            activeCloudSyncState = observedSyncState
        }
    }

    val homeScreenViewModel: HomeScreenViewModel = viewModel(factory = vmFactory)
    val mainViewModel: MainAppViewModel = viewModel(factory = vmFactory)
    val authViewModel: AuthViewModel = viewModel(factory = vmFactory)
    val profileAdminViewModel: ProfileAdminViewModel = viewModel(factory = vmFactory)

    val session by mainViewModel.session.collectAsStateWithLifecycle()
    val homeState by homeScreenViewModel.homeRailsState.collectAsStateWithLifecycle()
    val homeActivatingStreams by homeScreenViewModel.oneClickActivating.collectAsStateWithLifecycle()
    val homeBannerMessage by homeScreenViewModel.bannerMessage.collectAsStateWithLifecycle()
    val allVideos by mainViewModel.allVideos.collectAsStateWithLifecycle()
    val filteredVideos by mainViewModel.filteredCatalogue.collectAsStateWithLifecycle()
    val filterState by mainViewModel.filterState.collectAsStateWithLifecycle()
    val favoriteIds by homeScreenViewModel.favoriteIds.collectAsStateWithLifecycle()
    val watchProgressMap by homeScreenViewModel.watchProgressMap.collectAsStateWithLifecycle()
    val isRefreshing by mainViewModel.isRefreshing.collectAsStateWithLifecycle()
    val mainBannerMessage by mainViewModel.bannerMessage.collectAsStateWithLifecycle()
    val bannerMessage = homeBannerMessage ?: mainBannerMessage
    val backendState by homeScreenViewModel.backendState.collectAsStateWithLifecycle()
    val healthSettings by mainViewModel.healthSettings.collectAsStateWithLifecycle()
    val channelReachability by mainViewModel.channelReachability.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevelRoute = currentDestination?.hasRoute<HomeRoute>() == true ||
        currentDestination?.hasRoute<CatalogueRoute>() == true ||
        currentDestination?.hasRoute<LiveTvRoute>() == true ||
        currentDestination?.hasRoute<ProfileRoute>() == true

    val tabs = listOf(
        TalatioNavTab("Accueil", Icons.Filled.Home, Icons.Outlined.Home, HomeRoute),
        TalatioNavTab("Catalogue", Icons.Filled.Movie, Icons.Outlined.Movie, CatalogueRoute()),
        TalatioNavTab("Direct TV", Icons.Filled.LiveTv, Icons.Outlined.LiveTv, LiveTvRoute),
        TalatioNavTab("Mon Espace", Icons.Filled.Person, Icons.Outlined.Person, ProfileRoute)
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(TalatioColors.Background)
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = TalatioColors.Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (isTopLevelRoute && !useNavigationRail && !isInPictureInPicture) {
                    NavigationBar(
                        containerColor = TalatioColors.Surface,
                        contentColor = TalatioColors.TextPrimary,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        tabs.forEach { tab ->
                            val selected = when (tab.route) {
                                is HomeRoute -> currentDestination.hasRoute<HomeRoute>()
                                is CatalogueRoute -> currentDestination.hasRoute<CatalogueRoute>()
                                is LiveTvRoute -> currentDestination.hasRoute<LiveTvRoute>()
                                is ProfileRoute -> currentDestination.hasRoute<ProfileRoute>()
                                else -> false
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo<HomeRoute> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = TalatioColors.GoldPrimary,
                                    selectedTextColor = TalatioColors.GoldPrimary,
                                    indicatorColor = TalatioColors.GoldSubtle,
                                    unselectedIconColor = TalatioColors.TextMuted,
                                    unselectedTextColor = TalatioColors.TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevelRoute && useNavigationRail && !isInPictureInPicture) {
                    NavigationRail(
                        containerColor = TalatioColors.Surface,
                        contentColor = TalatioColors.TextPrimary
                    ) {
                        tabs.forEach { tab ->
                            val selected = when (tab.route) {
                                is HomeRoute -> currentDestination.hasRoute<HomeRoute>()
                                is CatalogueRoute -> currentDestination.hasRoute<CatalogueRoute>()
                                is LiveTvRoute -> currentDestination.hasRoute<LiveTvRoute>()
                                is ProfileRoute -> currentDestination.hasRoute<ProfileRoute>()
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo<HomeRoute> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = TalatioColors.GoldPrimary,
                                    selectedTextColor = TalatioColors.GoldPrimary,
                                    indicatorColor = TalatioColors.GoldSubtle,
                                    unselectedIconColor = TalatioColors.TextMuted,
                                    unselectedTextColor = TalatioColors.TextMuted
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute
                    ) {
                        composable<HomeRoute> {
                            HomeScreen(
                                uiState = homeState,
                                session = session,
                                favoriteIds = favoriteIds,
                                watchProgressMap = watchProgressMap,
                                isActivatingStreams = homeActivatingStreams,
                                bannerMessage = bannerMessage,
                                backendState = backendState,
                                onRetryBackend = homeScreenViewModel::retryBackendConnection,
                                onOpenNetworkError = { navController.navigate(NetworkErrorRoute) },
                                onActivateAllStreams = homeScreenViewModel::activateAllStreamsInOneClick,
                                onDismissBanner = {
                                    homeScreenViewModel.clearBannerMessage()
                                    mainViewModel.clearBannerMessage()
                                },
                                onPlayVideo = { video -> navController.navigate(VideoPlayerRoute(video.id)) },
                                onToggleFavorite = homeScreenViewModel::toggleFavorite,
                                onOpenCatalogueSource = { sourceKey ->
                                    mainViewModel.applySourceKey(sourceKey)
                                    navController.navigate(CatalogueRoute(sourceKey))
                                },
                                onOpenSearch = {
                                    navController.navigate(CatalogueRoute())
                                },
                                onOpenProfile = {
                                    navController.navigate(ProfileRoute)
                                }
                            )
                        }

                        composable<CatalogueRoute> { entry ->
                            val args = entry.toRoute<CatalogueRoute>()
                            LaunchedEffect(args.initialSourceKey) {
                                if (args.initialSourceKey != "all" && filterState.sourceFilter.key != args.initialSourceKey) {
                                    mainViewModel.applySourceKey(args.initialSourceKey)
                                }
                            }
                            CatalogueScreen(
                                videos = filteredVideos,
                                filterState = filterState,
                                session = session,
                                favoriteIds = favoriteIds,
                                watchProgressMap = watchProgressMap,
                                isSyncingPlaylists = isRefreshing,
                                backendState = backendState,
                                onRetryBackend = mainViewModel::retryBackendConnection,
                                onOpenNetworkError = { navController.navigate(NetworkErrorRoute) },
                                onQueryChange = mainViewModel::updateSearchQuery,
                                onSourceSelect = mainViewModel::selectSourceFilter,
                                onRegionSelect = mainViewModel::selectRegion,
                                onCategorySelect = mainViewModel::selectCategory,
                                onSortSelect = mainViewModel::selectSortOrder,
                                onSyncLiveM3u = mainViewModel::syncLiveM3uPlaylists,
                                onVideoClick = { video -> navController.navigate(VideoPlayerRoute(video.id)) },
                                onToggleFavorite = mainViewModel::toggleFavorite,
                                onOpenProfile = { navController.navigate(ProfileRoute) }
                            )
                        }

                        composable<LiveTvRoute> {
                            LiveTvGuideScreen(
                                allVideos = allVideos,
                                session = session,
                                favoriteIds = favoriteIds,
                                channelReachability = channelReachability,
                                onProbeVisibleChannels = mainViewModel::probeVisibleChannels,
                                onToggleFavorite = mainViewModel::toggleFavorite,
                                onMoveFavoriteUp = mainViewModel::moveFavoriteUp,
                                onPlayChannel = { video -> navController.navigate(VideoPlayerRoute(video.id)) },
                                onOpenSearch = { navController.navigate(CatalogueRoute()) },
                                onOpenProfile = { navController.navigate(ProfileRoute) }
                            )
                        }

                        composable<ProfileRoute> {
                            val activeSessions by profileAdminViewModel.activeSessions.collectAsStateWithLifecycle()
                            val invoices by profileAdminViewModel.invoices.collectAsStateWithLifecycle()
                            val statusMessage by profileAdminViewModel.statusMessage.collectAsStateWithLifecycle()

                            ProfileScreen(
                                session = session,
                                activeSessions = activeSessions,
                                invoices = invoices,
                                statusMessage = statusMessage,
                                backendState = backendState,
                                castingEnabled = healthSettings.castingEnabled,
                                onToggleCasting = profileAdminViewModel::setCastingEnabled,
                                onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                                onOpenHealth = { navController.navigate(AppHealthRoute) },
                                onRetryBackend = mainViewModel::retryBackendConnection,
                                onOpenNetworkError = { navController.navigate(NetworkErrorRoute) },
                                onLoadData = profileAdminViewModel::loadProfileData,
                                onUpdateDisplayName = profileAdminViewModel::updateDisplayName,
                                onOpenLogin = { navController.navigate(LoginRoute) },
                                onOpenRegister = { navController.navigate(RegisterRoute) },
                                onOpenPricing = { navController.navigate(PricingRoute) },
                                onOpenSetup2FA = { navController.navigate(SetupTwoFactorRoute) },
                                onDisable2FA = profileAdminViewModel::disableTwoFactor,
                                onRevokeSession = profileAdminViewModel::revokeSession,
                                onRegisterCastScreen = profileAdminViewModel::registerCastScreen,
                                onOpenAdminDashboard = { navController.navigate(AdminDashboardRoute) },
                                onLogout = {
                                    if (firebaseUser != null) {
                                        val cm = credentialManagerRef ?: CredentialManager.create(context).also {
                                            credentialManagerRef = it
                                        }
                                        signOutGoogle(cm, scope)
                                    }
                                    profileAdminViewModel.logout()
                                },
                                onOpenSearch = { navController.navigate(CatalogueRoute()) },
                                firebaseUser = firebaseUser,
                                cloudSyncState = activeCloudSyncState,
                                onGoogleSignOut = {
                                    val cm = credentialManagerRef ?: CredentialManager.create(context).also {
                                        credentialManagerRef = it
                                    }
                                    signOutGoogle(cm, scope)
                                }
                            )
                        }

                        composable<NetworkErrorRoute> {
                            NetworkErrorScreen(
                                backendState = backendState,
                                onRetry = mainViewModel::retryBackendConnection,
                                onUseOfflineFallback = { navController.popBackStack() },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<VideoPlayerRoute> { entry ->
                            val route = entry.toRoute<VideoPlayerRoute>()
                            val playerViewModel: PlayerViewModel = viewModel(factory = vmFactory)
                            val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
                            val quality by playerViewModel.selectedQuality.collectAsStateWithLifecycle()
                            val subtitle by playerViewModel.selectedSubtitle.collectAsStateWithLifecycle()
                            val speed by playerViewModel.playbackSpeed.collectAsStateWithLifecycle()
                            val locked by playerViewModel.isLocked.collectAsStateWithLifecycle()
                            val castState by playerViewModel.castState.collectAsStateWithLifecycle()
                            val googleCastState by playerViewModel.googleCastState.collectAsStateWithLifecycle()
                            val castingEnabled by playerViewModel.castingEnabled.collectAsStateWithLifecycle()
                            val activePlayerSessions by playerViewModel.activeSessions.collectAsStateWithLifecycle()
                            val castQuotaError by playerViewModel.castQuotaError.collectAsStateWithLifecycle()
                            val playerFavoriteIds by playerViewModel.favoriteIds.collectAsStateWithLifecycle()

                            VideoPlayerScreen(
                                videoId = route.videoId,
                                uiState = uiState,
                                selectedQuality = quality,
                                selectedSubtitle = subtitle,
                                playbackSpeed = speed,
                                isLocked = locked,
                                isInPictureInPicture = isInPictureInPicture,
                                castState = castState,
                                googleCastState = googleCastState,
                                castingEnabled = castingEnabled,
                                activeSessionsCount = activePlayerSessions.size.coerceAtLeast(1),
                                castQuotaError = castQuotaError,
                                onDismissCastQuotaError = playerViewModel::dismissCastQuotaError,
                                isFavorite = route.videoId in playerFavoriteIds,
                                onToggleFavorite = { playerViewModel.toggleFavorite(route.videoId) },
                                onLoadVideo = playerViewModel::loadVideo,
                                onPersistProgress = playerViewModel::persistProgress,
                                onSelectQuality = playerViewModel::setQuality,
                                onSelectSubtitle = playerViewModel::setSubtitle,
                                onSelectSpeed = playerViewModel::setSpeed,
                                onToggleLock = playerViewModel::toggleLock,
                                onAttachLocalPlayerForCast = playerViewModel::attachLocalPlayerForCast,
                                onDetachLocalPlayerForCast = playerViewModel::detachLocalPlayerForCast,
                                onToggleGoogleCastPlayPause = playerViewModel::toggleGoogleCastPlayPause,
                                onSeekGoogleCast = playerViewModel::seekGoogleCast,
                                onDisconnectGoogleCast = playerViewModel::disconnectGoogleCast,
                                onOpenCastPicker = playerViewModel::openCastDiscovery,
                                onSelectCastDevice = playerViewModel::startCastingToDevice,
                                onToggleCastPlayPause = playerViewModel::toggleCastPlayPause,
                                onSetCastVolume = playerViewModel::setCastVolume,
                                onStopCasting = playerViewModel::stopCastingAndReturnLocal,
                                onDismissCastDialog = playerViewModel::dismissCastDialog,
                                onOpenPricing = { navController.navigate(PricingRoute) },
                                onOpenLogin = { navController.navigate(LoginRoute) },
                                onPlayNextVideo = { next ->
                                    navController.navigate(VideoPlayerRoute(next.id)) {
                                        popUpTo<VideoPlayerRoute> { inclusive = true }
                                    }
                                },
                                onPlayerActiveChanged = onPlayerActiveChanged,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }

                        composable<LoginRoute> {
                            val isLoading by authViewModel.isLoading.collectAsStateWithLifecycle()
                            val errorMessage by authViewModel.errorMessage.collectAsStateWithLifecycle()

                            LoginScreen(
                                isLoading = isLoading,
                                errorMessage = errorMessage,
                                onLogin = { email, pass ->
                                    authViewModel.login(
                                        email = email,
                                        password = pass,
                                        onAuthenticated = { navController.popBackStack() },
                                        onRequireTwoFactor = { tempToken, mail ->
                                            navController.navigate(VerifyTwoFactorRoute(tempToken, mail))
                                        }
                                    )
                                },
                                onGoogleSignInSuccess = { navController.popBackStack() },
                                onOpenRegister = { navController.navigate(RegisterRoute) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<RegisterRoute> {
                            val isLoading by authViewModel.isLoading.collectAsStateWithLifecycle()
                            val errorMessage by authViewModel.errorMessage.collectAsStateWithLifecycle()
                            val strength by authViewModel.passwordStrength.collectAsStateWithLifecycle()

                            RegisterScreen(
                                isLoading = isLoading,
                                errorMessage = errorMessage,
                                passwordStrength = strength,
                                onPasswordChange = authViewModel::onRegisterPasswordChanged,
                                onRegister = { email, pass, name ->
                                    authViewModel.register(email, pass, name) {
                                        navController.navigate(HomeRoute) {
                                            popUpTo<HomeRoute> { inclusive = true }
                                        }
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<VerifyTwoFactorRoute> { entry ->
                            val route = entry.toRoute<VerifyTwoFactorRoute>()
                            val isLoading by authViewModel.isLoading.collectAsStateWithLifecycle()
                            val errorMessage by authViewModel.errorMessage.collectAsStateWithLifecycle()

                            VerifyTwoFactorScreen(
                                email = route.email,
                                isLoading = isLoading,
                                errorMessage = errorMessage,
                                onVerifyCode = { code ->
                                    authViewModel.verifyTwoFactor(route.tempToken, route.email, code) {
                                        navController.navigate(HomeRoute) {
                                            popUpTo<HomeRoute> { inclusive = true }
                                        }
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<SetupTwoFactorRoute> {
                            val setupInfo by profileAdminViewModel.twoFactorSetup.collectAsStateWithLifecycle()
                            val statusMessage by profileAdminViewModel.statusMessage.collectAsStateWithLifecycle()

                            SetupTwoFactorScreen(
                                setupInfo = setupInfo,
                                statusMessage = statusMessage,
                                onInitSetup = profileAdminViewModel::initTwoFactorSetup,
                                onConfirmEnable = { code ->
                                    profileAdminViewModel.confirmEnableTwoFactor(code) {
                                        navController.popBackStack()
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<PricingRoute> {
                            val statusMessage by profileAdminViewModel.statusMessage.collectAsStateWithLifecycle()
                            PricingScreen(
                                plans = profileAdminViewModel.plans,
                                session = session,
                                statusMessage = statusMessage,
                                onSelectPlan = { planId, openUrl ->
                                    profileAdminViewModel.checkoutPlan(
                                        planId = planId,
                                        onOpenStripeUrl = openUrl,
                                        onActivated = {}
                                    )
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AdminDashboardRoute> {
                            val overview by profileAdminViewModel.adminOverview.collectAsStateWithLifecycle()
                            val statusMessage by profileAdminViewModel.statusMessage.collectAsStateWithLifecycle()
                            val videos by profileAdminViewModel.allVideos.collectAsStateWithLifecycle()
                            val savedPlaylists by profileAdminViewModel.savedPlaylists.collectAsStateWithLifecycle()
                            val importProgress by profileAdminViewModel.importProgress.collectAsStateWithLifecycle()

                            AdminDashboardScreen(
                                overview = overview,
                                videos = videos,
                                savedPlaylists = savedPlaylists,
                                importProgress = importProgress,
                                statusMessage = statusMessage,
                                onLoadOverview = profileAdminViewModel::loadAdminOverview,
                                onExecuteAllPlaylists = profileAdminViewModel::executeAllPlaylists,
                                onCancelPlaylistImport = profileAdminViewModel::cancelPlaylistImport,
                                onRefreshSinglePlaylist = profileAdminViewModel::refreshSinglePlaylist,
                                onTogglePlaylistEnabled = profileAdminViewModel::togglePlaylistEnabled,
                                onDeletePlaylist = profileAdminViewModel::deletePlaylist,
                                onRestorePlaylist = profileAdminViewModel::restoreMergedPlaylist,
                                onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                                onOpenHealth = { navController.navigate(AppHealthRoute) },
                                onAddOrUpdatePlaylist = profileAdminViewModel::upsertAndExecutePlaylist,
                                onAddVideo = { title, desc, cat, url, thumb, dir, reg, year, dur, live, drm ->
                                    profileAdminViewModel.addAdminVideo(
                                        title, desc, cat, url, thumb, dir, reg, year, dur, live, drm
                                    ) {}
                                },
                                onTogglePublish = profileAdminViewModel::toggleVideoPublished,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DiagnosticsRoute> {
                            val logs by profileAdminViewModel.duplicateLogs.collectAsStateWithLifecycle()
                            val savedPlaylists by profileAdminViewModel.savedPlaylists.collectAsStateWithLifecycle()
                            val statusMessage by profileAdminViewModel.statusMessage.collectAsStateWithLifecycle()

                            DiagnosticsScreen(
                                logs = logs,
                                playlists = savedPlaylists,
                                statusMessage = statusMessage,
                                onRestorePlaylist = profileAdminViewModel::restoreMergedPlaylist,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AppHealthRoute> {
                            val snapshot by profileAdminViewModel.healthSnapshot.collectAsStateWithLifecycle()

                            AppHealthScreen(
                                snapshot = snapshot,
                                onRefreshSnapshot = profileAdminViewModel::loadHealthSnapshot,
                                onClearLogoCache = profileAdminViewModel::clearLogoCache,
                                onUpdateRefreshInterval = profileAdminViewModel::updateRefreshInterval,
                                onUpdateMaxChannelsCap = profileAdminViewModel::updateMaxChannelsCap,
                                onToggleCasting = profileAdminViewModel::setCastingEnabled,
                                onRefreshPlaylist = profileAdminViewModel::refreshSinglePlaylist,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
