package io.github.Is.Dirbas

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

internal fun speechLanguageName(languageTag: String): String =
    Locale.forLanguageTag(languageTag).getDisplayName(Locale.forLanguageTag("ru"))
        .ifBlank { languageTag }.ifBlank { "Язык списка" }

private fun unavailable(context: android.content.Context, offlineOnly: Boolean, languageTag: String): String =
    if (offlineOnly) context.getString(R.string.speech_offline_missing, speechLanguageName(languageTag))
    else context.getString(R.string.speech_unavailable)

internal class DeviceSpeech {
    var ready by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var engine: TextToSpeech? = null
    private val main = Handler(Looper.getMainLooper())
    private var disposed = false
    private var request = 0L
    private var playbackMessage: String? = null

    fun initialize(context: android.content.Context, offlineOnly: Boolean, languageTag: String) {
        playbackMessage = context.getString(R.string.speech_playback_failed)
        engine = TextToSpeech(context) { status ->
            main.post {
                if (disposed) return@post
                val speech = engine
                if (status != TextToSpeech.SUCCESS || speech == null) {
                    error = unavailable(context, offlineOnly, languageTag)
                    return@post
                }

                val locale = Locale.forLanguageTag(languageTag)
                val available = if (locale.language.isBlank()) false else if (offlineOnly) {
                    val voice = speech.voices.orEmpty()
                        .filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                        .sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale == locale }
                            .thenByDescending { locale.country.isNotEmpty() && it.locale.country == locale.country }
                            .thenByDescending { it.quality }
                            .thenBy { it.name })
                        .firstOrNull()
                    voice != null && speech.setVoice(voice) == TextToSpeech.SUCCESS
                } else {
                    speech.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
                }
                if (!available) {
                    error = unavailable(context, offlineOnly, languageTag)
                    return@post
                }

                speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = Unit
                    @Deprecated("Older TTS engines still use this callback")
                    override fun onError(utteranceId: String?) {
                        main.post {
                            if (!disposed && utteranceId == request.toString()) playbackFailed()
                        }
                    }
                })
                ready = true
            }
        }
    }

    fun speak(text: String) {
        if (!ready) return
        val id = (++request).toString()
        error = null
        if (engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            playbackFailed()
        }
    }

    private fun playbackFailed() {
        error = playbackMessage
    }

    fun close() {
        disposed = true
        engine?.stop()
        engine?.shutdown()
    }
}

@Composable
internal fun rememberDeviceSpeech(offlineOnly: Boolean, languageTag: String): DeviceSpeech {
    val context = LocalContext.current.applicationContext
    val speech = remember(context, offlineOnly, languageTag) { DeviceSpeech() }
    DisposableEffect(speech) {
        speech.initialize(context, offlineOnly, languageTag)
        onDispose { speech.close() }
    }
    return speech
}
