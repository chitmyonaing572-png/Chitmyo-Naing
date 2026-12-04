package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.AiCoHostSheet
import com.example.ui.BackgroundMusicSheet
import com.example.ui.MenuKeywordsDialog
import com.example.ui.ShopSettingsSheet
import com.example.ui.TeaShopStageScreen
import com.example.ui.TeaShopViewModel
import com.example.ui.TikTokBridgeSheet
import com.example.ui.theme.TeaShopLiveTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        // Keep screen awake while streaming on TikTok Live
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            TeaShopLiveTheme {
                val viewModel: TeaShopViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val aiUiState by viewModel.aiUiState.collectAsStateWithLifecycle()

                var showMusicSheet by remember { mutableStateOf(false) }
                var showAiSheet by remember { mutableStateOf(false) }
                var showBridgeSheet by remember { mutableStateOf(false) }
                var showSettingsSheet by remember { mutableStateOf(false) }
                var showMenuDialog by remember { mutableStateOf(false) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> viewModel.setAppForeground(true)
                            Lifecycle.Event.ON_PAUSE -> viewModel.setAppForeground(false)
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                // Exit Broadcast Mode with back press if active
                BackHandler(enabled = uiState.broadcastMode) {
                    viewModel.toggleBroadcastMode()
                }

                TeaShopStageScreen(
                    uiState = uiState,
                    onToggleBroadcastMode = viewModel::toggleBroadcastMode,
                    onToggleLiveSession = viewModel::toggleLiveSession,
                    onSetCameraEnabled = viewModel::setCameraEnabled,
                    onToggleCameraLens = viewModel::toggleCameraLens,
                    onToggleAutoCrowd = viewModel::toggleAutoCrowd,
                    onToggleSoundQuick = viewModel::toggleSoundQuick,
                    onSubmitManualOrder = viewModel::submitManualOrder,
                    onQuickJoin = viewModel::triggerQuickJoin,
                    onQuickFollow = viewModel::triggerQuickFollow,
                    onQuickGift = viewModel::triggerQuickGift,
                    onQuickLikeBurst = viewModel::triggerQuickLikeBurst,
                    onTriggerEngagementShoutout = viewModel::triggerEngagementShoutout,
                    onOpenMusicSheet = { showMusicSheet = true },
                    onOpenAiSheet = { showAiSheet = true },
                    onOpenBridgeSheet = { showBridgeSheet = true },
                    onOpenSettingsSheet = { showSettingsSheet = true },
                    onOpenMenuDialog = { showMenuDialog = true }
                )

                if (showMusicSheet) {
                    BackgroundMusicSheet(
                        settings = uiState.settings,
                        builtInCafeTracks = viewModel.builtInCafeTracks(uiState.settings.builtInTrackStates),
                        isLiveSessionActive = uiState.isLiveSessionActive,
                        currentMp3Uri = uiState.currentMp3Uri,
                        currentMp3Title = uiState.currentMp3Title,
                        ttsBurmeseReady = uiState.ttsBurmeseReady,
                        onAddMp3Tracks = viewModel::addMp3Tracks,
                        onToggleTrackEnabled = viewModel::toggleMp3TrackEnabled,
                        onPlayMp3Track = viewModel::playMp3Track,
                        onToggleBuiltInTrackEnabled = viewModel::toggleBuiltInTrackEnabled,
                        onPlayBuiltInTrack = viewModel::playBuiltInTrack,
                        onStopPreview = viewModel::stopMp3Preview,
                        onSetBgmOnlyWhenLive = viewModel::setBgmOnlyWhenLive,
                        onSetUseBuiltInCopyrightFreeBgm = viewModel::setUseBuiltInCopyrightFreeBgm,
                        onTriggerEngagementShoutout = viewModel::triggerEngagementShoutout,
                        onRemoveMp3Track = viewModel::removeMp3Track,
                        onTestBurmeseVoice = viewModel::testBurmeseVoice,
                        onDismiss = { showMusicSheet = false }
                    )
                }

                if (showAiSheet) {
                    AiCoHostSheet(
                        aiState = aiUiState,
                        onAskHost = viewModel::askAiCoHost,
                        onSmartOrder = viewModel::serveWithAiOrder,
                        onClearState = viewModel::resetAiState,
                        onDismiss = { showAiSheet = false }
                    )
                }

                if (showBridgeSheet) {
                    TikTokBridgeSheet(
                        settings = uiState.settings,
                        connectionState = uiState.connectionState,
                        localIpAddress = uiState.localIpAddress,
                        logs = uiState.bridgeLogs,
                        onConnectDirectTikTok = viewModel::connectDirectTikTok,
                        onConnectWebSocket = viewModel::connectWebSocket,
                        onDisconnectWebSocket = viewModel::disconnectWebSocket,
                        onSendSelfTest = viewModel::sendBridgeSelfTest,
                        onDismiss = { showBridgeSheet = false }
                    )
                }

                if (showSettingsSheet) {
                    ShopSettingsSheet(
                        settings = uiState.settings,
                        sessionOrdersServed = uiState.sessionOrdersServed,
                        ttsBurmeseReady = uiState.ttsBurmeseReady,
                        onOpenMusicSheet = {
                            showSettingsSheet = false
                            showMusicSheet = true
                        },
                        onTestBurmeseVoice = viewModel::testBurmeseVoice,
                        onSave = viewModel::saveSettings,
                        onClearAllTables = viewModel::clearAllTables,
                        onDismiss = { showSettingsSheet = false }
                    )
                }

                if (showMenuDialog) {
                    MenuKeywordsDialog(
                        onServeDish = { dish ->
                            viewModel.submitManualOrder("", dish)
                        },
                        onDismiss = { showMenuDialog = false }
                    )
                }
            }
        }
    }
}
