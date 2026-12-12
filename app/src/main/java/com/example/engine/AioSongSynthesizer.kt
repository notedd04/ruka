package com.example.engine

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Deterministic 44.1 kHz 16-bit PCM musical synthesizer producing playable multi-layer WAV tracks
 * (pad/chords + melody/arpeggio + bassline + kick/snare/hi-hat percussion) completely offline
 * with zero external credit limits or network failures.
 */
object AioSongSynthesizer {

    const val SAMPLE_RATE = 44_100

    data class SongSpec(
        val title: String,
        val prompt: String = "",
        val style: String = "synthwave",
        val bpm: Int = 112,
        val bars: Int = 8,
        val key: String = "Am",
        val seed: Long = title.hashCode().toLong()
    )

    fun synthesizeTrackToFile(spec: SongSpec, outFile: File): File {
        outFile.parentFile?.mkdirs()
        val wavBytes = synthesizeTrackWav(spec)
        FileOutputStream(outFile).use { it.write(wavBytes) }
        return outFile
    }

    fun synthesizeTrackWav(spec: SongSpec): ByteArray {
        val styleLower = spec.style.lowercase().trim()
        val bpm = spec.bpm.coerceIn(68, 172)
        val bars = spec.bars.coerceIn(4, 16)
        val beatsPerBar = 4
        val secondsPerBeat = 60.0 / bpm.toDouble()
        val totalBeats = bars * beatsPerBar
        val totalSeconds = totalBeats * secondsPerBeat
        val totalSamples = (totalSeconds * SAMPLE_RATE).toInt().coerceIn(SAMPLE_RATE * 4, SAMPLE_RATE * 60)

        val mix = DoubleArray(totalSamples)
        val rng = Random(spec.seed xor spec.title.hashCode().toLong() xor styleLower.hashCode().toLong())
        val (rootMidi, isMinor) = parseKey(spec.key)
        val scaleIntervals = if (isMinor) intArrayOf(0, 2, 3, 5, 7, 8, 10) else intArrayOf(0, 2, 4, 5, 7, 9, 11)
        val progressionDegrees = when {
            "cinematic" in styleLower || "epic" in styleLower -> intArrayOf(0, 5, 3, 4)
            "lofi" in styleLower || "chill" in styleLower || "ambient" in styleLower -> intArrayOf(1, 4, 0, 5)
            "pop" in styleLower -> intArrayOf(0, 4, 5, 3)
            else -> intArrayOf(0, 5, 2, 4)
        }

        val barDuration = beatsPerBar * secondsPerBeat
        val samplesPerBeat = (secondsPerBeat * SAMPLE_RATE).toInt().coerceAtLeast(1)

        // 1. Warm Chord Pads (1 chord per bar, smooth attack/release)
        val padLevel = if ("ambient" in styleLower) 0.34 else 0.24
        for (bar in 0 until bars) {
            val deg = progressionDegrees[bar % progressionDegrees.size]
            val chordRoot = rootMidi - 12 + scaleIntervals[deg % scaleIntervals.size]
            val third = chordRoot + if (isMinorChordDegree(deg, isMinor)) 3 else 4
            val fifth = chordRoot + 7
            val seventh = chordRoot + if (isMinor) 10 else 11
            val notes = if ("lofi" in styleLower || "ambient" in styleLower) {
                intArrayOf(chordRoot, third, fifth, seventh)
            } else {
                intArrayOf(chordRoot, third, fifth)
            }
            val startSec = bar * barDuration
            val startIdx = (startSec * SAMPLE_RATE).toInt()
            val lenSamples = (barDuration * SAMPLE_RATE).toInt()
            for (n in notes) {
                addWarmPadNote(mix, startIdx, lenSamples, midiToFreq(n), padLevel / notes.size, styleLower)
            }
        }

        // 2. Sub / Synth Bassline (root + octave groove on beat subdivisions)
        val bassStepSubdiv = if ("lofi" in styleLower || "ambient" in styleLower) 1 else 2 // quarter vs eighth
        val totalBassSteps = totalBeats * bassStepSubdiv
        val bassStepSamples = samplesPerBeat / bassStepSubdiv
        for (step in 0 until totalBassSteps) {
            val bar = (step / (beatsPerBar * bassStepSubdiv))
            val deg = progressionDegrees[bar % progressionDegrees.size]
            val baseMidi = rootMidi - 24 + scaleIntervals[deg % scaleIntervals.size]
            val stepInBar = step % (beatsPerBar * bassStepSubdiv)
            val noteMidi = if (bassStepSubdiv == 2 && stepInBar % 2 == 1) baseMidi + 12 else baseMidi
            if ("ambient" in styleLower && stepInBar != 0 && stepInBar != 2) continue
            addBassPluck(
                mix = mix,
                startIdx = step * bassStepSamples,
                lenSamples = (bassStepSamples * 0.85).toInt(),
                freq = midiToFreq(noteMidi),
                gain = if ("ambient" in styleLower) 0.24 else 0.30
            )
        }

        // 3. Lead Melody & Arpeggio Motif (repeatable A/B phrasing across bars)
        val motif = IntArray(8) { idx ->
            if (idx % 2 == 0 || rng.nextFloat() < 0.72f) rng.nextInt(0, scaleIntervals.size) else -1
        }
        val leadSubdiv = 2 // 8th notes
        val leadStepSamples = samplesPerBeat / leadSubdiv
        for (bar in 0 until bars) {
            val deg = progressionDegrees[bar % progressionDegrees.size]
            for (slot in 0 until beatsPerBar * leadSubdiv) {
                val scaleDeg = motif[slot % motif.size]
                if (scaleDeg < 0) continue
                val octaveShift = if (bar % 4 == 3 && slot >= 4) 12 else 0
                val midi = rootMidi + scaleIntervals[(deg + scaleDeg) % scaleIntervals.size] + octaveShift
                val globalStep = bar * beatsPerBar * leadSubdiv + slot
                addBellLeadNote(
                    mix = mix,
                    startIdx = globalStep * leadStepSamples,
                    lenSamples = (leadStepSamples * 1.45).toInt(),
                    freq = midiToFreq(midi),
                    gain = if ("ambient" in styleLower) 0.22 else 0.26,
                    style = styleLower
                )
            }
        }

        // 4. Drum Groove (skip heavy drums in pure ambient)
        val includeDrums = "ambient" !in styleLower
        if (includeDrums) {
            val stepsPerBeat = 2 // 8th-note grid
            val stepSamples = samplesPerBeat / stepsPerBeat
            for (bar in 0 until bars) {
                for (step in 0 until beatsPerBar * stepsPerBeat) {
                    val startIdx = (bar * beatsPerBar * stepsPerBeat + step) * stepSamples
                    // Kick on 0, 3 (syncopated) or 4
                    if (step == 0 || step == 4 || ("electronic" in styleLower && step == 6)) {
                        addKick(mix, startIdx, gain = 0.48)
                    }
                    // Snare/clap on beats 2 & 4 (step 2 & 6)
                    if (step == 2 || step == 6) {
                        addSnare(mix, startIdx, rng, gain = if ("lofi" in styleLower) 0.24 else 0.32)
                    }
                    // Closed hi-hat on 8th notes
                    if (step % 2 == 1 || "pop" in styleLower || "synthwave" in styleLower) {
                        addHiHat(mix, startIdx, rng, gain = if (step % 2 == 1) 0.11 else 0.07)
                    }
                }
            }
        }

        // 5. Simple lush feedback delay / reverb tail (~180ms + 290ms)
        val delay1 = (SAMPLE_RATE * 0.185).toInt()
        val delay2 = (SAMPLE_RATE * 0.295).toInt()
        for (i in mix.indices) {
            val d1 = if (i >= delay1) mix[i - delay1] * 0.20 else 0.0
            val d2 = if (i >= delay2) mix[i - delay2] * 0.12 else 0.0
            mix[i] = tanh((mix[i] + d1 + d2) * 1.15)
        }

        // 6. Peak normalize & smooth fade-in / fade-out
        val fadeSamples = min(totalSamples / 10, SAMPLE_RATE / 2)
        for (i in 0 until fadeSamples) {
            val env = i.toDouble() / fadeSamples.toDouble()
            mix[i] *= env
            mix[totalSamples - 1 - i] *= env
        }
        var peak = 0.0
        for (v in mix) peak = max(peak, abs(v))
        val normScale = if (peak > 1e-6) (28_000.0 / peak) else 1.0

        val pcm = ByteArray(totalSamples * 2)
        for (i in 0 until totalSamples) {
            val s = (mix[i] * normScale).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i * 2] = (s and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        return wrapMono16Wav(pcm, SAMPLE_RATE)
    }

    private fun addWarmPadNote(
        mix: DoubleArray,
        startIdx: Int,
        lenSamples: Int,
        freq: Double,
        gain: Double,
        style: String
    ) {
        val attack = max(1, (lenSamples * 0.18).toInt())
        val release = max(1, (lenSamples * 0.28).toInt())
        val endIdx = min(mix.size, startIdx + lenSamples)
        val detune = if ("synthwave" in style || "cinematic" in style) 1.0045 else 1.002
        for (i in startIdx until endIdx) {
            val local = i - startIdx
            val env = when {
                local < attack -> local.toDouble() / attack
                local > lenSamples - release -> max(0.0, (lenSamples - local).toDouble() / release)
                else -> 1.0
            }
            val t = i.toDouble() / SAMPLE_RATE
            val osc1 = sin(2.0 * PI * freq * t)
            val osc2 = sin(2.0 * PI * freq * detune * t) * 0.65
            val harmonic = sin(2.0 * PI * freq * 2.0 * t) * 0.18
            mix[i] += (osc1 + osc2 + harmonic) * 0.5 * env * gain
        }
    }

    private fun addBassPluck(
        mix: DoubleArray,
        startIdx: Int,
        lenSamples: Int,
        freq: Double,
        gain: Double
    ) {
        val attack = (SAMPLE_RATE * 0.008).toInt().coerceAtLeast(1)
        val endIdx = min(mix.size, startIdx + lenSamples)
        for (i in startIdx until endIdx) {
            val local = i - startIdx
            val t = local.toDouble() / SAMPLE_RATE
            val env = if (local < attack) local.toDouble() / attack else exp(-t * 4.5)
            val phase = 2.0 * PI * freq * (i.toDouble() / SAMPLE_RATE)
            val sample = sin(phase) * 0.78 + sin(phase * 2.0) * 0.22
            mix[i] += sample * env * gain
        }
    }

    private fun addBellLeadNote(
        mix: DoubleArray,
        startIdx: Int,
        lenSamples: Int,
        freq: Double,
        gain: Double,
        style: String
    ) {
        val attack = (SAMPLE_RATE * 0.012).toInt().coerceAtLeast(1)
        val endIdx = min(mix.size, startIdx + lenSamples)
        val decayRate = if ("lofi" in style || "ambient" in style) 3.4 else 5.2
        for (i in startIdx until endIdx) {
            val local = i - startIdx
            val t = local.toDouble() / SAMPLE_RATE
            val env = (if (local < attack) local.toDouble() / attack else 1.0) * exp(-t * decayRate)
            val absT = i.toDouble() / SAMPLE_RATE
            val fundamental = sin(2.0 * PI * freq * absT)
            val second = sin(2.0 * PI * freq * 2.0 * absT) * 0.30
            val third = sin(2.0 * PI * freq * 3.0 * absT) * 0.10
            mix[i] += (fundamental + second + third) * env * gain
        }
    }

    private fun addKick(mix: DoubleArray, startIdx: Int, gain: Double) {
        val len = (SAMPLE_RATE * 0.22).toInt()
        val endIdx = min(mix.size, startIdx + len)
        var phase = 0.0
        for (i in startIdx until endIdx) {
            val t = (i - startIdx).toDouble() / SAMPLE_RATE
            val freq = 48.0 + 115.0 * exp(-t * 28.0)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-t * 14.0)
            mix[i] += sin(phase) * env * gain
        }
    }

