package com.akshayai.assistant.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

data class VerificationResult(
    val isEnrolled: Boolean,
    val isOwnerMatched: Boolean,
    val similarityScore: Float
)

/**
 * On-device Owner Voice Profile & Speaker Verification Engine for Akshay.
 *
 * Privacy & Security Guarantees:
 * - Voiceprint vector is encrypted locally via AES256_GCM EncryptedSharedPreferences.
 * - Never uploaded to the cloud or external servers.
 * - Strictly requires RECORD_AUDIO permission and explicit user consent.
 * - Rejects unverified voices from private phone actions; BiometricPrompt/PIN serves as secure fallback.
 */
class SpeakerVerificationEngine(private val context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "akshay_voice_profile",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    companion object {
        private const val KEY_VOICEPRINT = "owner_voiceprint_vector"
        private const val KEY_OWNER_NAME = "owner_name"
        private const val KEY_ONBOARDING_DONE = "owner_onboarding_done"
        private const val KEY_CONSENT_GRANTED = "voice_privacy_consent"
        private const val KEY_VERIFICATION_ENABLED = "speaker_verification_enabled"
        private const val SAMPLE_RATE = 16000
        private const val FEATURE_DIM = 14
        const val DEFAULT_THRESHOLD = 0.80f
    }

    fun hasEnrolledProfile(): Boolean = prefs.contains(KEY_VOICEPRINT)

    fun getOwnerName(): String = prefs.getString(KEY_OWNER_NAME, "Akshay") ?: "Akshay"

    fun setOwnerName(name: String) {
        val clean = name.trim().ifEmpty { "Akshay" }
        prefs.edit().putString(KEY_OWNER_NAME, clean).apply()
    }

    fun isOnboardingCompleted(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingCompleted(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    fun isConsentGranted(): Boolean = prefs.getBoolean(KEY_CONSENT_GRANTED, false)

    fun setConsentGranted(granted: Boolean) {
        prefs.edit().putBoolean(KEY_CONSENT_GRANTED, granted).apply()
        if (!granted) {
            clearProfile()
        }
    }

    fun isVerificationEnabled(): Boolean = prefs.getBoolean(KEY_VERIFICATION_ENABLED, true)

    fun setVerificationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VERIFICATION_ENABLED, enabled).apply()
    }

    fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun clearProfile() {
        prefs.edit()
            .remove(KEY_VOICEPRINT)
            .apply()
    }

    suspend fun captureVoiceFeatures(durationMs: Long = 2600L): FloatArray? = withContext(Dispatchers.IO) {
        if (!hasMicrophonePermission()) return@withContext null

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return@withContext null

        val totalSamples = ((SAMPLE_RATE * durationMs) / 1000L).toInt()
        val pcm = ShortArray(totalSamples)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf.coerceAtLeast(4096)
            )
        } catch (_: SecurityException) {
            return@withContext null
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext null
        }

        try {
            recorder.startRecording()
            var offset = 0
            while (offset < totalSamples) {
                val read = recorder.read(pcm, offset, (totalSamples - offset).coerceAtMost(1024))
                if (read <= 0) break
                offset += read
            }
            recorder.stop()
            extractAcousticVector(pcm, offset)
        } finally {
            recorder.release()
        }
    }

    fun saveEnrolledSamples(samples: List<FloatArray>, ownerName: String = getOwnerName()) {
        if (samples.isEmpty() || !isConsentGranted()) return
        val averaged = FloatArray(FEATURE_DIM)
        for (vec in samples) {
            for (i in 0 until FEATURE_DIM) {
                averaged[i] += vec[i] / samples.size.toFloat()
            }
        }
        val normalized = l2Normalize(averaged)
        val json = JSONArray().apply { normalized.forEach { put(it.toDouble()) } }
        prefs.edit()
            .putString(KEY_VOICEPRINT, json.toString())
            .putString(KEY_OWNER_NAME, ownerName.trim().ifEmpty { "Akshay" })
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .apply()
    }

    fun verifySample(sample: FloatArray, threshold: Float = DEFAULT_THRESHOLD): VerificationResult {
        val enrolled = loadEnrolledVector() ?: return VerificationResult(
            isEnrolled = false,
            isOwnerMatched = false,
            similarityScore = 0f
        )
        val score = cosineSimilarity(enrolled, l2Normalize(sample))
        return VerificationResult(
            isEnrolled = true,
            isOwnerMatched = score >= threshold,
            similarityScore = score
        )
    }

    private fun loadEnrolledVector(): FloatArray? {
        val raw = prefs.getString(KEY_VOICEPRINT, null) ?: return null
        val arr = JSONArray(raw)
        if (arr.length() != FEATURE_DIM) return null
        return FloatArray(FEATURE_DIM) { idx -> arr.getDouble(idx).toFloat() }
    }

    private fun extractAcousticVector(pcm: ShortArray, length: Int): FloatArray? {
        if (length < 1024) return null
        var energySum = 0.0
        var zcrCount = 0
        for (i in 1 until length) {
            val s = pcm[i] / 32768.0
            energySum += s * s
            if ((pcm[i - 1] >= 0 && pcm[i] < 0) || (pcm[i - 1] < 0 && pcm[i] >= 0)) {
                zcrCount++
            }
        }
        val rms = sqrt(energySum / length)
        if (rms < 0.008) return null

        val vector = FloatArray(FEATURE_DIM)
        val windowSize = 512
        val targetFreqs = floatArrayOf(
            180f, 300f, 480f, 700f, 1000f, 1400f,
            1900f, 2500f, 3200f, 4000f, 5000f, 6200f
        )

        val stride = ((length - windowSize) / 6).coerceAtLeast(1)
        var frameCount = 0
        var pos = 0
        while (pos + windowSize <= length) {
            for (b in targetFreqs.indices) {
                val mag = goertzelMagnitude(pcm, pos, windowSize, targetFreqs[b], SAMPLE_RATE.toFloat())
                vector[b] += mag
            }
            frameCount++
            pos += stride.coerceAtLeast(windowSize)
        }
        if (frameCount > 0) {
            for (b in targetFreqs.indices) {
                vector[b] /= frameCount.toFloat()
            }
        }
        vector[12] = (zcrCount.toFloat() / length.toFloat()) * 10f
        vector[13] = rms.toFloat() * 5f
        return l2Normalize(vector)
    }

    private fun goertzelMagnitude(
        pcm: ShortArray,
        offset: Int,
        n: Int,
        freq: Float,
        sampleRate: Float
    ): Float {
        val k = (0.5f + (n * freq) / sampleRate).toInt()
        val omega = (2.0 * PI * k) / n
        val coeff = 2.0 * cos(omega)
        var q0 = 0.0
        var q1 = 0.0
        var q2 = 0.0
        for (i in 0 until n) {
            val x = pcm[offset + i] / 32768.0
            q0 = coeff * q1 - q2 + x
            q2 = q1
            q1 = q0
        }
        return sqrt(abs(q1 * q1 + q2 * q2 - q1 * q2 * coeff)).toFloat()
    }

    private fun l2Normalize(vec: FloatArray): FloatArray {
        var norm = 0f
        for (v in vec) norm += v * v
        val denom = sqrt(norm).coerceAtLeast(1e-6f)
        return FloatArray(vec.size) { i -> vec[i] / denom }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot.coerceIn(0f, 1f)
    }
}
