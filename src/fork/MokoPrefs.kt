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

  private fun prefs(context: Context): SharedPreferences {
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
    prefs(context).getBoolean(KEY_BACKGROUND_CONNECTION, false)

  @JvmStatic
  fun setBackgroundConnectionEnabled(context: Context, enabled: Boolean) {
    prefs(context).edit().putBoolean(KEY_BACKGROUND_CONNECTION, enabled).apply()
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
  fun resetDrawer(context: Context) {
    prefs(context).edit()
      .remove(KEY_DRAWER_HIDDEN)
      .remove(KEY_DRAWER_ORDER)
      .apply()
  }

  @JvmStatic
  fun resetAll(context: Context) {
    prefs(context).edit().clear().apply()
    MokoVpnBypass.refresh(context)
  }
}
