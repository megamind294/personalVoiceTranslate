package pvt.app

import org.junit.Assert.*
import org.junit.Test

class SegmenterTest {
    private val clips=mutableListOf<Clip>()
    private var pause=0f
    private val detector=Segmenter({pause}){clips.add(it)}
    private val quiet=ShortArray(320)
    private val voiced=ShortArray(320){if(it%2==0) 800 else -800}
    private fun feed(frames:Int, speech:Boolean) = repeat(frames){detector.frame(if(speech) voiced else quiet)}

    @Test fun hesitationAndPreRoll(){
        feed(20,false); feed(12,true); feed(48,false); feed(20,true)
        assertTrue(clips.isEmpty())
        feed(160,false)
        assertEquals(1,clips.size)
        assertEquals(18*320,clips.single().pcm.indexOfFirst{it!=0.toShort()})
        assertEquals(32*320,clips.single().pcm.count{it!=0.toShort()})
    }
    @Test fun longPauseSplitsTurns(){
        pause=.5f
        repeat(2){feed(10,true);feed(25,false)}
        assertEquals(2,clips.size)
    }
    @Test fun nonSpeech(){
        feed(500,false);feed(2,true);feed(200,false)
        assertTrue(clips.isEmpty())
    }
    @Test fun fiveMinutesNoOverlap(){
        feed(15000,true); detector.finish()
        assertTrue(clips.size>15)
        assertTrue(clips.all{it.pcm.size<=256000})
        assertEquals(15000*320,clips.sumOf{it.pcm.count{sample->sample!=0.toShort()}})
    }
    @Test fun maximumPause(){
        pause=5f
        feed(10,true);feed(249,false);assertTrue(clips.isEmpty())
        feed(1,false);assertEquals(1,clips.size)
    }

    @Test fun twoHoursOfFrameAccounting(){
        var count=0
        val continuous=Segmenter({.5f}){clip->
            assertEquals(320*50,clip.pcm.count{it!=0.toShort()})
            count++
        }
        repeat(3600){
            repeat(50){continuous.frame(voiced,true)}
            repeat(50){continuous.frame(quiet,false)}
        }
        assertEquals(3600,count)
    }
}
