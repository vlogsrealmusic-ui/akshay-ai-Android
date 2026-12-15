package com.akshayai.assistant.device

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.akshayai.assistant.accessibility.AkshayAccessibilityService
import java.io.File
import java.util.Calendar

data class DeviceActionResult(
    val success: Boolean,
    val hindiMessage: String
)

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

data class ContactSearchResult(
    val hasPermission: Boolean,
    val matches: List<ContactMatch>,
    val hindiMessage: String
)

/**
 * Executes permitted Android native device actions.
 * Never returns fake success: every hardware, permission, or missing-app failure is reported truthfully.
 */
class AndroidDeviceController(private val context: Context) {

    private val knownPackages = mapOf(
        "whatsapp" to "com.whatsapp",
        "व्हाट्सएप" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "यूट्यूब" to "com.google.android.youtube",
        "maps" to "com.google.android.apps.maps",
        "मैप्स" to "com.google.android.apps.maps",
        "chrome" to "com.android.chrome",
        "क्रोम" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "जीमेल" to "com.google.android.gm",
        "calculator" to "com.google.android.calculator",
        "कैलकुलेटर" to "com.google.android.calculator",
        "clock" to "com.google.android.deskclock",
        "घड़ी" to "com.google.android.deskclock",
        "instagram" to "com.instagram.android",
        "इंस्टाग्राम" to "com.instagram.android",
        "telegram" to "org.telegram.messenger",
        "टेलीग्राम" to "org.telegram.messenger",
        "spotify" to "com.spotify.music",
        "स्पॉटिफ़ाई" to "com.spotify.music"
    )

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

