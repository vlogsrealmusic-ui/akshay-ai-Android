package com.akshayai.assistant.ui

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.akshayai.assistant.accessibility.AkshayAccessibilityService
import com.akshayai.assistant.device.AndroidDeviceController
import com.akshayai.assistant.device.DeviceActionResult
import com.akshayai.assistant.device.DirectDeviceAction
import com.akshayai.assistant.device.LocalHindiCommandRouter
import com.akshayai.assistant.device.LocalRouteResult
import com.akshayai.assistant.network.AssistantResponse
import com.akshayai.assistant.network.BackendAssistantClient
import com.akshayai.assistant.voice.HindiSpeechController
import com.akshayai.assistant.voice.SpeakerVerificationEngine
import com.akshayai.assistant.voice.VoiceGender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray

enum class InputMode { VOICE, TEXT }

enum class PersonaMode(val apiValue: String, val labelHindi: String) {
    ASSISTANT("assistant", "सहायक मोड"),
    FRIENDS("friends", "फ़्रेंड्स मोड"),
    COMPANION("companion", "अपनापन मोड")
}

data class ChatItem(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val intentLabel: String = "",
    val isError: Boolean = false
)

data class PendingConfirmation(
    val response: AssistantResponse
)

data class AkshayUiState(
    val showFirstLaunchEnrollment: Boolean = false,
    val ownerName: String = "Akshay",
    val inputMode: InputMode = InputMode.VOICE,
    val personaMode: PersonaMode = PersonaMode.ASSISTANT,
    val voiceGender: VoiceGender = VoiceGender.FEMALE,
    val rememberedPreferences: List<String> = emptyList(),
    val isListening: Boolean = false,
    val micLevel: Float = 0f,
    val isProcessing: Boolean = false,
    val flashlightOn: Boolean = false,
    val volumePercent: Int = 70,
    val brightnessPercent: Int = 75,
    val voiceProfileEnrolled: Boolean = false,
    val voiceConsentGranted: Boolean = false,
    val voiceVerificationEnabled: Boolean = true,
    val micPermissionGranted: Boolean = false,
    val contactsPermissionGranted: Boolean = false,
    val writeSettingsGranted: Boolean = false,
    val enrollmentStep: Int = 0,
    val speakerVerified: Boolean = false,
    val similarityPercent: Int = 0,
    val needsOwnerUnlockBanner: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val spokenRepliesEnabled: Boolean = true,
    val messages: List<ChatItem> = listOf(
        ChatItem(
            id = 1L,
            fromUser = false,
            text = "नमस्ते Akshay! मैं AKSHAY AI हूँ। असिस्टेंट, फ़्रेंड्स या अपनापन मोड चुनकर बोलकर या लिखकर फ़ोन कंट्रोल करें।"
        )
    ),
    val pendingConfirmation: PendingConfirmation? = null
)

class AkshayViewModel(application: Application) : AndroidViewModel(application) {

    private val deviceController = AndroidDeviceController(application)
    private val speakerEngine = SpeakerVerificationEngine(application)
    private val backendClient = BackendAssistantClient()
    private val companionPrefs = application.getSharedPreferences("akshay_companion_memory", Context.MODE_PRIVATE)
    private val enrollmentSamples = mutableListOf<FloatArray>()

    private val _uiState = MutableStateFlow(
        AkshayUiState(
            showFirstLaunchEnrollment = !speakerEngine.hasEnrolledProfile() && !speakerEngine.isOnboardingCompleted(),
            ownerName = speakerEngine.getOwnerName(),
            rememberedPreferences = loadSavedPreferences(),
            volumePercent = deviceController.getCurrentMediaVolumePercent(),
            brightnessPercent = deviceController.getCurrentBrightnessPercent(),
            voiceProfileEnrolled = speakerEngine.hasEnrolledProfile(),
            voiceConsentGranted = speakerEngine.isConsentGranted(),
            voiceVerificationEnabled = speakerEngine.isVerificationEnabled(),
            micPermissionGranted = speakerEngine.hasMicrophonePermission(),
            contactsPermissionGranted = deviceController.hasContactsPermission(),
            writeSettingsGranted = deviceController.canWriteSystemSettings(),
            accessibilityEnabled = AkshayAccessibilityService.isServiceEnabled()
        )
    )
    val uiState: StateFlow<AkshayUiState> = _uiState.asStateFlow()

