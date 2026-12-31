package dev.mokogram

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import org.thunderdog.challegram.BuildConfig
import org.thunderdog.challegram.Log
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.telegram.TdlibManager
import org.thunderdog.challegram.unsorted.Settings
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Handles Mokogram settings backup/restore via:
 * 1. Telegram Cloud Storage API (WebApp custom requests scoped to [MokoConfig.CLOUD_BACKUP_BOT])
 * 2. Local JSON export / import
 */
object MokoBackupManager {
  private const val TAG = "MokoBackupManager"
  private const val FORMAT_ID = "mokogram-settings"
  private const val FORMAT_VERSION = 1

  private const val KEY_PREFIX = "moko_"
  private const val KEY_META = "moko_meta"
  private const val KEY_DATA_PREFIX = "moko_data_"

  // Telegram Cloud Storage limits values to 4096 bytes; stay comfortably under that.
  private const val MAX_CHUNK_UTF8_BYTES = 3600
  private const val AUTO_SYNC_DEBOUNCE_MS = 4000L

  private val mainHandler = Handler(Looper.getMainLooper())
  private val botUserIdCache = ConcurrentHashMap<Int, Long>()
  private val suppressAutoSync = AtomicBoolean(false)

  @Volatile
  private var autoSyncRegistered = false

  // Strong reference required because SharedPreferences keeps listeners weakly.
  private var prefChangeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
  private var pendingAutoSyncRunnable: Runnable? = null

  data class CloudBackupMeta(
    val version: Int,
    val updatedAt: Long,
    val chunks: Int,
    val appVersion: String
  )

  data class RestoreResult(
    val appliedCount: Int,
    val exportedAt: Long
  )

