package dev.mokogram.whisper

import android.content.Context
import dev.mokogram.MokoPrefs
import org.json.JSONObject
import org.thunderdog.challegram.tool.UI
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-threaded background runner for local whisper.cpp transcription
 * with a warm model context cache and persistent transcript disk cache.
 */
object MokoWhisperEngine {

  private const val CACHE_FILE_NAME = "transcript_cache.json"
  private const val MAX_CACHE_ENTRIES = 500

  private val executor = Executors.newSingleThreadExecutor { r ->
    Thread(r, "moko-whisper-infer").apply {
      priority = Thread.NORM_PRIORITY - 1
      isDaemon = true
    }
  }

  private val contextLock = Any()
  @Volatile private var loadedModelPath: String? = null
  @Volatile private var loadedContextPtr: Long = 0L

  private val cacheLoaded = AtomicBoolean(false)
  private val transcriptCache = ConcurrentHashMap<String, String>()

  private fun cacheKey(chatId: Long, messageId: Long): String = "$chatId:$messageId"

  fun isModelLoaded(path: String): Boolean {
    return loadedContextPtr != 0L && loadedModelPath == path
  }

  fun unloadModel() {
    executor.execute {
      synchronized(contextLock) {
        if (loadedContextPtr != 0L) {
          MokoWhisperNative.freeContext(loadedContextPtr)
          loadedContextPtr = 0L
          loadedModelPath = null
        }
      }
    }
  }

  private fun ensureCacheLoaded(context: Context) {
    if (!cacheLoaded.compareAndSet(false, true)) return
    try {
      val file = File(MokoWhisperModelManager.getModelsDir(context), CACHE_FILE_NAME)
      if (!file.exists()) return
      val json = JSONObject(file.readText())
      val keys = json.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = json.optString(k, "")
        if (v.isNotEmpty()) {
          transcriptCache[k] = v
        }
      }
    } catch (_: Throwable) {
      // Ignore corrupt cache file
    }
  }

  fun getCachedTranscript(context: Context, chatId: Long, messageId: Long): String? {
    ensureCacheLoaded(context)
    return transcriptCache[cacheKey(chatId, messageId)]
  }

  fun saveCachedTranscript(context: Context, chatId: Long, messageId: Long, text: String) {
    ensureCacheLoaded(context)
    val k = cacheKey(chatId, messageId)
    transcriptCache[k] = text
    if (transcriptCache.size > MAX_CACHE_ENTRIES) {
      val iter = transcriptCache.keys.iterator()
      var toRemove = transcriptCache.size - MAX_CACHE_ENTRIES
      while (toRemove > 0 && iter.hasNext()) {
        iter.next()
        iter.remove()
        toRemove--
      }
    }
    try {
      val obj = JSONObject()
      for ((key, value) in transcriptCache) {
        obj.put(key, value)
      }
      val file = File(MokoWhisperModelManager.getModelsDir(context), CACHE_FILE_NAME)
      file.writeText(obj.toString())
    } catch (_: Throwable) {
      // Ignore disk cache write errors
    }
  }

  fun clearCache(context: Context) {
    transcriptCache.clear()
    try {
      val file = File(MokoWhisperModelManager.getModelsDir(context), CACHE_FILE_NAME)
      if (file.exists()) file.delete()
    } catch (_: Throwable) {
    }
  }

  fun transcribeAsync(
    context: Context,
    chatId: Long,
    messageId: Long,
    audioFilePath: String,
    onPartial: (String) -> Unit,
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit
  ) {
    val appContext = context.applicationContext
    if (!MokoWhisperNative.isSupported()) {
      UI.post { onError("Local Whisper is not supported on this device") }
      return
    }
    val model = MokoWhisperModelManager.getActiveDownloadedModel(appContext)
    if (model == null) {
      UI.post { onError("No Whisper model downloaded. Download one in Mokogram Settings.") }
      return
    }
    val modelFile = MokoWhisperModelManager.getModelFile(appContext, model)
    val language = MokoPrefs.getWhisperLanguage(appContext)

    executor.execute {
      try {
        val pcm16k = MokoAudioDecoder.decodeToPcm16k(audioFilePath)
        if (pcm16k.isEmpty()) {
          UI.post { onSuccess("") }
          return@execute
        }

        val ctxPtr = synchronized(contextLock) {
          if (loadedContextPtr == 0L || loadedModelPath != modelFile.absolutePath) {
            if (loadedContextPtr != 0L) {
              MokoWhisperNative.freeContext(loadedContextPtr)
              loadedContextPtr = 0L
              loadedModelPath = null
            }
            val ptr = MokoWhisperNative.initContext(modelFile.absolutePath)
            if (ptr != 0L) {
              loadedContextPtr = ptr
              loadedModelPath = modelFile.absolutePath
            }
          }
          loadedContextPtr
        }

        if (ctxPtr == 0L) {
          UI.post { onError("Failed to load Whisper model (${model.name})") }
          return@execute
        }

        val cores = Runtime.getRuntime().availableProcessors()
        val nThreads = (cores / 2).coerceIn(2, 6)

        val callback = object : MokoWhisperNative.Callback {
          override fun onPartialResult(partialText: String) {
            UI.post { onPartial(partialText) }
          }

          override fun isCancelled(): Boolean = false
        }

        val result = MokoWhisperNative.transcribe(ctxPtr, pcm16k, nThreads, language, callback)
        if (result == null) {
          UI.post { onError("Local transcription failed") }
        } else {
          if (result.isNotEmpty()) {
            saveCachedTranscript(appContext, chatId, messageId, result)
          }
          UI.post { onSuccess(result) }
        }
      } catch (t: Throwable) {
        val msg = t.message ?: "Local transcription failed"
        UI.post { onError(msg) }
      }
    }
  }
}
