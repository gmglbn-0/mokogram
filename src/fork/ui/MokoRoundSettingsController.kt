package dev.mokogram.ui

import android.content.Context
import android.view.View
import android.widget.Toast
import dev.mokogram.MokoPrefs
import dev.mokogram.round.MokoRoundConfig
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Settings screen for Mokogram's opt-in Pro Round Videos Recorder (Camera2 + GL).
 */
class MokoRoundSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener {

  private lateinit var adapter: SettingsAdapter

  override fun getId(): Int = R.id.moko_controller_round_videos

  override fun getName(): CharSequence = Lang.getString(R.string.moko_round_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    val supported = MokoRoundConfig.isCamera2Supported(context)
    val legacyOnly = supported && MokoRoundConfig.isCamera2LegacyOnly(context)

    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          R.id.moko_btn_round_enable -> {
            view.setEnabled(supported)
            view.toggler.setRadioEnabled(
              supported && MokoPrefs.isProRoundRecorderEnabled(context),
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
        }
      }
    }

    val items = mutableListOf(
      ListItem(ListItem.TYPE_EMPTY_OFFSET_SMALL),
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

    adapter.setItems(items, false)
    recyclerView.adapter = adapter
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_btn_round_enable -> {
        if (!MokoRoundConfig.isCamera2Supported(context)) {
          UI.showToast(R.string.moko_round_unsupported, Toast.LENGTH_SHORT)
          return
        }
        MokoPrefs.setProRoundRecorderEnabled(context, adapter.toggleView(v))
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
    }
  }
}