    private val speechController = HindiSpeechController(
        context = application,
        onTranscript = { transcript ->
            submitCommand(transcript, mode = "voice")
        },
        onRmsChanged = { level ->
            _uiState.update { it.copy(micLevel = level) }
        },
        onListeningStateChanged = { active ->
            _uiState.update { it.copy(isListening = active) }
        },
        onError = { errorMsg ->
            appendMessage(fromUser = false, text = errorMsg, isError = true)
        }
    )

    private fun loadSavedPreferences(): List<String> {
        val raw = companionPrefs.getString("preferences_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.getString(i) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun persistPreferences(items: List<String>) {
        val arr = JSONArray().apply { items.forEach { put(it) } }
        companionPrefs.edit().putString("preferences_json", arr.toString()).apply()
    }

    fun updateOwnerName(name: String) {
        speakerEngine.setOwnerName(name)
        _uiState.update { it.copy(ownerName = speakerEngine.getOwnerName()) }
    }

    fun deferFirstLaunchSetup() {
        speakerEngine.setOnboardingCompleted(true)
        _uiState.update { it.copy(showFirstLaunchEnrollment = false) }
    }

    fun startReEnrollment() {
        enrollmentSamples.clear()
        speakerEngine.clearProfile()
        _uiState.update {
            it.copy(
                voiceProfileEnrolled = false,
                enrollmentStep = 0,
                speakerVerified = false,
                similarityPercent = 0,
                needsOwnerUnlockBanner = false
            )
        }
    }

    fun unlockOwnerAfterDeviceAuth() {
        _uiState.update {
            it.copy(
                speakerVerified = true,
                needsOwnerUnlockBanner = false,
                similarityPercent = 100
            )
        }
        val msg = "PIN / फिंगरप्रिंट द्वारा मालिक ${_uiState.value.ownerName} सत्यापित हो गए हैं। अब सभी मोड और निजी कार्य अनलॉक हैं।"
        appendMessage(fromUser = false, text = msg)
        speakIfEnabled(msg)
    }

    fun setPersonaMode(mode: PersonaMode) {
        if (_uiState.value.personaMode == mode) return
        _uiState.update { it.copy(personaMode = mode) }
        val owner = _uiState.value.ownerName
        val greeting = when (mode) {
            PersonaMode.ASSISTANT -> "सहायक मोड सक्रिय है, $owner। मैं आपके फ़ोन और कामों में मदद के लिए तैयार हूँ।"
            PersonaMode.FRIENDS -> "अरे यार $owner! फ़्रेंड्स मोड चालू हो गया — बताओ क्या हाल-चाल हैं? कोई जोक सुनोगे या फ़ोन काम करवाना है?"
            PersonaMode.COMPANION -> "अपनापन मोड में स्वागत है $owner। मैं पूरे ध्यान से आपकी बात सुन रही हूँ — आज आपका मन कैसा है?"
        }
        appendMessage(fromUser = false, text = greeting)
        speakIfEnabled(greeting)
    }

    fun setVoiceGender(gender: VoiceGender) {
        _uiState.update { it.copy(voiceGender = gender) }
        speechController.setVoiceGender(gender)
    }

    fun clearCompanionMemory() {
        persistPreferences(emptyList())
        _uiState.update { it.copy(rememberedPreferences = emptyList()) }
    }

    fun refreshPermissionsAndAccessibility() {
        _uiState.update {
            it.copy(
                micPermissionGranted = speakerEngine.hasMicrophonePermission(),
                contactsPermissionGranted = deviceController.hasContactsPermission(),
                writeSettingsGranted = deviceController.canWriteSystemSettings(),
                volumePercent = deviceController.getCurrentMediaVolumePercent(),
                brightnessPercent = deviceController.getCurrentBrightnessPercent(),
                accessibilityEnabled = AkshayAccessibilityService.isServiceEnabled()
            )
        }
    }

    fun setInputMode(mode: InputMode) {
        if (mode == InputMode.TEXT && _uiState.value.isListening) {
            speechController.stopListening()
        }
        _uiState.update { it.copy(inputMode = mode) }
    }

    fun togglePushToTalk() {
        if (!speakerEngine.hasMicrophonePermission()) {
            appendMessage(
                fromUser = false,
                text = "वॉइस इनपुट के लिए कृपया माइक्रोफ़ोन अनुमति (RECORD_AUDIO) दें।",
                isError = true
            )
            return
        }
        if (_uiState.value.isListening) {
            speechController.stopListening()
        } else {
            speechController.startListening()
        }
    }

    fun toggleSpokenReplies(enabled: Boolean) {
        _uiState.update { it.copy(spokenRepliesEnabled = enabled) }
    }

    fun setVoiceConsentGranted(granted: Boolean) {
        speakerEngine.setConsentGranted(granted)
        if (!granted) {
            enrollmentSamples.clear()
        }
        _uiState.update {
            it.copy(
                voiceConsentGranted = granted,
                voiceProfileEnrolled = speakerEngine.hasEnrolledProfile(),
                enrollmentStep = if (granted) it.enrollmentStep else 0,
                speakerVerified = if (granted) it.speakerVerified else false
            )
        }
    }

    fun setVoiceVerificationEnabled(enabled: Boolean) {
        speakerEngine.setVerificationEnabled(enabled)
        _uiState.update { it.copy(voiceVerificationEnabled = enabled) }
    }

    fun submitCommand(text: String, mode: String = "touch") {
        val clean = text.trim()
        if (clean.isEmpty()) return

        appendMessage(fromUser = true, text = clean)

        val stateSnapshot = _uiState.value
        val ownerCheckRequired =
            mode == "voice" &&
                stateSnapshot.voiceProfileEnrolled &&
                stateSnapshot.voiceVerificationEnabled &&
                !stateSnapshot.speakerVerified

        when (val localRoute = LocalHindiCommandRouter.route(clean)) {
            is LocalRouteResult.HandledDirect -> {
                if (ownerCheckRequired && isPrivateDeviceAction(localRoute.action)) {
                    _uiState.update { it.copy(needsOwnerUnlockBanner = true) }
                    val blockedMsg =
                        "यह आवाज़ मालिक ${stateSnapshot.ownerName} से सत्यापित नहीं है। निजी फ़ोन कार्य, कॉन्टैक्ट खोज या ऐप खोलने के लिए कृपया वॉइस सत्यापन या PIN/फिंगरप्रिंट से अनलॉक करें।"
                    appendMessage(fromUser = false, text = blockedMsg, isError = true)
                    speakIfEnabled(blockedMsg)
                    return
                }
                executeDirectAction(localRoute.action)
                return
            }
            is LocalRouteResult.NeedsConfirmation -> {
                if (ownerCheckRequired) {
                    _uiState.update { it.copy(needsOwnerUnlockBanner = true) }
                    val blockedMsg =
                        "दूसरी आवाज़ को निजी कार्य की अनुमति नहीं है। कृपया मालिक ${stateSnapshot.ownerName} की आवाज़ या PIN/फिंगरप्रिंट से सत्यापित करें।"
                    appendMessage(fromUser = false, text = blockedMsg, isError = true)
                    speakIfEnabled(blockedMsg)
                    return
                }
                _uiState.update {
                    it.copy(
                        pendingConfirmation = PendingConfirmation(
                            AssistantResponse(
                                hindiReply = localRoute.promptHindi,
                                intent = localRoute.intent,
                                requiresConfirmation = true,
                                confirmationPromptHindi = localRoute.promptHindi,
                                extractedPreferences = emptyList(),
                                parameters = localRoute.parameters
                            )
                        )
                    )
                }
                return
            }
            LocalRouteResult.ForwardToBackend -> Unit
        }

        _uiState.update { it.copy(isProcessing = true) }

        val historyPairs = stateSnapshot.messages
            .takeLast(8)
            .map { (if (it.fromUser) "user" else "assistant") to it.text }

        val effectiveVerified =
            !stateSnapshot.voiceProfileEnrolled ||
                !stateSnapshot.voiceVerificationEnabled ||
                stateSnapshot.speakerVerified

        viewModelScope.launch {
            val result = backendClient.sendCommand(
                text = clean,
                inputMode = mode,
                personaMode = stateSnapshot.personaMode.apiValue,
                voiceGender = stateSnapshot.voiceGender.apiValue,
                ownerName = stateSnapshot.ownerName,
                voiceProfileEnrolled = stateSnapshot.voiceProfileEnrolled,
                savedPreferences = stateSnapshot.rememberedPreferences,
                recentHistory = historyPairs,
                speakerVerified = effectiveVerified,
                speakerSimilarity = stateSnapshot.similarityPercent / 100f,
                accessibilityAuthorized = AkshayAccessibilityService.isServiceEnabled()
            )

            _uiState.update { it.copy(isProcessing = false) }

            result.onSuccess { response ->
                if (effectiveVerified && response.extractedPreferences.isNotEmpty()) {
                    val merged = (_uiState.value.rememberedPreferences + response.extractedPreferences)
                        .distinct()
                        .takeLast(12)
                    persistPreferences(merged)
                    _uiState.update { it.copy(rememberedPreferences = merged) }
                }

                if (response.requiresConfirmation) {
                    appendMessage(
                        fromUser = false,
                        text = response.hindiReply,
                        intentLabel = response.intent
                    )
                    speakIfEnabled(response.hindiReply)
                    _uiState.update { it.copy(pendingConfirmation = PendingConfirmation(response)) }
                } else {
                    val actionResult = executePermittedAction(response)
                    val finalReply = actionResult?.hindiMessage ?: response.hindiReply
                    val failed = actionResult != null && !actionResult.success
                    appendMessage(
                        fromUser = false,
                        text = finalReply,
                        intentLabel = response.intent,
                        isError = failed
                    )
                    speakIfEnabled(finalReply)
                }
            }.onFailure { err ->
                val errorText = err.message ?: "कमांड प्रोसेस करने में समस्या आई।"
                appendMessage(fromUser = false, text = errorText, isError = true)
                speakIfEnabled(errorText)
            }
        }
    }

    private fun isPrivateDeviceAction(action: DirectDeviceAction): Boolean =
        action is DirectDeviceAction.OpenApp ||
            action is DirectDeviceAction.SearchApp ||
            action is DirectDeviceAction.SearchContact ||
            action is DirectDeviceAction.SetAlarm ||
            action is DirectDeviceAction.SetReminder

    private fun executeDirectAction(action: DirectDeviceAction) {
        val result: DeviceActionResult = when (action) {
            is DirectDeviceAction.ToggleFlashlight -> {
                val res = deviceController.setFlashlight(action.enabled)
                if (res.success) _uiState.update { it.copy(flashlightOn = action.enabled) }
                res
            }
            DirectDeviceAction.OpenCamera -> deviceController.openCamera()
            is DirectDeviceAction.OpenApp -> deviceController.openApp(action.appQuery)
            is DirectDeviceAction.SearchApp -> deviceController.searchInstalledApps(action.query)
            is DirectDeviceAction.SearchContact -> {
                val contactRes = deviceController.searchContacts(action.query)
                DeviceActionResult(contactRes.hasPermission && contactRes.matches.isNotEmpty(), contactRes.hindiMessage)
            }
            is DirectDeviceAction.SetAlarm -> deviceController.setAlarm(action.hour, action.minute, action.label)
            is DirectDeviceAction.SetReminder -> deviceController.setReminder(action.hour, action.minute, action.title)
            is DirectDeviceAction.OpenSettingsPanel -> deviceController.openSettingsPanel(action.panel)
            is DirectDeviceAction.SetVolume -> {
                val res = deviceController.setSystemVolume(action.levelPercent, action.direction, action.stream)
                if (res.success) {
                    _uiState.update { it.copy(volumePercent = deviceController.getCurrentMediaVolumePercent()) }
                }
                res
            }
            is DirectDeviceAction.SetBrightness -> {
                val res = deviceController.setSystemBrightness(action.levelPercent)
                if (res.success) {
                    _uiState.update { it.copy(brightnessPercent = action.levelPercent, writeSettingsGranted = true) }
                }
                res
            }
        }

        appendMessage(
            fromUser = false,
            text = result.hindiMessage,
            intentLabel = "ANDROID_NATIVE",
            isError = !result.success
        )
        speakIfEnabled(result.hindiMessage)
    }

    fun confirmPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        val result = executePermittedAction(pending.response)
        val msg = result?.hindiMessage ?: "कार्य पूरा नहीं हो सका।"
        appendMessage(
            fromUser = false,
            text = msg,
            intentLabel = pending.response.intent,
            isError = result == null || !result.success
        )
        speakIfEnabled(msg)
    }

