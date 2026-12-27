package pvt.app

import android.content.Context
import android.os.Bundle
import android.speech.tts.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

object Speech {
    private var tts: TextToSpeech? = null
    private val lock = Mutex()
    var voices by mutableStateOf(listOf<Voice>())
    val selected = mutableStateMapOf<String,String>()
    fun init(c: Context) {
        Piper.root=Models(c).root
        if (tts != null) return
        tts = TextToSpeech(c.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) voices = tts?.voices.orEmpty().filter {
                !it.isNetworkConnectionRequired && it.locale.language in listOf("pl","en") &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }.sortedByDescending { it.quality }
        }
    }
    fun stop() { Piper.stop(); tts?.stop() }
    suspend fun play(t: Turn, ended: Long? = null, ready:suspend ()->Boolean = {true}) = lock.withLock {
        if ((selected[t.to]?:"Piper")=="Piper") {
            try {
                Piper.play(t,ended,ready)
            } catch (_:Exception) {
                Session.warning="Piper playback failed. Check the bundle or select an offline Android voice."
            } finally {
                withContext(NonCancellable){delay(450); Session.speaking=false}
            }
            return@withLock
        }
        if (!ready()) return@withLock
        val engine=tts
        val voice=voices.firstOrNull { it.locale.language==t.to && it.name==selected[t.to] }

        if (engine==null || voice==null || engine.setVoice(voice)!=TextToSpeech.SUCCESS ||
            engine.voice?.isNetworkConnectionRequired != false || engine.voice?.name!=voice.name) {
            Session.warning="Install an offline ${t.to.uppercase()} voice in Android settings and reopen the app."
            return@withLock
        }
        val done=CompletableDeferred<Boolean>()
        val id=UUID.randomUUID().toString()
        engine.setSpeechRate(Session.speed)
        engine.setPitch(Session.pitch)
        val start=System.nanoTime()
        engine.setOnUtteranceProgressListener(object: UtteranceProgressListener(){
            override fun onStart(key:String) {
                if(key!=id) return
                Session.voice=(System.nanoTime()-start)/1000000
                if(ended!=null) Session.total=(System.nanoTime()-ended)/1000000
            }
            override fun onDone(key:String) { if(key==id) done.complete(true) }
            @Deprecated("TTS callback")
            override fun onError(key:String) { if(key==id) done.complete(false) }
            override fun onStop(key:String, interrupted:Boolean) { if(key==id) done.complete(true) }
        })
        Session.speaking=true
        try {
            val params=Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,Session.volume) }
            if(engine.speak(t.target,TextToSpeech.QUEUE_FLUSH,params,id)!=TextToSpeech.SUCCESS ||
                withTimeoutOrNull(90000){done.await()}!=true) Session.warning="Offline playback failed"
        } finally {
            engine.stop()
            withContext(NonCancellable){ delay(450); Session.speaking=false }
        }
    }
}
