package dev.omnikit.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.AndroidEntryPoint
import dev.omnikit.core.data.prefs.ThemeMode
import dev.omnikit.core.data.prefs.UserPreferences
import dev.omnikit.core.data.prefs.UserPreferencesRepository
import dev.omnikit.core.designsystem.theme.OmniKitTheme
import dev.omnikit.core.detect.DetectionResult
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.detect.ToolDetector
import dev.omnikit.feature.activity.ActivityScreen
import dev.omnikit.feature.downloader.ui.DownloaderToolScreen
import dev.omnikit.feature.home.HomeScreen
import dev.omnikit.feature.image.ui.ImageToolScreen
import dev.omnikit.feature.media.ui.MediaToolScreen
import dev.omnikit.feature.ocr.ui.OcrToolScreen
import dev.omnikit.feature.pdf.ui.PdfToolScreen
import dev.omnikit.feature.search.ui.SearchToolScreen
import dev.omnikit.feature.settings.SettingsScreen
import dev.omnikit.feature.watermark.ui.WatermarkToolScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
private data object HomeRoute

@Serializable
private data object ActivityRoute

@Serializable
private data object SettingsRoute

@Serializable
private data class ImageToolRoute(
    val uri: String? = null,
)

@Serializable
private data class PdfToolRoute(
    val uri: String? = null,
)

@Serializable
private data class OcrToolRoute(
    val uri: String? = null,
)

@Serializable
private data class MediaToolRoute(
    val uri: String? = null,
)

@Serializable
private data class DownloaderToolRoute(
    val url: String? = null,
)

@Serializable
private data object SearchToolRoute

@Serializable
private data class WatermarkToolRoute(
    val uri: String? = null,
)

private data class SharedPayload(
    val uri: String? = null,
    val mimeType: String? = null,
    val text: String? = null,
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var prefsRepository: UserPreferencesRepository

    private val sharedPayloadState = mutableStateOf<SharedPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            val prefs by prefsRepository.preferences.collectAsStateWithLifecycle(initialValue = null)
            val currentPrefs = prefs
            val darkTheme =
                when (currentPrefs?.themeMode) {
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                    ThemeMode.SYSTEM, null -> isSystemInDarkTheme()
                }
            val scope = rememberCoroutineScope()

            OmniKitTheme(darkTheme = darkTheme) {
                if (currentPrefs == null) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {}
                } else if (!currentPrefs.onboardingDone) {
                    OnboardingScreen(
                        appName = stringResource(R.string.app_name),
                        youtubeEnabled = BuildConfig.YOUTUBE_ENABLED,
                    ) { crashReports, analytics ->
                        scope.launch {
                            prefsRepository.completeOnboarding(crashReports, analytics)
                        }
                    }
                } else {
                    OmniKitAppShell(
                        prefs = currentPrefs,
                        sharedPayload = sharedPayloadState.value,
                        onSharedHandled = { sharedPayloadState.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if ((uri != null) || !text.isNullOrBlank()) {
                    sharedPayloadState.value =
                        SharedPayload(
                            uri = uri?.toString(),
                            mimeType = intent.type,
                            text = text,
                        )
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                    }
                val first = uris?.firstOrNull() ?: return
                sharedPayloadState.value =
                    SharedPayload(
                        uri = first.toString(),
                        mimeType = intent.type,
                    )
            }
        }
    }
}

