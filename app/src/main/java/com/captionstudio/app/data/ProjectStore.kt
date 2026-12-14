package com.captionstudio.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import org.json.JSONObject
import java.io.File

/** Projects live in files/projects/<id>/project.json, with a thumb.jpg next to it. */
class ProjectStore(private val ctx: Context) {
    private val root = File(ctx.filesDir, "projects").apply { mkdirs() }

    private fun dir(id: String) = File(root, id).apply { mkdirs() }

    fun list(): List<Project> = root.listFiles().orEmpty().mapNotNull { d ->
        runCatching { Project.fromJson(JSONObject(File(d, "project.json").readText())) }.getOrNull()
    }.sortedByDescending { it.updated }

    fun save(p: Project) {
        val f = File(dir(p.id), "project.json")
        val tmp = File(f.parentFile, "project.json.tmp")
        tmp.writeText(p.toJson().toString())
        tmp.renameTo(f)
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    fun thumbFile(id: String) = File(dir(id), "thumb.jpg")

    fun thumb(id: String): Bitmap? = thumbFile(id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    fun makeThumb(id: String, uri: Uri) {
        runCatching {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, uri)
            val b = r.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 240)
            r.release()
            b?.let { bm -> thumbFile(id).outputStream().use { bm.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
        }
    }
}

/** Facts about a picked video. */
data class VideoInfo(val name: String, val durationMs: Long, val width: Int, val height: Int)

fun readVideoInfo(ctx: Context, uri: Uri): VideoInfo {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1080
    var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1920
    val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
    r.release()
    if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
    var name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { uri.scheme == "file" } ?: "Video"
    if (uri.scheme != "file") runCatching {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) name = c.getString(0) ?: name
        }
    }
    return VideoInfo(name, dur, w, h)
}
