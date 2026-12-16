package io.github.Is.Dirbas

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

private const val OFFLINE_VOICE_MESSAGE =
    "Английская озвучка недоступна. Установите офлайн-голос английского языка в настройках синтеза речи Android и начните тренировку заново."

internal class EnglishSpeech {
    var ready by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var engine: TextToSpeech? = null
    private val main = Handler(Looper.getMainLooper())
    private var disposed = false
    private var request = 0L

    fun initialize(context: android.content.Context, offlineOnly: Boolean, languageTag: String) {
        engine = TextToSpeech(context) { status ->
            main.post {
                if (disposed) return@post
                val speech = engine
                if (status != TextToSpeech.SUCCESS || speech == null) {
                    error = if (offlineOnly) OFFLINE_VOICE_MESSAGE else "Озвучка для этого языка недоступна."
                    return@post
                }

                val englishAvailable = if (offlineOnly) {
                    val voice = speech.voices.orEmpty()
                        .filter { it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                        .sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale == Locale.US }
                            .thenByDescending { it.quality }
                            .thenBy { it.name })
                        .firstOrNull()
                    voice != null && speech.setVoice(voice) == TextToSpeech.SUCCESS
                } else {
                    speech.setLanguage(Locale.forLanguageTag(languageTag)) >= TextToSpeech.LANG_AVAILABLE
                }
                if (!englishAvailable) {
                    error = if (offlineOnly) OFFLINE_VOICE_MESSAGE else "Озвучка для этого языка недоступна."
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
        error = "Не удалось озвучить слово. Попробуйте ещё раз или проверьте настройки синтеза речи Android."
    }

    fun close() {
        disposed = true
        engine?.stop()
        engine?.shutdown()
    }
}

@Composable
internal fun rememberEnglishSpeech(offlineOnly: Boolean, languageTag: String): EnglishSpeech {
    val context = LocalContext.current.applicationContext
    val speech = remember(context, offlineOnly, languageTag) { EnglishSpeech() }
    DisposableEffect(speech) {
        speech.initialize(context, offlineOnly, languageTag)
        onDispose { speech.close() }
    }
    return speech
}
