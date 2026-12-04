package com.example.ui

import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BridgeConnectionState
import com.example.model.DishType
import com.example.model.ShopSettings
import com.example.ui.theme.EspressoDark
import com.example.ui.theme.GoldenVip
import com.example.ui.theme.MilkTeaAmber
import com.example.ui.theme.MutedSepia
import com.example.ui.theme.SurfaceCardWarm
import com.example.ui.theme.WarmCream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TikTokBridgeSheet(
    settings: ShopSettings,
    connectionState: BridgeConnectionState,
    localIpAddress: String,
    logs: List<String>,
    onConnectDirectTikTok: (String) -> Unit,
    onConnectWebSocket: (String, String) -> Unit,
    onDisconnectWebSocket: () -> Unit,
    onSendSelfTest: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var wsUrl by remember(settings.webSocketUrl) { mutableStateOf(settings.webSocketUrl) }
    var handle by remember(settings.tiktokHandle) { mutableStateOf(settings.tiktokHandle) }
    val webhookUrl = "http://$localIpAddress:${settings.localServerPort}/event"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCardWarm,
        contentColor = WarmCream
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "TikTok Live ချိတ်ဆက်ရန် (Live Bridge)",
                color = GoldenVip,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            // Connection Status Card
            val statusText = when (connectionState) {
                is BridgeConnectionState.Connected -> "🟢 Connected: ${connectionState.label}"
                is BridgeConnectionState.Connecting -> "🟡 Connecting to ${connectionState.target}..."
                is BridgeConnectionState.Error -> "🔴 ${connectionState.reason}"
                BridgeConnectionState.Disconnected -> "⚪ မချိတ်ဆက်ရသေးပါ (Disconnected)"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(EspressoDark)
                    .padding(10.dp)
            ) {
                Text(text = statusText, color = WarmCream, fontSize = 12.sp)
            }

            // Section 1: 1-Tap Direct @Username Connect (No PC needed)
            Text(
                text = "၁) @Username ဖြင့် တိုက်ရိုက်ချိတ်ရန် (PC မလိုပါ)",
                color = GoldenVip,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "TikTok Live လွှင့်နေတဲ့ @Username (သို့) Live Link ထည့်ပြီး တိုက်ရိုက်ချိတ်ဆက်နိုင်ပါသည်:",
                color = MutedSepia,
                fontSize = 11.sp
            )

            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it },
                label = { Text("TikTok @Username သို့ Live Link") },
                placeholder = { Text("@username") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onConnectDirectTikTok(handle) },
                    enabled = handle.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32), contentColor = Color.White),
                    modifier = Modifier.weight(1.35f)
                ) {
                    Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Live တိုက်ရိုက်ချိတ်မည်", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDisconnectWebSocket,
                    modifier = Modifier.weight(0.85f)
                ) {
                    Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ဖြုတ်မည်", fontSize = 12.sp)
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // Section 2: WebSocket Bridge (TikFinity / EulerStream / PC Bot)
            Text(
                text = "၂) WebSocket Relay (TikFinity / PC Bot ရှိပါက)",
                color = MilkTeaAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = wsUrl,
                onValueChange = { wsUrl = it },
                label = { Text("WebSocket URL (ws:// or wss://)") },
                placeholder = { Text("wss://...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onConnectWebSocket(wsUrl, handle) },
                enabled = wsUrl.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MilkTeaAmber, contentColor = EspressoDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("WebSocket ဖြင့် ချိတ်မည် (Connect WS)")
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // Section 3: Built-in Local Phone Webhook Server
            Text(
                text = "၃) ဖုန်းတွင်း Local Webhook Server (Port ${settings.localServerPort})",
                color = MilkTeaAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Termux သို့မဟုတ် PC TikTok-Live-Connector မှ JSON များကို ဤလိပ်စာသို့ POST ပို့နိုင်ပါသည်:",
                color = MutedSepia,
                fontSize = 11.sp
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(EspressoDark)
                    .border(1.dp, MilkTeaAmber.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = webhookUrl,
                    color = GoldenVip,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(webhookUrl)) }
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy Webhook URL", tint = WarmCream)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSendSelfTest,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Local Server စမ်းသပ်ပို့မည် (Test)", color = GoldenVip, fontSize = 12.sp)
                }
            }

            val sampleJson = """{"type":"comment","nickname":"SuMyat","comment":"ပလာတာ"}"""
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF160B06))
                    .clickable { clipboard.setText(AnnotatedString(sampleJson)) }
                    .padding(8.dp)
            ) {
                Text(
                    text = "JSON Format (Tap to copy):\n$sampleJson",
                    color = MutedSepia,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            if (logs.isNotEmpty()) {
                Text(
                    text = "Recent Bridge Activity",
                    color = WarmCream,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 140.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(EspressoDark)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items(logs) { log ->
                        Text(
                            text = log,
                            color = MutedSepia,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopSettingsSheet(
    settings: ShopSettings,
    sessionOrdersServed: Int,
    ttsBurmeseReady: Boolean,
    onOpenMusicSheet: () -> Unit,
    onTestBurmeseVoice: () -> Unit,
    onSave: (
        shopName: String,
        tiktokHandle: String,
        likeGoal: Int,
        seatDurationSec: Int,
        sfxEnabled: Boolean,
        bgmEnabled: Boolean,
        ttsEnabled: Boolean,
        localServerEnabled: Boolean
    ) -> Unit,
    onClearAllTables: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var shopName by remember(settings.shopName) { mutableStateOf(settings.shopName) }
    var handle by remember(settings.tiktokHandle) { mutableStateOf(settings.tiktokHandle) }
    var likeGoalText by remember(settings.likeGoalTarget) { mutableStateOf(settings.likeGoalTarget.toString()) }
    var seatDurationText by remember(settings.seatDurationSec) { mutableStateOf(settings.seatDurationSec.toString()) }
    var sfxEnabled by remember(settings.sfxEnabled) { mutableStateOf(settings.sfxEnabled) }
    var bgmEnabled by remember(settings.bgmEnabled) { mutableStateOf(settings.bgmEnabled) }
    var ttsEnabled by remember(settings.ttsEnabled) { mutableStateOf(settings.ttsEnabled) }
    var localServerEnabled by remember(settings.localServerEnabled) { mutableStateOf(settings.localServerEnabled) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCardWarm,
        contentColor = WarmCream
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "ဆိုင်ပြင်ဆင်မှု (Shop Settings)",
                color = GoldenVip,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "ယနေ့ မှာစားမှု: $sessionOrdersServed  •  စုစုပေါင်း: ${settings.allTimeOrdersServed}",
                color = MutedSepia,
                fontSize = 12.sp
            )

            OutlinedTextField(
                value = shopName,
                onValueChange = { shopName = it },
                label = { Text("ဆိုင်နာမည် (Shop Name)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it },
                label = { Text("TikTok Handle") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = likeGoalText,
                    onValueChange = { likeGoalText = it.filter { c -> c.isDigit() } },
                    label = { Text("Like Goal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = seatDurationText,
                    onValueChange = { seatDurationText = it.filter { c -> c.isDigit() } },
                    label = { Text("ထိုင်ချိန် (sec)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ဂိမ်းအသံ (Sound Effects)", color = WarmCream, fontSize = 14.sp)
                    Text("Order ခေါင်းလောင်းသံ၊ ဗန်းချသံ၊ VIP တီးလုံးသံ", color = MutedSepia, fontSize = 11.sp)
                }
                Switch(checked = sfxEnabled, onCheckedChange = { sfxEnabled = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("နောက်ခံတေးဂီတ (Tea Shop Music)", color = WarmCream, fontSize = 14.sp)
                    Text("လက်ဖက်ရည်ဆိုင် နောက်ခံသံစဉ် ဖွင့်မည်", color = MutedSepia, fontSize = 11.sp)
                }
                Switch(checked = bgmEnabled, onCheckedChange = { bgmEnabled = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("အသံဖြင့် ကြေညာမည် (မြန်မာ TTS)", color = WarmCream, fontSize = 14.sp)
                    Text(
                        text = if (ttsBurmeseReady) {
                            "🟢 မြန်မာအသံ အဆင်သင့်ဖြစ်ပါပြီ"
                        } else {
                            "🟡 ဖုန်းထဲ မြန်မာ TTS Data ထည့်ရန်လိုအပ်ပါသည်"
                        },
                        color = if (ttsBurmeseReady) Color(0xFF81C784) else GoldenVip,
                        fontSize = 11.sp
                    )
                }
                Switch(checked = ttsEnabled, onCheckedChange = { ttsEnabled = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenMusicSheet,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldenVip)
                    Spacer(Modifier.width(4.dp))
                    Text("MP3 သီချင်း (${settings.mp3Playlist.size}/5)", color = GoldenVip, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onTestBurmeseVoice,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp), tint = WarmCream)
                    Spacer(Modifier.width(4.dp))
                    Text("အသံစမ်းရန်", color = WarmCream, fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Local Webhook Server (Port 8765)", color = WarmCream, fontSize = 14.sp)
                    Text("ပြင်ပ TikTok Live Bot မှ Event လက်ခံမည်", color = MutedSepia, fontSize = 11.sp)
                }
                Switch(checked = localServerEnabled, onCheckedChange = { localServerEnabled = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onClearAllTables()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("စားပွဲရှင်းမည်")
                }

                Button(
                    onClick = {
                        onSave(
                            shopName,
                            handle,
                            likeGoalText.toIntOrNull() ?: 2000,
                            seatDurationText.toIntOrNull() ?: 90,
                            sfxEnabled,
                            bgmEnabled,
                            ttsEnabled,
                            localServerEnabled
                        )
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MilkTeaAmber, contentColor = EspressoDark),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("သိမ်းဆည်းမည်", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun MenuKeywordsDialog(
    onServeDish: (DishType) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCardWarm,
        titleContentColor = GoldenVip,
        textContentColor = WarmCream,
        title = {
            Text(
                text = "မီနူးနှင့် Chat Keywords",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(DishType.menuDishes) { dish ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EspressoDark)
                            .clickable {
                                onServeDish(dish)
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${dish.emoji} ${dish.burmeseName} (${dish.englishName})",
                                color = WarmCream,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Comment: ${dish.keywords.joinToString(", ")}",
                                color = MutedSepia,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = "မှာမည်",
                            color = GoldenVip,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ပိတ်မည်", color = GoldenVip)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCoHostSheet(
    aiState: com.example.ai.AiHostUiState,
    onAskHost: (String) -> Unit,
    onSmartOrder: (viewerName: String, comment: String) -> Unit,
    onClearState: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var promptInput by remember { mutableStateOf("") }
    var viewerName by remember { mutableStateOf("") }
    var viewerComment by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCardWarm,
        contentColor = WarmCream
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "✨ AI စားပွဲထိုး & Live Co-Host (Gemini)",
                color = GoldenVip,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            // Quick Live Co-Host Prompts
            Text(
                text = "Live စကားပြော & Shoutout အကူအညီ",
                color = MilkTeaAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "📣 ကြိုဆိုစကား" to "TikTok Live ကြည့်နေသူတွေကို နွေးနွေးထွေးထွေး ကြိုဆိုပြီး Comment နဲ့ မုန့်မှာဖို့ ဖိတ်ခေါ်ပေးပါ။",
                    "🎁 VIP ဖိတ်ခေါ်" to "Gift ပို့ရင် ရွှေရောင် VIP စားပွဲနဲ့ ကိတ်မုန့်ရမယ့်အကြောင်း ပျော်စရာစကားတစ်ခွန်း ရေးပေးပါ။",
                    "🔥 Like နှိုးဆော်" to "Like Goal ပြည့်ဖို့ ပရိသတ်ကို စိတ်ဝင်စားစရာ အားပေးစကားပြောပေးပါ။"
                ).forEach { (chipLabel, chipPrompt) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(EspressoDark)
                            .border(1.dp, MilkTeaAmber.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable { onAskHost(chipPrompt) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chipLabel,
                            color = WarmCream,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                label = { Text("AI ကို မေးရန် (ဥပမာ- စနောက်စကားပြောပေးပါ)") },
                singleLine = false,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    if (promptInput.isNotBlank()) {
                        onAskHost(promptInput)
                    }
                },
                enabled = aiState !is com.example.ai.AiHostUiState.Loading && promptInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MilkTeaAmber, contentColor = EspressoDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("✨ Gemini ဖြင့် စကားဖန်တီးမည်", fontWeight = FontWeight.Bold)
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // Smart Order Interpretation -> Auto-seats viewer on stage
            Text(
                text = "Smart Order (Comment ကို Gemini ဖြင့် ဘာသာပြန်ပြီး စားပွဲချပေးမည်)",
                color = MilkTeaAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = viewerName,
                    onValueChange = { viewerName = it },
                    label = { Text("Viewer နာမည်") },
                    singleLine = true,
                    modifier = Modifier.weight(0.42f)
                )
                OutlinedTextField(
                    value = viewerComment,
                    onValueChange = { viewerComment = it },
                    label = { Text("Comment (ဥပမာ ချိုစိမ့်ပူပူ)") },
                    singleLine = true,
                    modifier = Modifier.weight(0.58f)
                )
            }

            OutlinedButton(
                onClick = {
                    if (viewerComment.isNotBlank()) {
                        onSmartOrder(viewerName.ifBlank { "Guest" }, viewerComment)
                    }
                },
                enabled = aiState !is com.example.ai.AiHostUiState.Loading && viewerComment.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🍽️ AI Smart Order & Serve", color = GoldenVip, fontWeight = FontWeight.Bold)
            }

            // Streaming / Result / Error Output Box
            when (aiState) {
                com.example.ai.AiHostUiState.Idle -> Unit
                com.example.ai.AiHostUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EspressoDark)
                            .padding(12.dp)
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = GoldenVip,
                            strokeWidth = 2.dp
                        )
                        Text("Gemini စဉ်းစားနေပါသည်...", color = MutedSepia, fontSize = 13.sp)
                    }
                }
                is com.example.ai.AiHostUiState.Streaming -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EspressoDark)
                            .border(1.dp, MilkTeaAmber.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Text(text = aiState.text, color = WarmCream, fontSize = 13.sp)
                    }
                }
                is com.example.ai.AiHostUiState.Success -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EspressoDark)
                            .border(1.dp, GoldenVip.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        aiState.matchedDish?.let { dish ->
                            Text(
                                text = "🍽️ မှာယူမှု: ${dish.emoji} ${dish.burmeseName}",
                                color = GoldenVip,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(text = aiState.text, color = WarmCream, fontSize = 13.sp)
                        TextButton(onClick = onClearState, modifier = Modifier.align(Alignment.End)) {
                            Text("Clear", color = MutedSepia, fontSize = 11.sp)
                        }
                    }
                }
                is com.example.ai.AiHostUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF4A1818))
                            .border(1.dp, Color(0xFFFF6B6B), RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Error: ${aiState.message}",
                            color = Color(0xFFFFCDD2),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundMusicSheet(
    settings: ShopSettings,
    currentMp3Title: String?,
    ttsBurmeseReady: Boolean,
    onAddMp3Tracks: (List<Uri>) -> Unit,
    onPlayMp3Track: (Int) -> Unit,
    onRemoveMp3Track: (Int) -> Unit,
    onTestBurmeseVoice: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddMp3Tracks(uris)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCardWarm,
        contentColor = WarmCream
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "🎵 နောက်ခံသီချင်း MP3 (၅ ပုဒ်အထိ) & မြန်မာအသံ",
                color = GoldenVip,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "ဖုန်းထဲက MP3 သီချင်း ၅ ပုဒ်အထိ ရွေးထည့်ထားနိုင်ပါသည် (အလှည့်ကျ အဆက်မပြတ် ဖွင့်ပေးပါမည်):",
                color = MutedSepia,
                fontSize = 12.sp
            )

            if (!currentMp3Title.isNullOrEmpty() && settings.bgmEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1B3B2B))
                        .border(1.dp, Color(0xFF69F0AE).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "🎶 ယခုဖွင့်နေသည်: $currentMp3Title",
                        color = Color(0xFFB9F6CA),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Button(
                onClick = { pickerLauncher.launch(arrayOf("audio/*")) },
                enabled = settings.mp3Playlist.size < 5,
                colors = ButtonDefaults.buttonColors(containerColor = MilkTeaAmber, contentColor = EspressoDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (settings.mp3Playlist.size >= 5) {
                        "သီချင်း ၅ ပုဒ် ပြည့်ပါပြီ (${settings.mp3Playlist.size}/5)"
                    } else {
                        "ဖုန်းထဲမှ MP3 သီချင်း ရွေးထည့်မည် (${settings.mp3Playlist.size}/5)"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            if (settings.mp3Playlist.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(EspressoDark)
                        .padding(12.dp)
                ) {
                    Text(
                        text = "လက်ရှိတွင် ဆိုင်တွင်းတေးသံစဉ် ဖွင့်ထားပါသည်။ အပေါ်ကခလုတ်ကို နှိပ်ပြီး ကိုယ်ပိုင် MP3 ၅ ပုဒ်အထိ ထည့်နိုင်ပါသည်။",
                        color = MutedSepia,
                        fontSize = 12.sp
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    settings.mp3Playlist.forEachIndexed { idx, track ->
                        val isPlaying = track.title == currentMp3Title
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(EspressoDark)
                                .border(
                                    width = if (isPlaying) 1.2.dp else 0.8.dp,
                                    color = if (isPlaying) GoldenVip else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onPlayMp3Track(idx) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play ${track.title}",
                                tint = if (isPlaying) GoldenVip else WarmCream,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${idx + 1}. ${track.title}",
                                color = if (isPlaying) GoldenVip else WarmCream,
                                fontSize = 13.sp,
                                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onRemoveMp3Track(idx) }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Remove track",
                                    tint = Color(0xFFFF8A80),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            Text(
                text = "🗣️ မြန်မာအသံ (Burmese Voice Announcer)",
                color = MilkTeaAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = if (ttsBurmeseReady) {
                    "🟢 ဖုန်းထဲမှာ မြန်မာ TTS အသံ ရှိပါသည် (Order ဝင်တိုင်း မြန်မာလို ဖတ်ပေးပါမည်)"
                } else {
                    "🟡 ဖုန်းထဲမှာ မြန်မာ TTS အသံဖိုင် (my-MM) မရှိသေးပါ — Google Speech Services ထဲမှ Myanmar Voice ထည့်သွင်းပါ"
                },
                color = if (ttsBurmeseReady) Color(0xFFA5D6A7) else GoldenVip,
                fontSize = 12.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTestBurmeseVoice,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("မြန်မာအသံ စမ်းနားထောင်မည်", color = WarmCream, fontSize = 11.sp)
                }

                if (!ttsBurmeseReady) {
                    Button(
                        onClick = {
                            try {
                                val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                                context.startActivity(installIntent)
                            } catch (_: Exception) {
                                try {
                                    context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                                } catch (_: Exception) {
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MilkTeaAmber, contentColor = EspressoDark),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("မြန်မာအသံ ထည့်မည်", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}


