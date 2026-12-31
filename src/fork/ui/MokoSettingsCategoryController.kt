package dev.mokogram.ui

import android.content.Context
import android.view.View
import android.widget.Toast
import dev.mokogram.MokoBackgroundService
import dev.mokogram.MokoBackupManager
import dev.mokogram.MokoChannelBar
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
 * Parameterized category sub-screen for Mokogram settings.
 */
class MokoSettingsCategoryController(
  context: Context,
  tdlib: Tdlib,
  private val category: Category
) : RecyclerViewController<Void>(context, tdlib), View.OnClickListener {

  enum class Category(val titleRes: Int) {
    APPEARANCE(R.string.moko_cat_appearance),
    CHATS(R.string.moko_cat_chats),
    MEDIA(R.string.moko_cat_media),
    LINKS_PRIVACY(R.string.moko_cat_links_privacy),
    NOTIFICATIONS_NETWORK(R.string.moko_cat_notifications_network)
  }

  private lateinit var adapter: SettingsAdapter

  override fun getId(): Int = R.id.moko_controller_settings_category

  override fun getName(): CharSequence = Lang.getString(category.titleRes)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    MokoBackupManager.ensureAutoSyncListener(context)
    val camera2Supported = MokoRoundConfig.isCamera2Supported(context)

    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          // Appearance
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
          R.id.moko_btn_channel_bar -> {
            view.setData(MokoChannelBar.formatSummary(context))
          }

          // Chats
          R.id.moko_btn_message_seconds -> {
            view.toggler.setRadioEnabled(MokoPrefs.isShowMessageSecondsEnabled(context), isUpdate)
          }
          R.id.moko_btn_service_message_time -> {
            view.toggler.setRadioEnabled(MokoPrefs.isServiceMessageTimeEnabled(context), isUpdate)
          }
          R.id.moko_btn_sticker_timestamps -> {
            view.toggler.setRadioEnabled(MokoPrefs.isHideStickerTimestampsEnabled(context), isUpdate)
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
          R.id.moko_btn_transcription -> {
            view.setData(MokoTranscriptionSettingsController.formatSummary(context))
          }

          // Media & Camera (with inlined Round Videos)
          R.id.moko_btn_high_res_photos -> {
            view.toggler.setRadioEnabled(MokoPrefs.isHighResPhotosEnabled(context), isUpdate)
          }
          R.id.moko_btn_round_enable -> {
            view.setEnabled(camera2Supported)
            view.toggler.setRadioEnabled(
              camera2Supported && MokoPrefs.isProRoundRecorderEnabled(context),
              isUpdate
            )
          }
          R.id.moko_btn_round_resolution -> {
            val res = MokoRoundConfig.getResolution(context)
            val labelRes = when (res) {
              MokoRoundConfig.RES_STANDARD -> R.string.moko_round_res_384
              MokoRoundConfig.RES_HIGH -> R.string.moko_round_res_480
              else -> R.string.moko_round_res_640
            }
            view.setData(Lang.getString(labelRes))
          }
          R.id.moko_btn_round_fps -> {
            val fps = MokoRoundConfig.getTargetFps(context)
            view.setData(
              Lang.getString(
                if (fps == MokoRoundConfig.FPS_30) R.string.moko_round_fps_30 else R.string.moko_round_fps_60
              )
            )
          }
          R.id.moko_btn_round_stabilization -> {
            view.toggler.setRadioEnabled(MokoPrefs.isRoundStabilizationEnabled(context), isUpdate)
          }
          R.id.moko_btn_round_supersample_on_send -> {
            view.toggler.setRadioEnabled(MokoPrefs.isRoundSupersampleOnSendEnabled(context), isUpdate)
          }
          R.id.moko_btn_round_audio_hq -> {
            view.toggler.setRadioEnabled(MokoPrefs.isRoundAudioHighQuality(context), isUpdate)
          }
          R.id.moko_btn_round_mirror_front -> {
            view.toggler.setRadioEnabled(MokoPrefs.isRoundMirrorFrontEnabled(context), isUpdate)
          }
          R.id.moko_btn_round_double_tap_flip -> {
            view.toggler.setRadioEnabled(MokoPrefs.isRoundDoubleTapFlipEnabled(context), isUpdate)
          }

          // Links & Privacy
          R.id.moko_btn_hide_phone -> {
            view.toggler.setRadioEnabled(Settings.instance().needHidePhoneNumber(), isUpdate)
          }
          R.id.moko_btn_declutter_links -> {
            view.toggler.setRadioEnabled(MokoPrefs.isDeclutterLinksEnabled(context), isUpdate)
          }
          R.id.moko_btn_web_preview_replacements -> {
            val enabled = MokoPrefs.isWebPreviewReplacementsEnabled(context)
            val label = if (enabled) {
              val count = MokoPrefs.getWebPreviewRules(context).size
              "${Lang.getString(R.string.moko_state_on)} · $count"
            } else {
              Lang.getString(R.string.moko_state_off)
            }
            view.setData(label)
          }

          // Notifications & Network
          R.id.moko_btn_disable_silent_pin_notifications -> {
            view.toggler.setRadioEnabled(MokoPrefs.isDisableSilentPinNotificationsEnabled(context), isUpdate)
          }
          R.id.moko_btn_vpn_bypass -> {
            view.toggler.setRadioEnabled(MokoPrefs.isVpnBypassProxyEnabled(context), isUpdate)
          }
          R.id.moko_btn_background_connection -> {
            view.toggler.setRadioEnabled(MokoPrefs.isBackgroundConnectionEnabled(context), isUpdate)
          }
          R.id.moko_btn_battery_optimization -> {
            val unrestricted = MokoBackgroundService.isIgnoringBatteryOptimizations(context)
            view.setData(
              if (unrestricted) R.string.moko_battery_unrestricted else R.string.moko_battery_optimized
            )
          }
        }
      }
    }

    adapter.setItems(buildItems(), false)
    recyclerView.adapter = adapter
  }

  private fun buildItems(): List<ListItem> = when (category) {
    Category.APPEARANCE -> listOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_interface),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_square_avatars, 0, R.string.moko_pref_square_avatars),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_declutter_ui, 0, R.string.moko_pref_declutter_ui),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_predictive_back, 0, R.string.moko_pref_predictive_back),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_layout),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_drawer_settings, 0, R.string.moko_pref_drawer_settings),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_channel_bar, 0, R.string.moko_pref_channel_bar),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_layout_note),
    )

    Category.CHATS -> listOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_timestamps),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_message_seconds, 0, R.string.moko_pref_message_seconds),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_service_message_time, 0, R.string.moko_pref_service_message_time),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_sticker_timestamps, 0, R.string.moko_pref_sticker_timestamps),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_messages_stickers),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_sticker_scale, 0, R.string.moko_pref_sticker_scale),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_message_details, 0, R.string.moko_pref_message_details),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_swipe_actions, 0, R.string.ChatQuickActions),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_transcription, 0, R.string.moko_pref_transcription),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_phase_note),
    )

    Category.MEDIA -> buildMediaItems()

    Category.LINKS_PRIVACY -> listOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_privacy),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_hide_phone, 0, R.string.moko_pref_hide_phone),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_hide_phone_note),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_links),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_declutter_links, 0, R.string.moko_pref_declutter_links),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_declutter_links_note),

      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_web_preview_replacements, 0, R.string.moko_pref_web_preview_replacements),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_web_preview_short_note),
    )

    Category.NOTIFICATIONS_NETWORK -> listOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_notifications),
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
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_battery_optimization, 0, R.string.moko_pref_battery_optimization),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_background_connection_note),
    )
  }

  private fun buildMediaItems(): List<ListItem> {
    val supported = MokoRoundConfig.isCamera2Supported(context)
    val legacyOnly = supported && MokoRoundConfig.isCamera2LegacyOnly(context)
    val proEnabled = supported && MokoPrefs.isProRoundRecorderEnabled(context)

    val items = mutableListOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_photos),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_high_res_photos, 0, R.string.moko_pref_high_res_photos),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_pref_high_res_photos_note),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_round_title),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_round_enable, 0, R.string.moko_round_enable),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(
        ListItem.TYPE_DESCRIPTION,
        0,
        0,
        if (!supported) R.string.moko_round_unsupported else R.string.moko_round_enable_note
      )
    )

    if (legacyOnly) {
      items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_round_legacy_warning))
    }

    if (proEnabled) {
      items.addAll(
        listOf(
          ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_round_section_quality),
          ListItem(ListItem.TYPE_SHADOW_TOP),
          ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_round_resolution, 0, R.string.moko_round_resolution),
          ListItem(ListItem.TYPE_SEPARATOR),
          ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_round_fps, 0, R.string.moko_round_fps),
          ListItem(ListItem.TYPE_SEPARATOR),
          ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_round_stabilization, 0, R.string.moko_round_stabilization),
          ListItem(ListItem.TYPE_SEPARATOR),
          ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_round_supersample_on_send, 0, R.string.moko_round_supersample_on_send),
          ListItem(ListItem.TYPE_SHADOW_BOTTOM),
          ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_round_supersample_on_send_note),

          ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_round_section_camera),
          ListItem(ListItem.TYPE_SHADOW_TOP),
          ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_round_audio_hq, 0, R.string.moko_round_audio_hq),
          ListItem(ListItem.TYPE_SEPARATOR),
          ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_round_mirror_front, 0, R.string.moko_round_mirror_front),
          ListItem(ListItem.TYPE_SEPARATOR),
          ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_round_double_tap_flip, 0, R.string.moko_round_double_tap_flip),
          ListItem(ListItem.TYPE_SHADOW_BOTTOM)
        )
      )
    }

    return items
  }

  override fun onFocus() {
    super.onFocus()
    if (!::adapter.isInitialized) return
    when (category) {
      Category.APPEARANCE -> adapter.updateValuedSettingById(R.id.moko_btn_channel_bar)
      Category.CHATS -> {
        adapter.updateValuedSettingById(R.id.moko_btn_swipe_actions)
        adapter.updateValuedSettingById(R.id.moko_btn_transcription)
      }
      Category.LINKS_PRIVACY -> adapter.updateValuedSettingById(R.id.moko_btn_web_preview_replacements)
      Category.NOTIFICATIONS_NETWORK -> adapter.updateValuedSettingById(R.id.moko_btn_battery_optimization)
      else -> Unit
    }
  }

  override fun onClick(v: View) {
    when (v.id) {
      // Appearance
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
      R.id.moko_btn_channel_bar -> {
        navigateTo(MokoChannelBarSettingsController(context, tdlib))
      }

      // Chats
      R.id.moko_btn_message_seconds -> {
        MokoPrefs.setShowMessageSecondsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_service_message_time -> {
        MokoPrefs.setServiceMessageTimeEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_sticker_timestamps -> {
        MokoPrefs.setHideStickerTimestampsEnabled(context, adapter.toggleView(v))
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
      R.id.moko_btn_transcription -> {
        navigateTo(MokoTranscriptionSettingsController(context, tdlib))
      }

      // Media & Camera
      R.id.moko_btn_high_res_photos -> {
        MokoPrefs.setHighResPhotosEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_round_enable -> {
        if (!MokoRoundConfig.isCamera2Supported(context)) {
          UI.showToast(R.string.moko_round_unsupported, Toast.LENGTH_SHORT)
          return
        }
        MokoPrefs.setProRoundRecorderEnabled(context, adapter.toggleView(v))
        adapter.setItems(buildMediaItems(), false)
      }
      R.id.moko_btn_round_resolution -> {
        val values = intArrayOf(
          MokoRoundConfig.RES_STANDARD,
          MokoRoundConfig.RES_HIGH,
          MokoRoundConfig.RES_ULTRA
        )
        val labels = arrayOf(
          Lang.getString(R.string.moko_round_res_384),
          Lang.getString(R.string.moko_round_res_480),
          Lang.getString(R.string.moko_round_res_640)
        )
        showOptions(Lang.getString(R.string.moko_round_resolution), values, labels, null, null) { _, selected ->
          MokoPrefs.setRoundVideoResolution(context, selected)
          adapter.updateValuedSettingById(R.id.moko_btn_round_resolution)
          true
        }
      }
      R.id.moko_btn_round_fps -> {
        val values = intArrayOf(MokoRoundConfig.FPS_30, MokoRoundConfig.FPS_60)
        val labels = arrayOf(
          Lang.getString(R.string.moko_round_fps_30),
          Lang.getString(R.string.moko_round_fps_60)
        )
        showOptions(Lang.getString(R.string.moko_round_fps), values, labels, null, null) { _, selected ->
          MokoPrefs.setRoundVideoFps(context, selected)
          adapter.updateValuedSettingById(R.id.moko_btn_round_fps)
          true
        }
      }
      R.id.moko_btn_round_stabilization -> {
        MokoPrefs.setRoundStabilizationEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_round_supersample_on_send -> {
        MokoPrefs.setRoundSupersampleOnSendEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_round_audio_hq -> {
        MokoPrefs.setRoundAudioHighQuality(context, adapter.toggleView(v))
      }
      R.id.moko_btn_round_mirror_front -> {
        MokoPrefs.setRoundMirrorFrontEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_round_double_tap_flip -> {
        MokoPrefs.setRoundDoubleTapFlipEnabled(context, adapter.toggleView(v))
      }

      // Links & Privacy
      R.id.moko_btn_hide_phone -> {
        Settings.instance().setHidePhoneNumber(adapter.toggleView(v))
      }
      R.id.moko_btn_declutter_links -> {
        MokoPrefs.setDeclutterLinksEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_web_preview_replacements -> {
        navigateTo(MokoWebPreviewSettingsController(context, tdlib))
      }

      // Notifications & Network
      R.id.moko_btn_disable_silent_pin_notifications -> {
        MokoPrefs.setDisableSilentPinNotificationsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_vpn_bypass -> {
        MokoPrefs.setVpnBypassProxyEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_background_connection -> {
        MokoPrefs.setBackgroundConnectionEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_battery_optimization -> {
        MokoBackgroundService.requestIgnoreBatteryOptimizations(context)
      }
    }
  }
}
