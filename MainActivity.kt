package com.akshayai.assistant

import android.Manifest
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.akshayai.assistant.security.SecurityConfirmationGate
import com.akshayai.assistant.ui.AkshayViewModel
import com.akshayai.assistant.ui.InputMode
import com.akshayai.assistant.ui.PersonaMode
import com.akshayai.assistant.ui.theme.*
import com.akshayai.assistant.voice.VoiceGender

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AkshayAiTheme {
                AkshayAppRoot(activity = this)
            }
        }
    }
}

@Composable
fun AkshayAppRoot(
    activity: FragmentActivity,
    vm: AkshayViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(if (state.showFirstLaunchEnrollment) 1 else 0) }
    var textInput by remember { mutableStateOf("") }
    var authFeedback by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.refreshPermissionsAndAccessibility()
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA,
                Manifest.permission.READ_CONTACTS
            )
        )
        vm.refreshPermissionsAndAccessibility()
    }

    LaunchedEffect(state.showFirstLaunchEnrollment) {
        if (state.showFirstLaunchEnrollment) {
            selectedTab = 1
        }
    }

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshPermissionsAndAccessibility()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = ObsidianNavy,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DeepSurfaceBlue)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AKSHAY AI",
                    color = TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (state.speakerVerified)
                        "${state.ownerName} सत्यापित · ${state.personaMode.labelHindi}"
                    else
                        "${state.personaMode.labelHindi} · असत्यापित",
                    color = if (state.speakerVerified) VerifiedGreen else SkyAccent,
                    fontSize = 12.sp
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = DeepSurfaceBlue) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Mic, contentDescription = "सहायक") },
                    label = { Text("सहायक") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.RecordVoiceOver, contentDescription = "मालिक आवाज़") },
                    label = { Text("आवाज़ प्रोफ़ाइल") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "सेटिंग्स") },
                    label = { Text("सेटिंग्स") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    // Separate Mode Buttons: Assistant, Friends Mode, Companion Mode
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PersonaMode.entries.forEach { mode ->
                            val selected = state.personaMode == mode
                            Button(
                                onClick = { vm.setPersonaMode(mode) },
                                modifier = Modifier.weight(1f).height(40.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selected) CobaltAccent else ElevatedNavy
                                )
                            ) {
                                Text(mode.labelHindi, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Voice/Text Input Mode + Female/Male AI Voice Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                vm.setInputMode(
                                    if (state.inputMode == InputMode.VOICE) InputMode.TEXT
                                    else InputMode.VOICE
                                )
                            },
                            modifier = Modifier.weight(1f).height(38.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DeepSurfaceBlue)
                        ) {
                            Text(
                                if (state.inputMode == InputMode.VOICE) "इनपुट: वॉइस" else "इनपुट: टेक्स्ट",
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = { vm.setVoiceGender(VoiceGender.FEMALE) },
                            modifier = Modifier.weight(1f).height(38.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.voiceGender == VoiceGender.FEMALE) CobaltAccent else ElevatedNavy
                            )
                        ) {
                            Text("महिला आवाज़", fontSize = 11.sp)
                        }
                        Button(
                            onClick = { vm.setVoiceGender(VoiceGender.MALE) },
                            modifier = Modifier.weight(1f).height(38.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.voiceGender == VoiceGender.MALE) CobaltAccent else ElevatedNavy
                            )
                        ) {
                            Text("पुरुष आवाज़", fontSize = 11.sp)
                        }
                    }

                    if (state.needsOwnerUnlockBanner) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = {
                                authFeedback = ""
                                SecurityConfirmationGate.requestDeviceAuthentication(
                                    activity = activity,
                                    titleHindi = "मालिक ${state.ownerName} सत्यापन",
                                    subtitleHindi = "फिंगरप्रिंट या डिवाइस PIN द्वारा अनलॉक करें",
                                    onSuccess = { vm.unlockOwnerAfterDeviceAuth() },
                                    onError = { msg -> authFeedback = msg }
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = WarningAmber)
                        ) {
                            Text("PIN / फिंगरप्रिंट से मालिक सत्यापित करें", color = ObsidianNavy, fontSize = 12.sp)
                        }
                    }

                    if (authFeedback.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = authFeedback, color = DangerRed, fontSize = 11.sp)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Full Phone Control Native Quick Row 1: Flashlight, Camera, Wi-Fi, Bluetooth
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { vm.toggleFlashlightDirect() },
                            modifier = Modifier.weight(1f).height(40.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.flashlightOn) CobaltAccent else ElevatedNavy
                            )
                        ) {
                            Text(if (state.flashlightOn) "फ्लैश: चालू" else "फ्लैश", fontSize = 11.sp, maxLines = 1)
                        }
                        Button(
                            onClick = { vm.openCameraDirect() },
                            modifier = Modifier.weight(1f).height(40.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElevatedNavy)
                        ) {
                            Text("कैमरा", fontSize = 11.sp, maxLines = 1)
                        }
                        Button(
                            onClick = { vm.openSettingsPanelDirect("wifi") },
                            modifier = Modifier.weight(1f).height(40.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElevatedNavy)
                        ) {
                            Text("Wi-Fi", fontSize = 11.sp, maxLines = 1)
                        }
                        Button(
                            onClick = { vm.openSettingsPanelDirect("bluetooth") },
                            modifier = Modifier.weight(1f).height(40.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElevatedNavy)
                        ) {
                            Text("Bluetooth", fontSize = 11.sp, maxLines = 1)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Full Phone Control Native Row 2: Volume & Brightness Step Controls + Quick Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { vm.adjustVolumeStep(-15) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("वॉल्यूम -", fontSize = 11.sp, color = SkyAccent)
                        }
                        OutlinedButton(
                            onClick = { vm.adjustVolumeStep(15) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("वॉल्यूम + (${state.volumePercent}%)", fontSize = 11.sp, color = SkyAccent)
                        }
                        OutlinedButton(
                            onClick = { vm.adjustBrightnessStep(-20) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("चमक -", fontSize = 11.sp, color = SkyAccent)
                        }
                        OutlinedButton(
                            onClick = { vm.adjustBrightnessStep(20) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("चमक + (${state.brightnessPercent}%)", fontSize = 11.sp, color = SkyAccent)
                        }
                        OutlinedButton(
                            onClick = { vm.openAppDirect("whatsapp") },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("WhatsApp", fontSize = 11.sp, color = TextPrimary)
                        }
                        OutlinedButton(
                            onClick = { vm.openSettingsPanelDirect("mobile_data") },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("मोबाइल डेटा", fontSize = 11.sp, color = TextPrimary)
                        }
                    }

                    if (state.personaMode == PersonaMode.COMPANION && state.rememberedPreferences.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "याद रखी गई पसंद: ${state.rememberedPreferences.joinToString(" · ")}",
                            color = SkyAccent,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Conversation Stream
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = if (msg.fromUser) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            when {
                                                msg.fromUser -> CobaltAccent
                                                msg.isError -> Color(0xFF2B1218)
                                                else -> DeepSurfaceBlue
                                            }
                                        )
                                        .border(
                                            1.dp,
                                            if (msg.isError) DangerRed else SlateBorder,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .padding(14.dp)
                                ) {
                                    Text(text = msg.text, color = TextPrimary, fontSize = 14.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Dual Voice + Text Input Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { vm.togglePushToTalk() },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(if (state.isListening) DangerRed else CobaltAccent)
                        ) {
                            Icon(
                                imageVector = if (state.isListening) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = "हिंदी में बोलें",
                                tint = Color.White
                            )
                        }

                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("हिंदी में कमांड या संदेश लिखें...", color = TextMuted) },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )

                        IconButton(
                            onClick = {
                                if (textInput.isNotBlank()) {
                                    vm.submitCommand(textInput, mode = "touch")
                                    textInput = ""
                                }
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(ElevatedNavy)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "भेजें", tint = SkyAccent)
                        }
                    }
                }

                1 -> {
                    Text(
                        text = if (state.showFirstLaunchEnrollment)
                            "पहली बार सेटअप: मालिक Akshay का आवाज़ पंजीकरण"
                        else
                            "मालिक आवाज़ प्रोफ़ाइल एवं सुरक्षा",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "माइक: ${if (state.micPermissionGranted) "स्वीकृत" else "आवश्यक"} · कॉन्टैक्ट्स: ${if (state.contactsPermissionGranted) "स्वीकृत" else "अनुरोध बाकी"} · AES-256 सुरक्षित स्टोरेज",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.ownerName,
                        onValueChange = { vm.updateOwnerName(it) },
                        label = { Text("मालिक का नाम") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = state.voiceConsentGranted,
                            onCheckedChange = { vm.setVoiceConsentGranted(it) }
                        )
                        Text(
                            text = "मैं अपनी आवाज़ प्रोफ़ाइल को केवल इस डिवाइस पर सुरक्षित रखने की सहमति देता/देती हूँ",
                            color = TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { vm.recordEnrollmentStep() },
                        enabled = state.voiceConsentGranted,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text(
                            if (state.voiceProfileEnrolled)
                                "प्रोफ़ाइल सेट है — नया नमूना जोड़ें (${state.enrollmentStep}/3)"
                            else
                                "वॉइस प्रोफ़ाइल सेट करें (${state.enrollmentStep}/3)"
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { vm.verifySpeakerNow() },
                        enabled = state.voiceProfileEnrolled,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("मेरी आवाज़ सत्यापित करें")
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { vm.startReEnrollment() },
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text("दोबारा सेट करें", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                authFeedback = ""
                                SecurityConfirmationGate.requestDeviceAuthentication(
                                    activity = activity,
                                    titleHindi = "PIN / फिंगरप्रिंट सत्यापन",
                                    subtitleHindi = "मालिक ${state.ownerName} के रूप में अनलॉक करें",
                                    onSuccess = {
                                        vm.unlockOwnerAfterDeviceAuth()
                                        selectedTab = 0
                                    },
                                    onError = { msg -> authFeedback = msg }
                                )
                            },
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text("PIN / फिंगरप्रिंट", fontSize = 12.sp)
                        }
                    }
                    if (state.showFirstLaunchEnrollment) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                vm.deferFirstLaunchSetup()
                                selectedTab = 0
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("अभी छोड़ें (बाद में सेट करें)", color = TextMuted)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = { vm.clearVoiceProfile() }) {
                        Text("मेरा वॉइस डेटा हमेशा के लिए हटाएँ", color = DangerRed)
                    }
                }

                2 -> {
                    Text(
                        text = "सुरक्षा, Permissions एवं आवाज़ सेटिंग्स",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("हिंदी बोलकर उत्तर दें (TTS)", color = TextPrimary)
                        Switch(
                            checked = state.spokenRepliesEnabled,
                            onCheckedChange = { vm.toggleSpokenReplies(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("स्पीकर सत्यापन सक्षम रखें", color = TextPrimary)
                        Switch(
                            checked = state.voiceVerificationEnabled,
                            onCheckedChange = { vm.setVoiceVerificationEnabled(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Contacts: ${if (state.contactsPermissionGranted) "स्वीकृत" else "बाकी"} · System Brightness: ${if (state.writeSettingsGranted) "स्वीकृत" else "सेटिंग्स से अनुमति दें"}",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    if (!state.writeSettingsGranted) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { vm.openWriteSettingsPermission() },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text("System Brightness अनुमति खोलें")
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = { vm.clearCompanionMemory() }) {
                        Text("अपनापन मोड की याददाश्त साफ़ करें", color = SkyAccent)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { vm.openAccessibilitySettings() },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElevatedNavy)
                    ) {
                        Text(
                            if (state.accessibilityEnabled) "Accessibility सेवा: सक्रिय"
                            else "Accessibility अनुमति खोलें"
                        )
                    }
                }
            }
        }
    }

    val pending = state.pendingConfirmation
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { vm.cancelPendingAction() },
            containerColor = DeepSurfaceBlue,
            title = { Text("संवेदनशील कार्य की पुष्टि", color = TextPrimary) },
            text = {
                Text(
                    text = pending.response.confirmationPromptHindi.ifBlank {
                        "क्या आप इस कार्य की पुष्टि करना चाहते हैं?"
                    },
                    color = TextMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        SecurityConfirmationGate.requestDeviceAuthentication(
                            activity = activity,
                            titleHindi = "AKSHAY AI सुरक्षा पुष्टि",
                            subtitleHindi = "इस संवेदनशील कार्य को पूरा करने के लिए प्रमाणित करें",
                            onSuccess = { vm.confirmPendingAction() },
                            onError = { err ->
                                authFeedback = err
                                vm.cancelPendingAction()
                            }
                        )
                    }
                ) {
                    Text("पुष्टि करें")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.cancelPendingAction() }) {
                    Text("रद्द करें", color = DangerRed)
                }
            }
        )
    }
}
