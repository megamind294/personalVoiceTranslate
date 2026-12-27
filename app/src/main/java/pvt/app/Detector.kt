package pvt.app

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.*

/** Adapt 20 ms recorder frames to Silero's recurrent 512-sample windows. */
class Detector(assets:AssetManager): AutoCloseable {
    private val vad=Vad(assets,VadModelConfig(
        sileroVadModelConfig=SileroVadModelConfig(model="silero.onnx")))
    private val samples=FloatArray(512)
    private var filled=0
    private var probability=0f
    fun speech(frame:ShortArray):Boolean {
        for(x in frame){
            samples[filled++]=x/32768f
            if(filled==512){
                probability=vad.compute(samples)
                filled=0
            }
        }
        return probability>=.35f
    }
    override fun close() { vad.release() }
}
