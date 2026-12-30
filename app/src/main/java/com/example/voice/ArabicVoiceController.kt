package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.concurrent.Executor

private const val TAG = "ArabicVoiceCtrl"
private const val PREFS_AUDIO = "mizanity_audio_prefs"
private const val KEY_VOICE_MODE = "voice_mode"
private const val KEY_SPEECH_RATE = "speech_rate"
private const val KEY_SELECTED_VOICE = "selected_voice_name"
private const val KEY_CHIMES_ENABLED = "chimes_enabled"
private const val MAX_RECORD_SECONDS = 30

enum class VoiceCaptureMode(val arabicLabel: String, val subtitle: String) {
    SMART_AUDIO("صوت ذكي AI", "دقة أعلى للهجات والضوضاء"),
    INSTANT_SPEECH("مباشر فوري", "يعرض الكلام أثناء التحدث"),
    LOCAL_OFFLINE("محلي بدون نت", "يعمل على الجهاز دون إنترنت"),
}

enum class SpeechRatePreset(val rate: Float, val arabicLabel: String) {
    SLOW(0.84f, "هادئ"),
    NORMAL(0.98f, "طبيعي"),
    FAST(1.16f, "سريع"),
}

data class ArabicVoiceOption(
    val id: String,
    val displayName: String,
    val localeTag: String,
    val isHighQuality: Boolean,
)

enum class OfflinePackStatus {
    UNKNOWN,
    CHECKING,
    READY,
    DOWNLOADABLE,
    DOWNLOADING,
    SCHEDULED,
    UNSUPPORTED,
}

data class VoiceUiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val recordingSeconds: Int = 0,
    val isRecognitionAvailable: Boolean = true,
    val isOnDeviceAvailable: Boolean = false,
    val offlinePackStatus: OfflinePackStatus = OfflinePackStatus.UNKNOWN,
    val installedOfflineLocale: String? = null,
    val downloadableOfflineLocale: String? = null,
    val offlineDownloadProgress: Int? = null,
    val errorMessage: String? = null,
    val captureMode: VoiceCaptureMode = VoiceCaptureMode.SMART_AUDIO,
    val speechRate: Float = SpeechRatePreset.NORMAL.rate,
    val chimesEnabled: Boolean = true,
    val availableArabicVoices: List<ArabicVoiceOption> = emptyList(),
    val selectedVoiceName: String? = null,
)

