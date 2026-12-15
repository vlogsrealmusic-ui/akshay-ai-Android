# AKSHAY AI — हिंदी पर्सनल असिस्टेंट (Android Kotlin + Secure Backend)

AKSHAY AI एक Hindi-first Android पर्सनल असिस्टेंट है जो **Voice Mode** और **Text Mode** दोनों को एक साथ सपोर्ट करता है।

---

## 1. नेटिव Android APIs बनाम Backend Gemini API

- **फ्लैशलाइट, कैमरा, अलार्म और ऐप लॉन्च**: `LocalHindiCommandRouter` इन्हें 100% डिवाइस पर ही Android Native APIs (`CameraManager.setTorchMode`, `MediaStore`, `AlarmClock`, `PackageManager`) से चलाता है — **Gemini API पर निर्भर नहीं है**।
- **संवाद और जटिल हिंदी समझ**: केवल सामान्य प्रश्न या जटिल कमांड सुरक्षित Node.js बैकएंड (`/api/assistant/command`) पर भेजे जाते हैं, जहाँ 503/नेटवर्क त्रुटि पर स्वचालित **Exponential Backoff Retry** लागू है।
- **कोई झूठी सफलता (Fake Success) नहीं**: यदि किसी फ़ोन में फ्लैशलाइट नहीं है, अनुमति अस्वीकृत है या ऐप इंस्टॉल नहीं है, तो `DeviceActionResult(false, ...)` स्पष्ट हिंदी त्रुटि बताता है।

---

## 2. सुरक्षा और गोपनीयता नियम

1. **API Keys केवल Backend पर**: Android APK में कभी कोई `GEMINI_API_KEY` नहीं रखी जाती।
2. **कोई गुप्त या लगातार माइक्रोफ़ोन रिकॉर्डिंग नहीं**: `RECORD_AUDIO` केवल तब चलता है जब यूज़र **बोलें** बटन दबाता है।
3. **सुरक्षित Voice Enrollment एवं Privacy Controls**:
   - एनरोलमेंट से पहले स्पष्ट सहमति (Consent) आवश्यक है।
   - वॉइसप्रिंट `EncryptedSharedPreferences` (`AES256_GCM`) में केवल डिवाइस पर सेव होता है (कभी क्लाउड पर नहीं भेजा जाता)।
   - यूज़र किसी भी समय वॉइस सत्यापन बंद कर सकता है या डेटा हमेशा के लिए डिलीट कर सकता है।
4. **Speaker Verification ≠ Secure Authentication**: कॉल, संदेश और फ़ाइल हटाने जैसे संवेदनशील कार्यों के लिए `Confirmation Dialog + BiometricPrompt / PIN` अनिवार्य है।

---

## 3. APK Build Steps (Android Studio & Command Line)

### चरण 1: Backend Server तैयार करें
```bash
npm install
# .env या Secrets में GEMINI_API_KEY सेट करें
npm run dev
```
`app/build.gradle.kts` में `BACKEND_BASE_URL` को अपने सर्वर URL पर सेट करें (Android Emulator के लिए `http://10.0.2.2:3000`)।

### चरण 2: Android Studio में प्रोजेक्ट खोलें
1. **Android Studio Ladybug (2024.2+)** खोलें।
2. `File -> Open` चुनकर `AKSHAY-AI-Android` फ़ोल्डर खोलें।
3. **Sync Project with Gradle Files** पूरा होने दें (JDK 17 आवश्यक है)।

### चरण 3: Debug APK बनाएँ (टेस्टिंग हेतु)
- **Android Studio UI से**: `Build -> Build Bundle(s) / APK(s) -> Build APK(s)`
- **टर्मिनल (Gradle CLI) से**:
  ```bash
  ./gradlew assembleDebug
  ```
- तैयार APK यहाँ मिलेगा:
  `app/build/outputs/apk/debug/app-debug.apk`
- फ़ोन में इंस्टॉल करने के लिए:
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

### चरण 4: Signed Release APK बनाएँ (प्रोडक्शन हेतु)
1. Android Studio में `Build -> Generate Signed Bundle / APK...` चुनें।
2. **APK** सेलेक्ट करें और नया या मौजूदा `.jks` Keystore चुनें।
3. **release** वेरिएंट चुनकर Finish करें।
4. हस्ताक्षरित APK यहाँ बनेगा:
   `app/build/outputs/apk/release/app-release.apk`
