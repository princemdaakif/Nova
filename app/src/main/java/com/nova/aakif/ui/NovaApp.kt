package com.nova.aakif.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nova.aakif.BuildConfig
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.ui.components.OfflineVoiceVisualizer
import com.nova.aakif.ui.components.SiriWakeOverlay
import com.nova.aakif.ui.i18n.UiStringCatalog
import com.nova.aakif.ui.screens.CommandJsonEditorScreen
import com.nova.aakif.ui.screens.HomeScreen
import com.nova.aakif.ui.screens.LanguagesScreen
import com.nova.aakif.ui.screens.MyWordsScreen
import com.nova.aakif.ui.screens.PermissionsScreen
import com.nova.aakif.ui.screens.SettingsScreen
import com.nova.aakif.ui.screens.ToolsAndRoutinesScreen
import com.nova.aakif.ui.screens.VoiceLockScreen
import com.nova.aakif.ui.theme.NovaTheme

object NovaRoutes {
    const val HOME = "home"
    const val LANGUAGES = "languages"
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    const val JSON_EDITOR = "json_editor"
    const val VOICE_LOCK = "voice_lock"
    const val MY_WORDS = "my_words"
    const val TOOLS = "tools"
}

private val secondaryRoutes = setOf(
    NovaRoutes.JSON_EDITOR,
    NovaRoutes.VOICE_LOCK,
    NovaRoutes.MY_WORDS,
    NovaRoutes.TOOLS
)

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

@Composable
private fun NovaSnackbarObserver(
    viewModel: NovaViewModel,
    snackbarHostState: SnackbarHostState
) {
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }
}

@Composable
private fun SiriWakeOverlayHost(
    viewModel: NovaViewModel,
    modifier: Modifier = Modifier
) {
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val isActive = voiceState.engineState == com.nova.aakif.voice.VoiceEngineState.CAPTURING_COMMAND ||
        voiceState.engineState == com.nova.aakif.voice.VoiceEngineState.PROCESSING ||
        voiceState.isSessionActive ||
        voiceState.isMicMuted ||
        voiceState.pendingConfirmation != null
    val micLevel = if (isActive && !voiceState.isMicMuted) {
        viewModel.micLevel.collectAsStateWithLifecycle().value
    } else {
        0f
    }
    SiriWakeOverlay(
        voiceState = voiceState,
        micLevelProvider = { micLevel },
        onStop = { viewModel.endActiveSession() },
        onToggleMute = { viewModel.toggleMicMute() },
        onConfirm = { viewModel.confirmPending() },
        onCancel = { viewModel.cancelPending() },
        modifier = modifier
    )
}

@Composable
private fun DashboardVisualizerHost(
    viewModel: NovaViewModel,
    voskReady: Boolean,
    sherpaReadyLabel: String
) {
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val isActive = (voiceState.engineState == com.nova.aakif.voice.VoiceEngineState.CAPTURING_COMMAND ||
        voiceState.engineState == com.nova.aakif.voice.VoiceEngineState.PROCESSING) && !voiceState.isMicMuted
    val micLevel = if (isActive) {
        viewModel.micLevel.collectAsStateWithLifecycle().value
    } else {
        0f
    }
    OfflineVoiceVisualizer(
        engineState = voiceState.engineState,
        isServiceRunning = voiceState.isServiceRunning,
        isMicMuted = voiceState.isMicMuted,
        voskReady = voskReady,
        sherpaReadyLabel = sherpaReadyLabel,
        micLevelProvider = { micLevel }
    )
}

