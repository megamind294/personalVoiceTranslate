package pvt.app

import kotlin.math.sqrt

data class Clip(val pcm: ShortArray, val continued: Boolean, val ended: Long)

// Exactly 20 ms per frame. A forced boundary never reuses samples from the previous clip.
class Segmenter(private val pause: () -> Float, private val emit: (Clip) -> Unit) {
    private val lead = ShortArray(320 * 18)
    private val block = ShortArray(16000 * 16)
    private var cursor = 0
    private var size = 0
    private var voiced = 0
    private var quiet = 0
    private var floor = 70.0
    private var typical = 15f
    val active get() = size > 0

    fun frame(data: ShortArray, detected: Boolean? = null): Float {
        require(data.size == 320)
        var energy = 0.0
        for (x in data) energy += x.toDouble() * x
        val rms = sqrt(energy / data.size)
        val speech = detected ?: (rms > maxOf(125.0, floor * 2.7))
        if (!active && !speech) {
            floor += .025 * (rms - floor)
            data.copyInto(lead, cursor)
            cursor = (cursor + data.size) % lead.size
        } else {
            if (!active) {
                lead.copyInto(block, 0, cursor)
                lead.copyInto(block, lead.size - cursor, 0, cursor)
                size = lead.size
            }
            data.copyInto(block, size)
            size += data.size
            if (speech) {
                if (quiet in 6..80) typical = .8f * typical + .2f * quiet
                quiet = 0
                voiced++
            } else quiet++
            val delay = pause().let { if (it > 0) (it * 50).toInt() else (43 + 1.6f * typical).toInt().coerceIn(55, 140) }
            when {
                quiet >= delay -> finish()
                size >= block.size || (size >= 160000 && quiet >= 14) -> finish(true)
            }
        }
        return (rms / 4000).toFloat().coerceAtMost(1f)
    }

    fun finish(continued: Boolean = false) {
        if (voiced >= 5) emit(Clip(block.copyOf(size), continued, System.nanoTime()))
        size = 0
        voiced = 0
        quiet = 0
        cursor = 0
        lead.fill(0)
    }
}
