import com.example.karaokestudio.data.Voice
import com.example.karaokestudio.data.VoiceSynth
import com.example.karaokestudio.domain.pitch.PitchDetector
import com.example.karaokestudio.domain.pitch.PitchFilter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin

private const val RATE = 16_000

private class Row(val within50: Double, val within100: Double, val octave: Double, val missed: Double, val median: Double)

private fun analyse(signal: ShortArray, hz: Double, skipSeconds: Double): Row {
    val filter = PitchFilter(RATE)
    val size = PitchDetector.frameSizeFor(RATE)
    val hop = RATE / 10
    val errors = ArrayList<Double>()
    var frames = 0
    var near = 0
    var close = 0
    var octave = 0
    var missed = 0
    var start = size
    while (start + size <= signal.size) {
        val warm = signal.copyOfRange(maxOf(0, start - size * 2), start - size)
        val padded = warm + signal.copyOfRange(start - size, start)
        filter.process(padded, padded.size)
        val detected = PitchDetector.detect(padded.copyOfRange(warm.size, padded.size), RATE)
        val centre = (start - size / 2).toDouble() / RATE
        start += hop
        if (centre < skipSeconds) continue
        frames++
        if (detected <= 0f) {
            missed++
            continue
        }
        val cents = 1_200.0 * ln(detected / hz) / ln(2.0)
        errors.add(abs(cents))
        if (abs(cents) <= 100.0) close++
        if (abs(cents) <= 50.0) near++ else if (abs(abs(cents) - 1_200.0) <= 100.0 || abs(abs(cents) - 700.0) <= 100.0) octave++
    }
    val sorted = errors.sorted()
    return Row(near.toDouble() / frames, close.toDouble() / frames, octave.toDouble() / frames, missed.toDouble() / frames, if (sorted.isEmpty()) 0.0 else sorted[sorted.size / 2])
}

private fun scenario(name: String, notes: List<Double>, skip: Double, make: (Double) -> ShortArray) {
    val rows = notes.map { analyse(make(it), it, skip) }
    fun mean(pick: (Row) -> Double) = rows.map(pick).average()
    println(
        String.format(
            Locale.ROOT,
            "| %s | %d | %.1f %% | %.1f %% | %.1f %% | %.1f %% | %.1f |",
            name, notes.size, mean { it.within50 } * 100, mean { it.within100 } * 100, mean { it.octave } * 100, mean { it.missed } * 100, mean { it.median }
        )
    )
}

fun main() {
    val low = listOf(82.41, 98.0, 110.0, 130.81, 146.83, 164.81, 196.0, 220.0)
    val mid = listOf(220.0, 261.63, 293.66, 329.63, 392.0, 440.0)
    val high = listOf(523.25, 587.33, 659.25, 783.99, 880.0)
    val all = low + mid + high
    println("| Сценарій | Нот | У межах 50 центів | У межах 100 центів | Октавні помилки | Без результату | Медіанна похибка, центів |")
    println("|---|---|---|---|---|---|---|")
    scenario("Голос без вібрато, усі ноти", all, 0.3) { VoiceSynth.render(Voice({ _ -> it }, vibratoCents = 0.0, peak = 5_000.0), 3.0) }
    scenario("Голос із вібрато 35 центів, низький регістр (82-220 Гц)", low, 0.3) { VoiceSynth.render(Voice({ _ -> it }, peak = 5_000.0), 3.0) }
    scenario("Голос із вібрато 35 центів, середній регістр (220-440 Гц)", mid, 0.3) { VoiceSynth.render(Voice({ _ -> it }, peak = 5_000.0), 3.0) }
    scenario("Голос із вібрато 35 центів, високий регістр (523-880 Гц)", high, 0.3) { VoiceSynth.render(Voice({ _ -> it }, peak = 5_000.0), 3.0) }
    scenario("Широке вібрато 70 центів, усі ноти", all, 0.3) { VoiceSynth.render(Voice({ _ -> it }, vibratoCents = 70.0), 3.0) }
    scenario("Слабка основна частота (8 % від норми), вібрато 35", all, 0.3) { VoiceSynth.render(Voice({ _ -> it }, fundamentalGain = 0.08), 3.0) }
    scenario("Тихий придихальний голос (пік 900), вібрато 35", all, 0.3) { VoiceSynth.render(Voice({ _ -> it }, peak = 900.0, breath = 0.12), 3.0) }
    scenario("Голос на тлі акордів, вібрато 35", all, 0.3) { VoiceSynth.render(Voice({ _ -> it }, peak = 9_000.0), 3.0, backing = true) }
    scenario("Білий шум 700 при піку голосу 6000, вібрато 35", all, 0.3) {
        val random = java.util.Random(5)
        val clean = VoiceSynth.render(Voice({ _ -> it }, peak = 6_000.0), 3.0)
        ShortArray(clean.size) { i -> (clean[i] + random.nextGaussian() * 700.0).toInt().coerceIn(-32_768, 32_767).toShort() }
    }
    scenario("Гул 50 і 100 Гц (після 1 с адаптації), вібрато 35", all, 1.0) { hz ->
        val clean = VoiceSynth.render(Voice({ _ -> hz }, peak = 5_000.0), 4.0)
        ShortArray(clean.size) { i -> (clean[i] + 1_800.0 * sin(2 * PI * 50.0 * i / RATE) + 900.0 * sin(2 * PI * 100.0 * i / RATE)).toInt().coerceIn(-32_768, 32_767).toShort() }
    }
    scenario("Зсув нуля мікрофона +4000, вібрато 35", all, 0.3) { hz ->
        val clean = VoiceSynth.render(Voice({ _ -> hz }, peak = 5_000.0), 3.0)
        ShortArray(clean.size) { i -> (clean[i] + 4_000).coerceIn(-32_768, 32_767).toShort() }
    }
    scenario("Обрізання піків (підсилення 3,2), вібрато 35", all, 0.3) { hz ->
        val clean = VoiceSynth.render(Voice({ _ -> hz }, peak = 9_000.0), 3.0)
        ShortArray(clean.size) { i -> (clean[i] * 3.2).toInt().coerceIn(-9_000, 9_000).toShort() }
    }
}
