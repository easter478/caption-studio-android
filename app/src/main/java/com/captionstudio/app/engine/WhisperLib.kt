package com.captionstudio.app.engine

/** Called from native code while whisper.cpp works (0–100). */
fun interface WhisperProgress {
    fun onProgress(percent: Int)
}

/** JNI bridge to whisper.cpp (src/main/cpp/jni.cpp). */
object WhisperLib {
    init {
        System.loadLibrary("captionjni")
    }

    external fun initContext(path: String): Long
    external fun freeContext(ctx: Long)
    external fun abort()
    external fun transcribe(ctx: Long, samples: FloatArray, lang: String, threads: Int, prompt: String?, cb: WhisperProgress?): ByteArray
}
