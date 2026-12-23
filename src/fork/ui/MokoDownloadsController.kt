package dev.mokogram.ui

import android.content.Context
import android.view.View
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView
import java.util.Locale

/**
 * Built-in TDLib download manager showing active and recent downloads with pause/resume/remove.
 */
class MokoDownloadsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener {

  private lateinit var adapter: SettingsAdapter
  private var downloads: List<TdApi.FileDownload> = emptyList()
  private var loading: Boolean = true

  override fun getId(): Int = R.id.moko_controller_downloads

  override fun getName(): CharSequence = Lang.getString(R.string.moko_downloads_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        if (item.id == R.id.moko_btn_download_item) {
          val download = item.data as? TdApi.FileDownload ?: return
          view.setData(buildSubtitle(download))
        }
      }
    }
    recyclerView.adapter = adapter
    renderList()
    loadDownloads()
  }

  private fun loadDownloads() {
    loading = true
    tdlib.send(TdApi.SearchFileDownloads("", false, false, "", 50)) { result, error ->
      runOnUiThreadOptional {
        loading = false
        if (result != null) {
          downloads = result.files.toList()
        } else if (error != null) {
          UI.showToast(TD.toErrorString(error), 0)
        }
        renderList()
      }
    }
  }

  private fun renderList() {
    val items = mutableListOf<ListItem>()
    items.add(ListItem(ListItem.TYPE_EMPTY_OFFSET_SMALL))

    if (loading && downloads.isEmpty()) {
      items.add(ListItem(ListItem.TYPE_DESCRIPTION_CENTERED, 0, 0, R.string.moko_downloads_loading))
    } else if (downloads.isEmpty()) {
      items.add(ListItem(ListItem.TYPE_DESCRIPTION_CENTERED, 0, 0, R.string.moko_downloads_empty))
    } else {
      items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
      downloads.forEachIndexed { index, dl ->
        if (index > 0) {
          items.add(ListItem(ListItem.TYPE_SEPARATOR))
        }
        val title = extractTitle(dl)
        items.add(
          ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_download_item, 0, title, false)
            .setData(dl)
        )
      }
      items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
    }

    adapter.setItems(items, false)
  }

  private fun extractTitle(dl: TdApi.FileDownload): String {
    val content = dl.message?.content
    return when (content) {
      is TdApi.MessageDocument -> content.document.fileName.ifBlank { "Document #${dl.fileId}" }
      is TdApi.MessageVideo -> content.video.fileName.ifBlank { "Video #${dl.fileId}" }
      is TdApi.MessageAudio -> content.audio.title.ifBlank { content.audio.fileName.ifBlank { "Audio #${dl.fileId}" } }
      is TdApi.MessageAnimation -> content.animation.fileName.ifBlank { "GIF #${dl.fileId}" }
      is TdApi.MessagePhoto -> "Photo #${dl.fileId}"
      else -> "File #${dl.fileId}"
    }
  }

  private fun buildSubtitle(dl: TdApi.FileDownload): String {
    return when {
      dl.completeDate > 0 -> Lang.getString(R.string.moko_downloads_completed)
      dl.isPaused -> Lang.getString(R.string.moko_downloads_paused)
      else -> Lang.getString(R.string.moko_downloads_downloading)
    } + String.format(Locale.US, " · ID %d", dl.fileId)
  }

  override fun onClick(v: View) {
    if (v.id != R.id.moko_btn_download_item) return
    val item = v.tag as? ListItem ?: return
    val dl = item.data as? TdApi.FileDownload ?: return

    val ids = mutableListOf<Int>()
    val labels = mutableListOf<String>()
    if (dl.completeDate == 0) {
      ids += 1
      labels += Lang.getString(if (dl.isPaused) R.string.moko_downloads_resume else R.string.moko_downloads_pause)
    }
    ids += 2
    labels += Lang.getString(R.string.moko_downloads_remove)

    showOptions(extractTitle(dl), ids.toIntArray(), labels.toTypedArray(), null, null) { _, actionId ->
      when (actionId) {
        1 -> {
          tdlib.send(TdApi.ToggleDownloadIsPaused(dl.fileId, !dl.isPaused)) { _, _ ->
            runOnUiThreadOptional { loadDownloads() }
          }
        }
        2 -> {
          tdlib.send(TdApi.RemoveFileFromDownloads(dl.fileId, false)) { _, _ ->
            runOnUiThreadOptional { loadDownloads() }
          }
        }
      }
      true
    }
  }
}
