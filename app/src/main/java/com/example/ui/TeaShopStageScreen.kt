package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.BridgeConnectionState
import com.example.model.DishType
import com.example.model.TeaShopUiState
import com.example.ui.theme.ChalkboardBorder
import com.example.ui.theme.ChalkboardGreen
import com.example.ui.theme.EspressoDark
import com.example.ui.theme.GoldenVip
import com.example.ui.theme.MilkTeaAmber
import com.example.ui.theme.PadaukFontFamily
import com.example.ui.theme.RosePink
import com.example.ui.theme.SurfaceGlassDark
import com.example.ui.theme.WarmCream

@Composable
fun TeaShopStageScreen(
    uiState: TeaShopUiState,
    onToggleBroadcastMode: () -> Unit,
    onToggleLiveSession: () -> Unit,
    onSetCameraEnabled: (Boolean) -> Unit,
    onToggleCameraLens: () -> Unit,
    onToggleAutoCrowd: () -> Unit,
    onToggleSoundQuick: () -> Unit,
    onSubmitManualOrder: (String, DishType?) -> Unit,
    onQuickJoin: () -> Unit,
    onQuickFollow: () -> Unit,
    onQuickGift: () -> Unit,
    onQuickLikeBurst: () -> Unit,
    onTriggerEngagementShoutout: () -> Unit,
    onOpenMusicSheet: () -> Unit,
    onOpenAiSheet: () -> Unit,
    onOpenBridgeSheet: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onOpenMenuDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var manualInput by remember { mutableStateOf("") }
    var cameraPermissionHint by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPermissionHint = false
            onSetCameraEnabled(true)
        } else {
            cameraPermissionHint = true
            onSetCameraEnabled(false)
        }
    }

    val handleCameraToggle = {
        if (uiState.cameraEnabled) {
            onSetCameraEnabled(false)
        } else {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                cameraPermissionHint = false
                onSetCameraEnabled(true)
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    val seatedCount = remember(uiState.tables) {
        uiState.tables.sumOf { tbl -> tbl.seats.count { it != null } }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EspressoDark),
        contentAlignment = Alignment.Center
    ) {
        // Constrain max width for tablets/foldables while staying full-bleed on phones
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 540.dp)
                .fillMaxWidth()
        ) {
            // 1. Hand-painted Myanmar Tea Shop background artwork
            Image(
                painter = painterResource(id = R.drawable.img_teashop_bg),
                contentDescription = "Myanmar Tea Shop Interior",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle top scrim for HUD legibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC160B06),
                                Color(0x55160B06),
                                Color.Transparent
                            )
                        )
                    )
            )

            // 2. Interactive Floor with 8 Painted Tables, Burmese Patrons, Waiter, and Reactions
            TeaShopFloorLayer(
                tables = uiState.tables,
                waiter = uiState.waiter,
                floatingReactions = uiState.floatingReactions,
                modifier = Modifier.fillMaxSize()
            )

            // 3. Top TikTok Live Style Streamer Overlay (kept compact at top above the counter)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                val audioActive = uiState.settings.sfxEnabled || uiState.settings.bgmEnabled
                TopHeaderBar(
                    shopName = uiState.settings.shopName,
                    currentLikes = uiState.currentLikes,
                    seatedCount = seatedCount,
                    totalViewers = maxOf(uiState.totalViewersCount, seatedCount),
                    mp3Count = uiState.settings.mp3Playlist.count { it.enabled } +
                        uiState.settings.builtInTrackStates.count { it },
                    cameraEnabled = uiState.cameraEnabled,
                    connectionState = uiState.connectionState,
                    broadcastMode = uiState.broadcastMode,
                    audioActive = audioActive,
                    onToggleCamera = handleCameraToggle,
                    onToggleSoundQuick = onToggleSoundQuick,
                    onToggleBroadcastMode = onToggleBroadcastMode,
                    onOpenMusicSheet = onOpenMusicSheet,
                    onOpenAiSheet = onOpenAiSheet,
                    onOpenBridgeSheet = onOpenBridgeSheet,
                    onOpenSettingsSheet = onOpenSettingsSheet
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Live Status Pill + Elapsed Clock (matches "LIVE • handle | 12:57:55" in screenshot) + Like Goal
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiveBadgeAndTimerRow(
                        handle = uiState.settings.tiktokHandle.ifBlank { "TeaShop" },
                        isLiveActive = uiState.isLiveSessionActive,
                        elapsedSec = uiState.liveElapsedSec,
                        onToggleLiveSession = onToggleLiveSession
                    )
                    LikeGoalBar(
                        currentLikes = uiState.currentLikes,
                        goalTarget = uiState.settings.likeGoalTarget,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                // Two-column HUD kept compact at top: Left (Ticker + Chalkboard) | Right (Hanging Menu Board)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(0.92f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (uiState.tickerItems.isNotEmpty()) {
                            LiveOrderTickerCard(uiState = uiState)
                        }
                        HowToPlayChalkboard()
                    }

                    HangingMenuBoard(
                        onClick = onOpenMenuDialog,
                        modifier = Modifier.weight(1.08f)
                    )
                }

                // VIP Celebration Banner
                AnimatedVisibility(
                    visible = uiState.vipAnnouncement != null,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    uiState.vipAnnouncement?.let { msg ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(6.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFFE69A1E), GoldenVip, Color(0xFFE69A1E))
                                    )
                                )
                                .border(1.5.dp, WarmCream, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "👑 $msg",
                                color = EspressoDark,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (cameraPermissionHint) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xD85E1A1A))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "📷 ကင်မရာဖွင့်ရန် Camera Permission ခွင့်ပြုပေးပါ",
                            color = WarmCream,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // 4. Draggable Host Camera PiP Window (Camera ON / OFF)
            if (uiState.cameraEnabled) {
                HostCameraPipOverlay(
                    useFrontCamera = uiState.useFrontCamera,
                    onFlipCamera = onToggleCameraLens,
                    onCloseCamera = { onSetCameraEnabled(false) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = 10.dp,
                            bottom = if (uiState.broadcastMode) 28.dp else 166.dp
                        )
                )
            }

            // 5. TikTok-style Bottom-Left Join Welcome Banner ("👋 myo naing joined")
            AnimatedVisibility(
                visible = uiState.recentJoinWelcome != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 10.dp,
                        end = 130.dp,
                        bottom = if (uiState.broadcastMode) 28.dp else 160.dp
                    )
            ) {
                uiState.recentJoinWelcome?.let { welcome ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xBF120905))
                            .border(1.dp, GoldenVip.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(text = "👋", fontSize = 13.sp)
                        Text(
                            text = welcome,
                            color = WarmCream,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 6. Bottom Host Control Dock (automatically hidden in Broadcast Mode for clean TikTok Live!)
            AnimatedVisibility(
                visible = !uiState.broadcastMode,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                HostControlDock(
                    manualInput = manualInput,
                    onManualInputChange = { manualInput = it },
                    autoCrowdEnabled = uiState.autoCrowdEnabled,
                    onToggleAutoCrowd = onToggleAutoCrowd,
                    onSubmitOrder = { dish ->
                        onSubmitManualOrder(manualInput, dish)
                        manualInput = ""
                    },
                    onQuickJoin = onQuickJoin,
                    onQuickFollow = onQuickFollow,
                    onQuickGift = onQuickGift,
                    onQuickLikeBurst = onQuickLikeBurst,
                    onTriggerEngagementShoutout = onTriggerEngagementShoutout
                )
            }
        }
    }
}

