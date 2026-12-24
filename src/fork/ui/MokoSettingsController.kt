package dev.mokogram.ui

import android.content.Context
import android.view.View
import dev.mokogram.MokoChannelBar
import dev.mokogram.MokoConfig
import dev.mokogram.MokoPrefs
import dev.mokogram.MokoSwipeActions
import dev.mokogram.round.MokoRoundConfig
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.unsorted.Settings
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Central settings screen for Mokogram feature toggles.
 */
class MokoSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener {

  private lateinit var adapter: SettingsAdapter

  override fun getId(): Int = R.id.moko_controller_settings

  override fun getName(): CharSequence = Lang.getString(R.string.moko_settings_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          R.id.moko_btn_hide_phone -> {
            view.toggler.setRadioEnabled(Settings.instance().needHidePhoneNumber(), isUpdate)
          }
          R.id.moko_btn_declutter_links -> {
            view.toggler.setRadioEnabled(MokoPrefs.isDeclutterLinksEnabled(context), isUpdate)
          }
          R.id.moko_btn_web_preview_replacements -> {
            val enabled = MokoPrefs.isWebPreviewReplacementsEnabled(context)
            view.setData(Lang.getString(if (enabled) R.string.moko_state_on else R.string.moko_state_off))
          }
          R.id.moko_btn_square_avatars -> {
            view.toggler.setRadioEnabled(MokoPrefs.isSquareAvatarsEnabled(context), isUpdate)
          }
          R.id.moko_btn_declutter_ui -> {
            view.toggler.setRadioEnabled(MokoPrefs.isDeclutterUiEnabled(context), isUpdate)
          }
          R.id.moko_btn_predictive_back -> {
            val labelRes = when (MokoPrefs.getPredictiveBackMode(context)) {
              MokoPrefs.PREDICTIVE_BACK_OFF -> R.string.moko_predictive_back_off
              MokoPrefs.PREDICTIVE_BACK_MATERIAL3 -> R.string.moko_predictive_back_material3
              else -> R.string.moko_predictive_back_stock
            }
            view.setData(Lang.getString(labelRes))
          }
          R.id.moko_btn_high_res_photos -> {
            view.toggler.setRadioEnabled(MokoPrefs.isHighResPhotosEnabled(context), isUpdate)
          }
          R.id.moko_btn_round_videos -> {
            val enabled = MokoRoundConfig.shouldUseProRecorder(context)
            val label = if (enabled) {
              "${MokoRoundConfig.getResolution(context)}p · ${MokoRoundConfig.getTargetFps(context)} FPS"
            } else {
              Lang.getString(R.string.moko_state_off)
            }
            view.setData(label)
          }
          R.id.moko_btn_sticker_timestamps -> {
            view.toggler.setRadioEnabled(MokoPrefs.isHideStickerTimestampsEnabled(context), isUpdate)
          }
          R.id.moko_btn_message_seconds -> {
            view.toggler.setRadioEnabled(MokoPrefs.isShowMessageSecondsEnabled(context), isUpdate)
          }
          R.id.moko_btn_service_message_time -> {
            view.toggler.setRadioEnabled(MokoPrefs.isServiceMessageTimeEnabled(context), isUpdate)
          }
          R.id.moko_btn_sticker_scale -> {
            view.setData("${MokoPrefs.getStickerScalePercent(context)}%")
          }
          R.id.moko_btn_message_details -> {
            view.toggler.setRadioEnabled(MokoPrefs.isMessageDetailsEnabled(context), isUpdate)
          }
          R.id.moko_btn_swipe_actions -> {
            view.setData(MokoSwipeActions.formatSummary(context))
          }
          R.id.moko_btn_channel_bar -> {
            view.setData(MokoChannelBar.formatSummary(context))
          }
          R.id.moko_btn_vpn_bypass -> {
            view.toggler.setRadioEnabled(MokoPrefs.isVpnBypassProxyEnabled(context), isUpdate)
          }
          R.id.moko_btn_background_connection -> {
            view.toggler.setRadioEnabled(MokoPrefs.isBackgroundConnectionEnabled(context), isUpdate)
          }
          R.id.moko_btn_disable_silent_pin_notifications -> {
            view.toggler.setRadioEnabled(MokoPrefs.isDisableSilentPinNotificationsEnabled(context), isUpdate)
          }
          R.id.moko_btn_about -> {
            view.setData(MokoConfig.APP_ID)
          }
        }
      }
    }

    val items = mutableListOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_privacy),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_hide_phone, 0, R.string.moko_pref_hide_phone),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_hide_phone_note),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_declutter_links, 0, R.string.moko_pref_declutter_links),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_declutter_links_note),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_appearance),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_square_avatars, 0, R.string.moko_pref_square_avatars),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_declutter_ui, 0, R.string.moko_pref_declutter_ui),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_predictive_back, 0, R.string.moko_pref_predictive_back),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_drawer_settings, 0, R.string.moko_pref_drawer_settings),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_chat_media),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_high_res_photos, 0, R.string.moko_pref_high_res_photos),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_round_videos, 0, R.string.moko_pref_round_videos),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_sticker_timestamps, 0, R.string.moko_pref_sticker_timestamps),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_message_seconds, 0, R.string.moko_pref_message_seconds),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_service_message_time, 0, R.string.moko_pref_service_message_time),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_sticker_scale, 0, R.string.moko_pref_sticker_scale),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_message_details, 0, R.string.moko_pref_message_details),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_swipe_actions, 0, R.string.ChatQuickActions),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_channel_bar, 0, R.string.moko_pref_channel_bar),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_web_preview_replacements, 0, R.string.moko_pref_web_preview_replacements),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_downloads, 0, R.string.moko_downloads_title),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_phase_note),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_notifications),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_disable_silent_pin_notifications, 0, R.string.moko_pref_disable_silent_pin_notifications),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_disable_silent_pin_notifications_note),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_network),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_vpn_bypass, 0, R.string.moko_pref_vpn_bypass),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_vpn_bypass_note),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_background_connection, 0, R.string.moko_pref_background_connection),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_background_connection_note),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_about),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_about, 0, R.string.moko_about_version),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_reset, 0, R.string.moko_reset_prefs),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
    )

    adapter.setItems(items, false)
    recyclerView.adapter = adapter
  }

  override fun onFocus() {
    super.onFocus()
    if (::adapter.isInitialized) {
      adapter.updateValuedSettingById(R.id.moko_btn_web_preview_replacements)
      adapter.updateValuedSettingById(R.id.moko_btn_round_videos)
      adapter.updateValuedSettingById(R.id.moko_btn_swipe_actions)
      adapter.updateValuedSettingById(R.id.moko_btn_channel_bar)
    }
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_btn_hide_phone -> {
        Settings.instance().setHidePhoneNumber(adapter.toggleView(v))
      }
      R.id.moko_btn_declutter_links -> {
        MokoPrefs.setDeclutterLinksEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_web_preview_replacements -> {
        navigateTo(MokoWebPreviewSettingsController(context, tdlib))
      }
      R.id.moko_btn_square_avatars -> {
        MokoPrefs.setSquareAvatarsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_declutter_ui -> {
        MokoPrefs.setDeclutterUiEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_predictive_back -> {
        val modes = intArrayOf(
          MokoPrefs.PREDICTIVE_BACK_OFF,
          MokoPrefs.PREDICTIVE_BACK_STOCK,
          MokoPrefs.PREDICTIVE_BACK_MATERIAL3
        )
        val labels = arrayOf(
          Lang.getString(R.string.moko_predictive_back_off),
          Lang.getString(R.string.moko_predictive_back_stock),
          Lang.getString(R.string.moko_predictive_back_material3)
        )
        showOptions(Lang.getString(R.string.moko_pref_predictive_back), modes, labels, null, null) { _, selectedMode ->
          MokoPrefs.setPredictiveBackMode(context, selectedMode)
          adapter.updateValuedSettingById(R.id.moko_btn_predictive_back)
          true
        }
      }
      R.id.moko_btn_drawer_settings -> {
        navigateTo(MokoDrawerSettingsController(context, tdlib))
      }
      R.id.moko_btn_high_res_photos -> {
        MokoPrefs.setHighResPhotosEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_round_videos -> {
        navigateTo(MokoRoundSettingsController(context, tdlib))
      }
      R.id.moko_btn_sticker_timestamps -> {
        MokoPrefs.setHideStickerTimestampsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_message_seconds -> {
        MokoPrefs.setShowMessageSecondsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_service_message_time -> {
        MokoPrefs.setServiceMessageTimeEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_sticker_scale -> {
        val presets = intArrayOf(50, 75, 100, 125, 150)
        val labels = presets.map { "$it%" }.toTypedArray()
        showOptions(Lang.getString(R.string.moko_pref_sticker_scale), presets, labels, null, null) { _, selectedPercent ->
          MokoPrefs.setStickerScalePercent(context, selectedPercent)
          adapter.updateValuedSettingById(R.id.moko_btn_sticker_scale)
          true
        }
      }
      R.id.moko_btn_message_details -> {
        MokoPrefs.setMessageDetailsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_swipe_actions -> {
        MokoSwipeActions.showDialog(this) {
          adapter.updateValuedSettingById(R.id.moko_btn_swipe_actions)
        }
      }
      R.id.moko_btn_channel_bar -> {
        navigateTo(MokoChannelBarSettingsController(context, tdlib))
      }
      R.id.moko_btn_downloads -> {
        navigateTo(MokoDownloadsController(context, tdlib))
      }
      R.id.moko_btn_vpn_bypass -> {
        MokoPrefs.setVpnBypassProxyEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_background_connection -> {
        MokoPrefs.setBackgroundConnectionEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_disable_silent_pin_notifications -> {
        MokoPrefs.setDisableSilentPinNotificationsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_reset -> {
        MokoPrefs.resetAll(context)
        adapter.updateValuedSettingById(R.id.moko_btn_declutter_links)
        adapter.updateValuedSettingById(R.id.moko_btn_web_preview_replacements)
        adapter.updateValuedSettingById(R.id.moko_btn_square_avatars)
        adapter.updateValuedSettingById(R.id.moko_btn_declutter_ui)
        adapter.updateValuedSettingById(R.id.moko_btn_predictive_back)
        adapter.updateValuedSettingById(R.id.moko_btn_high_res_photos)
        adapter.updateValuedSettingById(R.id.moko_btn_round_videos)
        adapter.updateValuedSettingById(R.id.moko_btn_sticker_timestamps)
        adapter.updateValuedSettingById(R.id.moko_btn_message_seconds)
        adapter.updateValuedSettingById(R.id.moko_btn_service_message_time)
        adapter.updateValuedSettingById(R.id.moko_btn_sticker_scale)
        adapter.updateValuedSettingById(R.id.moko_btn_message_details)
        adapter.updateValuedSettingById(R.id.moko_btn_swipe_actions)
        adapter.updateValuedSettingById(R.id.moko_btn_channel_bar)
        adapter.updateValuedSettingById(R.id.moko_btn_vpn_bypass)
        adapter.updateValuedSettingById(R.id.moko_btn_background_connection)
        adapter.updateValuedSettingById(R.id.moko_btn_disable_silent_pin_notifications)
        UI.showToast(R.string.moko_reset_prefs_done, 0)
      }
    }
  }
}
