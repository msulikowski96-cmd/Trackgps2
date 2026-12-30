package com.example.data.navigation

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Polski głos nawigacji z telefonu (bez internetu i bez opłat); na czas komunikatu ścisza muzykę. */
class NavigationVoice(context: Context) {
    enum class Status { STARTING, READY, NO_POLISH }

    private val prefs = context.getSharedPreferences("navigation", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    /** Android 7 nie zna tego sposobu, tam głos po prostu gra razem z muzyką. */
    private val focus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build() else null

    private val _status = MutableStateFlow(Status.STARTING)
    val status: StateFlow<Status> = _status.asStateFlow()
    private val _muted = MutableStateFlow(prefs.getBoolean(MUTED, false))
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    /** Komunikat, który przyszedł, zanim głos się uruchomił. */
    private var pending: String? = null
    @Volatile private var number = 0
    private var started = false
    private var engine: TextToSpeech? = null

    init {
        engine = TextToSpeech(context) { result -> onReady(result) }
        // Silnik może odpowiedzieć jeszcze w konstruktorze, zanim pole zostanie ustawione
        if (started) prepare()
    }

    private fun onReady(result: Int) {
        if (result != TextToSpeech.SUCCESS) {
            _status.value = Status.NO_POLISH
            return
        }
        started = true
        if (engine != null) prepare()
    }

    private fun prepare() {
        val tts = engine ?: return
        if (tts.setLanguage(Locale("pl", "PL")) < TextToSpeech.LANG_AVAILABLE) {
            _status.value = Status.NO_POLISH
            return
        }
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = finished(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = finished(id)
            override fun onStop(id: String?, interrupted: Boolean) = finished(id)
        })
        _status.value = Status.READY
        pending?.let { pending = null; say(it) }
    }

    fun say(text: String) {
        if (_muted.value) return
        when (_status.value) {
            Status.STARTING -> pending = text
            Status.NO_POLISH -> Unit
            Status.READY -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focus?.let(audio::requestAudioFocus)
                engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "${++number}")
            }
        }
    }

    fun setMuted(mute: Boolean) {
        _muted.value = mute
        prefs.edit().putBoolean(MUTED, mute).apply()
        if (mute) {
            pending = null
            engine?.stop()
        }
    }

    fun release() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        giveSoundBack()
    }

    /** Przerwany komunikat nie oddaje dźwięku, gdy zaraz po nim zaczął się nowy. */
    private fun finished(id: String?) {
        if (id == "$number") giveSoundBack()
    }

    private fun giveSoundBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focus?.let(audio::abandonAudioFocusRequest)
    }

    private companion object {
        const val MUTED = "muted"
    }
}