class ArabicVoiceController(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_AUDIO, Context.MODE_PRIVATE)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { command -> mainHandler.post(command) }

    private var speechRecognizer: SpeechRecognizer? = null
    private var supportRecognizer: SpeechRecognizer? = null
    private var offlineFallbackQueue = ArrayDeque<String>()
    private var activeOfflineLocaleAttempt: String? = null
    private var mediaRecorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartMs: Long = 0L
    private var recordingTicker: Runnable? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var toneGenerator: ToneGenerator? = null
    private var activeFocusRequest: AudioFocusRequest? = null

    private var onFinalHypotheses: ((List<String>) -> Unit)? = null
    private var onFinalAudioBytes: ((ByteArray) -> Unit)? = null

    private val _state = MutableStateFlow(
        VoiceUiState(
            isRecognitionAvailable = SpeechRecognizer.isRecognitionAvailable(appContext),
            isOnDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext),
            captureMode = loadCaptureMode(),
            speechRate = prefs.getFloat(KEY_SPEECH_RATE, SpeechRatePreset.NORMAL.rate),
            chimesEnabled = prefs.getBoolean(KEY_CHIMES_ENABLED, true),
            selectedVoiceName = prefs.getString(KEY_SELECTED_VOICE, null),
        )
    )
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    init {
        initToneGenerator()
        initTts()
    }

    private fun loadCaptureMode(): VoiceCaptureMode {
        val raw = prefs.getString(KEY_VOICE_MODE, VoiceCaptureMode.SMART_AUDIO.name)
        return VoiceCaptureMode.entries.firstOrNull { it.name == raw } ?: VoiceCaptureMode.SMART_AUDIO
    }

    private fun initToneGenerator() {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 42)
        } catch (e: Exception) {
            Log.w(TAG, "ToneGenerator unavailable: ${e.message}")
        }
    }

    private fun playChime(isStart: Boolean) {
        if (!_state.value.chimesEnabled) return
        try {
            val tone = if (isStart) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK
            toneGenerator?.startTone(tone, if (isStart) 85 else 110)
        } catch (e: Exception) {
            Log.w(TAG, "Chime playback failed: ${e.message}")
        }
    }

    fun playSuccessChime() {
        if (!_state.value.chimesEnabled) return
        try {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 130)
        } catch (_: Exception) {
        }
    }

    private fun requestAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                activeFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio focus request failed: ${e.message}")
        }
    }

    private fun abandonAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = true)
                        }

                        override fun onDone(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = false)
                            abandonAudioFocus()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = false)
                            abandonAudioFocus()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _state.value = _state.value.copy(isSpeaking = false)
                            abandonAudioFocus()
                        }
                    })

                    refreshAvailableArabicVoices()
                    applyBestArabicVoice("ar-MA")
                    tts?.setSpeechRate(_state.value.speechRate)
                    tts?.setPitch(1.02f)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TTS init failed: ${e.message}")
        }
    }

    private fun refreshAvailableArabicVoices() {
        val engine = tts ?: return
        val voices = try {
            engine.voices
                ?.filter { it.locale?.language.equals("ar", ignoreCase = true) }
                ?.sortedWith(
                    compareByDescending<Voice> { it.quality }
                        .thenByDescending { !it.isNetworkConnectionRequired }
                        .thenBy { it.latency }
                )
                ?.distinctBy { it.name }
                ?.take(6)
                ?.mapIndexed { index, voice ->
                    val countryLabel = when (voice.locale?.country?.uppercase(Locale.US)) {
                        "SA" -> "السعودية"
                        "EG" -> "مصر"
                        "MA" -> "المغرب"
                        "AE" -> "الإمارات"
                        "JO" -> "الأردن"
                        "DZ" -> "الجزائر"
                        "TN" -> "تونس"
                        "LB" -> "لبنان"
                        else -> "العربية"
                    }
                    val highQuality = voice.quality >= Voice.QUALITY_HIGH
                    val qualityBadge = if (highQuality) "عالي الدقة" else "قياسي"
                    ArabicVoiceOption(
                        id = voice.name,
                        displayName = "صوت ${index + 1} • $countryLabel ($qualityBadge)",
                        localeTag = voice.locale?.toLanguageTag() ?: "ar",
                        isHighQuality = highQuality,
                    )
                }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        _state.value = _state.value.copy(availableArabicVoices = voices)
    }

    private fun applyBestArabicVoice(localeTag: String) {
        val engine = tts ?: return
        try {
            val savedVoiceName = _state.value.selectedVoiceName
            val allArabicVoices = engine.voices
                ?.filter { it.locale?.language.equals("ar", ignoreCase = true) }
                .orEmpty()

            val chosenVoice = allArabicVoices.firstOrNull { savedVoiceName != null && it.name == savedVoiceName }
                ?: allArabicVoices
                    .filter { it.locale.toLanguageTag().equals(localeTag, ignoreCase = true) }
                    .maxByOrNull { it.quality * 10 - (if (it.isNetworkConnectionRequired) 1 else 0) }
                ?: allArabicVoices.maxByOrNull { it.quality * 10 - (if (it.isNetworkConnectionRequired) 1 else 0) }

            if (chosenVoice != null) {
                engine.voice = chosenVoice
            } else {
                val targetLocale = Locale.forLanguageTag(localeTag)
                val res = engine.setLanguage(targetLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.forLanguageTag("ar-SA"))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Voice selection failed: ${e.message}")
        }
    }

    fun setCaptureMode(mode: VoiceCaptureMode) {
        prefs.edit().putString(KEY_VOICE_MODE, mode.name).apply()
        _state.value = _state.value.copy(captureMode = mode, errorMessage = null)
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.35f)
        prefs.edit().putFloat(KEY_SPEECH_RATE, clamped).apply()
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speechRate = clamped)
    }

    fun setSelectedVoice(voiceName: String?, localeTag: String) {
        prefs.edit().putString(KEY_SELECTED_VOICE, voiceName).apply()
        _state.value = _state.value.copy(selectedVoiceName = voiceName)
        applyBestArabicVoice(localeTag)
    }

    fun setChimesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CHIMES_ENABLED, enabled).apply()
        _state.value = _state.value.copy(chimesEnabled = enabled)
    }

    fun checkOfflineArabicSupport(preferredLocale: String) {
        val hasOnDeviceApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        val hasStandardApi = SpeechRecognizer.isRecognitionAvailable(appContext)

        if (!hasOnDeviceApi && !hasStandardApi) {
            _state.value = _state.value.copy(
                isOnDeviceAvailable = false,
                isRecognitionAvailable = false,
                offlinePackStatus = OfflinePackStatus.UNSUPPORTED,
                installedOfflineLocale = null,
                downloadableOfflineLocale = null,
            )
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // Pre-API 33 cannot inspect installed offline language packs beforehand.
            _state.value = _state.value.copy(
                isOnDeviceAvailable = hasOnDeviceApi,
                isRecognitionAvailable = hasStandardApi,
                offlinePackStatus = if (hasOnDeviceApi) OfflinePackStatus.UNKNOWN else OfflinePackStatus.UNSUPPORTED,
            )
            return
        }

        _state.value = _state.value.copy(
            isOnDeviceAvailable = hasOnDeviceApi,
            isRecognitionAvailable = hasStandardApi,
            offlinePackStatus = OfflinePackStatus.CHECKING,
        )

        destroySupportRecognizer()
        try {
            val checker = if (hasOnDeviceApi) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
            supportRecognizer = checker

            val checkIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, preferredLocale)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }

            checker.checkRecognitionSupport(
                checkIntent,
                mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        val installed = pickBestArabicLocale(support.installedOnDeviceLanguages, preferredLocale)
                        val pending = pickBestArabicLocale(support.pendingOnDeviceLanguages, preferredLocale)
                        val downloadable = pickBestArabicLocale(support.supportedOnDeviceLanguages, preferredLocale)
                        Log.i(
                            TAG,
                            "Offline check: installed=${support.installedOnDeviceLanguages}, " +
                                "pending=${support.pendingOnDeviceLanguages}, " +
                                "supported=${support.supportedOnDeviceLanguages}",
                        )
                        val nextStatus = when {
                            installed != null -> OfflinePackStatus.READY
                            pending != null -> OfflinePackStatus.SCHEDULED
                            downloadable != null -> OfflinePackStatus.DOWNLOADABLE
                            else -> OfflinePackStatus.UNSUPPORTED
                        }
                        _state.value = _state.value.copy(
                            offlinePackStatus = nextStatus,
                            installedOfflineLocale = installed,
                            downloadableOfflineLocale = downloadable ?: pending,
                            offlineDownloadProgress = null,
                        )
                        destroySupportRecognizer()
                    }

                    override fun onError(error: Int) {
                        Log.w(TAG, "checkRecognitionSupport error: $error")
                        _state.value = _state.value.copy(
                            offlinePackStatus = OfflinePackStatus.UNKNOWN,
                        )
                        destroySupportRecognizer()
                    }
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "checkRecognitionSupport exception: ${e.message}")
            destroySupportRecognizer()
            _state.value = _state.value.copy(offlinePackStatus = OfflinePackStatus.UNKNOWN)
        }
    }

    fun downloadOfflineArabicPack(preferredLocale: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            openVoiceSettings()
            return
        }

        val targetLocale = _state.value.downloadableOfflineLocale
            ?: preferredLocale.takeIf { it.startsWith("ar", ignoreCase = true) }
            ?: "ar-SA"

        val hasOnDeviceApi = SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        if (!hasOnDeviceApi && !SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _state.value = _state.value.copy(
                offlinePackStatus = OfflinePackStatus.UNSUPPORTED,
                errorMessage = "خدمة التعرف الصوتي غير متاحة على هذا الجهاز. استخدم وضع الصوت الذكي AI.",
            )
            return
        }

        destroySupportRecognizer()
        try {
            val downloader = if (hasOnDeviceApi) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
            supportRecognizer = downloader

            val downloadIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, targetLocale)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                _state.value = _state.value.copy(
                    offlinePackStatus = OfflinePackStatus.DOWNLOADING,
                    offlineDownloadProgress = 0,
                    errorMessage = null,
                )
                downloader.triggerModelDownload(
                    downloadIntent,
                    mainExecutor,
                    object : ModelDownloadListener {
                        override fun onProgress(completedPercent: Int) {
                            _state.value = _state.value.copy(
                                offlinePackStatus = OfflinePackStatus.DOWNLOADING,
                                offlineDownloadProgress = completedPercent.coerceIn(0, 100),
                            )
                        }

                        override fun onSuccess() {
                            _state.value = _state.value.copy(
                                offlinePackStatus = OfflinePackStatus.READY,
                                installedOfflineLocale = targetLocale,
                                offlineDownloadProgress = 100,
                                errorMessage = null,
                            )
                            destroySupportRecognizer()
                        }

                        override fun onScheduled() {
                            _state.value = _state.value.copy(
                                offlinePackStatus = OfflinePackStatus.SCHEDULED,
                                offlineDownloadProgress = null,
                                errorMessage = null,
                            )
                            destroySupportRecognizer()
                        }

                        override fun onError(error: Int) {
                            Log.w(TAG, "triggerModelDownload error: $error")
                            val msg = when (error) {
                                SpeechRecognizer.ERROR_NETWORK,
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                    "تحقق من اتصال الإنترنت لإكمال تحميل حزمة العربية."
                                else ->
                                    "تعذر تحميل الحزمة تلقائياً. يمكنك فتح إعدادات الصوت أو استخدام وضع الصوت الذكي AI."
                            }
                            _state.value = _state.value.copy(
                                offlinePackStatus = OfflinePackStatus.DOWNLOADABLE,
                                offlineDownloadProgress = null,
                                errorMessage = msg,
                            )
                            destroySupportRecognizer()
                        }
                    },
                )
            } else {
                downloader.triggerModelDownload(downloadIntent)
                _state.value = _state.value.copy(
                    offlinePackStatus = OfflinePackStatus.SCHEDULED,
                    errorMessage = null,
                )
                destroySupportRecognizer()
            }
        } catch (e: Exception) {
            Log.w(TAG, "downloadOfflineArabicPack exception: ${e.message}")
            destroySupportRecognizer()
            _state.value = _state.value.copy(
                errorMessage = "تعذر بدء تحميل حزمة العربية تلقائياً. جرّب فتح إعدادات الصوت.",
            )
        }
    }

    fun openVoiceSettings() {
        val candidates = listOf(
            Intent("com.android.settings.VOICE_INPUT_SETTINGS"),
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    private fun pickBestArabicLocale(available: List<String>, preferredLocale: String): String? {
        if (available.isEmpty()) return null
        val normalizedPref = preferredLocale.replace('_', '-')
        val exact = available.firstOrNull { it.replace('_', '-').equals(normalizedPref, ignoreCase = true) }
        if (exact != null) return exact

        val priority = listOf("ar-SA", "ar-EG", "ar-AE", "ar-JO", "ar-MA", "ar-DZ", "ar-TN", "ar-LB", "ar")
        for (tag in priority) {
            val match = available.firstOrNull { it.replace('_', '-').equals(tag, ignoreCase = true) }
            if (match != null) return match
        }
        return available.firstOrNull { it.startsWith("ar", ignoreCase = true) }
    }

    private fun buildFallbackArabicLocales(firstLocale: String, preferredLocale: String): ArrayDeque<String> {
        val seen = mutableSetOf(firstLocale.replace('_', '-').lowercase(Locale.US))
        val queue = ArrayDeque<String>()
        val candidates = listOf(
            preferredLocale,
            "ar-SA",
            "ar-EG",
            "ar-AE",
            "ar-JO",
            "ar-MA",
            "ar",
        )
        for (tag in candidates) {
            val key = tag.replace('_', '-').lowercase(Locale.US)
            if (seen.add(key)) {
                queue.addLast(tag)
            }
        }
        return queue
    }

    fun startCapture(
        localeTag: String,
        onSpeechHypotheses: (List<String>) -> Unit,
        onAudioRecorded: (ByteArray) -> Unit,
    ) {
        onFinalHypotheses = onSpeechHypotheses
        onFinalAudioBytes = onAudioRecorded

        when (_state.value.captureMode) {
            VoiceCaptureMode.SMART_AUDIO -> startDirectAudioRecording()
            VoiceCaptureMode.INSTANT_SPEECH -> startSpeechListening(localeTag, preferOffline = false)
            VoiceCaptureMode.LOCAL_OFFLINE -> {
                val bestLocale = _state.value.installedOfflineLocale ?: localeTag
                offlineFallbackQueue = buildFallbackArabicLocales(bestLocale, localeTag)
                startSpeechListening(bestLocale, preferOffline = true, isFallbackRetry = false)
            }
        }
    }

    private fun startDirectAudioRecording() {
        stopSpeaking()
        destroyRecognizer()
        cleanupRecorder(deleteFile = true)
        requestAudioFocus()
        playChime(isStart = true)

        try {
            val file = File.createTempFile("mizanity_voice_", ".m4a", appContext.cacheDir)
            recordingFile = file

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(64_000)
                setAudioChannels(1)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            recordingStartMs = System.currentTimeMillis()

            _state.value = _state.value.copy(
                isListening = true,
                partialTranscript = "",
                rmsLevel = 0f,
                recordingSeconds = 0,
                errorMessage = null,
            )

            startAmplitudePolling()
        } catch (e: Exception) {
            Log.e(TAG, "Direct audio recording failed", e)
            cleanupRecorder(deleteFile = true)
            abandonAudioFocus()
            _state.value = _state.value.copy(
                isListening = false,
                rmsLevel = 0f,
                recordingSeconds = 0,
                errorMessage = "تعذر بدء التسجيل الصوتي، يمكنك تجربة الوضع المباشر أو المحلي.",
            )
        }
    }

    private fun startAmplitudePolling() {
        stopAmplitudePolling()
        val ticker = object : Runnable {
            override fun run() {
                val recorder = mediaRecorder ?: return
                val elapsedSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt()
                val amp = try {
                    recorder.maxAmplitude
                } catch (_: Exception) {
                    0
                }
                // Logarithmic smoothing feels much more natural for human speech than linear scaling
                val normalized = if (amp <= 100) {
                    0f
                } else {
                    ((Math.log10(amp.toDouble()) - 2.2) / 2.2).toFloat().coerceIn(0f, 1f)
                }

                _state.value = _state.value.copy(
                    rmsLevel = normalized,
                    recordingSeconds = elapsedSec,
                )

                if (elapsedSec >= MAX_RECORD_SECONDS) {
                    stopCapture()
                } else {
                    mainHandler.postDelayed(this, 70L)
                }
            }
        }
        recordingTicker = ticker
        mainHandler.postDelayed(ticker, 70L)
    }

    private fun stopAmplitudePolling() {
        recordingTicker?.let { mainHandler.removeCallbacks(it) }
        recordingTicker = null
    }

    private fun startSpeechListening(
        localeTag: String,
        preferOffline: Boolean,
        isFallbackRetry: Boolean = false,
    ) {
        val useOnDeviceApi = preferOffline &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)

        if (!useOnDeviceApi && !SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _state.value = _state.value.copy(
                isRecognitionAvailable = false,
                isListening = false,
                errorMessage = "التعرف المباشر غير متاح على هذا الجهاز. جرّب وضع الصوت الذكي AI."
            )
            return
        }

        if (!isFallbackRetry) {
            stopSpeaking()
            cleanupRecorder(deleteFile = true)
            requestAudioFocus()
            playChime(isStart = true)
        }
        destroyRecognizer()
        activeOfflineLocaleAttempt = if (preferOffline) localeTag else null

        try {
            val recognizer = if (useOnDeviceApi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }

            speechRecognizer = recognizer.apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.value = _state.value.copy(
                            isListening = true,
                            partialTranscript = "",
                            rmsLevel = 0f,
                            recordingSeconds = 0,
                            errorMessage = null,
                        )
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
                        _state.value = _state.value.copy(rmsLevel = normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _state.value = _state.value.copy(rmsLevel = 0f)
                    }

                    override fun onError(error: Int) {
                        val isLanguageError = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE

                        if (preferOffline && isLanguageError && offlineFallbackQueue.isNotEmpty()) {
                            val nextLocale = offlineFallbackQueue.removeFirst()
                            Log.i(TAG, "Offline locale $localeTag unavailable (err=$error), retrying with $nextLocale")
                            destroyRecognizer()
                            mainHandler.postDelayed(
                                { startSpeechListening(nextLocale, preferOffline = true, isFallbackRetry = true) },
                                120L,
                            )
                            return
                        }

                        abandonAudioFocus()
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "لم أسمع بوضوح، يرجى التحدث مرة أخرى."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "انتهى وقت الاستماع دون التقاط كلام."
                            SpeechRecognizer.ERROR_AUDIO -> "تعذر الوصول إلى صوت الميكروفون."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                if (preferOffline) {
                                    "تأكد من تحميل حزمة اللغة العربية للعمل دون إنترنت في إعدادات أندرويد."
                                } else {
                                    "تحقق من اتصال الإنترنت لخدمة التعرف على الصوت."
                                }
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                                when (_state.value.offlinePackStatus) {
                                    OfflinePackStatus.DOWNLOADABLE ->
                                        "حزمة العربية المحلية غير مثبّتة بعد. اضغط «تحميل حزمة العربية» أو بدّل إلى صوت ذكي AI."
                                    OfflinePackStatus.UNSUPPORTED ->
                                        "التعرف المحلي للغة العربية غير مدعوم على هذا الجهاز حالياً. استخدم وضع صوت ذكي AI."
                                    OfflinePackStatus.SCHEDULED ->
                                        "تحميل حزمة العربية مجدول في النظام، يمكنك الانتظار أو استخدام وضع صوت ذكي AI."
                                    else ->
                                        "حزمة العربية المحلية غير مثبّتة على الجهاز بعد. يمكنك تحميلها أو التبديل إلى صوت ذكي AI."
                                }
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "يرجى منح إذن الميكروفون أولاً."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "خدمة الصوت مشغولة الآن، حاول بعد لحظة."
                            else -> "حدث خطأ أثناء الاستماع، حاول مجدداً."
                        }
                        val nextOfflineStatus = if (preferOffline && isLanguageError &&
                            (_state.value.offlinePackStatus == OfflinePackStatus.UNKNOWN ||
                                _state.value.offlinePackStatus == OfflinePackStatus.CHECKING)
                        ) {
                            OfflinePackStatus.DOWNLOADABLE
                        } else {
                            _state.value.offlinePackStatus
                        }
                        _state.value = _state.value.copy(
                            isListening = false,
                            rmsLevel = 0f,
                            offlinePackStatus = nextOfflineStatus,
                            errorMessage = msg,
                        )
                    }

                    override fun onResults(results: Bundle?) {
                        abandonAudioFocus()
                        playChime(isStart = false)
                        offlineFallbackQueue.clear()
                        val hypotheses = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.map { it.trim() }
                            ?.filter { it.isNotBlank() }
                            ?.distinct()
                            .orEmpty()
                        val top = hypotheses.firstOrNull().orEmpty()
                        _state.value = _state.value.copy(
                            isListening = false,
                            rmsLevel = 0f,
                            partialTranscript = top,
                            errorMessage = null,
                            offlinePackStatus = if (preferOffline) OfflinePackStatus.READY else _state.value.offlinePackStatus,
                            installedOfflineLocale = if (preferOffline) {
                                activeOfflineLocaleAttempt ?: _state.value.installedOfflineLocale
                            } else {
                                _state.value.installedOfflineLocale
                            },
                        )
                        if (hypotheses.isNotEmpty()) {
                            onFinalHypotheses?.invoke(hypotheses)
                        } else {
                            _state.value = _state.value.copy(
                                errorMessage = "لم أسمع أي نص واضح، يرجى المحاولة مجدداً."
                            )
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _state.value = _state.value.copy(partialTranscript = partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1900L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start listening (offline=$preferOffline, locale=$localeTag)", e)
            abandonAudioFocus()
            _state.value = _state.value.copy(
                isListening = false,
                rmsLevel = 0f,
                errorMessage = if (preferOffline) {
                    "تعذر تشغيل التعرف المحلي على هذا الجهاز. استخدم وضع صوت ذكي AI."
                } else {
                    "تعذر تشغيل الميكروفون الآن."
                }
            )
        }
    }

    fun stopCapture() {
        val activeRecorder = mediaRecorder
        if (activeRecorder != null) {
            stopAmplitudePolling()
            val durationMs = System.currentTimeMillis() - recordingStartMs
            val targetFile = recordingFile
            recordingFile = null
            mediaRecorder = null

            try {
                activeRecorder.stop()
            } catch (e: Exception) {
                Log.w(TAG, "Recorder stop error: ${e.message}")
            } finally {
                try {
                    activeRecorder.release()
                } catch (_: Exception) {
                }
            }
            abandonAudioFocus()
            playChime(isStart = false)

            _state.value = _state.value.copy(
                isListening = false,
                rmsLevel = 0f,
                recordingSeconds = 0,
            )

            if (durationMs < 550L || targetFile == null || !targetFile.exists() || targetFile.length() < 1024L) {
                targetFile?.delete()
                _state.value = _state.value.copy(
                    errorMessage = "التسجيل قصير جداً، اضغط وتحدث بوضوح لمدة ثانية على الأقل."
                )
                return
            }

            try {
                val bytes = targetFile.readBytes()
                targetFile.delete()
                if (bytes.isNotEmpty()) {
                    onFinalAudioBytes?.invoke(bytes)
                }
            } catch (e: Exception) {
                targetFile.delete()
                _state.value = _state.value.copy(
                    errorMessage = "تعذر قراءة التسجيل الصوتي."
                )
            }
            return
        }

        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        abandonAudioFocus()
        _state.value = _state.value.copy(isListening = false, rmsLevel = 0f)
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    fun speak(message: String, localeTag: String) {
        if (!ttsReady || message.isBlank()) return
        val normalized = normalizeArabicForSpeech(message)
        try {
            requestAudioFocus()
            applyBestArabicVoice(localeTag)
            tts?.setSpeechRate(_state.value.speechRate)
            tts?.setPitch(1.02f)
            tts?.speak(
                normalized,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "mizanity_${System.currentTimeMillis()}"
            )
        } catch (e: Exception) {
            abandonAudioFocus()
            Log.w(TAG, "TTS speak failed: ${e.message}")
        }
    }

    fun speakSample(localeTag: String) {
        speak("مرحباً بك في ميزانيتي. صوتك الآن جاهز لتسجيل مشترياتك وتقسيمها بكل دقة ووضوح.", localeTag)
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _state.value = _state.value.copy(isSpeaking = false)
        abandonAudioFocus()
    }

    fun buildSystemSpeechIntent(localeTag: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث بمشترياتك أو ميزانيتك")
        }

    private fun normalizeArabicForSpeech(raw: String): String {
        return raw
            .replace("د.م.", "درهم مغربي")
            .replace("ر.س.", "ريال سعودي")
            .replace("ج.م.", "جنيه مصري")
            .replace("د.إ.", "درهم إماراتي")
            .replace("د.ك.", "دينار كويتي")
            .replace("د.أ.", "دينار أردني")
            .replace("د.ج.", "دينار جزائري")
            .replace("$", " دولار ")
            .replace("€", " يورو ")
            .replace("«", "")
            .replace("»", "")
            .replace("%", " بالمئة")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanupRecorder(deleteFile: Boolean) {
        stopAmplitudePolling()
        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        mediaRecorder = null
        if (deleteFile) {
            recordingFile?.delete()
        }
        recordingFile = null
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun destroySupportRecognizer() {
        try {
            supportRecognizer?.destroy()
        } catch (_: Exception) {
        }
        supportRecognizer = null
    }

    fun release() {
        cleanupRecorder(deleteFile = true)
        destroyRecognizer()
        destroySupportRecognizer()
        offlineFallbackQueue.clear()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ttsReady = false
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
        abandonAudioFocus()
        _state.value = _state.value.copy(isListening = false, isSpeaking = false, rmsLevel = 0f)
    }
}