    fun cancelPendingAction() {
        _uiState.update { it.copy(pendingConfirmation = null) }
        val msg = "ठीक है, यह संवेदनशील कार्य रद्द कर दिया गया है।"
        appendMessage(fromUser = false, text = msg)
        speakIfEnabled(msg)
    }

    fun toggleFlashlightDirect() {
        val target = !_uiState.value.flashlightOn
        executeDirectAction(DirectDeviceAction.ToggleFlashlight(target))
    }

    fun openCameraDirect() {
        executeDirectAction(DirectDeviceAction.OpenCamera)
    }

    fun openAppDirect(appName: String) {
        executeDirectAction(DirectDeviceAction.OpenApp(appName))
    }

    fun openSettingsPanelDirect(panel: String) {
        executeDirectAction(DirectDeviceAction.OpenSettingsPanel(panel))
    }

    fun adjustVolumeStep(deltaPercent: Int) {
        val next = (_uiState.value.volumePercent + deltaPercent).coerceIn(0, 100)
        executeDirectAction(DirectDeviceAction.SetVolume(levelPercent = next, direction = "set", stream = "media"))
    }

    fun adjustBrightnessStep(deltaPercent: Int) {
        val next = (_uiState.value.brightnessPercent + deltaPercent).coerceIn(10, 100)
        executeDirectAction(DirectDeviceAction.SetBrightness(next))
    }

