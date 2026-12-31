package dev.mokogram

import android.content.Context
import android.content.SharedPreferences

/**
 * Typed preference store for Mokogram feature flags.
 * Uses a dedicated SharedPreferences file so upstream Telegram X patches stay minimal.
 */
object MokoPrefs {
  private const val PREFS_NAME = "mokogram_prefs"

  private const val KEY_SQUARE_AVATARS = "square_avatars"
  private const val KEY_HIGH_RES_PHOTOS = "high_res_photos"
  private const val KEY_HIDE_STICKER_TIMESTAMPS = "hide_sticker_timestamps"
  private const val KEY_SHOW_MESSAGE_SECONDS = "show_message_seconds"
  private const val KEY_SHOW_SERVICE_MESSAGE_TIME = "show_service_message_time"
  private const val KEY_MESSAGE_DETAILS = "message_details"
  private const val KEY_DECLUTTER_UI = "declutter_ui"
  private const val KEY_STICKER_SCALE_PERCENT = "sticker_scale_percent"
  private const val KEY_VPN_BYPASS_PROXY = "vpn_bypass_proxy"
  private const val KEY_BACKGROUND_CONNECTION = "background_connection"
  private const val KEY_DRAWER_HIDDEN = "drawer_hidden_items"
  private const val KEY_DRAWER_ORDER = "drawer_item_order"
  private const val KEY_PREDICTIVE_BACK_MODE = "predictive_back_mode"
  private const val KEY_DECLUTTER_LINKS = "declutter_links"
  private const val KEY_WEB_PREVIEW_REPLACEMENTS = "web_preview_replacements"
  private const val KEY_WEB_PREVIEW_REPLACE_ON_PASTE = "web_preview_replace_on_paste"
  private const val KEY_WEB_PREVIEW_RULES = "web_preview_rules"
  private const val KEY_DISABLE_SILENT_PIN_NOTIFICATIONS = "disable_silent_pin_notifications"
  private const val KEY_PRO_ROUND_RECORDER = "pro_round_recorder"
  private const val KEY_ROUND_VIDEO_RESOLUTION = "round_video_resolution"
  private const val KEY_ROUND_VIDEO_FPS = "round_video_fps"
  private const val KEY_ROUND_STABILIZATION = "round_stabilization"
  private const val KEY_ROUND_AUDIO_HQ = "round_audio_hq"
  private const val KEY_ROUND_MIRROR_FRONT = "round_mirror_front"
  private const val KEY_ROUND_DOUBLE_TAP_FLIP = "round_double_tap_flip"
  private const val KEY_ROUND_SUPERSAMPLE_ON_SEND = "round_supersample_on_send"
  private const val KEY_QUICK_ACTION_EDIT = "quick_action_edit"
  private const val KEY_QUICK_ACTION_SAVED_MESSAGES = "quick_action_saved_messages"
  private const val KEY_QUICK_ACTION_COPY = "quick_action_copy"
  private const val KEY_CHANNEL_BAR_HIDDEN = "channel_bar_hidden"
  private const val KEY_CHANNEL_BAR_DISABLED_ACTIONS = "channel_bar_disabled_actions"
  private const val KEY_CHANNEL_BAR_ORDER = "channel_bar_order"
  private const val KEY_TRANSCRIPTION_MODE = "transcription_mode"
  private const val KEY_WHISPER_MODEL_ID = "whisper_model_id"
  private const val KEY_WHISPER_LANGUAGE = "whisper_language"
  private const val KEY_WHISPER_CUSTOM_MODELS = "whisper_custom_models"
  private const val KEY_CLOUD_SYNC_ENABLED = "cloud_sync_enabled"
  private const val KEY_CLOUD_SYNC_LAST_BACKUP_AT = "cloud_sync_last_backup_at"

  internal const val CLOUD_SYNC_KEY_PREFIX = "cloud_sync_"

