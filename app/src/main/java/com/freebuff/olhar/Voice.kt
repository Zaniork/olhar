package com.freebuff.olhar

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Short voice command in Portuguese. */
class Voice(private val ctx: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null

    fun listen(onText: (String) -> Unit, onError: (String) -> Unit) {
        main.post {
            release()
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                onError("Reconhecimento de voz indisponível")
                return@post
            }
            val r = SpeechRecognizer.createSpeechRecognizer(ctx)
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
                    if (text.isBlank()) onError("Não entendi") else onText(text)
                }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                r.startListening(i)
            } catch (e: Exception) {
                release()
                onError("Falha no microfone: ${e.message}")
            }
        }
    }

    fun release() {
        main.post {
            try {
                sr?.stopListening()
                sr?.destroy()
            } catch (e: Exception) {
                // ignore
            }
            sr = null
        }
    }

    private fun errorName(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "erro de áudio"
        SpeechRecognizer.ERROR_CLIENT -> "erro do cliente"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "sem permissão de microfone"
        SpeechRecognizer.ERROR_NETWORK -> "sem rede"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "rede lenta"
        SpeechRecognizer.ERROR_NO_MATCH -> "não entendi"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "reconhecedor ocupado"
        SpeechRecognizer.ERROR_SERVER -> "erro do servidor de voz"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "não ouvi nada"
        else -> "erro $code"
    }
}
