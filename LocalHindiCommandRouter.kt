package com.akshayai.assistant.device

sealed class LocalRouteResult {
    data class HandledDirect(val action: DirectDeviceAction) : LocalRouteResult()
    data class NeedsConfirmation(
        val intent: String,
        val promptHindi: String,
        val parameters: Map<String, Any?>
    ) : LocalRouteResult()
    data object ForwardToBackend : LocalRouteResult()
}

sealed class DirectDeviceAction {
    data class ToggleFlashlight(val enabled: Boolean) : DirectDeviceAction()
    data object OpenCamera : DirectDeviceAction()
    data class OpenApp(val appQuery: String) : DirectDeviceAction()
    data class SearchApp(val query: String) : DirectDeviceAction()
    data class SearchContact(val query: String) : DirectDeviceAction()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : DirectDeviceAction()
    data class SetReminder(val hour: Int, val minute: Int, val title: String) : DirectDeviceAction()
    data class OpenSettingsPanel(val panel: String) : DirectDeviceAction()
    data class SetVolume(
        val levelPercent: Int? = null,
        val direction: String = "set",
        val stream: String = "media"
    ) : DirectDeviceAction()
    data class SetBrightness(val levelPercent: Int) : DirectDeviceAction()
}

/**
 * Deterministic on-device Hindi & Hinglish Full Phone Control router.
 * Executes safe native device actions locally via Android APIs
 * and gates sensitive actions (WhatsApp compose, Call, Close App) behind BiometricPrompt confirmation.
 */
object LocalHindiCommandRouter {

    private val appAliases = listOf(
        "व्हाट्सएप" to "whatsapp",
        "whatsapp" to "whatsapp",
        "यूट्यूब" to "youtube",
        "youtube" to "youtube",
        "मैप्स" to "maps",
        "maps" to "maps",
        "क्रोम" to "chrome",
        "chrome" to "chrome",
        "जीमेल" to "gmail",
        "gmail" to "gmail",
        "कैलकुलेटर" to "calculator",
        "calculator" to "calculator",
        "घड़ी" to "clock",
        "clock" to "clock",
        "इंस्टाग्राम" to "instagram",
        "instagram" to "instagram",
        "टेलीग्राम" to "telegram",
        "telegram" to "telegram",
        "स्पॉटिफ़ाई" to "spotify",
        "spotify" to "spotify",
        "सेटिंग्स" to "settings",
        "settings" to "settings",
        "फ़ोन" to "phone",
        "फोन" to "phone",
        "phone" to "phone"
    )

    fun route(rawText: String): LocalRouteResult {
        val text = rawText.trim().lowercase()
        if (text.isEmpty()) return LocalRouteResult.ForwardToBackend

        // 1. Flashlight ON / OFF (Native CameraManager — never routed to Gemini)
        if (text.contains("फ्लैश") || text.contains("टॉर्च") || text.contains("torch") || text.contains("flashlight")) {
            val turnOff = text.contains("बंद") || text.contains("ऑफ") || text.contains("off") || text.contains("band")
            return LocalRouteResult.HandledDirect(DirectDeviceAction.ToggleFlashlight(enabled = !turnOff))
        }

        // 2. Camera Launch (Native MediaStore Intent)
        if ((text.contains("कैमरा") || text.contains("camera")) &&
            (text.contains("खोल") || text.contains("चालू") || text.contains("open") || text.contains("khol") || text.contains("फोटो"))
        ) {
            return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenCamera)
        }