@Composable
private fun OmniKitAppShell(
    prefs: UserPreferences,
    sharedPayload: SharedPayload?,
    onSharedHandled: () -> Unit,
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val detector = remember { ToolDetector(BuildConfig.YOUTUBE_ENABLED) }
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination

    SharedPayloadEffect(
        sharedPayload = sharedPayload,
        onboardingDone = prefs.onboardingDone,
        detector = detector,
        navController = navController,
        snackbarHostState = snackbarHostState,
        onSharedHandled = onSharedHandled,
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if ((destination != null) && destination.isTopLevelRoute()) {
                OmniKitBottomBar(
                    destination = destination,
                    navController = navController,
                )
            }
        },
    ) { innerPadding ->
        OmniKitNavHost(
            navController = navController,
            modifier = Modifier.padding(innerPadding),
            onShowMessage = { message ->
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }
}

@Composable
private fun SharedPayloadEffect(
    sharedPayload: SharedPayload?,
    onboardingDone: Boolean,
    detector: ToolDetector,
    navController: NavHostController,
    snackbarHostState: SnackbarHostState,
    onSharedHandled: () -> Unit,
) {
    LaunchedEffect(sharedPayload, onboardingDone) {
        if (sharedPayload == null) return@LaunchedEffect
        val mimeResult = detector.fromMime(sharedPayload.mimeType)
        when {
            (sharedPayload.uri != null) &&
                (mimeResult is DetectionResult.MatchingTools) &&
                mimeResult.tools.contains(Tool.IMAGE) -> {
                navController.navigate(ImageToolRoute(uri = sharedPayload.uri))
            }
            (sharedPayload.uri != null) &&
                (mimeResult is DetectionResult.MatchingTools) &&
                mimeResult.tools.contains(Tool.PDF) -> {
                navController.navigate(PdfToolRoute(uri = sharedPayload.uri))
            }
            (sharedPayload.uri != null) &&
                (mimeResult is DetectionResult.MatchingTools) &&
                mimeResult.tools.contains(Tool.VIDEO) -> {
                navController.navigate(MediaToolRoute(uri = sharedPayload.uri))
            }
            !sharedPayload.text.isNullOrBlank() -> {
                when (val urlResult = detector.fromUrl(sharedPayload.text)) {
                    is DetectionResult.DownloadUrl -> {
                        navController.navigate(DownloaderToolRoute(url = urlResult.url))
                    }
                    else -> {
                        snackbarHostState.showSnackbar(sharedTextMessage(detector, sharedPayload.text))
                    }
                }
            }
            else -> {
                snackbarHostState.showSnackbar("Tool for this file arrives in a later milestone")
            }
        }
        onSharedHandled()
    }
}

@Composable
private fun OmniKitBottomBar(
    destination: NavDestination,
    navController: NavHostController,
) {
    NavigationBar {
        NavigationBarItem(
            selected = destination.hasRoute<HomeRoute>(),
            onClick = { navController.navigateTopLevel(HomeRoute) },
            icon = { Icon(Icons.Outlined.GridView, contentDescription = "Home") },
            label = { Text("Home") },
        )
        NavigationBarItem(
            selected = destination.hasRoute<ActivityRoute>(),
            onClick = { navController.navigateTopLevel(ActivityRoute) },
            icon = { Icon(Icons.Outlined.History, contentDescription = "Activity") },
            label = { Text("Activity") },
        )
        NavigationBarItem(
            selected = destination.hasRoute<SettingsRoute>(),
            onClick = { navController.navigateTopLevel(SettingsRoute) },
            icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
            label = { Text("Settings") },
        )
    }
}

@Composable
private fun OmniKitNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
    ) {
        composable<HomeRoute> {
            HomeScreen(
                appName = stringResource(R.string.app_name),
                youtubeEnabled = BuildConfig.YOUTUBE_ENABLED,
                onOpenTool = { tool, uri ->
                    when (tool) {
                        Tool.IMAGE -> navController.navigate(ImageToolRoute(uri = uri))
                        Tool.PDF -> navController.navigate(PdfToolRoute(uri = uri))
                        Tool.OCR -> navController.navigate(OcrToolRoute(uri = uri))
                        Tool.VIDEO -> navController.navigate(MediaToolRoute(uri = uri))
                        Tool.DOWNLOAD -> navController.navigate(DownloaderToolRoute(url = uri))
                        Tool.SEARCH -> navController.navigate(SearchToolRoute)
                        Tool.WATERMARK -> navController.navigate(WatermarkToolRoute(uri = uri))
                    }
                },
                onUpcomingTool = { tool ->
                    onShowMessage(upcomingToolMessage(tool))
                },
            )
        }

        composable<ActivityRoute> {
            ActivityScreen()
        }

        composable<SettingsRoute> {
            SettingsScreen(
                versionName = BuildConfig.VERSION_NAME,
                flavorLabel = BuildConfig.FLAVOR_LABEL,
                youtubeEnabled = BuildConfig.YOUTUBE_ENABLED,
            )
        }

        composable<ImageToolRoute> { entry ->
            val (uri) = entry.toRoute<ImageToolRoute>()
            ImageToolScreen(
                initialUri = uri,
                onBack = { navController.popBackStack() },
            )
        }

        composable<PdfToolRoute> { entry ->
            val (uri) = entry.toRoute<PdfToolRoute>()
            PdfToolScreen(
                initialUri = uri,
                onBack = { navController.popBackStack() },
            )
        }

        composable<OcrToolRoute> { entry ->
            val (uri) = entry.toRoute<OcrToolRoute>()
            OcrToolScreen(
                initialUri = uri,
                onBack = { navController.popBackStack() },
            )
        }

        composable<MediaToolRoute> { entry ->
            val (uri) = entry.toRoute<MediaToolRoute>()
            MediaToolScreen(
                initialUri = uri,
                onBack = { navController.popBackStack() },
            )
        }

        composable<DownloaderToolRoute> { entry ->
            val (url) = entry.toRoute<DownloaderToolRoute>()
            DownloaderToolScreen(
                initialUrl = url,
                youtubeEnabled = BuildConfig.YOUTUBE_ENABLED,
                onBack = { navController.popBackStack() },
            )
        }

        composable<SearchToolRoute> {
            SearchToolScreen(
                onBack = { navController.popBackStack() },
            )
        }

        composable<WatermarkToolRoute> { entry ->
            val (uri) = entry.toRoute<WatermarkToolRoute>()
            WatermarkToolScreen(
                initialUri = uri,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

private fun NavDestination.isTopLevelRoute(): Boolean =
    hasRoute<HomeRoute>() || hasRoute<ActivityRoute>() || hasRoute<SettingsRoute>()

private fun NavHostController.navigateTopLevel(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun sharedTextMessage(
    detector: ToolDetector,
    text: String,
): String =
    when (detector.fromUrl(text)) {
        is DetectionResult.DownloadUrl -> "Downloader arrives in M5"
        is DetectionResult.BlockedYoutubeUrl -> "YouTube links are disabled in the Play build"
        else -> "Shared text is not a supported video link"
    }

private fun upcomingToolMessage(tool: Tool): String =
    when (tool) {
        Tool.PDF -> "PDF tools arrive in M2"
        Tool.OCR -> "Text scanner arrives in M3"
        Tool.VIDEO -> "Video and audio tools arrive in M4"
        Tool.DOWNLOAD -> "Downloader arrives in M5"
        Tool.IMAGE -> "Image tools"
        Tool.SEARCH -> "File search"
        Tool.WATERMARK -> "Watermark"
    }
