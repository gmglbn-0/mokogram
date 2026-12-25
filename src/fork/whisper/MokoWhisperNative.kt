package dev.mokogram.whisper

import android.os.Build

/**
 * Low-level JNI bridge to `libmoko_whisper.so` (whisper.cpp).
 * Gracefully degrades on unsupported / legacy (API < 21) devices.
 */
object MokoWhisperNative {

  interface Callback {
    fun onPartialResult(partialText: String)
    fun isCancelled(): Boolean
  }

  private val loaded: Boolean by lazy {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      false
    } else {
      try {
        System.loadLibrary("moko_whisper")
        true
      } catch (_: Throwable) {
        false
      }
    }
  }

  @JvmStatic
  fun isSupported(): Boolean = loaded

  @JvmStatic
  fun initContext(modelPath: String): Long {
    if (!loaded) return 0L
    return try {
      nativeInitContext(modelPath)
    } catch (_: Throwable) {
      0L
    }
  }

  @JvmStatic
  fun freeContext(contextPtr: Long) {
    if (!loaded || contextPtr == 0L) return
    try {
      nativeFreeContext(contextPtr)
    } catch (_: Throwable) {
      // Ignore native teardown failures
    }
  }

  @JvmStatic
  fun transcribe(
    contextPtr: Long,
    pcm16k: FloatArray,
    nThreads: Int,
    language: String,
    callback: Callback?
  ): String? {
    if (!loaded || contextPtr == 0L) return null
    return try {
      nativeTranscribe(contextPtr, pcm16k, nThreads, language, callback)
    } catch (_: Throwable) {
      null
    }
  }

  private external fun nativeInitContext(modelPath: String): Long
  private external fun nativeFreeContext(contextPtr: Long)
  private external fun nativeTranscribe(
    contextPtr: Long,
    pcm16k: FloatArray,
    nThreads: Int,
    language: String,
    callback: Callback?
  ): String?
}