        // 3. WhatsApp Compose / Send (ALWAYS requires explicit confirmation + BiometricPrompt)
        if ((text.contains("व्हाट्सएप") || text.contains("whatsapp")) &&
            (text.contains("मैसेज") || text.contains("संदेश") || text.contains("लिख") || text.contains("भेज") || text.contains("message") || text.contains("send"))
        ) {
            val recipientMatch = Regex("""(?:व्हाट्सएप पर|whatsapp पर|to)\s+([^\s,]+(?:\s+[^\s,]+)?)\s+(?:को|to)""", RegexOption.IGNORE_CASE)
                .find(rawText)
                ?: Regex("""([^\s,]+)\s+को\s+(?:व्हाट्सएप|whatsapp)""", RegexOption.IGNORE_CASE).find(rawText)
            val bodyMatch = Regex("""(?:कि|that|:)\s*(.+)$""", RegexOption.IGNORE_CASE).find(rawText)
            val recipient = recipientMatch?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { "चयनित संपर्क" }
            val body = bodyMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            return LocalRouteResult.NeedsConfirmation(
                intent = "SEND_WHATSAPP",
                promptHindi = "क्या आप वाकई WhatsApp पर $recipient के लिए संदेश लिखना चाहते हैं?",
                parameters = mapOf(
                    "whatsappRecipient" to recipient,
                    "whatsappMessage" to body
                )
            )
        }

        // 4. Close App (ALWAYS requires explicit confirmation + BiometricPrompt — never fake silent force-stop)
        if (text.contains("बंद करो") || text.contains("बंद कर") || text.contains("close ") || text.contains("band karo")) {
            for ((keyword, packageKey) in appAliases) {
                if (text.contains(keyword)) {
                    return LocalRouteResult.NeedsConfirmation(
                        intent = "CLOSE_APP",
                        promptHindi = "क्या आप वाकई $packageKey बंद करने के लिए App Info / Recents खोलना चाहते हैं?",
                        parameters = mapOf("appName" to packageKey, "packageHint" to packageKey)
                    )
                }
            }
        }