  data class WebPreviewRule(val pattern: String, val replacement: String)

  val DEFAULT_WEB_PREVIEW_RULES: List<WebPreviewRule> = listOf(
    WebPreviewRule("(?<![a-zA-Z0-9.-])(?:www\\.)?(?:x|twitter)\\.com/(.*)", "fxtwitter.com/$1"),
    WebPreviewRule("(?<![a-zA-Z0-9.-])(?:www\\.)?instagram\\.com/(.*)", "kkinstagram.com/$1"),
    WebPreviewRule("(?<![a-zA-Z0-9.-])(vm|vt|www)\\.tiktok\\.com/(.*)", "$1.kktiktok.com/$2"),
    WebPreviewRule("(?<![a-zA-Z0-9.-])(?:www\\.)?reddit\\.com/(.*)", "www.rxddit.com/$1"),
    WebPreviewRule("(?<![a-zA-Z0-9.-])bsky\\.app/(.*)", "fxbsky.app/$1"),
    WebPreviewRule("(?<![a-zA-Z0-9.-])(?:www\\.)?pixiv\\.net/(.*)", "www.phixiv.net/$1"),
  )

  const val PREDICTIVE_BACK_OFF = 0
  const val PREDICTIVE_BACK_STOCK = 1
  const val PREDICTIVE_BACK_MATERIAL3 = 2
  const val DEFAULT_PREDICTIVE_BACK_MODE = PREDICTIVE_BACK_STOCK

  const val TRANSCRIPTION_MODE_OFF = 0
  const val TRANSCRIPTION_MODE_AUTO = 1
  const val TRANSCRIPTION_MODE_TELEGRAM = 2
  const val TRANSCRIPTION_MODE_LOCAL = 3
  const val DEFAULT_TRANSCRIPTION_MODE = TRANSCRIPTION_MODE_OFF

  const val DEFAULT_STICKER_SCALE_PERCENT = 100
  const val MIN_STICKER_SCALE_PERCENT = 50
  const val MAX_STICKER_SCALE_PERCENT = 150

  val DEFAULT_DRAWER_ORDER: List<String> = listOf(
    "contacts",
    "calls",
    "saved",
    "downloads",
    "settings",
    "invite",
    "help",
    "night"
  )

  val DEFAULT_CHANNEL_BAR_ORDER: List<String> = listOf(
    "discuss",
    "mute",
    "direct_messages",
    "search"
  )

  internal fun prefs(context: Context): SharedPreferences {
    return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  }

