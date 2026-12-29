package io.github.nooknfi.sayit.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The offline speech model that recognises which language is being spoken and who is
 * speaking (Whisper base, Silero VAD and 3D-Speaker CAM++). */
class SpeechPack(context: Context) {
    private data class Part(val name: String, val size: Long, val sha256: String)

    private val dir = File(context.filesDir, "speech-pack-v1")
    private val parts = listOf(
        Part("base-encoder.int8.onnx", 29_120_534, "0b8fb1304b6109976038efff5ace81720e00386f3ff6b54ee8c75291ca0a1e11"),
        Part("base-decoder.int8.onnx", 130_672_026, "9759d217388a01b3a4c7c15533201067b48ae819c4daafc8624e64b9409dc02d"),
        Part("base-tokens.txt", 816_730, "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
        Part("silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
        Part("speaker.onnx", 28_281_165, "53cab20ba8f2eb2f6e2d89ecc18e88ef3222169b61b4419cbc13666744a4574b"),
    )

    val encoder get() = File(dir, parts[0].name).path
    val decoder get() = File(dir, parts[1].name).path
    val tokens get() = File(dir, parts[2].name).path
    val vad get() = File(dir, parts[3].name).path
    val speaker get() = File(dir, parts[4].name).path
    val installed get() = parts.all { File(dir, it.name).length() == it.size }

    fun delete() { dir.deleteRecursively() }

    /** Downloads what is missing, picking up where an interrupted download stopped. */
    suspend fun download(progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val total = parts.sumOf { it.size }.toFloat()
        var before = 0L
        for (p in parts) {
            val target = File(dir, p.name)
            if (target.length() != p.size) {
                val partial = File(dir, p.name + ".part")
                if (partial.length() > p.size) partial.delete()
                if (partial.length() < p.size) {
                    val c = URL("$BASE/${p.name}").openConnection() as HttpURLConnection
                    c.connectTimeout = 20_000
                    c.readTimeout = 30_000
                    val have = partial.length()
                    if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                    try {
                        val code = c.responseCode
                        if (code != 200 && code != 206) throw IOException("The download server answered $code.")
                        var done = if (code == 206) have else 0L
                        c.inputStream.use { input ->
                            FileOutputStream(partial, code == 206).use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    progress((before + done) / total)
                                }
                            }
                        }
                    } finally {
                        c.disconnect()
                    }
                }
                if (partial.length() < p.size) throw IOException("The download was cut short. Try again to continue it.")
                if (sha256(partial) != p.sha256) {
                    partial.delete()
                    throw IOException("The download was damaged. Please try again.")
                }
                if (!partial.renameTo(target)) throw IOException("Couldn't save the download.")
            }
            before += p.size
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val BASE = "https://github.com/nooknfi/say-it/releases/download/speech-pack-v1"
    }
}
