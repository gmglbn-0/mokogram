package dev.mokogram.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import dev.mokogram.MokoPrefs
import dev.mokogram.whisper.MokoWhisperEngine
import dev.mokogram.whisper.MokoWhisperModelManager
import dev.mokogram.whisper.MokoWhisperNative
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Settings screen for voice and video note speech recognition:
 * - Engine mode (Off / Auto / Telegram only / Local Whisper)
 * - Whisper language selection
 * - On-device GGML model manager + custom HuggingFace / direct URL models
 */
class MokoTranscriptionSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib),
  View.OnClickListener,
  MokoWhisperModelManager.Listener {

  private lateinit var adapter: SettingsAdapter

  override fun getId(): Int = R.id.moko_controller_transcription

  override fun getName(): CharSequence = Lang.getString(R.string.moko_transcription_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          R.id.moko_btn_transcription_mode -> {
            view.setData(formatModeLabel(MokoPrefs.getTranscriptionMode(context)))
          }
          R.id.moko_btn_whisper_language -> {
            view.setData(formatLanguageLabel(MokoPrefs.getWhisperLanguage(context)))
          }
          R.id.moko_btn_whisper_model -> {
            val model = item.data as? MokoWhisperModelManager.ModelEntry ?: return
            view.setData(buildModelStatus(model))
          }
        }
      }
    }

    adapter.setItems(buildItems(), false)
    recyclerView.adapter = adapter
    MokoWhisperModelManager.addListener(this)
  }

  override fun destroy() {
    MokoWhisperModelManager.removeListener(this)
    super.destroy()
  }

  override fun onModelsChanged() {
    if (!::adapter.isInitialized) return
    adapter.setItems(buildItems(), false)
  }

  private fun buildItems(): List<ListItem> {
    val items = mutableListOf<ListItem>()
    val whisperSupported = MokoWhisperNative.isSupported()
    val mode = MokoPrefs.getTranscriptionMode(context)

    items.add(ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_transcription_section_general))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    items.add(
      ListItem(
        ListItem.TYPE_VALUED_SETTING_COMPACT,
        R.id.moko_btn_transcription_mode,
        0,
        R.string.moko_transcription_mode
      )
    )
    if (whisperSupported && mode != MokoPrefs.TRANSCRIPTION_MODE_OFF && mode != MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM) {
      items.add(ListItem(ListItem.TYPE_SEPARATOR))
      items.add(
        ListItem(
          ListItem.TYPE_VALUED_SETTING_COMPACT,
          R.id.moko_btn_whisper_language,
          0,
          R.string.moko_whisper_language
        )
      )
    }
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
    items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_transcription_mode_note))

    if (!whisperSupported) {
      items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_whisper_unsupported))
      return items
    }

    if (mode != MokoPrefs.TRANSCRIPTION_MODE_OFF && mode != MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM) {
      items.add(ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_whisper_section_models))
      items.add(ListItem(ListItem.TYPE_SHADOW_TOP))

      val models = MokoWhisperModelManager.getAllModels(context)
      models.forEachIndexed { index, model ->
        if (index > 0) {
          items.add(ListItem(ListItem.TYPE_SEPARATOR))
        }
        items.add(
          ListItem(
            ListItem.TYPE_VALUED_SETTING_COMPACT,
            R.id.moko_btn_whisper_model,
            0,
            model.name,
            false
          ).setData(model)
        )
      }

      items.add(ListItem(ListItem.TYPE_SEPARATOR))
      items.add(
        ListItem(
          ListItem.TYPE_SETTING,
          R.id.moko_btn_whisper_add_custom,
          R.drawable.baseline_add_24,
          R.string.moko_whisper_add_custom
        )
      )
      items.add(ListItem(ListItem.TYPE_SEPARATOR))
      items.add(
        ListItem(
          ListItem.TYPE_SETTING,
          R.id.moko_btn_whisper_clear_cache,
          R.drawable.baseline_delete_24,
          R.string.moko_whisper_clear_cache
        )
      )
      items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
      items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_whisper_models_note))
    }

    return items
  }

  private fun buildModelStatus(model: MokoWhisperModelManager.ModelEntry): String {
    val progress = MokoWhisperModelManager.getDownloadProgress(model.id)
    if (progress != null) {
      val pct = progress.percent
      val dlStr = MokoWhisperModelManager.formatBytes(progress.downloadedBytes)
      return if (pct >= 0 && progress.totalBytes > 0L) {
        val totalStr = MokoWhisperModelManager.formatBytes(progress.totalBytes)
        "${Lang.getString(R.string.moko_whisper_model_downloading)} $pct% ($dlStr / $totalStr) · Tap to cancel"
      } else {
        "${Lang.getString(R.string.moko_whisper_model_downloading)} ($dlStr) · Tap to cancel"
      }
    }

    if (MokoWhisperModelManager.isDownloaded(context, model)) {
      val file = MokoWhisperModelManager.getModelFile(context, model)
      val sizeStr = MokoWhisperModelManager.formatBytes(file.length())
      val activeModel = MokoWhisperModelManager.getActiveDownloadedModel(context)
      return if (activeModel?.id == model.id) {
        "${Lang.getString(R.string.moko_whisper_model_active)} · $sizeStr"
      } else {
        "${Lang.getString(R.string.moko_whisper_model_downloaded)} · $sizeStr"
      }
    }

    return "${Lang.getString(R.string.moko_whisper_model_not_downloaded)} · ${model.approxSizeLabel}"
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_btn_transcription_mode -> showModePicker()
      R.id.moko_btn_whisper_language -> showLanguagePicker()
      R.id.moko_btn_whisper_model -> {
        val item = v.tag as? ListItem
        val model = item?.data as? MokoWhisperModelManager.ModelEntry ?: return
        onModelClicked(model)
      }
      R.id.moko_btn_whisper_add_custom -> showAddCustomModelDialog()
      R.id.moko_btn_whisper_clear_cache -> {
        MokoWhisperEngine.clearCache(context)
        UI.showToast(R.string.moko_whisper_clear_cache_done, Toast.LENGTH_SHORT)
      }
    }
  }

  private fun showModePicker() {
    val modes = intArrayOf(
      MokoPrefs.TRANSCRIPTION_MODE_OFF,
      MokoPrefs.TRANSCRIPTION_MODE_AUTO,
      MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM,
      MokoPrefs.TRANSCRIPTION_MODE_LOCAL
    )
    val labels = arrayOf(
      Lang.getString(R.string.moko_transcription_mode_off),
      Lang.getString(R.string.moko_transcription_mode_auto),
      Lang.getString(R.string.moko_transcription_mode_telegram),
      Lang.getString(R.string.moko_transcription_mode_local)
    )
    showOptions(Lang.getString(R.string.moko_transcription_mode), modes, labels, null, null) { _, selected ->
      MokoPrefs.setTranscriptionMode(context, selected)
      if (selected == MokoPrefs.TRANSCRIPTION_MODE_OFF || selected == MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM) {
        MokoWhisperEngine.unloadModel()
      }
      adapter.setItems(buildItems(), false)
      true
    }
  }

  private fun showLanguagePicker() {
    val codes = arrayOf("auto", "ru", "en", "uk", "de", "fr", "es", "ja", "zh")
    val ids = IntArray(codes.size) { it }
    val labels = arrayOf(
      Lang.getString(R.string.moko_whisper_lang_auto),
      "Russian (ru)",
      "English (en)",
      "Ukrainian (uk)",
      "German (de)",
      "French (fr)",
      "Spanish (es)",
      "Japanese (ja)",
      "Chinese (zh)"
    )
    showOptions(Lang.getString(R.string.moko_whisper_language), ids, labels, null, null) { _, index ->
      if (index in codes.indices) {
        MokoPrefs.setWhisperLanguage(context, codes[index])
        adapter.updateValuedSettingById(R.id.moko_btn_whisper_language)
      }
      true
    }
  }

  private fun onModelClicked(model: MokoWhisperModelManager.ModelEntry) {
    if (MokoWhisperModelManager.isDownloading(model.id)) {
      MokoWhisperModelManager.cancelDownload(model.id)
      return
    }

    val downloaded = MokoWhisperModelManager.isDownloaded(context, model)
    if (!downloaded) {
      if (!model.isCustom) {
        startDownload(model)
      } else {
        val options = Options.Builder()
          .title(model.name)
          .info(model.url)
          .item(OptionItem(1, "Download", OptionColor.NORMAL, R.drawable.baseline_file_download_24))
          .item(OptionItem(2, Lang.getString(R.string.moko_whisper_model_remove), OptionColor.RED, R.drawable.baseline_delete_24))
          .cancelItem()
          .build()
        showOptions(options) { _, actionId ->
          when (actionId) {
            1 -> startDownload(model)
            2 -> MokoWhisperModelManager.deleteModel(context, model, true)
          }
          true
        }
      }
      return
    }

    val activeId = MokoWhisperModelManager.getActiveDownloadedModel(context)?.id
    val builder = Options.Builder()
      .title(model.name)
      .info(if (model.isCustom) model.url else model.fileName)
    if (activeId != model.id) {
      builder.item(
        OptionItem(
          1,
          Lang.getString(R.string.moko_whisper_model_set_active),
          OptionColor.NORMAL,
          R.drawable.baseline_check_24
        )
      )
    }
    builder.item(
      OptionItem(
        2,
        Lang.getString(R.string.moko_whisper_model_delete),
        OptionColor.RED,
        R.drawable.baseline_delete_24
      )
    )
    if (model.isCustom) {
      builder.item(
        OptionItem(
          3,
          Lang.getString(R.string.moko_whisper_model_remove),
          OptionColor.RED,
          R.drawable.baseline_delete_24
        )
      )
    }
    builder.cancelItem()

    showOptions(builder.build()) { _, actionId ->
      when (actionId) {
        1 -> {
          MokoPrefs.setWhisperModelId(context, model.id)
          adapter.setItems(buildItems(), false)
        }
        2 -> MokoWhisperModelManager.deleteModel(context, model, false)
        3 -> MokoWhisperModelManager.deleteModel(context, model, true)
      }
      true
    }
  }

  private fun startDownload(model: MokoWhisperModelManager.ModelEntry) {
    MokoWhisperModelManager.downloadModel(context, model) { ok, error ->
      if (!ok && error != null) {
        UI.showToast(error, Toast.LENGTH_LONG)
      }
    }
  }

  private fun showAddCustomModelDialog() {
    val container = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      val pad = Screen.dp(20f)
      setPadding(pad, Screen.dp(12f), pad, Screen.dp(4f))
    }

    val urlInput = EditText(context).apply {
      hint = Lang.getString(R.string.moko_whisper_add_custom_url_hint)
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
      isSingleLine = true
    }

    val nameInput = EditText(context).apply {
      hint = Lang.getString(R.string.moko_whisper_add_custom_name_hint)
      inputType = InputType.TYPE_CLASS_TEXT
      isSingleLine = true
    }

    container.addView(urlInput)
    container.addView(nameInput)

    AlertDialog.Builder(context)
      .setTitle(R.string.moko_whisper_add_custom_title)
      .setView(container)
      .setPositiveButton(android.R.string.ok) { _, _ ->
        val rawUrl = urlInput.text?.toString() ?: ""
        val customName = nameInput.text?.toString()
        val entry = MokoWhisperModelManager.addCustomModel(context, rawUrl, customName)
        if (entry == null) {
          UI.showToast(R.string.moko_whisper_add_custom_invalid, Toast.LENGTH_LONG)
        } else {
          startDownload(entry)
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }

  companion object {
    fun formatModeLabel(mode: Int): String {
      return when (mode) {
        MokoPrefs.TRANSCRIPTION_MODE_OFF -> Lang.getString(R.string.moko_transcription_mode_off)
        MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM -> Lang.getString(R.string.moko_transcription_mode_telegram)
        MokoPrefs.TRANSCRIPTION_MODE_LOCAL -> Lang.getString(R.string.moko_transcription_mode_local)
        else -> Lang.getString(R.string.moko_transcription_mode_auto)
      }
    }

    fun formatSummary(context: Context): String {
      val mode = MokoPrefs.getTranscriptionMode(context)
      return when (mode) {
        MokoPrefs.TRANSCRIPTION_MODE_OFF -> Lang.getString(R.string.moko_transcription_mode_off)
        MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM -> Lang.getString(R.string.moko_transcription_mode_telegram)
        MokoPrefs.TRANSCRIPTION_MODE_LOCAL -> {
          val active = MokoWhisperModelManager.getActiveDownloadedModel(context)
          if (active != null) "Whisper · ${active.name}" else Lang.getString(R.string.moko_transcription_mode_local)
        }
        else -> {
          val active = MokoWhisperModelManager.getActiveDownloadedModel(context)
          if (active != null) "Auto · ${active.name}" else Lang.getString(R.string.moko_transcription_mode_auto)
        }
      }
    }

    private fun formatLanguageLabel(code: String): String {
      return when (code) {
        "", "auto" -> Lang.getString(R.string.moko_whisper_lang_auto)
        "ru" -> "Russian (ru)"
        "en" -> "English (en)"
        "uk" -> "Ukrainian (uk)"
        "de" -> "German (de)"
        "fr" -> "French (fr)"
        "es" -> "Spanish (es)"
        "ja" -> "Japanese (ja)"
        "zh" -> "Chinese (zh)"
        else -> code
      }
    }
  }
}