    fun getCurrentMediaVolumePercent(): Int {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (maxVol > 0) ((currentVol * 100f) / maxVol).toInt().coerceIn(0, 100) else 70
        } catch (_: Exception) {
            70
        }
    }

    fun getCurrentBrightnessPercent(): Int {
        return try {
            val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 190)
            ((raw / 255f) * 100f).toInt().coerceIn(10, 100)
        } catch (_: Exception) {
            75
        }
    }

    fun openWriteSettingsGrantScreen(): DeviceActionResult {
        return try {
            val manageIntent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(manageIntent)
            DeviceActionResult(
                true,
                "Modify system settings अनुमति स्क्रीन खोली गई है।"
            )
        } catch (_: Exception) {
            DeviceActionResult(
                false,
                "WRITE_SETTINGS अनुमति स्क्रीन खोलने में समस्या आई।"
            )
        }
    }

    fun setFlashlight(enabled: Boolean): DeviceActionResult {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            return DeviceActionResult(
                success = false,
                hindiMessage = "इस डिवाइस में फ्लैशलाइट हार्डवेयर उपलब्ध नहीं है।"
            )
        }
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return DeviceActionResult(
                success = false,
                hindiMessage = "फ़्लैश यूनिट नहीं मिली, इसलिए फ्लैशलाइट नहीं चल सकी।"
            )

            cameraManager.setTorchMode(cameraId, enabled)
            DeviceActionResult(
                success = true,
                hindiMessage = if (enabled) "फ्लैशलाइट चालू कर दी गई है।" else "फ्लैशलाइट बंद कर दी गई है।"
            )
        } catch (_: CameraAccessException) {
            DeviceActionResult(
                success = false,
                hindiMessage = "कैमरा अभी किसी अन्य ऐप द्वारा उपयोग में है, फ्लैशलाइट चालू नहीं हो सकी।"
            )
        } catch (_: SecurityException) {
            DeviceActionResult(
                success = false,
                hindiMessage = "फ्लैशलाइट के लिए कैमरा अनुमति (CAMERA permission) आवश्यक है।"
            )
        } catch (_: Exception) {
            DeviceActionResult(
                success = false,
                hindiMessage = "फ्लैशलाइट नियंत्रित करने में त्रुटि आई।"
            )
        }
    }

    fun openCamera(): DeviceActionResult {
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCameraPermission) {
            return DeviceActionResult(
                success = false,
                hindiMessage = "कैमरा खोलने के लिए कृपया कैमरा अनुमति प्रदान करें।"
            )
        }

        return try {
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceActionResult(
                    success = false,
                    hindiMessage = "इस डिवाइस पर कोई कैमरा ऐप उपलब्ध नहीं है।"
                )
            }
            context.startActivity(intent)
            DeviceActionResult(success = true, hindiMessage = "कैमरा ऐप खोला जा रहा है।")
        } catch (_: ActivityNotFoundException) {
            DeviceActionResult(success = false, hindiMessage = "कैमरा ऐप नहीं मिला।")
        } catch (_: SecurityException) {
            DeviceActionResult(success = false, hindiMessage = "कैमरा अनुमति अस्वीकृत है।")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String): DeviceActionResult {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "AKSHAY AI अलार्म" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceActionResult(
                    success = false,
                    hindiMessage = "डिवाइस पर कोई क्लॉक/अलार्म ऐप उपलब्ध नहीं मिला।"
                )
            }
            context.startActivity(intent)
            val formatted = String.format("%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            DeviceActionResult(success = true, hindiMessage = "$formatted बजे का अलार्म सेट किया जा रहा है।")
        } catch (_: Exception) {
            DeviceActionResult(success = false, hindiMessage = "अलार्म सेट करने में विफल रहा।")
        }
    }

    fun setReminder(hour: Int, minute: Int, title: String): DeviceActionResult {
        return try {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            val beginMs = cal.timeInMillis
            val endMs = beginMs + 30 * 60 * 1000L

            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title.ifBlank { "AKSHAY AI रिमाइंडर" })
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMs)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceActionResult(
                    success = false,
                    hindiMessage = "रिमाइंडर जोड़ने के लिए डिवाइस पर कैलेंडर ऐप उपलब्ध नहीं मिला।"
                )
            }
            context.startActivity(intent)
            val formatted = String.format("%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            DeviceActionResult(
                success = true,
                hindiMessage = "$formatted बजे ‘$title’ रिमाइंडर सेव करने के लिए कैलेंडर खोला जा रहा है।"
            )
        } catch (_: Exception) {
            DeviceActionResult(success = false, hindiMessage = "रिमाइंडर खोलने में समस्या आई।")
        }
    }

    fun searchInstalledApps(query: String): DeviceActionResult {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val clean = query.trim().lowercase()

        val matchedLabels = apps
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .filter { (label, pkg) ->
                clean.isEmpty() || label.lowercase().contains(clean) || pkg.lowercase().contains(clean)
            }
            .take(8)
            .map { it.first }

        return if (matchedLabels.isEmpty()) {
            DeviceActionResult(false, "इंस्टॉल ऐप्स में ‘$query’ नाम का कोई ऐप नहीं मिला।")
        } else {
            DeviceActionResult(
                true,
                "मिले हुए इंस्टॉल ऐप्स: ${matchedLabels.joinToString(", ")}।"
            )
        }
    }

    fun openApp(appNameOrPackage: String): DeviceActionResult {
        val pm = context.packageManager
        val normalized = appNameOrPackage.trim().lowercase()

        if (normalized == "settings" || normalized == "सेटिंग्स") {
            return openSystemSettings(Settings.ACTION_SETTINGS, "सेटिंग्स")
        }
        if (normalized == "camera" || normalized == "कैमरा") {
            return openCamera()
        }
        if (normalized == "phone" || normalized == "फ़ोन" || normalized == "फोन" || normalized == "dialer") {
            return try {
                val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                DeviceActionResult(true, "फ़ोन डायलर खोला जा रहा है।")
            } catch (_: Exception) {
                DeviceActionResult(false, "फ़ोन ऐप खोला नहीं जा सका।")
            }
        }

        val targetPackage = resolvePackageName(normalized) ?: appNameOrPackage.trim()
        val launchIntent = pm.getLaunchIntentForPackage(targetPackage)
            ?: return DeviceActionResult(
                success = false,
                hindiMessage = "‘$appNameOrPackage’ ऐप इस फ़ोन पर इंस्टॉल नहीं है या लॉन्च के लिए उपलब्ध नहीं है।"
            )

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            DeviceActionResult(success = true, hindiMessage = "$appNameOrPackage खोला जा रहा है।")
        } catch (_: Exception) {
            DeviceActionResult(success = false, hindiMessage = "$appNameOrPackage खोलने में त्रुटि आई।")
        }
    }

    /**
     * Android security prevents ordinary third-party apps from silently force-stopping other apps.
     * After explicit BiometricPrompt confirmation, we truthfully open either Recents (if Accessibility
     * is authorized by the user) or the target app's Android App Info screen.
     */
    fun closeAppSafely(appNameOrPackage: String): DeviceActionResult {
        val targetPackage = resolvePackageName(appNameOrPackage.trim().lowercase())
        if (targetPackage != null) {
            return try {
                val appInfoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", targetPackage, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(appInfoIntent)
                DeviceActionResult(
                    true,
                    "Android सुरक्षा सीमा के कारण किसी अन्य ऐप को चुपचाप Force-Stop नहीं किया जाता — $appNameOrPackage बंद करने के लिए App Info पैनल खोला गया है।"
                )
            } catch (_: Exception) {
                DeviceActionResult(false, "$appNameOrPackage का App Info पैनल नहीं खुल सका।")
            }
        }

        if (AkshayAccessibilityService.isServiceEnabled() &&
            AkshayAccessibilityService.performAuthorizedAction("OPEN_RECENTS")
        ) {
            return DeviceActionResult(
                true,
                "स्वीकृत Accessibility सेवा द्वारा Recents स्क्रीन खोली गई है — कृपया ऐप को स्वाइप करके बंद करें।"
            )
        }

        return DeviceActionResult(
            false,
            "‘$appNameOrPackage’ बंद करने के लिए App पैकेज नहीं मिला या Accessibility Recents सक्रिय नहीं है।"
        )
    }

    fun setSystemVolume(levelPercent: Int?, direction: String?, streamName: String?): DeviceActionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audioManager.isVolumeFixed) {
                return DeviceActionResult(false, "इस डिवाइस का ऑडियो वॉल्यूम सिस्टम द्वारा फ़िक्स्ड है।")
            }

            val stream = when (streamName?.lowercase()) {
                "ring" -> AudioManager.STREAM_RING
                "alarm" -> AudioManager.STREAM_ALARM
                "call" -> AudioManager.STREAM_VOICE_CALL
                "notification" -> AudioManager.STREAM_NOTIFICATION
                else -> AudioManager.STREAM_MUSIC
            }

            val maxVol = audioManager.getStreamMaxVolume(stream)
            val currentVol = audioManager.getStreamVolume(stream)

            val targetVol = when (direction?.lowercase()) {
                "mute" -> 0
                "up" -> (currentVol + (maxVol / 6).coerceAtLeast(1)).coerceAtMost(maxVol)
                "down" -> (currentVol - (maxVol / 6).coerceAtLeast(1)).coerceAtLeast(0)
                else -> {
                    val pct = (levelPercent ?: 60).coerceIn(0, 100)
                    ((pct / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                }
            }

            audioManager.setStreamVolume(stream, targetVol, AudioManager.FLAG_SHOW_UI)
            val actualPct = if (maxVol > 0) ((targetVol * 100f) / maxVol).toInt() else 0
            DeviceActionResult(
                true,
                "सिस्टम ${streamName ?: "media"} वॉल्यूम $actualPct% पर सेट कर दिया गया है।"
            )
        } catch (_: SecurityException) {
            DeviceActionResult(
                false,
                "DND नीति के कारण रिंग/नोटिफिकेशन वॉल्यूम बदलने की अनुमति नहीं है।"
            )
        } catch (_: Exception) {
            DeviceActionResult(false, "वॉल्यूम नियंत्रित करने में त्रुटि आई।")
        }
    }

    fun setSystemBrightness(levelPercent: Int): DeviceActionResult {
        if (!canWriteSystemSettings()) {
            return try {
                val manageIntent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(manageIntent)
                DeviceActionResult(
                    false,
                    "स्क्रीन ब्राइटनेस बदलने के लिए कृपया ‘Modify system settings’ अनुमति चालू करें — अनुमति स्क्रीन खोली गई है।"
                )
            } catch (_: Exception) {
                DeviceActionResult(
                    false,
                    "ब्राइटनेस बदलने के लिए WRITE_SETTINGS अनुमति आवश्यक है।"
                )
            }
        }

        return try {
            val pct = levelPercent.coerceIn(10, 100)
            val rawValue = ((pct / 100f) * 255f).toInt().coerceIn(25, 255)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                rawValue
            )
            DeviceActionResult(true, "फ़ोन की स्क्रीन ब्राइटनेस $pct% पर सेट कर दी गई है।")
        } catch (_: Exception) {
            DeviceActionResult(false, "स्क्रीन ब्राइटनेस बदलने में त्रुटि आई।")
        }
    }

    fun openWifiSettings(): DeviceActionResult = openSettingsPanel("wifi")

    fun openSettingsPanel(panel: String): DeviceActionResult {
        val (action, label) = when (panel.lowercase()) {
            "wifi" -> Pair(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI
                else Settings.ACTION_WIFI_SETTINGS,
                "Wi-Fi सेटिंग्स"
            )
            "bluetooth" -> Pair(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth सेटिंग्स")
            "mobile_data" -> Pair(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                else Settings.ACTION_WIRELESS_SETTINGS,
                "मोबाइल डेटा व इंटरनेट पैनल"
            )
            "sound" -> Pair(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_VOLUME
                else Settings.ACTION_SOUND_SETTINGS,
                "साउंड और वॉल्यूम सेटिंग्स"
            )
            "display" -> Pair(Settings.ACTION_DISPLAY_SETTINGS, "डिस्प्ले सेटिंग्स")
            "apps" -> Pair(Settings.ACTION_APPLICATION_SETTINGS, "ऐप्स सेटिंग्स")
            "accessibility" -> Pair(Settings.ACTION_ACCESSIBILITY_SETTINGS, "Accessibility सेटिंग्स")
            else -> Pair(Settings.ACTION_SETTINGS, "सिस्टम सेटिंग्स")
        }
        return openSystemSettings(action, label)
    }

    fun openSystemSettings(
        action: String = Settings.ACTION_SETTINGS,
        labelHindi: String = "सिस्टम सेटिंग्स"
    ): DeviceActionResult {
        return try {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceActionResult(false, "$labelHindi इस डिवाइस पर उपलब्ध नहीं है।")
            }
            context.startActivity(intent)
            DeviceActionResult(true, "$labelHindi खोली जा रही हैं।")
        } catch (_: Exception) {
            DeviceActionResult(false, "$labelHindi खोलने में समस्या आई।")
        }
    }

    fun searchContacts(query: String): ContactSearchResult {
        if (!hasContactsPermission()) {
            return ContactSearchResult(
                hasPermission = false,
                matches = emptyList(),
                hindiMessage = "कॉन्टैक्ट खोजने के लिए कृपया READ_CONTACTS अनुमति प्रदान करें।"
            )
        }

        val cleanQuery = query.trim()
        val matches = mutableListOf<ContactMatch>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = if (cleanQuery.isNotEmpty()) {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
        } else null
        val selectionArgs = if (cleanQuery.isNotEmpty()) {
            arrayOf("%$cleanQuery%", "%$cleanQuery%")
        } else null

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && matches.size < 6) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        val candidate = ContactMatch(name, num)
                        if (matches.none { it.phoneNumber == num }) {
                            matches.add(candidate)
                        }
                    }
                }
            }
        } catch (_: SecurityException) {
            return ContactSearchResult(false, emptyList(), "कॉन्टैक्ट पढ़ने की अनुमति अस्वीकृत है।")
        } catch (_: Exception) {
            return ContactSearchResult(true, emptyList(), "कॉन्टैक्ट खोजने में समस्या आई।")
        }

        return if (matches.isEmpty()) {
            ContactSearchResult(true, emptyList(), "कॉन्टैक्ट बुक में ‘$query’ नहीं मिला।")
        } else {
            val summary = matches.joinToString(", ") { "${it.displayName} (${it.phoneNumber})" }
            ContactSearchResult(true, matches, "मिले हुए कॉन्टैक्ट: $summary")
        }
    }

    fun launchConfirmedDialer(phoneOrContact: String): DeviceActionResult {
        var digits = phoneOrContact.filter { it.isDigit() || it == '+' }
        if (digits.length < 4 && phoneOrContact.isNotBlank() && hasContactsPermission()) {
            val found = searchContacts(phoneOrContact).matches.firstOrNull()
            if (found != null) {
                digits = found.phoneNumber.filter { it.isDigit() || it == '+' }
            }
        }

        if (digits.isEmpty() && phoneOrContact.isNotBlank() && !hasContactsPermission()) {
            return DeviceActionResult(
                false,
                "‘$phoneOrContact’ का नंबर खोजने के लिए कृपया READ_CONTACTS अनुमति दें या सीधे फ़ोन नंबर बोलें।"
            )
        }

        return try {
            val intent = Intent(Intent.ACTION_DIAL).apply {
                data = if (digits.isNotEmpty()) Uri.parse("tel:$digits") else null
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceActionResult(false, "इस डिवाइस पर कॉल करने के लिए डायलर ऐप नहीं मिला।")
            }
            context.startActivity(intent)
            DeviceActionResult(true, "पुष्टि के बाद फ़ोन डायलर खोला गया है।")
        } catch (_: Exception) {
            DeviceActionResult(false, "डायलर खोलने में त्रुटि हुई।")
        }
    }

    fun launchConfirmedMessageComposer(recipient: String, body: String): DeviceActionResult {
        var target = recipient
        val digits = recipient.filter { it.isDigit() || it == '+' }
        if (digits.length < 4 && recipient.isNotBlank() && hasContactsPermission()) {
            val found = searchContacts(recipient).matches.firstOrNull()
            if (found != null) target = found.phoneNumber
        }

        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:${Uri.encode(target)}")
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                return DeviceActionResult(false, "इस डिवाइस पर SMS ऐप उपलब्ध नहीं है।")
            }
            context.startActivity(intent)
            DeviceActionResult(true, "संदेश लिखने के लिए SMS ऐप खोला गया है।")
        } catch (_: Exception) {
            DeviceActionResult(false, "संदेश ऐप खोलने में त्रुटि हुई।")
        }
    }

    fun launchConfirmedWhatsapp(recipient: String, body: String): DeviceActionResult {
        val pm = context.packageManager
        if (pm.getLaunchIntentForPackage("com.whatsapp") == null) {
            return DeviceActionResult(false, "इस फ़ोन पर WhatsApp इंस्टॉल नहीं है।")
        }

        var digits = recipient.filter { it.isDigit() }
        if (digits.length < 8 && recipient.isNotBlank() && hasContactsPermission()) {
            val found = searchContacts(recipient).matches.firstOrNull()
            if (found != null) {
                digits = found.phoneNumber.filter { it.isDigit() }
            }
        }

        return try {
            val intent = if (digits.length >= 8) {
                val url = "https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(body)}"
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, body)
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            DeviceActionResult(
                true,
                if (digits.length >= 8) "पुष्टि के बाद $recipient के लिए WhatsApp संदेश ड्राफ्ट खोला गया है।"
                else "WhatsApp खोला गया है — कृपया कॉन्टैक्ट चुनकर संदेश भेजें।"
            )
        } catch (_: Exception) {
            DeviceActionResult(false, "WhatsApp संदेश खोलने में त्रुटि हुई।")
        }
    }

    fun deleteConfirmedAppFile(fileName: String): DeviceActionResult {
        val sandboxDir = File(context.filesDir, "user_notes").apply { mkdirs() }
        val target = File(sandboxDir, fileName).canonicalFile
        if (!target.path.startsWith(sandboxDir.canonicalPath + File.separator)) {
            return DeviceActionResult(false, "अमान्य फ़ाइल पथ — सुरक्षा कारणों से अवरुद्ध।")
        }
        if (!target.exists()) {
            return DeviceActionResult(false, "फ़ाइल ‘$fileName’ मौजूद नहीं है।")
        }
        return if (target.delete()) {
            DeviceActionResult(true, "फ़ाइल ‘$fileName’ सुरक्षित रूप से हटा दी गई है।")
        } else {
            DeviceActionResult(false, "फ़ाइल ‘$fileName’ को हटाया नहीं जा सका।")
        }
    }

    private fun resolvePackageName(normalizedQuery: String): String? {
        knownPackages[normalizedQuery]?.let { return it }
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        return apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(normalizedQuery)
        }?.activityInfo?.packageName
    }
}
