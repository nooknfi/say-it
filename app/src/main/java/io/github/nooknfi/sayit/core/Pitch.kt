package io.github.nooknfi.sayit.core

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Pcm(val samples: FloatArray, val sampleRate: Int)

object Wav {
    /** Reads a 16-bit PCM WAV file, keeping the first channel. Returns null when it isn't one. */
    fun read(input: InputStream): Pcm? {
        val bytes = input.use { it.readBytes() }
        if (bytes.size < 44) return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF") return null
        var pos = 12
        var rate = 0
        var channels = 1
        var bits = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val declared = b.getInt(pos + 4)
            val start = pos + 8
            // Engines that stream to disk may leave the size as 0 or -1.
            val size = if (declared <= 0 || declared > bytes.size - start) bytes.size - start else declared
            if (id == "fmt ") {
                channels = b.getShort(start + 2).toInt().coerceAtLeast(1)
                rate = b.getInt(start + 4)
                bits = b.getShort(start + 14).toInt()
            } else if (id == "data") {
                if (bits != 16 || rate <= 0) return null
                val frames = size / (2 * channels)
                return Pcm(FloatArray(frames) { b.getShort(start + it * 2 * channels) / 32768f }, rate)
            }
            pos = start + size + (size and 1)
        }
        return null
    }
}

object Pitch {
    private const val MIN_HZ = 70
    private const val MAX_HZ = 350

    /**
     * The low end (20th percentile) of a voice's pitch in Hz, or null when there is too little voiced
     * sound to tell. Lively male voices can average as high as calm female ones, but they still drop
     * lower, so this separates the two much better than the average does.
     */
    fun low(pcm: Pcm): Double? {
        // Decimate to about 8 kHz: plenty for pitch, and much faster.
        val step = (pcm.sampleRate / 8000).coerceAtLeast(1)
        val x = FloatArray(pcm.samples.size / step) { i ->
            var sum = 0f
            for (k in 0 until step) sum += pcm.samples[i * step + k]
            sum / step
        }
        val rate = pcm.sampleRate / step
        val minLag = rate / MAX_HZ
        val maxLag = rate / MIN_HZ
        val window = rate / 25
        val found = ArrayList<Double>()
        var start = 0
        while (start + window + maxLag < x.size) {
            frame(x, start, window, minLag, maxLag)?.let { found += rate.toDouble() / it }
            start += window
        }
        if (found.size < 5) return null
        found.sort()
        return found[found.size / 5]
    }

    private fun frame(x: FloatArray, start: Int, window: Int, minLag: Int, maxLag: Int): Int? {
        var e0 = 0.0
        for (i in 0 until window) e0 += x[start + i] * x[start + i]
        if (e0 / window < 1e-4) return null
        val corr = DoubleArray(maxLag + 1)
        var best = 0.0
        for (lag in minLag..maxLag) {
            var c = 0.0
            var e1 = 0.0
            for (i in 0 until window) {
                val b = x[start + lag + i]
                c += x[start + i] * b
                e1 += b * b
            }
            corr[lag] = if (e1 > 0) c / Math.sqrt(e0 * e1) else 0.0
            if (corr[lag] > best) best = corr[lag]
        }
        if (best < 0.6) return null
        // The first strong peak is the real pitch; later ones are its multiples.
        for (lag in minLag + 1 until maxLag) {
            if (corr[lag] >= 0.88 * best && corr[lag] >= corr[lag - 1] && corr[lag] >= corr[lag + 1]) return lag
        }
        return null
    }
}