    fun openAccessibilitySettings() {
        val res = deviceController.openSystemSettings(
            Settings.ACTION_ACCESSIBILITY_SETTINGS,
            "Accessibility सेटिंग्स"
        )
        if (!res.success) {
            appendMessage(fromUser = false, text = res.hindiMessage, isError = true)
        }
    }

    fun openWriteSettingsPermission() {
        val res = deviceController.openWriteSettingsGrantScreen()
        if (!res.success) {
            appendMessage(fromUser = false, text = res.hindiMessage, isError = true)
        }
    }

    fun recordEnrollmentStep() {
        if (!_uiState.value.voiceConsentGranted) {
            appendMessage(
                fromUser = false,
                text = "कृपया पहले गोपनीयता सहमति चेकबॉक्स को स्वीकार करें।",
                isError = true
            )
            return
        }
        if (!speakerEngine.hasMicrophonePermission()) {
            appendMessage(
                fromUser = false,
                text = "वॉइस एनरोलमेंट के लिए माइक्रोफ़ोन अनुमति आवश्यक है।",
                isError = true
            )
            return
        }
        viewModelScope.launch {
            val sample = speakerEngine.captureVoiceFeatures()
            if (sample == null) {
                appendMessage(
                    fromUser = false,
                    text = "आवाज़ स्पष्ट रिकॉर्ड नहीं हुई। कृपया माइक के पास स्पष्ट बोलें।",
                    isError = true
                )
                return@launch
            }
            enrollmentSamples.add(sample)
            val step = enrollmentSamples.size
            if (step >= 3) {
                speakerEngine.saveEnrolledSamples(enrollmentSamples, _uiState.value.ownerName)
                enrollmentSamples.clear()
                _uiState.update {
                    it.copy(
                        showFirstLaunchEnrollment = false,
                        voiceProfileEnrolled = true,
                        enrollmentStep = 3,
                        speakerVerified = true,
                        similarityPercent = 96,
                        needsOwnerUnlockBanner = false
                    )
                }
                val doneMsg = "बधाई हो ${_uiState.value.ownerName}! आपकी वॉइस प्रोफ़ाइल सुरक्षित रूप से सेव हो गई है और अब तीनों मोड में काम करेगी।"
                appendMessage(fromUser = false, text = doneMsg)
                speakIfEnabled(doneMsg)
            } else {
                _uiState.update { it.copy(enrollmentStep = step) }
            }
        }
    }