    private fun addSnare(mix: DoubleArray, startIdx: Int, rng: Random, gain: Double) {
        val len = (SAMPLE_RATE * 0.16).toInt()
        val endIdx = min(mix.size, startIdx + len)
        var lp = 0.0
        for (i in startIdx until endIdx) {
            val t = (i - startIdx).toDouble() / SAMPLE_RATE
            val body = sin(2.0 * PI * 185.0 * t) * exp(-t * 22.0) * 0.45
            val white = rng.nextDouble(-1.0, 1.0)
            lp = lp * 0.55 + white * 0.45
            val snap = lp * exp(-t * 18.0) * 0.75
            mix[i] += (body + snap) * gain
        }
    }

    private fun addHiHat(mix: DoubleArray, startIdx: Int, rng: Random, gain: Double) {
        val len = (SAMPLE_RATE * 0.055).toInt()
        val endIdx = min(mix.size, startIdx + len)
        var prev = 0.0
        for (i in startIdx until endIdx) {
            val t = (i - startIdx).toDouble() / SAMPLE_RATE
            val white = rng.nextDouble(-1.0, 1.0)
            val hp = white - prev * 0.85
            prev = white
            mix[i] += hp * exp(-t * 58.0) * gain
        }
    }

    private fun parseKey(raw: String): Pair<Int, Boolean> {
        val clean = raw.trim()
        val minor = clean.endsWith("m", ignoreCase = true) || clean.contains("minor", ignoreCase = true)
        val notePart = clean.lowercase()
            .removeSuffix("minor")
            .removeSuffix("major")
            .removeSuffix("m")
            .trim()
        val offset = when {
            notePart.startsWith("c#") || notePart.startsWith("db") -> 1
            notePart.startsWith("c") -> 0
            notePart.startsWith("d#") || notePart.startsWith("eb") -> 3
            notePart.startsWith("d") -> 2
            notePart.startsWith("e") -> 4
            notePart.startsWith("f#") || notePart.startsWith("gb") -> 6
            notePart.startsWith("f") -> 5
            notePart.startsWith("g#") || notePart.startsWith("ab") -> 8
            notePart.startsWith("g") -> 7
            notePart.startsWith("a#") || notePart.startsWith("bb") -> 10
            notePart.startsWith("a") -> 9
            notePart.startsWith("b") -> 11
            else -> 9 // Am default
        }
        return (60 + offset) to minor
    }

    private fun isMinorChordDegree(deg: Int, isMinorScale: Boolean): Boolean =
        if (isMinorScale) deg in setOf(0, 1, 3, 4) else deg in setOf(1, 2, 5, 6)

    private fun midiToFreq(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun wrapMono16Wav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size + 36)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(1.toShort())
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2.toShort())
            putShort(16.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()
        return header + pcm
    }
}