@Composable
private fun TopHeaderBar(
    shopName: String,
    currentLikes: Int,
    seatedCount: Int,
    totalViewers: Int,
    mp3Count: Int,
    cameraEnabled: Boolean,
    connectionState: BridgeConnectionState,
    broadcastMode: Boolean,
    audioActive: Boolean,
    onToggleCamera: () -> Unit,
    onToggleSoundQuick: () -> Unit,
    onToggleBroadcastMode: () -> Unit,
    onOpenMusicSheet: () -> Unit,
    onOpenAiSheet: () -> Unit,
    onOpenBridgeSheet: () -> Unit,
    onOpenSettingsSheet: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // TikTok-style Streamer Profile Pill (avatar + shop name + likes + viewer count)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceGlassDark)
                .border(1.dp, MilkTeaAmber.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .clickable(onClick = onOpenSettingsSheet)
                .padding(start = 3.dp, end = 8.dp, top = 3.dp, bottom = 3.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MilkTeaAmber)
            ) {
                Text(text = "☕", fontSize = 13.sp)
            }
            Spacer(modifier = Modifier.width(5.dp))
            Column {
                Text(
                    text = shopName,
                    color = WarmCream,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "♥ $currentLikes • 👥$totalViewers • 🪑$seatedCount",
                        color = GoldenVip,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    val dotColor = when (connectionState) {
                        is BridgeConnectionState.Connected -> Color(0xFF4CAF50)
                        is BridgeConnectionState.Connecting -> GoldenVip
                        is BridgeConnectionState.Error -> Color(0xFFFF5252)
                        BridgeConnectionState.Disconnected -> Color(0xFF9E9E9E)
                    }
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Camera ON / OFF Toggle (Always visible so host can switch cam ON/OFF anytime)
            IconButton(
                onClick = onToggleCamera,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (cameraEnabled) Color(0xCC2E7D32) else SurfaceGlassDark)
                    .testTag("camera_toggle_button")
            ) {
                Icon(
                    imageVector = if (cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                    contentDescription = if (cameraEnabled) "Turn Camera Off" else "Turn Camera On",
                    tint = if (cameraEnabled) Color(0xFFB9F6CA) else WarmCream,
                    modifier = Modifier.size(17.dp)
                )
            }

            if (!broadcastMode) {
                IconButton(
                    onClick = onOpenMusicSheet,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SurfaceGlassDark)
                        .testTag("music_playlist_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = "MP3 Music Playlist ($mp3Count/5)",
                        tint = if (mp3Count > 0) Color(0xFF80CBC4) else WarmCream,
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    onClick = onToggleSoundQuick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SurfaceGlassDark)
                        .testTag("sound_toggle_button")
                ) {
                    Icon(
                        imageVector = if (audioActive) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = if (audioActive) "Mute Game Audio" else "Enable Game Audio",
                        tint = if (audioActive) GoldenVip else Color(0xFFFF8A80),
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    onClick = onOpenAiSheet,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SurfaceGlassDark)
                        .testTag("ai_host_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "AI Tea Shop Co-Host",
                        tint = GoldenVip,
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    onClick = onOpenBridgeSheet,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SurfaceGlassDark)
                        .testTag("bridge_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.LiveTv,
                        contentDescription = "TikTok Live Bridge",
                        tint = if (connectionState is BridgeConnectionState.Connected) Color(0xFF69F0AE) else WarmCream,
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    onClick = onOpenSettingsSheet,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SurfaceGlassDark)
                        .testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Shop Settings",
                        tint = WarmCream,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Broadcast Mode Toggle (Always accessible so streamer can hide/show controls)
            IconButton(
                onClick = onToggleBroadcastMode,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (broadcastMode) Color(0x55000000) else MilkTeaAmber)
                    .testTag("broadcast_mode_button")
            ) {
                Icon(
                    imageVector = if (broadcastMode) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = if (broadcastMode) "Show Host Controls" else "Clean Broadcast Mode",
                    tint = if (broadcastMode) WarmCream.copy(alpha = 0.8f) else EspressoDark,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveBadgeAndTimerRow(
    handle: String,
    isLiveActive: Boolean,
    elapsedSec: Long,
    onToggleLiveSession: () -> Unit
) {
    val hrs = elapsedSec / 3600
    val mins = (elapsedSec % 3600) / 60
    val secs = elapsedSec % 60
    val timerText = "%02d:%02d:%02d".format(hrs, mins, secs)

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clickable(onClick = onToggleLiveSession)
            .testTag("live_session_toggle")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (isLiveActive) Color(0xCC215938) else Color(0xBB3A261C))
                .border(
                    width = 0.9.dp,
                    color = if (isLiveActive) Color(0xFF69F0AE) else Color.White.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isLiveActive) Color(0xFFFF3B5C) else Color(0xFF9E9E9E))
            )
            Text(
                text = if (isLiveActive) "LIVE • $handle" else "Live စမည်",
                color = WarmCream,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        if (isLiveActive) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC215938))
                    .border(0.9.dp, Color(0x8869F0AE), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = timerText,
                    color = WarmCream,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LikeGoalBar(
    currentLikes: Int,
    goalTarget: Int,
    modifier: Modifier = Modifier
) {
    val progress = (currentLikes.toFloat() / goalTarget.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceGlassDark)
            .padding(horizontal = 7.dp, vertical = 2.5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "🔥 Like Goal",
                color = WarmCream,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$currentLikes/$goalTarget ❤️",
                color = GoldenVip,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.16f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceAtLeast(0.03f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.horizontalGradient(listOf(RosePink, GoldenVip))
                    )
            )
        }
    }
}

@Composable
private fun LiveOrderTickerCard(uiState: TeaShopUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xBD1B100A))
            .border(0.8.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        uiState.tickerItems.take(2).forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (item.isVip) "👑 " else "• ",
                    color = GoldenVip,
                    fontSize = 9.5.sp
                )
                Text(
                    text = "${item.viewerName}: ${item.actionText}",
                    color = if (item.isVip) GoldenVip else WarmCream,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HowToPlayChalkboard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(3.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(ChalkboardGreen.copy(alpha = 0.90f))
            .border(1.2.dp, ChalkboardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = "📋 ကစားနည်း:",
            color = GoldenVip,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "👋 ဝင်လာ → တန်းဝင်ထိုင်",
            color = WarmCream,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "💬 Comment → မှာစား • ➕ Follow",
            color = WarmCream,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HangingMenuBoard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val leftItems = listOf(DishType.TEA, DishType.PALATA, DishType.COFFEE, DishType.RICE)
    val rightItems = listOf(DishType.MOHINGA, DishType.FRITTERS, DishType.NOODLES, DishType.GRILLED_CHICKEN)

    Column(
        modifier = modifier
            .shadow(4.dp, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xDD2A170E))
            .border(1.2.dp, MilkTeaAmber.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp)
            .testTag("menu_board")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "မီနူး",
                color = GoldenVip,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.RestaurantMenu,
                contentDescription = "Open Menu Keywords",
                tint = GoldenVip,
                modifier = Modifier.size(11.dp)
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                leftItems.forEach { dish ->
                    Text(
                        text = "${dish.emoji}${dish.burmeseName}",
                        color = WarmCream,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                rightItems.forEach { dish ->
                    Text(
                        text = "${dish.emoji}${dish.burmeseName}",
                        color = WarmCream,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(5.dp))
                .background(GoldenVip.copy(alpha = 0.16f))
                .padding(horizontal = 4.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "🎁 Tip = VIP စားပွဲ + 🍰",
                color = GoldenVip,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HostControlDock(
    manualInput: String,
    onManualInputChange: (String) -> Unit,
    autoCrowdEnabled: Boolean,
    onToggleAutoCrowd: () -> Unit,
    onSubmitOrder: (DishType?) -> Unit,
    onQuickJoin: () -> Unit,
    onQuickFollow: () -> Unit,
    onQuickGift: () -> Unit,
    onQuickLikeBurst: () -> Unit,
    onTriggerEngagementShoutout: () -> Unit
) {
    Surface(
        color = Color(0xE61D100A),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MilkTeaAmber.copy(alpha = 0.35f),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Quick Streamer Event Triggers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionPill(
                    icon = if (autoCrowdEnabled) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    label = if (autoCrowdEnabled) "Auto Stop" else "Auto Crowd",
                    containerColor = if (autoCrowdEnabled) Color(0xFFB71C1C) else ChalkboardGreen,
                    contentColor = WarmCream,
                    onClick = onToggleAutoCrowd,
                    testTag = "auto_crowd_button"
                )
                ActionPill(
                    icon = Icons.Filled.Campaign,
                    label = "ဗြူးတက်စကား",
                    containerColor = Color(0xFF6A1B9A),
                    contentColor = WarmCream,
                    onClick = onTriggerEngagementShoutout,
                    testTag = "engagement_shoutout_button"
                )
                ActionPill(
                    icon = Icons.Filled.WavingHand,
                    label = "+ Join",
                    containerColor = Color(0xFF00796B),
                    contentColor = WarmCream,
                    onClick = onQuickJoin,
                    testTag = "quick_join_button"
                )
                ActionPill(
                    icon = Icons.Filled.ChatBubble,
                    label = "+ Order",
                    containerColor = MilkTeaAmber,
                    contentColor = EspressoDark,
                    onClick = { onSubmitOrder(DishType.menuDishes.random()) },
                    testTag = "quick_order_button"
                )
                ActionPill(
                    icon = Icons.Filled.PersonAdd,
                    label = "+ Follow",
                    containerColor = Color(0xFF2B6CB0),
                    contentColor = WarmCream,
                    onClick = onQuickFollow,
                    testTag = "quick_follow_button"
                )
                ActionPill(
                    icon = Icons.Filled.CardGiftcard,
                    label = "+ VIP Gift",
                    containerColor = GoldenVip,
                    contentColor = EspressoDark,
                    onClick = onQuickGift,
                    testTag = "quick_gift_button"
                )
                ActionPill(
                    icon = Icons.Filled.Favorite,
                    label = "+25 Like",
                    containerColor = RosePink,
                    contentColor = Color.White,
                    onClick = onQuickLikeBurst,
                    testTag = "quick_like_button"
                )
            }

            // Quick Menu Dish Tap Row (tap any dish to instantly serve it!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DishType.menuDishes.forEach { dish ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF341E14))
                            .border(1.dp, MilkTeaAmber.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .clickable { onSubmitOrder(dish) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${dish.emoji} ${dish.burmeseName}",
                            color = WarmCream,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Manual Viewer/Order Entry Bar (matches screenshot bottom "Type..." bar!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(Color(0xFF2F1D14))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(21.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (manualInput.isEmpty()) {
                        Text(
                            text = "Type... (ဥပမာ Kyaw: ပလာတာ)",
                            color = WarmCream.copy(alpha = 0.45f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = manualInput,
                        onValueChange = onManualInputChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = WarmCream,
                            fontSize = 13.sp,
                            fontFamily = PadaukFontFamily
                        ),
                        cursorBrush = SolidColor(GoldenVip),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSubmitOrder(null) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_order_input")
                    )
                }

                IconButton(
                    onClick = { onSubmitOrder(null) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MilkTeaAmber)
                        .testTag("send_order_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Serve Order",
                        tint = EspressoDark,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