    fun verifySpeakerNow() {
        viewModelScope.launch {
            val sample = speakerEngine.captureVoiceFeatures(durationMs = 2200L)
            if (sample == null) {
                appendMessage(fromUser = false, text = "सत्यापन के लिए आवाज़ स्पष्ट नहीं मिली।", isError = true)
                return@launch
            }
            val res = speakerEngine.verifySample(sample)
            val pct = (res.similarityScore * 100).toInt()
            _uiState.update {
                it.copy(
                    speakerVerified = res.isOwnerMatched,
                    similarityPercent = pct,
                    needsOwnerUnlockBanner = !res.isOwnerMatched
                )
            }
            val msg = if (res.isOwnerMatched) {
                "मालिक ${_uiState.value.ownerName} की आवाज़ सत्यापित (${pct}% मिलान)। सभी निजी कार्य और मोड सक्रिय हैं।"
            } else {
                "यह आवाज़ मालिक ${_uiState.value.ownerName} से मेल नहीं खाई (${pct}%)। निजी कार्यों के लिए PIN/फिंगरप्रिंट आवश्यक होगा।"
            }
            appendMessage(fromUser = false, text = msg, isError = !res.isOwnerMatched)
            speakIfEnabled(msg)
        }
    }

    fun clearVoiceProfile() {
        speakerEngine.clearProfile()
        enrollmentSamples.clear()
        _uiState.update {
            it.copy(
                voiceProfileEnrolled = false,
                enrollmentStep = 0,
                speakerVerified = false,
                similarityPercent = 0,
                needsOwnerUnlockBanner = false
            )
        }
    }

