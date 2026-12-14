package com.captionstudio.app.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Speech models (whisper.cpp ggml files from Hugging Face), downloaded once into the app. */
enum class SpeechModel(val file: String, val title: String, val sub: String, val sizeMb: Int) {
    FAST("ggml-base-q5_1.bin", "Fast", "Quick. Fine for clear English.", 57),
    BALANCED("ggml-small-q5_1.bin", "Balanced", "Good for most videos.", 181),
    BEST("ggml-large-v3-turbo-q5_0.bin", "Best", "Most accurate for Hindi, Tamil and mixed speech.", 547);

    val url get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$file"
}

object ModelStore {
    fun dir(ctx: Context) = File(ctx.filesDir, "models").apply { mkdirs() }
    /** The app's own copy; a copy in the app's external files/models folder also counts (handy for testing). */
    fun file(ctx: Context, m: SpeechModel): File {
        val own = File(dir(ctx), m.file)
        if (own.exists()) return own
        val ext = ctx.getExternalFilesDir("models")?.let { File(it, m.file) }
        return if (ext != null && ext.exists()) ext else own
    }
    fun has(ctx: Context, m: SpeechModel) = file(ctx, m).let { it.exists() && it.length() > 1_000_000 }
    fun delete(ctx: Context, m: SpeechModel) = file(ctx, m).delete()

    /** Downloads with resume; reports 0..1. */
    suspend fun download(ctx: Context, m: SpeechModel, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val dst = File(dir(ctx), m.file)
        val part = File(dst.path + ".part")
        var url = URL(m.url)
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            if (part.exists() && part.length() > 0) conn.setRequestProperty("Range", "bytes=${part.length()}-")
            val code = conn.responseCode
            if (code in 300..399 && redirects < 8) {
                url = URL(url, conn.getHeaderField("Location")); conn.disconnect(); redirects++; continue
            }
            if (code !in 200..299) throw IOException("Download failed (HTTP $code). Check the internet connection and try again.")
            break
        }
        val resumed = conn.responseCode == 206
        if (!resumed) part.delete()
        val already = if (resumed) part.length() else 0L
        val total = already + conn.contentLengthLong.coerceAtLeast(0)
        conn.inputStream.use { inp ->
            java.io.FileOutputStream(part, resumed).use { out ->
                val buf = ByteArray(1 shl 16)
                var got = already
                var lastReport = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    got += n
                    if (total > 0 && got - lastReport > 512 * 1024) { lastReport = got; onProgress(got.toFloat() / total) }
                }
            }
        }
        conn.disconnect()
        if (!part.renameTo(dst)) throw IOException("Could not save the model.")
        onProgress(1f)
    }
}
