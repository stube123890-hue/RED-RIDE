package dev.redride

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.*

internal class Dictation(private val ctx:Context,private val result:(String?,String?)->Unit) {
    private var mic:SpeechRecognizer?=null
    val active get()=mic!=null
    fun close(){
        val handle=mic ?: return
        mic=null
        runCatching { handle.cancel() }
        runCatching { handle.destroy() }
    }
    fun start(){
        close()
        try {
            val handle=SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            mic=handle
            handle.setRecognitionListener(object:RecognitionListener {
                override fun onReadyForSpeech(params:Bundle?){}
                override fun onBeginningOfSpeech(){}
                override fun onRmsChanged(rmsdB:Float){}
                override fun onBufferReceived(buffer:ByteArray?){}
                override fun onEndOfSpeech(){}
                override fun onEvent(eventType:Int,params:Bundle?){}
                override fun onPartialResults(partialResults:Bundle?){}
                override fun onError(error:Int) {
                    if(mic!==handle) return
                    close()
                    result(null,when(error){
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
                            "Install an offline speech pack for your phone’s language or type your task."
                        SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Try again or type."
                        else -> "On-device speech unavailable ($error). You can type instead."
                    })
                }
                override fun onResults(results:Bundle?){
                    if(mic!==handle) return
                    val text=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    close()
                    result(text,if(text.isNullOrBlank()) "No speech detected." else null)
                }
            })
            handle.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1))
        } catch(_:Exception){ close(); result(null,"On-device speech unavailable. You can type instead.") }
    }
}