    private fun executePermittedAction(response: AssistantResponse): DeviceActionResult? {
        val params = response.parameters
        return when (response.intent) {
            "TOGGLE_FLASHLIGHT" -> {
                val enable = (params["enabled"] as? Boolean) ?: !_uiState.value.flashlightOn
                val res = deviceController.setFlashlight(enable)
                if (res.success) _uiState.update { it.copy(flashlightOn = enable) }
                res
            }
            "OPEN_CAMERA" -> deviceController.openCamera()
            "SET_ALARM" -> {
                val timeStr = params["time"]?.toString() ?: "07:00"
                val parts = timeStr.split(":")
                val h = parts.getOrNull(0)?.toIntOrNull() ?: 7
                val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                deviceController.setAlarm(h, m, params["label"]?.toString() ?: "AKSHAY AI अलार्म")
            }
            "SET_REMINDER" -> {
                val timeStr = params["reminderTime"]?.toString() ?: params["time"]?.toString() ?: "17:00"
                val parts = timeStr.split(":")
                val h = parts.getOrNull(0)?.toIntOrNull() ?: 17
                val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val title = params["reminderTitle"]?.toString() ?: params["label"]?.toString() ?: "AKSHAY AI रिमाइंडर"
                deviceController.setReminder(h, m, title)
            }
            "SEARCH_APP" -> {
                val q = params["searchQuery"]?.toString() ?: params["appName"]?.toString() ?: ""
                deviceController.searchInstalledApps(q)
            }
            "OPEN_APP" -> {
                val target = params["packageHint"]?.toString()
                    ?: params["appName"]?.toString()
                    ?: return DeviceActionResult(false, "ऐप का नाम नहीं मिला।")
                deviceController.openApp(target)
            }
            "CLOSE_APP" -> {
                val target = params["appName"]?.toString() ?: params["packageHint"]?.toString() ?: ""
                deviceController.closeAppSafely(target)
            }
            "SEARCH_CONTACT" -> {
                val q = params["searchQuery"]?.toString() ?: params["contactName"]?.toString() ?: ""
                val res = deviceController.searchContacts(q)
                DeviceActionResult(res.hasPermission && res.matches.isNotEmpty(), res.hindiMessage)
            }
            "TOGGLE_WIFI" -> deviceController.openSettingsPanel("wifi")
            "TOGGLE_BLUETOOTH" -> deviceController.openSettingsPanel("bluetooth")
            "OPEN_SETTINGS_PANEL" -> {
                val panel = params["settingsPanel"]?.toString() ?: "general"
                deviceController.openSettingsPanel(panel)
            }
            "SET_VOLUME" -> {
                val level = (params["volumeLevel"] as? Number)?.toInt()
                val dir = params["volumeDirection"]?.toString()
                val stream = params["volumeStream"]?.toString()
                val res = deviceController.setSystemVolume(level, dir, stream)
                if (res.success) {
                    _uiState.update { it.copy(volumePercent = deviceController.getCurrentMediaVolumePercent()) }
                }
                res
            }
            "SET_BRIGHTNESS" -> {
                val level = (params["brightness"] as? Number)?.toInt() ?: 75
                val res = deviceController.setSystemBrightness(level)
                if (res.success) {
                    _uiState.update { it.copy(brightnessPercent = level.coerceIn(10, 100), writeSettingsGranted = true) }
                }
                res
            }
            "MAKE_CALL" -> {
                val target = params["phoneNumber"]?.toString()
                    ?: params["contactName"]?.toString()
                    ?: ""
                deviceController.launchConfirmedDialer(target)
            }
            "SEND_MESSAGE" -> {
                val recipient = params["recipient"]?.toString() ?: ""
                val body = params["messageBody"]?.toString() ?: ""
                deviceController.launchConfirmedMessageComposer(recipient, body)
            }
            "SEND_WHATSAPP" -> {
                val recipient = params["whatsappRecipient"]?.toString()
                    ?: params["recipient"]?.toString()
                    ?: ""
                val body = params["whatsappMessage"]?.toString()
                    ?: params["messageBody"]?.toString()
                    ?: ""
                deviceController.launchConfirmedWhatsapp(recipient, body)
            }
            "DELETE_FILE" -> {
                val fileName = params["targetName"]?.toString() ?: ""
                deviceController.deleteConfirmedAppFile(fileName)
            }
            "ACCESSIBILITY_ACTION" -> {
                val action = params["accessibilityAction"]?.toString() ?: ""
                val ok = AkshayAccessibilityService.performAuthorizedAction(action)
                if (ok) DeviceActionResult(true, "Accessibility कार्य पूरा हो गया।")
                else DeviceActionResult(false, "Accessibility सेवा सक्रिय नहीं है या स्क्रीन लॉक है।")
            }
            else -> null
        }
    }

    private fun speakIfEnabled(text: String) {
        if (_uiState.value.spokenRepliesEnabled) {
            speechController.speakHindi(text)
        }
    }

    private fun appendMessage(
        fromUser: Boolean,
        text: String,
        intentLabel: String = "",
        isError: Boolean = false
    ) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages + ChatItem(
                    id = System.nanoTime(),
                    fromUser = fromUser,
                    text = text,
                    intentLabel = intentLabel,
                    isError = isError
                )
            )
        }
    }

    override fun onCleared() {
        speechController.release()
        super.onCleared()
    }
}
