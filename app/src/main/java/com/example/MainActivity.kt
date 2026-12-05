package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioPlayerScreen
import com.example.ui.strings.stringsFor
import com.example.ui.theme.OsamaTranslateTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.serialization.Serializable

@Serializable
object LibraryRoute

@Serializable
object BrowserRoute

@Serializable
object StudioRoute

@Serializable
object ModelsRoute

@Serializable
object SettingsRoute

data class NavDestinationItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OsamaTranslateApp()
        }
    }
}

@Composable
fun OsamaTranslateApp(
    viewModel: MainViewModel = viewModel()
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val selectedVideo by viewModel.selectedVideo.collectAsStateWithLifecycle()
    val subtitles by viewModel.subtitles.collectAsStateWithLifecycle()
    val glossaryEntries by viewModel.glossaryEntries.collectAsStateWithLifecycle()
    val modelStates by viewModel.modelStates.collectAsStateWithLifecycle()
    val pipelineStatus by viewModel.pipelineStatus.collectAsStateWithLifecycle()
    val browserLiveState by viewModel.browserLiveState.collectAsStateWithLifecycle()
    val playbackPositionMs by viewModel.playbackPositionMs.collectAsStateWithLifecycle()
    val playbackDurationMs by viewModel.playbackDurationMs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val storageUsedBytes by viewModel.storageUsedBytes.collectAsStateWithLifecycle()

    val strings = stringsFor(preferences.uiLanguage)
    val layoutDirection = if (preferences.uiLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    var browserChromeVisible by remember { mutableStateOf(true) }
    val isOnBrowserRoute = currentDestination?.hasRoute(BrowserRoute::class) == true

    val destinations = listOf(
        NavDestinationItem(
            route = LibraryRoute,
            label = strings.navLibrary,
            selectedIcon = Icons.Filled.VideoLibrary,
            unselectedIcon = Icons.Outlined.VideoLibrary,
            testTag = "nav_library"
        ),
        NavDestinationItem(
            route = BrowserRoute,
            label = strings.navBrowser,
            selectedIcon = Icons.Filled.Language,
            unselectedIcon = Icons.Outlined.Language,
            testTag = "nav_browser"
        ),
        NavDestinationItem(
            route = StudioRoute,
            label = strings.navStudio,
            selectedIcon = Icons.Filled.PlayCircle,
            unselectedIcon = Icons.Outlined.PlayCircle,
            testTag = "nav_studio"
        ),
        NavDestinationItem(
            route = ModelsRoute,
            label = strings.navModels,
            selectedIcon = Icons.Filled.CloudDownload,
            unselectedIcon = Icons.Outlined.CloudDownload,
            testTag = "nav_models"
        ),
        NavDestinationItem(
            route = SettingsRoute,
            label = strings.navSettings,
            selectedIcon = Icons.Filled.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            testTag = "nav_settings"
        )
    )

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    OsamaTranslateTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 700.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        AnimatedVisibility(
                            visible = !useNavRail && (!isOnBrowserRoute || browserChromeVisible),
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    thickness = 0.8.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                    tonalElevation = 4.dp
                                ) {
                                    destinations.forEach { item ->
                                        val selected = currentDestination?.hasRoute(item.route::class) == true
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTopLevel(item.route) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = item.label
                                                )
                                            },
                                            label = { Text(item.label, maxLines = 1) },
                                            modifier = Modifier.testTag(item.testTag)
                                        )
                                    }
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
                        if (useNavRail) {
                            NavigationRail {
                                destinations.forEach { item ->
                                    val selected = currentDestination?.hasRoute(item.route::class) == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label, maxLines = 1) },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = LibraryRoute,
                            modifier = Modifier.weight(1f)
                        ) {
                            composable<LibraryRoute> {
                                LibraryScreen(
                                    videos = videos,
                                    isWhisperReady = viewModel.isWhisperReady(),
                                    strings = strings,
                                    onOpenLocalUri = { uri ->
                                        viewModel.openLocalVideo(uri)
                                        navigateTopLevel(StudioRoute)
                                    },
                                    onOpenOnlineUrl = { url, title ->
                                        viewModel.openOnlineUrl(url, title)
                                        navigateTopLevel(StudioRoute)
                                    },
                                    onSelectVideo = { video ->
                                        viewModel.selectVideo(video)
                                        navigateTopLevel(StudioRoute)
                                    },
                                    onDeleteVideo = viewModel::deleteVideo,
                                    onNavigateToModels = { navigateTopLevel(ModelsRoute) }
                                )
                            }

                            composable<BrowserRoute> {
                                BrowserScreen(
                                    strings = strings,
                                    preferences = preferences,
                                    liveState = browserLiveState,
                                    isWhisperReady = viewModel.isWhisperReady(),
                                    onChromeVisibilityChange = { browserChromeVisible = it },
                                    onTargetLanguageChange = viewModel::setTargetLanguage,
                                    onSubtitleStyleChange = viewModel::setSubtitleStyle,
                                    onToggleBrowserDubbing = viewModel::setBrowserDubbingEnabled,
                                    onToggleAutoSpeakerGender = viewModel::setAutoSpeakerGender,
                                    onToggleNoiseSuppression = viewModel::setNoiseSuppressionEnabled,
                                    onStartMicFallback = viewModel::startBrowserMicFallback,
                                    onStopLiveTranslation = viewModel::stopBrowserLiveTranslation,
                                    onNavigateToModels = { navigateTopLevel(ModelsRoute) },
                                    onOpenBrowserVideo = { url, title, headers ->
                                        viewModel.openBrowserVideo(url, title, headers)
                                        navigateTopLevel(StudioRoute)
                                    }
                                )
                            }

                            composable<StudioRoute> {
                                StudioPlayerScreen(
                                    exoPlayer = viewModel.exoPlayer,
                                    video = selectedVideo,
                                    subtitles = subtitles,
                                    preferences = preferences,
                                    pipelineStatus = pipelineStatus,
                                    playbackPositionMs = playbackPositionMs,
                                    playbackDurationMs = playbackDurationMs,
                                    isPlaying = isPlaying,
                                    exportState = exportState,
                                    strings = strings,
                                    onBackToLibrary = { navigateTopLevel(LibraryRoute) },
                                    onNavigateToModels = { navigateTopLevel(ModelsRoute) },
                                    onSeekTo = viewModel::seekTo,
                                    onSourceLanguageChange = viewModel::setSourceLanguage,
                                    onTargetLanguageChange = viewModel::setTargetLanguage,
                                    onSwapLanguages = viewModel::swapLanguages,
                                    onVoiceGenderChange = viewModel::setVoiceGender,
                                    onAutoSpeakerGenderChange = viewModel::setAutoSpeakerGender,
                                    onNoiseSuppressionChange = viewModel::setNoiseSuppressionEnabled,
                                    onDubbingEnabledChange = viewModel::setDubbingEnabled,
                                    onAutoDuckingChange = viewModel::setAutoDucking,
                                    onOriginalVolumeChange = viewModel::setOriginalVolume,
                                    onDubbingVolumeChange = viewModel::setDubbingVolume,
                                    onDubbingSpeedChange = viewModel::setDubbingSpeed,
                                    onSubtitleStyleChange = viewModel::setSubtitleStyle,
                                    onToggleLiveMode = viewModel::toggleLiveMode,
                                    onStartFullBatch = viewModel::startFullPreTranslation,
                                    onCancelBatch = viewModel::cancelFullPreTranslation,
                                    onExportVideo = viewModel::exportVideo,
                                    onClearExportStatus = viewModel::clearExportStatus,
                                    buildSrtContent = viewModel::buildSrtContent
                                )
                            }

                            composable<ModelsRoute> {
                                ModelsScreen(
                                    uiLanguage = preferences.uiLanguage,
                                    activeWhisperTier = preferences.whisperTier,
                                    modelStates = modelStates,
                                    storageUsedBytes = storageUsedBytes,
                                    totalRamGb = viewModel.totalRamGb,
                                    strings = strings,
                                    onSelectWhisperTier = viewModel::setWhisperTier,
                                    onDownloadModel = viewModel::downloadModel,
                                    onCancelDownload = viewModel::cancelDownload,
                                    onDeleteModel = viewModel::deleteModel,
                                    onTestVoice = viewModel::testVoice
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    preferences = preferences,
                                    glossaryEntries = glossaryEntries,
                                    strings = strings,
                                    onUiLanguageChange = viewModel::setUiLanguage,
                                    onWifiOnlyChange = viewModel::setWifiOnlyDownloads,
                                    onRawUnfilteredChange = viewModel::setRawUnfilteredMode,
                                    onAutoSpeakerGenderChange = viewModel::setAutoSpeakerGender,
                                    onNoiseSuppressionChange = viewModel::setNoiseSuppressionEnabled,
                                    onSubtitleStyleChange = viewModel::setSubtitleStyle,
                                    onAddGlossaryEntry = viewModel::addGlossaryEntry,
                                    onDeleteGlossaryEntry = viewModel::deleteGlossaryEntry
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