  @JvmStatic
  fun ensureAutoSyncListener(context: Context) {
    if (autoSyncRegistered) return
    synchronized(this) {
      if (autoSyncRegistered) return
      val appContext = context.applicationContext
      val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (suppressAutoSync.get()) return@OnSharedPreferenceChangeListener
        if (key == null || key.startsWith(MokoPrefs.CLOUD_SYNC_KEY_PREFIX)) {
          return@OnSharedPreferenceChangeListener
        }
        if (MokoPrefs.isCloudSyncEnabled(appContext)) {
          scheduleAutoSync(appContext)
        }
      }
      prefChangeListener = listener
      MokoPrefs.prefs(appContext).registerOnSharedPreferenceChangeListener(listener)
      autoSyncRegistered = true
    }
  }

  @JvmStatic
  fun scheduleAutoSync(context: Context) {
    val appContext = context.applicationContext
    mainHandler.post {
      pendingAutoSyncRunnable?.let { mainHandler.removeCallbacks(it) }
      val runnable = Runnable {
        pendingAutoSyncRunnable = null
        if (!MokoPrefs.isCloudSyncEnabled(appContext)) return@Runnable
        val tdlib = try {
          TdlibManager.instance().current()
        } catch (_: Throwable) {
          null
        } ?: return@Runnable
        syncToCloud(appContext, tdlib) { _, err ->
          if (err != null) {
            Log.w("$TAG: auto-sync failed: $err")
          }
        }
      }
      pendingAutoSyncRunnable = runnable
      mainHandler.postDelayed(runnable, AUTO_SYNC_DEBOUNCE_MS)
    }
  }

  @JvmStatic
  fun exportToJson(context: Context): String {
    val appContext = context.applicationContext
    val allPrefs = MokoPrefs.prefs(appContext).all
    val prefsObj = JSONObject()

    for ((key, value) in allPrefs) {
      if (key.startsWith(MokoPrefs.CLOUD_SYNC_KEY_PREFIX) || value == null) continue
      val entry = JSONObject()
      when (value) {
        is Boolean -> {
          entry.put("type", "boolean")
          entry.put("value", value)
        }
        is Int -> {
          entry.put("type", "int")
          entry.put("value", value)
        }
        is Long -> {
          entry.put("type", "long")
          entry.put("value", value)
        }
        is Float -> {
          entry.put("type", "float")
          entry.put("value", value.toDouble())
        }
        is String -> {
          entry.put("type", "string")
          entry.put("value", value)
        }
        is Set<*> -> {
          val arr = JSONArray()
          value.filterIsInstance<String>().sorted().forEach { arr.put(it) }
          entry.put("type", "string_set")
          entry.put("value", arr)
        }
        else -> continue
      }
      prefsObj.put(key, entry)
    }

    val root = JSONObject()
    root.put("format", FORMAT_ID)
    root.put("version", FORMAT_VERSION)
    root.put("exportedAt", System.currentTimeMillis())
    root.put("appVersion", BuildConfig.VERSION_NAME)
    root.put("hidePhoneNumber", Settings.instance().needHidePhoneNumber())
    root.put("prefs", prefsObj)
    return root.toString(2)
  }

  @JvmStatic
  fun importFromJson(context: Context, rawJson: String): Result<RestoreResult> {
    return try {
      val root = JSONObject(rawJson)
      val format = root.optString("format", "")
      if (format != FORMAT_ID) {
        return Result.failure(IllegalArgumentException("Not a valid Mokogram settings backup"))
      }
      val prefsObj = root.optJSONObject("prefs")
        ?: return Result.failure(IllegalArgumentException("Backup file is missing settings payload"))

      val appContext = context.applicationContext
      val cloudSyncEnabled = MokoPrefs.isCloudSyncEnabled(appContext)
      val lastBackupAt = MokoPrefs.getCloudSyncLastBackupAt(appContext)

      suppressAutoSync.set(true)
      var count = 0
      try {
        val editor = MokoPrefs.prefs(appContext).edit()
        editor.clear()
        editor.putBoolean("cloud_sync_enabled", cloudSyncEnabled)
        editor.putLong("cloud_sync_last_backup_at", lastBackupAt)

        val keys = prefsObj.keys()
        while (keys.hasNext()) {
          val key = keys.next()
          if (key.startsWith(MokoPrefs.CLOUD_SYNC_KEY_PREFIX)) continue
          val entry = prefsObj.optJSONObject(key) ?: continue
          when (entry.optString("type")) {
            "boolean" -> {
              editor.putBoolean(key, entry.optBoolean("value"))
              count++
            }
            "int" -> {
              editor.putInt(key, entry.optInt("value"))
              count++
            }
            "long" -> {
              editor.putLong(key, entry.optLong("value"))
              count++
            }
            "float" -> {
              editor.putFloat(key, entry.optDouble("value").toFloat())
              count++
            }
            "string" -> {
              editor.putString(key, entry.optString("value"))
              count++
            }
            "string_set" -> {
              val arr = entry.optJSONArray("value")
              val set = LinkedHashSet<String>()
              if (arr != null) {
                for (i in 0 until arr.length()) {
                  set.add(arr.optString(i))
                }
              }
              editor.putStringSet(key, set)
              count++
            }
          }
        }
        editor.apply()

        if (root.has("hidePhoneNumber")) {
          Settings.instance().setHidePhoneNumber(root.optBoolean("hidePhoneNumber"))
        }
        MokoPrefs.notifySettingsApplied(appContext)
      } finally {
        suppressAutoSync.set(false)
      }

      Result.success(RestoreResult(count, root.optLong("exportedAt", 0L)))
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }

  fun fetchCloudMeta(
    tdlib: Tdlib,
    callback: (CloudBackupMeta?, String?) -> Unit
  ) {
    resolveBotUserId(tdlib) { botUserId, error ->
      if (error != null || botUserId == null) {
        callback(null, error ?: "Unable to resolve @${MokoConfig.CLOUD_BACKUP_BOT}")
        return@resolveBotUserId
      }
      val params = JSONObject().put("keys", JSONArray().put(KEY_META)).toString()
      tdlib.send(TdApi.SendWebAppCustomRequest(botUserId, "getStorageValues", params)) { res, err ->
        if (err != null) {
          callback(null, TD.toErrorString(err))
          return@send
        }
        val raw = res?.result.orEmpty()
        if (raw.isBlank()) {
          callback(null, null)
          return@send
        }
        try {
          val map = JSONObject(raw)
          val metaStr = map.optString(KEY_META, "")
          if (metaStr.isBlank()) {
            callback(null, null)
          } else {
            callback(parseMeta(metaStr), null)
          }
        } catch (t: Throwable) {
          callback(null, t.message ?: "Failed to parse cloud metadata")
        }
      }
    }
  }

  fun syncToCloud(
    context: Context,
    tdlib: Tdlib,
    callback: (Long?, String?) -> Unit
  ) {
    val appContext = context.applicationContext
    val payload = exportToJson(appContext)
    val chunks = splitUtf8Chunks(payload, MAX_CHUNK_UTF8_BYTES)
    val now = System.currentTimeMillis()

    resolveBotUserId(tdlib) { botUserId, error ->
      if (error != null || botUserId == null) {
        callback(null, error ?: "Unable to resolve @${MokoConfig.CLOUD_BACKUP_BOT}")
        return@resolveBotUserId
      }

      // First read existing keys so we can clean up any stale extra chunks after saving.
      getStorageKeys(tdlib, botUserId) { existingKeys, _ ->
        val writes = mutableListOf<Pair<String, String>>()
        chunks.forEachIndexed { idx, chunk ->
          writes.add("$KEY_DATA_PREFIX$idx" to chunk)
        }
        val metaJson = JSONObject()
          .put("version", FORMAT_VERSION)
          .put("updatedAt", now)
          .put("chunks", chunks.size)
          .put("appVersion", BuildConfig.VERSION_NAME)
          .toString()
        writes.add(KEY_META to metaJson)

        saveValuesSequentially(tdlib, botUserId, writes, 0) { saveErr ->
          if (saveErr != null) {
            callback(null, saveErr)
            return@saveValuesSequentially
          }
          MokoPrefs.setCloudSyncLastBackupAt(appContext, now)

          // Clean up any leftover old chunk keys (e.g. if backup shrank from 3 chunks to 1).
          val keepKeys = writes.map { it.first }.toSet()
          val staleKeys = existingKeys.filter { it.startsWith(KEY_DATA_PREFIX) && !keepKeys.contains(it) }
          if (staleKeys.isNotEmpty()) {
            deleteStorageKeys(tdlib, botUserId, staleKeys) {
              callback(now, null)
            }
          } else {
            callback(now, null)
          }
        }
      }
    }
  }

  fun restoreFromCloud(
    context: Context,
    tdlib: Tdlib,
    callback: (RestoreResult?, String?) -> Unit
  ) {
    val appContext = context.applicationContext
    resolveBotUserId(tdlib) { botUserId, error ->
      if (error != null || botUserId == null) {
        callback(null, error ?: "Unable to resolve @${MokoConfig.CLOUD_BACKUP_BOT}")
        return@resolveBotUserId
      }

      fetchCloudMeta(tdlib) { meta, metaErr ->
        if (metaErr != null) {
          callback(null, metaErr)
          return@fetchCloudMeta
        }
        if (meta == null || meta.chunks <= 0) {
          callback(null, "No cloud backup found")
          return@fetchCloudMeta
        }

        val keysArr = JSONArray()
        for (i in 0 until meta.chunks) {
          keysArr.put("$KEY_DATA_PREFIX$i")
        }
        val params = JSONObject().put("keys", keysArr).toString()
        tdlib.send(TdApi.SendWebAppCustomRequest(botUserId, "getStorageValues", params)) { res, err ->
          if (err != null) {
            callback(null, TD.toErrorString(err))
            return@send
          }
          try {
            val map = JSONObject(res?.result.orEmpty())
            val sb = StringBuilder()
            for (i in 0 until meta.chunks) {
              val part = map.optString("$KEY_DATA_PREFIX$i", "")
              if (part.isEmpty()) {
                callback(null, "Cloud backup is incomplete (missing chunk $i)")
                return@send
              }
              sb.append(part)
            }
            val importRes = importFromJson(appContext, sb.toString())
            importRes.fold(
              onSuccess = { restored ->
                if (meta.updatedAt > 0L) {
                  MokoPrefs.setCloudSyncLastBackupAt(appContext, meta.updatedAt)
                }
                callback(restored, null)
              },
              onFailure = { t ->
                callback(null, t.message ?: "Failed to apply cloud backup")
              }
            )
          } catch (t: Throwable) {
            callback(null, t.message ?: "Failed to parse cloud backup")
          }
        }
      }
    }
  }

  fun deleteCloudBackup(
    context: Context,
    tdlib: Tdlib,
    callback: (Boolean, String?) -> Unit
  ) {
    val appContext = context.applicationContext
    resolveBotUserId(tdlib) { botUserId, error ->
      if (error != null || botUserId == null) {
        callback(false, error ?: "Unable to resolve @${MokoConfig.CLOUD_BACKUP_BOT}")
        return@resolveBotUserId
      }

      getStorageKeys(tdlib, botUserId) { keys, keysErr ->
        if (keysErr != null) {
          callback(false, keysErr)
          return@getStorageKeys
        }
        val mokoKeys = keys.filter { it.startsWith(KEY_PREFIX) }
        if (mokoKeys.isEmpty()) {
          MokoPrefs.setCloudSyncLastBackupAt(appContext, 0L)
          callback(true, null)
          return@getStorageKeys
        }
        deleteStorageKeys(tdlib, botUserId, mokoKeys) { delErr ->
          if (delErr != null) {
            callback(false, delErr)
          } else {
            MokoPrefs.setCloudSyncLastBackupAt(appContext, 0L)
            callback(true, null)
          }
        }
      }
    }
  }

  fun formatTimestamp(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    return fmt.format(Date(timestampMs))
  }

  fun defaultExportFileName(): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return "mokogram-settings-${fmt.format(Date())}.json"
  }

  private fun resolveBotUserId(
    tdlib: Tdlib,
    callback: (Long?, String?) -> Unit
  ) {
    val accountId = tdlib.id()
    botUserIdCache[accountId]?.let { cached ->
      callback(cached, null)
      return
    }
    tdlib.send(TdApi.SearchPublicChat(MokoConfig.CLOUD_BACKUP_BOT)) { chat, err ->
      if (err != null) {
        callback(null, TD.toErrorString(err))
        return@send
      }
      val privateType = chat?.type as? TdApi.ChatTypePrivate
      if (privateType == null || privateType.userId == 0L) {
        callback(null, "Could not resolve @${MokoConfig.CLOUD_BACKUP_BOT}")
        return@send
      }
      botUserIdCache[accountId] = privateType.userId
      callback(privateType.userId, null)
    }
  }

  private fun getStorageKeys(
    tdlib: Tdlib,
    botUserId: Long,
    callback: (List<String>, String?) -> Unit
  ) {
    tdlib.send(TdApi.SendWebAppCustomRequest(botUserId, "getStorageKeys", "{}")) { res, err ->
      if (err != null) {
        callback(emptyList(), TD.toErrorString(err))
        return@send
      }
      val raw = res?.result.orEmpty().trim()
      if (raw.isEmpty()) {
        callback(emptyList(), null)
        return@send
      }
      try {
        val arr = JSONArray(raw)
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
          out.add(arr.optString(i))
        }
        callback(out, null)
      } catch (t: Throwable) {
        callback(emptyList(), t.message ?: "Failed to read storage keys")
      }
    }
  }

  private fun saveValuesSequentially(
    tdlib: Tdlib,
    botUserId: Long,
    entries: List<Pair<String, String>>,
    index: Int,
    callback: (String?) -> Unit
  ) {
    if (index >= entries.size) {
      callback(null)
      return
    }
    val (key, value) = entries[index]
    val params = JSONObject()
      .put("key", key)
      .put("value", value)
      .toString()
    tdlib.send(TdApi.SendWebAppCustomRequest(botUserId, "saveStorageValue", params)) { _, err ->
      if (err != null) {
        callback(TD.toErrorString(err))
      } else {
        saveValuesSequentially(tdlib, botUserId, entries, index + 1, callback)
      }
    }
  }

  private fun deleteStorageKeys(
    tdlib: Tdlib,
    botUserId: Long,
    keys: List<String>,
    callback: (String?) -> Unit
  ) {
    val arr = JSONArray()
    keys.forEach { arr.put(it) }
    val params = JSONObject().put("keys", arr).toString()
    tdlib.send(TdApi.SendWebAppCustomRequest(botUserId, "deleteStorageValues", params)) { _, err ->
      if (err != null) {
        callback(TD.toErrorString(err))
      } else {
        callback(null)
      }
    }
  }

  private fun parseMeta(raw: String): CloudBackupMeta? {
    val obj = JSONObject(raw)
    val chunks = obj.optInt("chunks", 0)
    if (chunks <= 0) return null
    return CloudBackupMeta(
      version = obj.optInt("version", 1),
      updatedAt = obj.optLong("updatedAt", 0L),
      chunks = chunks,
      appVersion = obj.optString("appVersion", "")
    )
  }

  private fun splitUtf8Chunks(text: String, maxBytes: Int): List<String> {
    if (text.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) {
      return listOf(text)
    }
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    var currentBytes = 0
    var i = 0
    while (i < text.length) {
      val cp = text.codePointAt(i)
      val charCount = Character.charCount(cp)
      val piece = text.substring(i, i + charCount)
      val pieceBytes = piece.toByteArray(StandardCharsets.UTF_8).size
      if (currentBytes + pieceBytes > maxBytes && current.isNotEmpty()) {
        chunks.add(current.toString())
        current.setLength(0)
        currentBytes = 0
      }
      current.append(piece)
      currentBytes += pieceBytes
      i += charCount
    }
    if (current.isNotEmpty()) {
      chunks.add(current.toString())
    }
    return chunks
  }
}
