package com.freebuff.olhar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/** Short voice command in Portuguese. */
class Voice(ctx: Context) {

    private val appCtx = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var timeout: Runnable? = null

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(appCtx)

    fun micGranted(): Boolean =
        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun listen(onText: (String) -> Unit, onError: (String) -> Unit) {
        main.post {
            release()
            if (!micGranted()) {
                onError("microfone não permitido. Abra o Olhar e toque no passo 4")
                return@post
            }
            if (!SpeechRecognizer.isRecognitionAvailable(appCtx)) {
                onError("o Android não tem reconhecedor de voz. Instale ou ative o app Google")
                return@post
            }
            val r = try {
                SpeechRecognizer.createSpeechRecognizer(appCtx)
            } catch (e: Exception) {
                onError("não consegui abrir o microfone: ${e.message}")
                return@post
            }
            sr = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onError(error: Int) {
                    release()
                    onError(errorName(error))
                }

                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull().orEmpty()
                    release()
                    if (text.isBlank()) onError("não entendi") else onText(text)
                }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appCtx.packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    1500L
                )
            }
            try {
                r.startListening(i)
                val t = Runnable {
                    if (sr === r) {
                        release()
                        onError("não ouvi nada")
                    }
                }
                timeout = t
                main.postDelayed(t, 12000)
            } catch (e: Exception) {
                release()
                onError("falha no microfone: ${e.message}")
            }
        }
    }

    fun release() {
        main.post {
            timeout?.let { main.removeCallbacks(it) }
            timeout = null
            try {
                sr?.cancel()
                sr?.destroy()
            } catch (e: Exception) {
                // ignore
            }
            sr = null
        }
    }

    private fun errorName(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "erro de áudio"
        SpeechRecognizer.ERROR_CLIENT -> "erro do cliente de voz"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "sem permissão de microfone"
        SpeechRecognizer.ERROR_NETWORK -> "sem rede"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "rede lenta"
        SpeechRecognizer.ERROR_NO_MATCH -> "não entendi"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "reconhecedor ocupado. Tente de novo"
        SpeechRecognizer.ERROR_SERVER -> "erro do servidor de voz"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "não ouvi nada"
        else -> "erro $code"
    }
}
