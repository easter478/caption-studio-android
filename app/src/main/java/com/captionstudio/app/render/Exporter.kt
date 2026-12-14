package com.captionstudio.app.render

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.captionstudio.app.data.Project
import com.captionstudio.app.data.VideoPos
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

@UnstableApi
object Exporter {
    /** Draws captions into a transparent frame-sized picture for each video frame. */
    private class CaptionOverlay(private val project: Project, private val renderer: CaptionRenderer, private val w: Int, private val h: Int) : BitmapOverlay() {
        private val a = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        private val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        private var cur = a
        private var lastKey: String? = null

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val t = presentationTimeUs / 1000
            val k = renderer.key(project, t)
            if (k == lastKey) return cur
            // The overlay re-uploads only when it gets a different Bitmap object, so flip between two.
            val next = if (cur === a) b else a
            next.eraseColor(0)
            renderer.draw(Canvas(next), w.toFloat(), h.toFloat(), t, project)
            cur = next
            lastKey = k
            return cur
        }
    }

    /** Burns the captions in. Returns the saved video's content Uri. */
    suspend fun exportVideo(ctx: Context, p: Project, renderer: CaptionRenderer, height: Int, onProgress: (Float) -> Unit): Uri {
        val w = height * 9 / 16 / 2 * 2
        val h = height
        val out = File(ctx.cacheDir, "export-${p.id}.mp4").apply { delete() }
        val effects = mutableListOf<androidx.media3.common.Effect>(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))
        if (Frame.letterboxed(p.videoW, p.videoH) && p.style.videoPos != VideoPos.MIDDLE) {
            val mid = Frame.videoRect(w.toFloat(), h.toFloat(), p.videoW, p.videoH, VideoPos.MIDDLE)
            val mine = Frame.videoRect(w.toFloat(), h.toFloat(), p.videoW, p.videoH, p.style.videoPos)
            val dy = -(mine.top - mid.top) / (h / 2f)
            effects += MatrixTransformation { Matrix().apply { postTranslate(0f, dy) } }
        }
        effects += OverlayEffect(ImmutableList.of<androidx.media3.effect.TextureOverlay>(CaptionOverlay(p, renderer, w, h)))
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(p.videoUri)))
            .setEffects(Effects(emptyList(), effects)).build()

        withContext(Dispatchers.Main) {
            val done = CompletableDeferred<Unit>()
            val tr = Transformer.Builder(ctx)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        done.completeExceptionally(IOException("Export failed: ${exportException.errorCodeName}", exportException))
                    }
                }).build()
            tr.start(item, out.path)
            coroutineScope {
                val poll = launch {
                    val ph = ProgressHolder()
                    while (true) {
                        if (tr.getProgress(ph) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(ph.progress / 100f)
                        delay(250)
                    }
                }
                try { done.await() } catch (e: kotlinx.coroutines.CancellationException) { tr.cancel(); throw e } finally { poll.cancel() }
            }
        }
        onProgress(1f)
        val name = p.name.substringBeforeLast('.').ifBlank { "Video" } + " - captions.mp4"
        val uri = withContext(Dispatchers.IO) { saveToMovies(ctx, out, name) }
        out.delete()
        return uri
    }

    private fun saveToMovies(ctx: Context, file: File, name: String): Uri {
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Caption Studio")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val r = ctx.contentResolver
        val uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: throw IOException("Could not save to Movies.")
        r.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
        r.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        return uri
    }

    /** One .srt per caption language into Download/Caption Studio. Returns the file names. */
    fun exportSrt(ctx: Context, p: Project, label: (String) -> String): List<String> {
        val base = p.name.substringBeforeLast('.').ifBlank { "Video" }
        return p.layers.map { key ->
            val sb = StringBuilder()
            var n = 1
            p.lines.forEach { l ->
                val text = l.layers[key]?.text?.trim().orEmpty()
                if (text.isEmpty()) return@forEach
                sb.append(n++).append('\n').append(ts(l.start)).append(" --> ").append(ts(l.end)).append('\n').append(text).append("\n\n")
            }
            val name = "$base - ${label(key)}.srt"
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/x-subrip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Caption Studio")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IOException("Could not save $name.")
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(sb.toString().toByteArray()) }
            name
        }
    }

    private fun ts(ms: Long): String {
        val h = ms / 3_600_000; val m = ms / 60_000 % 60; val s = ms / 1000 % 60; val x = ms % 1000
        return "%02d:%02d:%02d,%03d".format(h, m, s, x)
    }
}
