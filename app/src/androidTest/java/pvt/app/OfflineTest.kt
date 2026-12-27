package pvt.app

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class OfflineTest {
    @Test fun importAndInfer(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val models=Models(context)
        val root=context.filesDir
        val input=File(root,"test.zip")
        assertTrue("Stage PVT-tiny.zip with scripts/device.sh",input.isFile)
        models.install(Uri.fromFile(input)){}
        assertTrue(runCatching{models.install(Uri.fromFile(File(root,"en.pcm"))) {}}.isFailure)
        Piper.root=models.root
        repeat(2) {
            Native.run(0,models.root.path)
            try {
                for(code in listOf("en","pl")){
                    val bytes=File(root,"$code.pcm").readBytes()
                    val pcm=ShortArray(bytes.size/2){ ((bytes[2*it].toInt() and 255) or (bytes[2*it+1].toInt() shl 8)).toShort() }
                    val clips=mutableListOf<Clip>()
                    val segmenter=Segmenter({0f}){clips.add(it)}
                    Detector(context.assets).use { detector ->
                        for(i in 0 until pcm.size+64000 step 320) {
                            val frame=ShortArray(320){pcm.getOrElse(i+it){0}}
                            segmenter.frame(frame,detector.speech(frame))
                        }
                    }
                    assertEquals(1,clips.size)
                    val start=System.nanoTime()
                    val result=Native.run(1,"auto",clips.single().pcm).split('\n',limit=4)
                    assertEquals(code,result.first())
                    val recognized=System.nanoTime()
                    val out=Native.run(2,code+result.last()).lowercase()
                    assertTrue(if(code=="pl") "station" in out else "stacja" in out)
                    assertFalse("▁" in out)
                    val translated=System.nanoTime()
                    val audio=Piper.render(if(code=="pl") "en" else "pl",out.substringAfter("\n"))
                    val generated=System.nanoTime()
                    android.util.Log.i("PvtTiming","$code ASR ${(recognized-start)/1000000} MT ${(translated-recognized)/1000000} TTS ${(generated-translated)/1000000} ms")
                    assertTrue(audio.samples.size>audio.sampleRate/2)
                    assertTrue(audio.samples.any{ kotlin.math.abs(it)>.02f })
                }
                assertEquals("", Native.run(1,"auto",ShortArray(32000)))
            } finally { Native.run(3) }
        }
    }
}
