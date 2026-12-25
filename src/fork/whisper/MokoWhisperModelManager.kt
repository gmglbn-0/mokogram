package dev.mokogram.whisper

import android.content.Context
import dev.mokogram.MokoPrefs
import org.json.JSONArray
import org.json.JSONObject
import org.thunderdog.challegram.tool.UI
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages built-in and user-supplied (HuggingFace / direct URL) Whisper GGML models.
 */
object MokoWhisperModelManager {

  data class ModelEntry(
    val id: String,
    val name: String,
    val fileName: String,
    val url: String,
    val approxSizeLabel: String,
    val isCustom: Boolean
  )

  data class DownloadProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long
  ) {
    val percent: Int
      get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else -1
  }

  interface Listener {
    fun onModelsChanged()
  }

  private const val HF_BASE = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"
  private const val MODELS_DIR_NAME = "moko_whisper"

  val BUILTIN_MODELS: List<ModelEntry> = listOf(
    ModelEntry(
      id = "tiny-q5_1",
      name = "Whisper Tiny (q5_1)",
      fileName = "ggml-tiny-q5_1.bin",
      url = "${HF_BASE}ggml-tiny-q5_1.bin",
      approxSizeLabel = "~31 MB · Fastest",
      isCustom = false
    ),
    ModelEntry(
      id = "base-q5_1",
      name = "Whisper Base (q5_1)",
      fileName = "ggml-base-q5_1.bin",
      url = "${HF_BASE}ggml-base-q5_1.bin",
      approxSizeLabel = "~57 MB · Balanced",
      isCustom = false
    ),
    ModelEntry(
      id = "small-q5_1",
      name = "Whisper Small (q5_1)",
      fileName = "ggml-small-q5_1.bin",
      url = "${HF_BASE}ggml-small-q5_1.bin",
      approxSizeLabel = "~190 MB · Recommended",
      isCustom = false
    ),
    ModelEntry(
      id = "large-v3-turbo-q5_0",
      name = "Whisper Large v3 Turbo (q5_0)",
      fileName = "ggml-large-v3-turbo-q5_0.bin",
      url = "${HF_BASE}ggml-large-v3-turbo-q5_0.bin",
      approxSizeLabel = "~574 MB · Best quality",
      isCustom = false
    )
  )

  private val downloadExecutor = Executors.newSingleThreadExecutor { r ->
    Thread(r, "moko-whisper-dl").apply { isDaemon = true }
  }
  private val activeDownloads = ConcurrentHashMap<String, DownloadProgress>()
  private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
  private val listeners = CopyOnWriteArraySet<Listener>()

  fun addListener(listener: Listener) {
    listeners.add(listener)
  }

  fun removeListener(listener: Listener) {
    listeners.remove(listener)
  }

  private fun notifyChanged() {
    UI.post {
      for (l in listeners) {
        l.onModelsChanged()
      }
    }
  }

  fun getModelsDir(context: Context): File {
    val dir = File(context.filesDir, MODELS_DIR_NAME)
    if (!dir.exists()) {
      dir.mkdirs()
    }
    return dir
  }

  fun getModelFile(context: Context, model: ModelEntry): File {
    return File(getModelsDir(context), model.fileName)
  }

  fun isDownloaded(context: Context, model: ModelEntry): Boolean {
    val f = getModelFile(context, model)
    return f.exists() && f.length() > 1024L * 1024L
  }

  fun getAllModels(context: Context): List<ModelEntry> {
    return BUILTIN_MODELS + loadCustomModels(context)
  }

  fun findModelById(context: Context, id: String?): ModelEntry? {
    if (id.isNullOrEmpty()) return null
    return getAllModels(context).firstOrNull { it.id == id }
  }

  /**
   * Returns the active downloaded model, or falls back to any downloaded model.
   */
  fun getActiveDownloadedModel(context: Context): ModelEntry? {
    val activeId = MokoPrefs.getWhisperModelId(context)
    val selected = findModelById(context, activeId)
    if (selected != null && isDownloaded(context, selected)) {
      return selected
    }
    return getAllModels(context).firstOrNull { isDownloaded(context, it) }
  }

  fun hasAnyDownloadedModel(context: Context): Boolean {
    return getActiveDownloadedModel(context) != null
  }

  fun getDownloadProgress(modelId: String): DownloadProgress? = activeDownloads[modelId]

  fun isDownloading(modelId: String): Boolean = activeDownloads.containsKey(modelId)

  /**
   * Normalizes a user-pasted HuggingFace URL or shorthand into a direct download URL.
   *
   * Supported inputs:
   * - Direct URL: https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-medium-q5_0.bin
   * - HuggingFace blob URL: https://huggingface.co/owner/repo/blob/main/file.bin -> /resolve/
   * - Shorthand: owner/repo/file.bin -> https://huggingface.co/owner/repo/resolve/main/file.bin
   */
  fun normalizeModelUrl(rawInput: String): String? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null

    val urlStr = when {
      trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true) -> {
        trimmed.replaceFirst("/blob/", "/resolve/")
      }
      trimmed.startsWith("huggingface.co/", ignoreCase = true) -> {
        "https://${trimmed.replaceFirst("/blob/", "/resolve/")}"
      }
      trimmed.count { it == '/' } >= 2 && !trimmed.contains(" ") -> {
        val parts = trimmed.split("/")
        val owner = parts[0]
        val repo = parts[1]
        val rest = parts.drop(2).joinToString("/")
        if (rest.startsWith("resolve/") || rest.startsWith("blob/")) {
          "https://huggingface.co/$owner/$repo/${rest.replaceFirst("blob/", "resolve/")}"
        } else {
          "https://huggingface.co/$owner/$repo/resolve/main/$rest"
        }
      }
      else -> return null
    }

    return try {
      val parsed = URL(urlStr)
      if (parsed.protocol != "https" && parsed.protocol != "http") null else urlStr
    } catch (_: Throwable) {
      null
    }
  }

  fun addCustomModel(context: Context, rawUrl: String, customName: String?): ModelEntry? {
    val normalizedUrl = normalizeModelUrl(rawUrl) ?: return null
    val pathSegment = try {
      URL(normalizedUrl).path.substringAfterLast('/').substringBefore('?')
    } catch (_: Throwable) {
      ""
    }
    val safeBase = pathSegment.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty {
      "custom_${System.currentTimeMillis()}.bin"
    }
    val fileName = if (safeBase.endsWith(".bin", ignoreCase = true) || safeBase.endsWith(".gguf", ignoreCase = true)) {
      safeBase
    } else {
      "$safeBase.bin"
    }

    val id = "custom_${System.currentTimeMillis()}"
    val displayName = customName?.trim()?.takeIf { it.isNotEmpty() }
      ?: fileName.removeSuffix(".bin").removeSuffix(".gguf")

    val entry = ModelEntry(
      id = id,
      name = displayName,
      fileName = fileName,
      url = normalizedUrl,
      approxSizeLabel = "Custom URL",
      isCustom = true
    )

    val list = loadCustomModels(context).toMutableList()
    list.add(entry)
    saveCustomModels(context, list)
    notifyChanged()
    return entry
  }

  fun deleteModel(context: Context, model: ModelEntry, removeCustomEntry: Boolean) {
    cancelDownload(model.id)
    val file = getModelFile(context, model)
    if (MokoWhisperEngine.isModelLoaded(file.absolutePath)) {
      MokoWhisperEngine.unloadModel()
    }
    if (file.exists()) {
      file.delete()
    }
    val partFile = File(file.parentFile, "${file.name}.part")
    if (partFile.exists()) {
      partFile.delete()
    }
    if (removeCustomEntry && model.isCustom) {
      val updated = loadCustomModels(context).filterNot { it.id == model.id }
      saveCustomModels(context, updated)
    }
    if (MokoPrefs.getWhisperModelId(context) == model.id) {
      val fallback = getAllModels(context).firstOrNull { it.id != model.id && isDownloaded(context, it) }
      MokoPrefs.setWhisperModelId(context, fallback?.id ?: "")
    }
    notifyChanged()
  }

  fun cancelDownload(modelId: String) {
    cancelFlags[modelId]?.set(true)
  }

  fun downloadModel(
    context: Context,
    model: ModelEntry,
    onDone: ((Boolean, String?) -> Unit)? = null
  ) {
    if (isDownloading(model.id)) return
    val cancelFlag = AtomicBoolean(false)
    cancelFlags[model.id] = cancelFlag
    activeDownloads[model.id] = DownloadProgress(model.id, 0L, -1L)
    notifyChanged()

    val appContext = context.applicationContext
    downloadExecutor.execute {
      val targetFile = getModelFile(appContext, model)
      val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
      var conn: HttpURLConnection? = null
      try {
        conn = openConnectionFollowingRedirects(model.url, 6)
        val responseCode = conn.responseCode
        if (responseCode !in 200..299) {
          throw IllegalStateException("HTTP $responseCode")
        }
        val totalBytes = conn.contentLengthLong
        var downloaded = 0L
        var lastNotifyMs = 0L

        conn.inputStream.use { input ->
          FileOutputStream(partFile).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              if (cancelFlag.get()) {
                throw InterruptedException("Cancelled")
              }
              val read = input.read(buf)
              if (read <= 0) break
              output.write(buf, 0, read)
              downloaded += read
              val now = System.currentTimeMillis()
              if (now - lastNotifyMs >= 250L) {
                lastNotifyMs = now
                activeDownloads[model.id] = DownloadProgress(model.id, downloaded, totalBytes)
                notifyChanged()
              }
            }
            output.flush()
          }
        }

        if (cancelFlag.get()) {
          partFile.delete()
          throw InterruptedException("Cancelled")
        }

        if (targetFile.exists()) {
          targetFile.delete()
        }
        if (!partFile.renameTo(targetFile)) {
          partFile.copyTo(targetFile, overwrite = true)
          partFile.delete()
        }

        // Automatically select the newly downloaded model if none is active yet.
        val currentActive = getActiveDownloadedModel(appContext)
        if (currentActive == null || MokoPrefs.getWhisperModelId(appContext).isEmpty()) {
          MokoPrefs.setWhisperModelId(appContext, model.id)
        }

        activeDownloads.remove(model.id)
        cancelFlags.remove(model.id)
        notifyChanged()
        onDone?.let { cb -> UI.post { cb(true, null) } }
      } catch (t: Throwable) {
        partFile.delete()
        activeDownloads.remove(model.id)
        cancelFlags.remove(model.id)
        notifyChanged()
        val errMsg = if (t is InterruptedException) null else (t.message ?: "Download failed")
        onDone?.let { cb -> UI.post { cb(false, errMsg) } }
      } finally {
        try {
          conn?.disconnect()
        } catch (_: Throwable) {
        }
      }
    }
  }

  private fun openConnectionFollowingRedirects(startUrl: String, maxRedirects: Int): HttpURLConnection {
    var currentUrl = startUrl
    var redirects = 0
    while (true) {
      val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 20_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "Mokogram/1.0 (Android)")
      }
      val code = conn.responseCode
      if (code in 300..399) {
        val location = conn.getHeaderField("Location")
        conn.disconnect()
        if (location.isNullOrEmpty() || redirects >= maxRedirects) {
          throw IllegalStateException("Too many redirects (HTTP $code)")
        }
        currentUrl = URL(URL(currentUrl), location).toString()
        redirects++
      } else {
        return conn
      }
    }
  }

  private fun loadCustomModels(context: Context): List<ModelEntry> {
    val raw = MokoPrefs.getWhisperCustomModelsJson(context)
    if (raw.isEmpty()) return emptyList()
    return try {
      val arr = JSONArray(raw)
      val out = ArrayList<ModelEntry>(arr.length())
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        val name = obj.optString("name")
        val fileName = obj.optString("fileName")
        val url = obj.optString("url")
        if (id.isNotEmpty() && fileName.isNotEmpty() && url.isNotEmpty()) {
          out.add(ModelEntry(id, name.ifEmpty { fileName }, fileName, url, "Custom URL", true))
        }
      }
      out
    } catch (_: Throwable) {
      emptyList()
    }
  }

  private fun saveCustomModels(context: Context, models: List<ModelEntry>) {
    val arr = JSONArray()
    for (m in models) {
      val obj = JSONObject()
      obj.put("id", m.id)
      obj.put("name", m.name)
      obj.put("fileName", m.fileName)
      obj.put("url", m.url)
      arr.put(obj)
    }
    MokoPrefs.setWhisperCustomModelsJson(context, arr.toString())
  }

  fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return ""
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
  }
}