@Composable
fun NovaApp(viewModel: NovaViewModel) {
    // Only collect settings at the root so high-frequency flows (audio levels, partials, downloads)
    // never force the Scaffold, NavigationBar, or sibling screens to recompose.
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val uiLangInfo = remember(settings.uiLanguage) { LanguageCatalog.byCode(settings.uiLanguage) }
    val layoutDirection = if (uiLangInfo.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = remember(settings.uiLanguage) { UiStringCatalog.forLanguage(settings.uiLanguage) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: NovaRoutes.HOME
    var jsonEditorLanguage by remember { mutableStateOf(settings.activeSpeechLanguage) }
    val startDestination = remember {
        if (settings.onboardingCompleted) NovaRoutes.HOME else NovaRoutes.SETUP
    }

    val snackbarHostState = remember { SnackbarHostState() }
    NovaSnackbarObserver(viewModel = viewModel, snackbarHostState = snackbarHostState)

    val tabs = remember(strings) {
        listOf(
            NavTab(NovaRoutes.HOME, strings.navHome, Icons.Filled.Home, "nav_home"),
            NavTab(NovaRoutes.LANGUAGES, strings.navLanguages, Icons.Filled.Translate, "nav_languages"),
            NavTab(NovaRoutes.SETUP, strings.navSetup, Icons.Filled.Shield, "nav_setup"),
            NavTab(NovaRoutes.SETTINGS, strings.navSettings, Icons.Filled.Settings, "nav_settings")
        )
    }

    val navigateToTab: (String) -> Unit = remember(navController) {
        { route ->
            navController.navigate(route) {
                popUpTo(NovaRoutes.HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        NovaTheme(
            themeMode = settings.themeMode,
            largeTouchControls = settings.largeTouchControls
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isSecondaryScreen = currentRoute in secondaryRoutes
                val useRail = maxWidth >= 600.dp && !isSecondaryScreen
                val showBottomBar = !useRail && !isSecondaryScreen

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar {
                                tabs.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentRoute == tab.route,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag)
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
                        if (useRail) {
                            NavigationRail {
                                tabs.forEach { tab ->
                                    NavigationRailItem(
                                        selected = currentRoute == tab.route,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = startDestination,
                                enterTransition = {
                                    if (targetState.destination.route in secondaryRoutes) {
                                        slideInHorizontally(
                                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                                            initialOffsetX = { it / 4 }
                                        ) + fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
                                    } else {
                                        fadeIn(animationSpec = tween(150, easing = FastOutSlowInEasing))
                                    }
                                },
                                exitTransition = {
                                    if (targetState.destination.route in secondaryRoutes) {
                                        slideOutHorizontally(
                                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                                            targetOffsetX = { -it / 8 }
                                        ) + fadeOut(animationSpec = tween(160, easing = FastOutSlowInEasing))
                                    } else {
                                        fadeOut(animationSpec = tween(130, easing = FastOutSlowInEasing))
                                    }
                                },
                                popEnterTransition = {
                                    if (initialState.destination.route in secondaryRoutes) {
                                        slideInHorizontally(
                                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                                            initialOffsetX = { -it / 8 }
                                        ) + fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
                                    } else {
                                        fadeIn(animationSpec = tween(150, easing = FastOutSlowInEasing))
                                    }
                                },
                                popExitTransition = {
                                    if (initialState.destination.route in secondaryRoutes) {
                                        slideOutHorizontally(
                                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                                            targetOffsetX = { it / 4 }
                                        ) + fadeOut(animationSpec = tween(160, easing = FastOutSlowInEasing))
                                    } else {
                                        fadeOut(animationSpec = tween(130, easing = FastOutSlowInEasing))
                                    }
                                }
                            ) {
                                composable(NovaRoutes.HOME) {
                                    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
                                    val packStatuses by viewModel.packStatuses.collectAsStateWithLifecycle()
                                    val voskStatuses by viewModel.voskStatuses.collectAsStateWithLifecycle()
                                    val history by viewModel.history.collectAsStateWithLifecycle()
                                    val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
                                    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
                                    val voiceProfileSummary by viewModel.voiceProfileSummary.collectAsStateWithLifecycle()
                                    val commandPreview by viewModel.commandPreview.collectAsStateWithLifecycle()
                                    val lockBadge = when {
                                        settings.voiceProfileNeedsReenroll && voiceProfileSummary.enrolled -> "Voice Lock: Re-enroll needed"
                                        settings.voiceLockEnabled && voiceProfileSummary.enrolled -> "My Voice Only: ON"
                                        else -> ""
                                    }
                                    HomeScreen(
                                        strings = strings,
                                        settings = settings,
                                        voiceState = voiceState,
                                        packStatuses = packStatuses,
                                        voskStatuses = voskStatuses,
                                        history = history,
                                        ttsStatus = ttsStatus,
                                        isAccessibilityConnected = isAccessibilityConnected,
                                        voiceLockBadge = lockBadge,
                                        commandPreview = commandPreview,
                                        onMicTap = { viewModel.onMicTapped() },
                                        onToggleService = { viewModel.toggleWakeService() },
                                        onToggleMute = { viewModel.toggleMicMute() },
                                        onDownloadVosk = { viewModel.downloadVoskPack(settings.voskVariant) },
                                        onCancelVoskDownload = { viewModel.cancelDownload(settings.voskVariant.id) },
                                        onSelectSpeechLanguage = { viewModel.setActiveSpeechLanguage(it) },
                                        onRunTypedCommand = { viewModel.runTypedCommand(it) },
                                        onPreviewCommand = { viewModel.previewCommand(it) },
                                        onClearCommandPreview = { viewModel.clearCommandPreview() },
                                        onConfirmPending = { viewModel.confirmPending() },
                                        onCancelPending = { viewModel.cancelPending() },
                                        onPickDisambiguation = { viewModel.pickDisambiguation(it) },
                                        onOpenLanguages = { navigateToTab(NovaRoutes.LANGUAGES) },
                                        onOpenSetup = { navigateToTab(NovaRoutes.SETUP) },
                                        onOpenVoiceLock = { navController.navigate(NovaRoutes.VOICE_LOCK) },
                                        onInstallTtsVoice = { viewModel.openTtsInstaller() },
                                        onDismissTtsMissing = { viewModel.dismissMissingTts() },
                                        onDeleteHistoryItem = { viewModel.deleteHistoryItem(it) },
                                        onEditHistoryItem = { orig, corr -> viewModel.teachCorrectionFromHistory(orig, corr) },
                                        onClearHistory = { viewModel.clearHistory() },
                                        onDownloadSherpaLanguage = { viewModel.downloadSherpaPack(it) },
                                        onReadScreenAloud = { viewModel.readScreenAloud() },
                                        onRepeatLastReply = { viewModel.repeatLastReply() },
                                        onStopSpeaking = { viewModel.stopSpeaking() },
                                        onShowItemNumbers = { viewModel.showItemNumbersOnScreen() },
                                        visualizerContent = {
                                            val voskReady = voskStatuses.values.any {
                                                it is com.nova.aakif.data.model.PackStatus.Installed && it.verified
                                            }
                                            val mixedReady = viewModel.mixedStatuses.collectAsStateWithLifecycle().value.values.any {
                                                it is com.nova.aakif.data.model.PackStatus.Installed && it.verified
                                            }
                                            val sherpaCount = packStatuses.values.count {
                                                it is com.nova.aakif.data.model.PackStatus.Installed && it.verified
                                            }
                                            val sherpaLabel = when {
                                                mixedReady && sherpaCount > 0 -> "Mixed + $sherpaCount packs"
                                                mixedReady -> "Mixed Ready"
                                                sherpaCount > 0 -> "$sherpaCount lang${if (sherpaCount == 1) "" else "s"} ready"
                                                else -> "Download packs"
                                            }
                                            DashboardVisualizerHost(
                                                viewModel = viewModel,
                                                voskReady = voskReady,
                                                sherpaReadyLabel = sherpaLabel
                                            )
                                        }
                                    )
                                }

                                composable(NovaRoutes.LANGUAGES) {
                                    val packStatuses by viewModel.packStatuses.collectAsStateWithLifecycle()
                                    val voskStatuses by viewModel.voskStatuses.collectAsStateWithLifecycle()
                                    val mixedStatuses by viewModel.mixedStatuses.collectAsStateWithLifecycle()
                                    val speakerStatuses by viewModel.speakerStatuses.collectAsStateWithLifecycle()
                                    val vadStatus by viewModel.vadStatus.collectAsStateWithLifecycle()
                                    val bundleState by viewModel.bundleState.collectAsStateWithLifecycle()
                                    val comparisonResults by viewModel.comparisonResults.collectAsStateWithLifecycle()
                                    val isComparingModels by viewModel.isComparingModels.collectAsStateWithLifecycle()
                                    val freeStorageBytes by viewModel.freeStorageBytes.collectAsStateWithLifecycle()
                                    LanguagesScreen(
                                        strings = strings,
                                        settings = settings,
                                        packStatuses = packStatuses,
                                        voskStatuses = voskStatuses,
                                        mixedStatuses = mixedStatuses,
                                        speakerStatuses = speakerStatuses,
                                        vadStatus = vadStatus,
                                        bundleState = bundleState,
                                        comparisonResults = comparisonResults,
                                        isComparingModels = isComparingModels,
                                        freeStorageBytes = freeStorageBytes,
                                        onCheckNetwork = { viewModel.checkNetworkKind() },
                                        onDownloadRecommendedBundle = { viewModel.downloadRecommendedMixedBundle() },
                                        onCancelRecommendedBundle = { viewModel.cancelRecommendedBundle() },
                                        onDownloadSherpa = { viewModel.downloadSherpaPack(it) },
                                        onVerifySherpa = { viewModel.verifySherpaPack(it) },
                                        onDeleteSherpa = { viewModel.deleteSherpaPack(it) },
                                        onCancelDownload = { viewModel.cancelDownload(it) },
                                        onSetActiveSpeechLanguage = { viewModel.setActiveSpeechLanguage(it) },
                                        onDownloadVosk = { viewModel.downloadVoskPack(it) },
                                        onDeleteVosk = { viewModel.deleteVoskPack(it) },
                                        onSelectVoskVariant = { viewModel.setVoskVariant(it) },
                                        onDownloadMixed = { viewModel.downloadMixedAsrPack(it) },
                                        onDeleteMixed = { viewModel.deleteMixedAsrPack(it) },
                                        onSelectMixedVariant = { viewModel.selectMixedAsrVariant(it) },
                                        onActivateMixedMode = { viewModel.activateMixedLanguageMode() },
                                        onCompareModels = { viewModel.compareInstalledModelsOnVoice() },
                                        onToggleGemma = { viewModel.setGemmaEnabled(it) },
                                        onImportGemmaUri = { uri, name -> viewModel.importGemmaModel(uri, name) },
                                        onClearGemma = { viewModel.clearGemmaModel() },
                                        onEditCommandsJson = { code ->
                                            jsonEditorLanguage = code
                                            navController.navigate(NovaRoutes.JSON_EDITOR)
                                        }
                                    )
                                }

                                composable(NovaRoutes.SETUP) {
                                    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
                                    PermissionsScreen(
                                        strings = strings,
                                        permissions = permissions,
                                        showFinishButton = !settings.onboardingCompleted,
                                        onRefreshPermissions = { viewModel.refreshEnvironment() },
                                        onFinishSetup = {
                                            viewModel.completeOnboarding()
                                            navigateToTab(NovaRoutes.HOME)
                                        }
                                    )
                                }

                                composable(NovaRoutes.SETTINGS) {
                                    val voiceProfileSummary by viewModel.voiceProfileSummary.collectAsStateWithLifecycle()
                                    val vadStatus by viewModel.vadStatus.collectAsStateWithLifecycle()
                                    val loadedRamSummary by viewModel.loadedRamSummary.collectAsStateWithLifecycle()
                                    val wakeVocabResult by viewModel.wakeVocabResult.collectAsStateWithLifecycle()
                                    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
                                    SettingsScreen(
                                        strings = strings,
                                        settings = settings,
                                        voiceProfileSummary = voiceProfileSummary,
                                        vadStatus = vadStatus,
                                        loadedRamSummary = loadedRamSummary,
                                        wakeVocabResult = wakeVocabResult,
                                        onWakePhraseDraftChanged = { viewModel.checkWakeWordVocabulary(it) },
                                        onSaveWakePhrase = { viewModel.saveWakeWord(it) },
                                        onSelectUiLanguage = { viewModel.setUiLanguage(it) },
                                        onSelectThemeMode = { viewModel.setThemeMode(it) },
                                        onToggleSpeakResponses = { viewModel.setSpeakResponses(it) },
                                        onToggleStartOnBoot = { viewModel.setStartOnBoot(it) },
                                        onVadSensitivityChanged = { viewModel.setVadSensitivity(it) },
                                        onPauseTimeoutChanged = { viewModel.setPauseTimeoutMs(it) },
                                        onToggleContinuousSession = { viewModel.setContinuousSessionEnabled(it) },
                                        onSessionTimeoutChanged = { viewModel.setSessionTimeoutSeconds(it) },
                                        onDownloadVad = { viewModel.downloadSileroVad() },
                                        onUnloadUnusedModels = { viewModel.unloadUnusedModelsNow() },
                                        onOpenVoiceLock = { navController.navigate(NovaRoutes.VOICE_LOCK) },
                                        onOpenMyWords = { navController.navigate(NovaRoutes.MY_WORDS) },
                                        onOpenTools = { navController.navigate(NovaRoutes.TOOLS) },
                                        updateState = updateState,
                                        configuredRepo = BuildConfig.GITHUB_REPOSITORY.trim(),
                                        onToggleAutoUpdate = { viewModel.setAutoUpdateEnabled(it) },
                                        onCheckUpdatesNow = { viewModel.checkForUpdatesNow() },
                                        onOpenCommandJsonEditor = { code ->
                                            jsonEditorLanguage = code
                                            navController.navigate(NovaRoutes.JSON_EDITOR)
                                        },
                                        onOpenSetupChecklist = { navigateToTab(NovaRoutes.SETUP) },
                                        onSpeechRateChanged = { viewModel.setSpeechRate(it) },
                                        onSpeechPitchChanged = { viewModel.setSpeechPitch(it) },
                                        onToggleHaptics = { viewModel.setHapticFeedbackEnabled(it) },
                                        onToggleAudioChimes = { viewModel.setAudioChimesEnabled(it) },
                                        onToggleVerboseAnnouncements = { viewModel.setVerboseAnnouncements(it) },
                                        onToggleLargeTouchControls = { viewModel.setLargeTouchControls(it) },
                                        onToggleScreenReaderHelpers = { viewModel.setScreenReaderHelpersEnabled(it) },
                                        onTestVoiceFeedback = { viewModel.testVoiceFeedback() },
                                        onStopSpeaking = { viewModel.stopSpeaking() }
                                    )
                                }

                                composable(NovaRoutes.TOOLS) {
                                    val toolsData by viewModel.toolsData.collectAsStateWithLifecycle()
                                    ToolsAndRoutinesScreen(
                                        toolsData = toolsData,
                                        onAddRoutine = { trigger, steps -> viewModel.addRoutine(trigger, steps) },
                                        onRemoveRoutine = { viewModel.removeRoutine(it) },
                                        onAddAppAlias = { alias, appName -> viewModel.addAppAlias(alias, appName) },
                                        onRemoveAppAlias = { viewModel.removeAppAlias(it) },
                                        onAddNote = { viewModel.addNote(it) },
                                        onRemoveNote = { viewModel.removeNote(it) },
                                        onRemoveReminder = { viewModel.removeReminder(it) },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(NovaRoutes.MY_WORDS) {
                                    val dictionary by viewModel.dictionary.collectAsStateWithLifecycle()
                                    MyWordsScreen(
                                        dictionary = dictionary,
                                        onAddNickname = { nick, name, phone -> viewModel.addNickname(nick, name, phone) },
                                        onRemoveNickname = { viewModel.removeNickname(it) },
                                        onAddPhrase = { phrase, meaning -> viewModel.addCustomPhrase(phrase, meaning) },
                                        onRemovePhrase = { viewModel.removeCustomPhrase(it) },
                                        onResetDefaultPhrases = { viewModel.resetDefaultPhrases() },
                                        onAddCorrection = { heard, corrected -> viewModel.addCorrection(heard, corrected) },
                                        onRemoveCorrection = { viewModel.removeCorrection(it) },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(NovaRoutes.VOICE_LOCK) {
                                    val voiceProfileSummary by viewModel.voiceProfileSummary.collectAsStateWithLifecycle()
                                    val speakerStatuses by viewModel.speakerStatuses.collectAsStateWithLifecycle()
                                    val vadStatus by viewModel.vadStatus.collectAsStateWithLifecycle()
                                    val isRecordingClip by viewModel.isRecordingClip.collectAsStateWithLifecycle()
                                    val recordingLevel by viewModel.recordingLevel.collectAsStateWithLifecycle()
                                    val lastVoiceTestResult by viewModel.lastVoiceTestResult.collectAsStateWithLifecycle()
                                    VoiceLockScreen(
                                        settings = settings,
                                        profileSummary = voiceProfileSummary,
                                        speakerStatuses = speakerStatuses,
                                        vadStatus = vadStatus,
                                        isRecording = isRecordingClip,
                                        recordingLevel = recordingLevel,
                                        lastTestResult = lastVoiceTestResult,
                                        onDownloadSpeakerModel = { viewModel.downloadSpeakerModel(it) },
                                        onDeleteSpeakerModel = { viewModel.deleteSpeakerModel(it) },
                                        onSelectSpeakerModel = { viewModel.setSpeakerModelVariant(it) },
                                        onDownloadVad = { viewModel.downloadSileroVad() },
                                        onCancelDownload = { viewModel.cancelDownload(it) },
                                        onRecordEmbedding = { viewModel.recordEnrollmentEmbedding() },
                                        onSaveProfile = { langs, quiet, noisy, cb ->
                                            viewModel.saveVoiceProfile(langs, quiet, noisy, cb)
                                        },
                                        onTestVoice = { viewModel.testMyVoice() },
                                        onToggleVoiceLock = { viewModel.setVoiceLockEnabled(it) },
                                        onChangeStrictness = { viewModel.setVoiceLockStrictness(it) },
                                        onDeleteProfile = { viewModel.deleteVoiceProfile() },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(NovaRoutes.JSON_EDITOR) {
                                    CommandJsonEditorScreen(
                                        initialLanguageCode = jsonEditorLanguage,
                                        loadJson = { viewModel.loadCommandJson(it) },
                                        getFilePath = { viewModel.getEditableJsonPath(it) },
                                        saveJson = { code, raw -> viewModel.saveCommandJson(code, raw) },
                                        resetJson = { viewModel.resetCommandJson(it) },
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                            }
                        }
                    }
                }

                // Isolated host so live mic levels only redraw the bottom orb/waves, never sibling screens.
                SiriWakeOverlayHost(
                    viewModel = viewModel,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