        // 5. System Settings Panels (Checked BEFORE generic App Launcher)
        if (text.contains("ब्लूटूथ") || text.contains("bluetooth")) {
            return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenSettingsPanel("bluetooth"))
        }
        if (text.contains("मोबाइल डेटा") || text.contains("इंटरनेट सेटिंग") || text.contains("mobile data") || text.contains("डेटा सेटिंग")) {
            return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenSettingsPanel("mobile_data"))
        }
        if (text.contains("वाई-फाई") || text.contains("वाईफाई") || text.contains("wifi")) {
            return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenSettingsPanel("wifi"))
        }
        if ((text.contains("साउंड") || text.contains("sound")) && (text.contains("सेटिंग") || text.contains("setting"))) {
            return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenSettingsPanel("sound"))
        }
        if ((text.contains("डिस्प्ले") || text.contains("display")) && (text.contains("सेटिंग") || text.contains("setting"))) {
            return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenSettingsPanel("display"))
        }

        // 6. Search Installed Apps
        if ((text.contains("ऐप") || text.contains("ऐप्स") || text.contains("app")) &&
            (text.contains("खोज") || text.contains("ढूंढ") || text.contains("search") || text.contains("find"))
        ) {
            val cleanedQuery = rawText
                .replace(Regex("""(?:ऐप्स?|apps?|में|खोजो|ढूंढो|search|find|करो)""", RegexOption.IGNORE_CASE), "")
                .trim()
            return LocalRouteResult.HandledDirect(DirectDeviceAction.SearchApp(cleanedQuery))
        }

        // 7. Supported Android App Launching
        if (text.contains("खोल") || text.contains("ओपन") || text.contains("open") || text.contains("khol") || text.contains("चला")) {
            for ((keyword, packageKey) in appAliases) {
                if (text.contains(keyword)) {
                    return LocalRouteResult.HandledDirect(DirectDeviceAction.OpenApp(packageKey))
                }
            }
        }

        // 8. Volume Control (Native AudioManager)
        if (text.contains("वॉल्यूम") || text.contains("volume") || text.contains("म्यूट") || text.contains("mute")) {
            val stream = when {
                text.contains("अलार्म") || text.contains("alarm") -> "alarm"
                text.contains("रिंग") || text.contains("ring") -> "ring"
                text.contains("कॉल") || text.contains("call") -> "call"
                else -> "media"
            }
            if (text.contains("म्यूट") || text.contains("mute")) {
                return LocalRouteResult.HandledDirect(DirectDeviceAction.SetVolume(0, "mute", stream))
            }
            val pctMatch = Regex("""(\d{1,3})\s*(?:%|प्रतिशत|percent)?""").find(text)
            if (pctMatch != null) {
                val level = pctMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 60
                return LocalRouteResult.HandledDirect(DirectDeviceAction.SetVolume(level, "set", stream))
            }
            if (text.contains("कम") || text.contains("घटा") || text.contains("down") || text.contains("kam")) {
                return LocalRouteResult.HandledDirect(DirectDeviceAction.SetVolume(null, "down", stream))
            }
            if (text.contains("बढ़ा") || text.contains("तेज़") || text.contains("तेज") || text.contains("up") || text.contains("badha")) {
                return LocalRouteResult.HandledDirect(DirectDeviceAction.SetVolume(null, "up", stream))
            }
        }

        // 9. Brightness Control (Native WRITE_SETTINGS)
        if (text.contains("ब्राइटनेस") || text.contains("चमक") || text.contains("brightness")) {
            val pctMatch = Regex("""(\d{1,3})\s*(?:%|प्रतिशत|percent)?""").find(text)
            val level = when {
                pctMatch != null -> pctMatch.groupValues[1].toIntOrNull()?.coerceIn(10, 100) ?: 75
                text.contains("कम") || text.contains("घटा") || text.contains("down") -> 30
                else -> 90
            }
            return LocalRouteResult.HandledDirect(DirectDeviceAction.SetBrightness(level))
        }

        // 10. Reminder (Native CalendarContract Event Insert)
        if (text.contains("रिमाइंडर") || text.contains("याद दिला") || text.contains("reminder")) {
            val timeMatch = Regex("""(\d{1,2})(?::(\d{2}))?""").find(text)
            var hour = timeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 23) ?: 17
            val minute = timeMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
            if ((text.contains("शाम") || text.contains("रात") || text.contains("pm")) && hour < 12) {
                hour += 12
            }
            val title = rawText
                .replace(Regex("""(?:शाम|सुबह|रात|\d{1,2}(?::\d{2})?|बजे|का|की|रिमाइंडर|लगाओ|सेट|करो|reminder|set|pm|am)""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "AKSHAY AI रिमाइंडर" }
            return LocalRouteResult.HandledDirect(DirectDeviceAction.SetReminder(hour, minute, title))
        }

        // 11. Alarm Setting
        if (text.contains("अलार्म") || text.contains("alarm")) {
            val timeMatch = Regex("""(\d{1,2})(?::(\d{2}))?""").find(text)
            if (timeMatch != null) {
                var hour = timeMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 7
                val minute = timeMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
                if ((text.contains("शाम") || text.contains("रात") || text.contains("pm")) && hour < 12) {
                    hour += 12
                }
                return LocalRouteResult.HandledDirect(
                    DirectDeviceAction.SetAlarm(hour, minute, "AKSHAY AI अलार्म")
                )
            }
        }

        // 12. Contact Search (READ_CONTACTS)
        if ((text.contains("कॉन्टैक्ट") || text.contains("संपर्क") || text.contains("नंबर") || text.contains("contact")) &&
            (text.contains("खोज") || text.contains("ढूंढ") || text.contains("search") || text.contains("find") || text.contains("बता"))
        ) {
            val query = rawText
                .replace(Regex("""(?:कॉन्टैक्ट|संपर्क|का|की|नंबर|खोजो|ढूंढो|बताओ|search|find|contact|number)""", RegexOption.IGNORE_CASE), "")
                .trim()
            return LocalRouteResult.HandledDirect(DirectDeviceAction.SearchContact(query))
        }

        return LocalRouteResult.ForwardToBackend
    }
}
