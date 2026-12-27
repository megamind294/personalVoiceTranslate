package pvt.app

import android.media.*
import com.k2fsa.sherpa.onnx.*
import kotlinx.coroutines.*
import java.io.File

// Retain only the most recently used voice. All synthesis runs under Speech's mutex.
object Piper {
    var audioManager:AudioManager?=null
    lateinit var root: File
    private var loaded=""
    private var model:OfflineTts?=null
    @Volatile private var canceled=false

    @Synchronized fun unload() {
        model?.release()
        loaded=""
        model=null
    }
    fun stop() { canceled=true }

    @Synchronized fun render(code:String,text:String):GeneratedAudio {
        if(loaded!=code) {
            unload()
            val vits=OfflineTtsVitsModelConfig(model="$root/$code/voice.onnx",
                tokens="$root/$code/tokens.txt",dataDir="$root/espeak-ng-data")
            val config=OfflineTtsConfig(model=OfflineTtsModelConfig(vits=vits,numThreads=2))
            model=OfflineTts(null,config)
            loaded=code
        }
        return requireNotNull(model).generate(text,0,Session.speed)
    }

    suspend fun play(t:Turn,ended:Long?,ready:suspend ()->Boolean)=withContext(Dispatchers.IO) {
        canceled=false
        val start=System.nanoTime()
        val audio=render(t.to,t.target)
        Session.generation=(System.nanoTime()-start)/1000000
        if(canceled || !ready()) return@withContext
        Session.speaking=true
        check(audio.samples.isNotEmpty())
        val rate=audio.sampleRate
        val track=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(rate,AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_FLOAT)))
            .build()
        try {
            if(Session.mode=="Headphones") {
                val manager=audioManager ?: error("No audio manager")
                val device=manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                    it.type in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,AudioDeviceInfo.TYPE_USB_HEADSET,26)
                } ?: error("Connect headphones")
                check(track.setPreferredDevice(device))
            }
            track.setVolume(Session.volume)
            if(Session.pitch!=1f) runCatching { track.playbackParams=PlaybackParams().setSpeed(1f).setPitch(Session.pitch) }
            track.play()
            var index=0
            while(index<audio.samples.size && !canceled) {
                currentCoroutineContext().ensureActive()
                val written=track.write(audio.samples,index,minOf(2048,audio.samples.size-index),AudioTrack.WRITE_BLOCKING)
                check(written>0)
                if(index==0) {
                    Session.voice=(System.nanoTime()-start)/1000000
                    if(ended!=null) Session.total=(System.nanoTime()-ended)/1000000
                }
                index+=written
            }
            withTimeout(4000) { while(!canceled && track.playbackHeadPosition<index) delay(25) }
        } finally { track.release() }
    }
}
