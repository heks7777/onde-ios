import com.metrolist.shared.ui.theme.BubbleCloud
import com.metrolist.shared.equalizer.AudioSpectrumMeter
import com.metrolist.shared.ui.theme.OrbitPulse
import kotlin.math.PI
import kotlin.math.sin

fun main() {
    AudioSpectrumMeter.addConsumer()
    try {
        for (rate in listOf(44100, 48000)) {
            for (period in listOf(9, 15)) {
                AudioSpectrumMeter.reset()
                val pulse = OrbitPulse()
                val hits = mutableListOf<Int>()
                val cloud = BubbleCloud()
                var sprays = 0
                fun frame(hz: Int): FloatArray {
                    val samples = ShortArray(2048) { (22000 * sin(2 * PI * hz * it / rate)).toInt().toShort() }
                    AudioSpectrumMeter.accept(samples, samples.size, 1, rate)
                    return pulse.sample(AudioSpectrumMeter.levels())
                }
                check(frame(0).all { it == 0f })
                var last = 0f
                repeat(5 * period) { n ->
                    val result = frame(if (n % period == 0) 63 else 0)
                    if (result[5] > last) hits.add(n)
                    repeat(3) { sub ->
                        cloud.step(2048f / rate / 3, if (sub == 0) result[7] else 0f, result[0])
                        check(cloud.wave in 0f..1f)
                        check(cloud.layers.size == 42)
                        check(cloud.layers.zipWithNext().all { (a,b) -> a.z <= b.z })
                        check(cloud.layers.all { it.x.isFinite() && it.y.isFinite() && it.radius >= 0f })
                        if (sub == 0 && result[7] > .18f) check(cloud.wave == 0f)
                        if (cloud.drops.any { it.spray > 0f && it.spray < 1f }) sprays++
                    }
                    last = result[5]
                }
                println("rate=$rate period=$period hits=$hits")
                check(hits == List(5) { it * period })
                check(cloud.bursts == 5 && sprays > 0)
                repeat(100) { cloud.step(.016f, 0f, 0f) }
                check(cloud.wave == 1f && cloud.bass < .001f)
                check(cloud.drops.all { it.radius >= .013f && it.spray == 1f })
                check(cloud.bursts == 5)
                println("bursts=${cloud.bursts}, all bubbles reformed")
                repeat(60) { frame(0) }
                check(frame(0)[6] < .01f)
                val high = frame(8000)
                check(high[4] > .2f && high[0] < .01f)
            }
        }
    } finally {
        AudioSpectrumMeter.removeConsumer()
    }
    check(!AudioSpectrumMeter.hasConsumers.value)
}