  @JvmStatic
  fun isSquareAvatarsEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_SQUARE_AVATARS, false)

  @JvmStatic
  fun setSquareAvatarsEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_SQUARE_AVATARS, enabled).apply()
  }

  @JvmStatic
  fun isHighResPhotosEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_HIGH_RES_PHOTOS, false)

  @JvmStatic
  fun setHighResPhotosEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_HIGH_RES_PHOTOS, enabled).apply()
  }

  @JvmStatic
  fun isHideStickerTimestampsEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_HIDE_STICKER_TIMESTAMPS, false)

  @JvmStatic
  fun setHideStickerTimestampsEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_HIDE_STICKER_TIMESTAMPS, enabled).apply()
  }

  @JvmStatic
  fun isShowMessageSecondsEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_SHOW_MESSAGE_SECONDS, false)

  @JvmStatic
  fun setShowMessageSecondsEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_SHOW_MESSAGE_SECONDS, enabled).apply()
  }

  @JvmStatic
  fun isServiceMessageTimeEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_SHOW_SERVICE_MESSAGE_TIME, false)

  @JvmStatic
  fun setServiceMessageTimeEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_SHOW_SERVICE_MESSAGE_TIME, enabled).apply()
  }

  @JvmStatic
  fun isMessageDetailsEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_MESSAGE_DETAILS, true)

  @JvmStatic
  fun setMessageDetailsEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_MESSAGE_DETAILS, enabled).apply()
  }

  @JvmStatic
  fun isDeclutterUiEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_DECLUTTER_UI, false)

  @JvmStatic
  fun setDeclutterUiEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_DECLUTTER_UI, enabled).apply()
  }

  @JvmStatic
  fun getPredictiveBackMode(context: Context): Int =
    prefs(context).getInt(KEY_PREDICTIVE_BACK_MODE, DEFAULT_PREDICTIVE_BACK_MODE)
      .coerceIn(PREDICTIVE_BACK_OFF, PREDICTIVE_BACK_MATERIAL3)

  @JvmStatic
  fun setPredictiveBackMode(context: Context, mode: Int) {
    val clamped = mode.coerceIn(PREDICTIVE_BACK_OFF, PREDICTIVE_BACK_MATERIAL3)
    prefs(context).edit().putInt(KEY_PREDICTIVE_BACK_MODE, clamped).apply()
  }

  @JvmStatic
  fun getStickerScalePercent(context: Context): Int =
    prefs(context).getInt(KEY_STICKER_SCALE_PERCENT, DEFAULT_STICKER_SCALE_PERCENT)
      .coerceIn(MIN_STICKER_SCALE_PERCENT, MAX_STICKER_SCALE_PERCENT)

  @JvmStatic
  fun setStickerScalePercent(context: Context, percent: Int) {
    val clamped = percent.coerceIn(MIN_STICKER_SCALE_PERCENT, MAX_STICKER_SCALE_PERCENT)
    prefs(context).edit().putInt(KEY_STICKER_SCALE_PERCENT, clamped).apply()
  }

  @JvmStatic
  fun isVpnBypassProxyEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_VPN_BYPASS_PROXY, false)

  @JvmStatic
  fun setVpnBypassProxyEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_VPN_BYPASS_PROXY, enabled).apply()
    MokoVpnBypass.refresh(context)
  }

  @JvmStatic
  fun isBackgroundConnectionEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_BACKGROUND_CONNECTION, true)

  @JvmStatic
  fun setBackgroundConnectionEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_BACKGROUND_CONNECTION, enabled).apply()
    MokoBackgroundService.sync(context)
  }

  @JvmStatic
  fun isDrawerItemHidden(context: Context, key: String): Boolean {
    if (key == "settings") return false
    val hidden = prefs(context).getStringSet(KEY_DRAWER_HIDDEN, emptySet()) ?: emptySet()
    return hidden.contains(key)
  }

  @JvmStatic
  fun setDrawerItemHidden(context: Context, key: String, hidden: Boolean) {
    if (key == "settings") return
    val current = (prefs(context).getStringSet(KEY_DRAWER_HIDDEN, emptySet()) ?: emptySet()).toMutableSet()
    if (hidden) current.add(key) else current.remove(key)
    prefs(context).edit().putStringSet(KEY_DRAWER_HIDDEN, current).apply()
  }

  @JvmStatic
  fun getDrawerOrder(context: Context): List<String> {
    val raw = prefs(context).getString(KEY_DRAWER_ORDER, null)
    if (raw.isNullOrBlank()) return DEFAULT_DRAWER_ORDER
    val parsed = raw.split(',').filter { it.isNotBlank() }.toMutableList()
    for (item in DEFAULT_DRAWER_ORDER) {
      if (!parsed.contains(item)) parsed.add(item)
    }
    return parsed
  }

  @JvmStatic
  fun setDrawerOrder(context: Context, order: List<String>) {
    prefs(context).edit().putString(KEY_DRAWER_ORDER, order.joinToString(",")).apply()
  }

  @JvmStatic
  fun isDeclutterLinksEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_DECLUTTER_LINKS, true)

  @JvmStatic
  fun setDeclutterLinksEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_DECLUTTER_LINKS, enabled).apply()
  }

  @JvmStatic
  fun isWebPreviewReplacementsEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_WEB_PREVIEW_REPLACEMENTS, false)

  @JvmStatic
  fun setWebPreviewReplacementsEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_WEB_PREVIEW_REPLACEMENTS, enabled).apply()
  }

  @JvmStatic
  fun isWebPreviewReplaceOnPasteEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_WEB_PREVIEW_REPLACE_ON_PASTE, false)

  @JvmStatic
  fun setWebPreviewReplaceOnPasteEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_WEB_PREVIEW_REPLACE_ON_PASTE, enabled).apply()
  }

  @JvmStatic
  fun getWebPreviewRules(context: Context): List<WebPreviewRule> {
    val raw = prefs(context).getString(KEY_WEB_PREVIEW_RULES, null) ?: return DEFAULT_WEB_PREVIEW_RULES
    return try {
      val array = org.json.JSONArray(raw)
      val list = ArrayList<WebPreviewRule>(array.length())
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val pattern = obj.optString("pattern", "")
        val replacement = obj.optString("replacement", "")
        if (pattern.isNotEmpty()) {
          list.add(WebPreviewRule(pattern, replacement))
        }
      }
      list
    } catch (_: Throwable) {
      DEFAULT_WEB_PREVIEW_RULES
    }
  }

  @JvmStatic
  fun setWebPreviewRules(context: Context, rules: List<WebPreviewRule>) {
    val array = org.json.JSONArray()
    for (rule in rules) {
      val obj = org.json.JSONObject()
      obj.put("pattern", rule.pattern)
      obj.put("replacement", rule.replacement)
      array.put(obj)
    }
    prefs(context).edit().putString(KEY_WEB_PREVIEW_RULES, array.toString()).apply()
  }

  @JvmStatic
  fun resetWebPreviewRules(context: Context) {
    prefs(context).edit().remove(KEY_WEB_PREVIEW_RULES).apply()
  }

  @JvmStatic
  fun isDisableSilentPinNotificationsEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_DISABLE_SILENT_PIN_NOTIFICATIONS, false)

  @JvmStatic
  fun setDisableSilentPinNotificationsEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_DISABLE_SILENT_PIN_NOTIFICATIONS, enabled).apply()
  }

  /**
   * Opt-in (default OFF) for compatibility with older Android / non-Camera2 devices.
   */
  @JvmStatic
  fun isProRoundRecorderEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_PRO_ROUND_RECORDER, false)

  @JvmStatic
  fun setProRoundRecorderEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_PRO_ROUND_RECORDER, enabled).apply()
  }

  @JvmStatic
  fun getRoundVideoResolution(context: Context): Int =
    prefs(context).getInt(KEY_ROUND_VIDEO_RESOLUTION, 640)

  @JvmStatic
  fun setRoundVideoResolution(context: Context, resolution: Int) {
    prefs(context).edit().putInt(KEY_ROUND_VIDEO_RESOLUTION, resolution).apply()
  }

  @JvmStatic
  fun getRoundVideoFps(context: Context): Int =
    prefs(context).getInt(KEY_ROUND_VIDEO_FPS, 60)

  @JvmStatic
  fun setRoundVideoFps(context: Context, fps: Int) {
    prefs(context).edit().putInt(KEY_ROUND_VIDEO_FPS, fps).apply()
  }

  @JvmStatic
  fun isRoundStabilizationEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_ROUND_STABILIZATION, true)

  @JvmStatic
  fun setRoundStabilizationEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ROUND_STABILIZATION, enabled).apply()
  }

  @JvmStatic
  fun isRoundAudioHighQuality(context: Context): Boolean =
    prefs(context).getBoolean(KEY_ROUND_AUDIO_HQ, true)

  @JvmStatic
  fun setRoundAudioHighQuality(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ROUND_AUDIO_HQ, enabled).apply()
  }

  @JvmStatic
  fun isRoundMirrorFrontEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_ROUND_MIRROR_FRONT, false)

  @JvmStatic
  fun setRoundMirrorFrontEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ROUND_MIRROR_FRONT, enabled).apply()
  }

  @JvmStatic
  fun isRoundDoubleTapFlipEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_ROUND_DOUBLE_TAP_FLIP, true)

  @JvmStatic
  fun setRoundDoubleTapFlipEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ROUND_DOUBLE_TAP_FLIP, enabled).apply()
  }

  @JvmStatic
  fun isRoundSupersampleOnSendEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_ROUND_SUPERSAMPLE_ON_SEND, false)

  @JvmStatic
  fun setRoundSupersampleOnSendEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_ROUND_SUPERSAMPLE_ON_SEND, enabled).apply()
  }

  @JvmStatic
  fun isQuickActionEditEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_QUICK_ACTION_EDIT, false)

  @JvmStatic
  fun setQuickActionEditEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_QUICK_ACTION_EDIT, enabled).apply()
    MokoSwipeActions.bumpGeneration()
  }

  @JvmStatic
  fun isQuickActionSavedMessagesEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_QUICK_ACTION_SAVED_MESSAGES, false)

  @JvmStatic
  fun setQuickActionSavedMessagesEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_QUICK_ACTION_SAVED_MESSAGES, enabled).apply()
    MokoSwipeActions.bumpGeneration()
  }

  @JvmStatic
  fun isQuickActionCopyEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_QUICK_ACTION_COPY, false)

  @JvmStatic
  fun setQuickActionCopyEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_QUICK_ACTION_COPY, enabled).apply()
    MokoSwipeActions.bumpGeneration()
  }

  @JvmStatic
  fun isChannelBarHidden(context: Context): Boolean =
    prefs(context).getBoolean(KEY_CHANNEL_BAR_HIDDEN, false)

  @JvmStatic
  fun setChannelBarHidden(context: Context, hidden: Boolean) {
    prefs(context).edit().putBoolean(KEY_CHANNEL_BAR_HIDDEN, hidden).apply()
    MokoChannelBar.bumpGeneration()
  }

  @JvmStatic
  fun isChannelBarActionEnabled(context: Context, key: String): Boolean {
    val disabled = prefs(context).getStringSet(KEY_CHANNEL_BAR_DISABLED_ACTIONS, emptySet()) ?: emptySet()
    return !disabled.contains(key)
  }

  @JvmStatic
  fun setChannelBarActionEnabled(context: Context, key: String, enabled: Boolean) {
    val current = (prefs(context).getStringSet(KEY_CHANNEL_BAR_DISABLED_ACTIONS, emptySet()) ?: emptySet()).toMutableSet()
    if (enabled) current.remove(key) else current.add(key)
    prefs(context).edit().putStringSet(KEY_CHANNEL_BAR_DISABLED_ACTIONS, current).apply()
    MokoChannelBar.bumpGeneration()
  }

  @JvmStatic
  fun getChannelBarOrder(context: Context): List<String> {
    val raw = prefs(context).getString(KEY_CHANNEL_BAR_ORDER, null)
    if (raw.isNullOrBlank()) return DEFAULT_CHANNEL_BAR_ORDER
    val parsed = raw.split(',').filter { it.isNotBlank() && DEFAULT_CHANNEL_BAR_ORDER.contains(it) }.toMutableList()
    for (item in DEFAULT_CHANNEL_BAR_ORDER) {
      if (!parsed.contains(item)) parsed.add(item)
    }
    return parsed
  }

  @JvmStatic
  fun setChannelBarOrder(context: Context, order: List<String>) {
    prefs(context).edit().putString(KEY_CHANNEL_BAR_ORDER, order.joinToString(",")).apply()
    MokoChannelBar.bumpGeneration()
  }

  @JvmStatic
  fun resetChannelBar(context: Context) {
    prefs(context).edit()
      .remove(KEY_CHANNEL_BAR_HIDDEN)
      .remove(KEY_CHANNEL_BAR_DISABLED_ACTIONS)
      .remove(KEY_CHANNEL_BAR_ORDER)
      .apply()
    MokoChannelBar.bumpGeneration()
  }

  @JvmStatic
  fun resetDrawer(context: Context) {
    prefs(context).edit()
      .remove(KEY_DRAWER_HIDDEN)
      .remove(KEY_DRAWER_ORDER)
      .apply()
  }

  @JvmStatic
  fun getTranscriptionMode(context: Context): Int =
    prefs(context).getInt(KEY_TRANSCRIPTION_MODE, DEFAULT_TRANSCRIPTION_MODE)

  @JvmStatic
  fun setTranscriptionMode(context: Context, mode: Int) {
    val clamped = when (mode) {
      TRANSCRIPTION_MODE_OFF,
      TRANSCRIPTION_MODE_AUTO,
      TRANSCRIPTION_MODE_TELEGRAM,
      TRANSCRIPTION_MODE_LOCAL -> mode
      else -> DEFAULT_TRANSCRIPTION_MODE
    }
    prefs(context).edit().putInt(KEY_TRANSCRIPTION_MODE, clamped).apply()
  }

  @JvmStatic
  fun getWhisperModelId(context: Context): String =
    prefs(context).getString(KEY_WHISPER_MODEL_ID, "") ?: ""

  @JvmStatic
  fun setWhisperModelId(context: Context, modelId: String) {
    prefs(context).edit().putString(KEY_WHISPER_MODEL_ID, modelId).apply()
  }

  @JvmStatic
  fun getWhisperLanguage(context: Context): String =
    prefs(context).getString(KEY_WHISPER_LANGUAGE, "auto") ?: "auto"

  @JvmStatic
  fun setWhisperLanguage(context: Context, language: String) {
    prefs(context).edit().putString(KEY_WHISPER_LANGUAGE, language.ifBlank { "auto" }).apply()
  }

  @JvmStatic
  fun getWhisperCustomModelsJson(context: Context): String =
    prefs(context).getString(KEY_WHISPER_CUSTOM_MODELS, "") ?: ""

  @JvmStatic
  fun setWhisperCustomModelsJson(context: Context, json: String) {
    prefs(context).edit().putString(KEY_WHISPER_CUSTOM_MODELS, json).apply()
  }

  @JvmStatic
  fun isCloudSyncEnabled(context: Context): Boolean =
    prefs(context).getBoolean(KEY_CLOUD_SYNC_ENABLED, false)

  @JvmStatic
  fun setCloudSyncEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_CLOUD_SYNC_ENABLED, enabled).apply()
  }

  @JvmStatic
  fun getCloudSyncLastBackupAt(context: Context): Long =
    prefs(context).getLong(KEY_CLOUD_SYNC_LAST_BACKUP_AT, 0L)

  @JvmStatic
  fun setCloudSyncLastBackupAt(context: Context, timestampMs: Long) {
    prefs(context).edit().putLong(KEY_CLOUD_SYNC_LAST_BACKUP_AT, timestampMs).apply()
  }

  @JvmStatic
  fun notifySettingsApplied(context: Context) {
    MokoVpnBypass.refresh(context)
    MokoBackgroundService.sync(context)
    MokoSwipeActions.bumpGeneration()
    MokoChannelBar.bumpGeneration()
  }

  @JvmStatic
  fun resetAll(context: Context) {
    val cloudSyncEnabled = isCloudSyncEnabled(context)
    val lastBackupAt = getCloudSyncLastBackupAt(context)
    prefs(context).edit()
      .clear()
      .putBoolean(KEY_CLOUD_SYNC_ENABLED, cloudSyncEnabled)
      .putLong(KEY_CLOUD_SYNC_LAST_BACKUP_AT, lastBackupAt)
      .apply()
    notifySettingsApplied(context)
  }
}
