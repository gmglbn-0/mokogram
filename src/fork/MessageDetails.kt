package dev.mokogram

import android.app.AlertDialog
import android.widget.ScrollView
import android.widget.TextView
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Formats and displays detailed message and media metadata in a clean dialog.
 */
object MessageDetails {
  private val isoUtc = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
  }

  private fun formatDate(unixSeconds: Int): String {
    if (unixSeconds <= 0) return "-"
    val date = Date(unixSeconds.toLong() * 1000L)
    val local = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(date)
    return "$local (${isoUtc.format(date)})"
  }

  private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KiB (%d B)", kb, bytes)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MiB (%d B)", mb, bytes)
    return String.format(Locale.US, "%.2f GiB (%d B)", mb / 1024.0, bytes)
  }

  @JvmStatic
  fun buildSummary(msg: TdApi.Message): String {
    val lines = mutableListOf<String>()
    lines += "Message ID: ${msg.id}"
    lines += "Chat ID: ${msg.chatId}"
    when (val sender = msg.senderId) {
      is TdApi.MessageSenderUser -> lines += "Sender User ID: ${sender.userId}"
      is TdApi.MessageSenderChat -> lines += "Sender Chat ID: ${sender.chatId}"
    }
    lines += "Sent: ${formatDate(msg.date)}"
    if (msg.editDate > 0) {
      lines += "Edited: ${formatDate(msg.editDate)}"
    }
    if (msg.mediaAlbumId != 0L) {
      lines += "Album ID: ${msg.mediaAlbumId}"
    }
    msg.authorSignature?.takeIf { it.isNotEmpty() }?.let {
      lines += "Author: $it"
    }
    msg.content?.let { content ->
      lines += "Content: ${content.javaClass.simpleName}"
      appendMediaDetails(lines, content)
    }
    return lines.joinToString("\n")
  }

  private fun appendMediaDetails(lines: MutableList<String>, content: TdApi.MessageContent) {
    when (content) {
      is TdApi.MessagePhoto -> {
        val largest = content.photo.sizes.maxByOrNull { it.width * it.height }
        if (largest != null) {
          lines += "Dimensions: ${largest.width} × ${largest.height}"
          appendFile(lines, largest.photo)
        }
      }
      is TdApi.MessageVideo -> {
        val v = content.video
        lines += "File name: ${v.fileName}"
        lines += "MIME type: ${v.mimeType}"
        lines += "Dimensions: ${v.width} × ${v.height}"
        lines += "Duration: ${v.duration}s"
        lines += "Streaming: ${v.supportsStreaming}"
        appendFile(lines, v.video)
      }
      is TdApi.MessageAnimation -> {
        val a = content.animation
        lines += "File name: ${a.fileName}"
        lines += "MIME type: ${a.mimeType}"
        lines += "Dimensions: ${a.width} × ${a.height}"
        lines += "Duration: ${a.duration}s"
        appendFile(lines, a.animation)
      }
      is TdApi.MessageDocument -> {
        val d = content.document
        lines += "File name: ${d.fileName}"
        lines += "MIME type: ${d.mimeType}"
        appendFile(lines, d.document)
      }
      is TdApi.MessageAudio -> {
        val a = content.audio
        lines += "Title: ${a.title}"
        lines += "Performer: ${a.performer}"
        lines += "File name: ${a.fileName}"
        lines += "MIME type: ${a.mimeType}"
        lines += "Duration: ${a.duration}s"
        appendFile(lines, a.audio)
      }
      is TdApi.MessageVoiceNote -> {
        val v = content.voiceNote
        lines += "MIME type: ${v.mimeType}"
        lines += "Duration: ${v.duration}s"
        appendFile(lines, v.voice)
      }
      is TdApi.MessageVideoNote -> {
        val v = content.videoNote
        lines += "Diameter: ${v.length}px"
        lines += "Duration: ${v.duration}s"
        appendFile(lines, v.video)
      }
      is TdApi.MessageSticker -> {
        val s = content.sticker
        lines += "Emoji: ${s.emoji}"
        lines += "Set ID: ${s.setId}"
        lines += "Dimensions: ${s.width} × ${s.height}"
        lines += "Format: ${s.format.javaClass.simpleName}"
        appendFile(lines, s.sticker)
      }
    }
  }

  private fun appendFile(lines: MutableList<String>, file: TdApi.File?) {
    if (file == null) return
    val size = if (file.size > 0) file.size else file.expectedSize
    if (size > 0) {
      lines += "Size: ${formatBytes(size)}"
    }
    lines += "File ID: ${file.id}"
    file.remote?.id?.takeIf { it.isNotEmpty() }?.let {
      lines += "Remote ID: $it"
    }
    file.remote?.uniqueId?.takeIf { it.isNotEmpty() }?.let {
      lines += "Unique ID: $it"
    }
  }

  @JvmStatic
  fun show(controller: ViewController<*>, msg: TdApi.Message) {
    val context = controller.context()
    val text = buildSummary(msg)

    val tv = TextView(context).apply {
      setText(text)
      setTextIsSelectable(true)
      textSize = 14f
      val pad = Screen.dp(20f)
      setPadding(pad, Screen.dp(12f), pad, Screen.dp(8f))
    }
    val scroll = ScrollView(context).apply {
      addView(tv)
    }

    AlertDialog.Builder(context)
      .setTitle(Lang.getString(R.string.moko_message_details_title))
      .setView(scroll)
      .setPositiveButton(android.R.string.copy) { _, _ ->
        UI.copyText(text, R.string.moko_message_details_copied)
      }
      .setNegativeButton(android.R.string.ok, null)
      .show()
  }
}
