package pvt.app

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.media.*
import android.media.audiofx.*
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.atomic.AtomicBoolean
import pvt.app.Session as S

class Interpreter : Service() {
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var job: Job? = null
    private val backlog = AtomicInteger()
    private val playback = Channel<Pair<Turn,Long>>(64)
    private val inSpeech = AtomicBoolean()
    private val stopping = AtomicBoolean()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { change ->
            S.interrupted = change != AudioManager.AUDIOFOCUS_GAIN
            if (S.interrupted) Speech.stop()
        }.build()
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        if(intent?.action=="stop") {
            stopping.set(true)
            Speech.stop()
            if(job==null) stopSelf()
            return START_NOT_STICKY
        }
        if(job!=null) return START_NOT_STICKY
        val nm=getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("mic","Interpreter",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getService(this,1,Intent(this,javaClass).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(1,Notification.Builder(this,"mic").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Personal Voice Translate").setContentText("Microphone session · tap to view status")
            .setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).addAction(Notification.Action.Builder(null,"Stop",stop).build()).build())
        val manager=getSystemService(AudioManager::class.java)
        S.recent=emptyList()
        S.latest=null
        S.summaries=emptyList()
        S.running=true
        S.paused=false
        S.warning=""
        S.interrupted=manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        job=scope.launch {
            try {
                S.state="Checking models"
                val models=Models(applicationContext)
                S.profile=models.verify()
                S.state="Loading"
                Native.run(0,models.root.path)
                S.state="Opening mic"
                val queue=Channel<Clip>(40) // reserved space for frames in flight during shutdown
                coroutineScope {
                    launch { capture(queue) }
                    launch {
                        for ((turn,end) in playback) {
                            if (stopping.get()) continue
                            Speech.play(turn,end) {
                                while (!stopping.get() && (inSpeech.get() || S.interrupted || S.paused)) delay(40)
                                !stopping.get()
                            }
                        }
                    }
                    try { interpret(queue,models) } finally { playback.close() }
                }
                S.state="Ready"
            } catch (_: Exception) {
                S.state="Session stopped"
                S.warning="Check model bundle, microphone access and audio devices. Pending speech may be incomplete."
            } finally {
                runCatching { Native.run(3) }
                manager.abandonAudioFocusRequest(focus)
                Piper.unload()
                S.queue=0
                S.capturing=false
                S.partial=""
                S.running=false
                S.holding=false
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun blocked() = S.paused || S.interrupted || (S.mode=="Manual" && !S.holding)

    @SuppressLint("MissingPermission")
    private suspend fun capture(queue: Channel<Clip>) {
        val segmenter=Segmenter({ if(S.mode=="Long" && S.pause==0f) 3f else S.pause }) {
            S.queue=backlog.incrementAndGet()
            check(queue.trySend(it).isSuccess)
            if(backlog.get()>=31) {
                stopping.set(true)
                S.warning="Queue full. Capture stopped. Wait for queued text before restarting."
            }
        }
        var retries=0
        try {
            while(currentCoroutineContext().isActive && !stopping.get()) {
                if(blocked()) { delay(80); continue }
                val record=AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,
                    AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(32000,AudioRecord.getMinBufferSize(16000,16,2)*4))
                val effects=mutableListOf<AudioEffect>()
                try {
                    check(record.state==AudioRecord.STATE_INITIALIZED)
                    val id=record.audioSessionId
                    fun attach(make: () -> AudioEffect?):Boolean = runCatching {
                        val fx=make() ?: return@runCatching false
                        effects.add(fx)
                        fx.enabled=true
                        fx.enabled
                    }.getOrDefault(false)
                    S.effects="AEC ${attach{AcousticEchoCanceler.create(id)}} · NS ${attach{NoiseSuppressor.create(id)}} · AGC ${attach{AutomaticGainControl.create(id)}}"
                    record.startRecording()
                    check(record.recordingState==AudioRecord.RECORDSTATE_RECORDING)
                    coroutineScope {
                        val frames=Channel<ShortArray>(100)
                        val pool=java.util.concurrent.ConcurrentLinkedQueue<ShortArray>()
                        repeat(102) { pool.add(ShortArray(320)) }
                        launch {
                            Detector(assets).use { detector ->
                                var tick=0
                                for(chunk in frames) {
                                    val level=segmenter.frame(chunk,detector.speech(chunk))
                                    inSpeech.set(segmenter.active)
                                    if(++tick%3==0) S.levels=S.levels.drop(1)+level
                                    pool.offer(chunk)
                                }
                            }
                        }
                        var frame=pool.remove()
                        try {
                            var offset=0
                            while(currentCoroutineContext().isActive && !stopping.get() && !blocked()) {
                                val n=record.read(frame,offset,320-offset)
                                check(n>0)
                                offset+=n
                                if(offset<320) continue
                                offset=0
                                retries=0
                                if (!S.capturing && S.state=="Opening mic") S.state="Listening"
                                S.capturing=true
                                if(S.speaking) continue
                                if(!frames.trySend(frame).isSuccess) {
                                    stopping.set(true)
                                    S.warning="Speech detector overloaded. Microphone stopped to preserve queued audio."
                                    frames.send(frame)
                                    break
                                }
                                frame=pool.remove()
                            }
                        } finally { frames.close() }
                    }
                } catch (_: IllegalStateException) {
                    S.warning="Recording interrupted. Some audio may be missing."
                    if(++retries>=3) { stopping.set(true) }
                } finally {
                    S.capturing=false
                    runCatching { record.stop() }
                    effects.forEach { it.release() }
                    record.release()
                    segmenter.finish()
                    inSpeech.set(false)
                }
                if(retries>0) delay(500)
            }
        } finally { queue.close() }
    }

    private suspend fun interpret(queue: Channel<Clip>, models: Models) {
        var hint="auto"
        var pending=""
        var previous=""
        var end=0L
        fun infer(op:Int, text:String, audio:ShortArray?=null):String {
            val threads=if(S.eco || S.hot(this)) 1 else 3
            return try { Native.run(op,text,audio,threads) } catch (_:IllegalStateException) {
                Native.run(0,models.root.path)
                Native.run(op,text,audio,threads)
            }
        }
        suspend fun deliver(lang:String, text:String, uncertain:Boolean, ended:Long) {
            S.state="Translating"
            S.partial=text
            val start=System.nanoTime()
            val output=infer(2,lang+text).split('\n',limit=2)
            S.mt=(System.nanoTime()-start)/1000000
            val turn=Turn(lang,text,output[1].trim(),uncertain || output[0].toFloat() < -1f)
            S.latest=turn
            S.recent=(listOf(turn)+S.recent).take(100)
            S.partial=""
            if(S.save) withContext(Dispatchers.Main) {
                S.history=(listOf(turn)+S.history).take(500)
                S.persist(applicationContext)
            }
            S.total=(System.nanoTime()-ended)/1000000
            S.summaries=(S.summaries+listOf("${S.asr},${S.mt},${S.total},${S.queue},${android.os.Debug.getPss()/1024}")).takeLast(500)
            if(stopping.get() && S.mode!="Silent") S.warning="Stopped. Remaining translations are available as text."
            if(S.mode!="Silent" && !stopping.get() && !playback.trySend(turn to ended).isSuccess) {
                S.warning="Voice queue full. Capture stopped. Check the session text."
                stopping.set(true)
            }
            S.state="Listening"
        }
        var uncertain=false
        while(true) {
            val next=if(pending.isEmpty()) queue.receiveCatching().getOrNull()
                else withTimeoutOrNull(2200){queue.receiveCatching().getOrNull()}
            if(next==null) {
                if(pending.isEmpty()) break
                deliver(previous,pending,uncertain,end)
                pending=""
                continue
            }
            S.queue=backlog.decrementAndGet()
            S.state="Recognizing"
            val start=System.nanoTime()
            val source=if(S.mode=="Listen") {
                if(S.target=="en") "pl" else "en"
            } else if(S.language=="auto") hint else S.language
            val result=infer(1,source,next.pcm)
            S.asr=(System.nanoTime()-start)/1000000
            if(result.isBlank()) {
                S.warning="Unclear speech. Please repeat."
                S.state="Listening"
                continue
            }
            val (lang,languageScore,tokenScore,raw)=result.split('\n',limit=4)
            if(previous!=lang && pending.isNotEmpty()) {
                deliver(previous,pending,uncertain,end)
                pending=""
            }
            if(pending.isEmpty()) uncertain=false
            previous=lang
            hint="?$lang"
            end=next.ended
            uncertain=uncertain || languageScore.toFloat()<.6f || tokenScore.toFloat()<.55f
            pending=(pending+" "+raw.trim()).trim()
            S.partial=pending
            val incomplete=pending.substringAfterLast(' ').lowercase().trimEnd(',','.','…') in
                setOf("and","but","because","the","um","or","to","i","ale","bo","że","lub","więc","czy")
            if((incomplete || next.continued && pending.lastOrNull() !in listOf('.','?','!')) && pending.length<350) continue
            deliver(lang,pending,uncertain,end)
            pending=""
        }
    }
    override fun onDestroy() {
        scope.cancel()
        Speech.stop()
        super.onDestroy()
    }
}
