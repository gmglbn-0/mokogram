package dev.mokogram.ui

import android.widget.Toast
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.UI

/**
 * Shared helper for personal channel actions:
 * - Long-press context sheet (Copy Link, Change Channel, Remove)
 * - Channel picker backed by TDLib GetSuitablePersonalChats + SetPersonalChat
 */
object MokoPersonalChannelHelper {

  @JvmStatic
  fun showChannelOptions(
    controller: ViewController<*>,
    tdlib: Tdlib,
    chat: TdApi.Chat?,
    isOwnProfile: Boolean
  ): Boolean {
    if (chat == null) return false

    val username = tdlib.chatUsername(chat.id)
    val ids = mutableListOf<Int>()
    val titles = mutableListOf<String>()
    val colors = mutableListOf<Int>()
    val icons = mutableListOf<Int>()

    if (!username.isNullOrEmpty()) {
      ids += R.id.moko_opt_channel_copy_link
      titles += Lang.getString(R.string.CopyLink)
      colors += ViewController.OptionColor.NORMAL
      icons += R.drawable.baseline_content_copy_24
    }

    if (isOwnProfile) {
      ids += R.id.moko_opt_channel_change
      titles += Lang.getString(R.string.moko_change_channel)
      colors += ViewController.OptionColor.NORMAL
      icons += R.drawable.baseline_edit_24

      ids += R.id.moko_opt_channel_remove
      titles += Lang.getString(R.string.Remove)
      colors += ViewController.OptionColor.RED
      icons += R.drawable.baseline_delete_24
    }

    if (ids.isEmpty()) return false

    controller.showOptions(
      chat.title,
      ids.toIntArray(),
      titles.toTypedArray(),
      colors.toIntArray(),
      icons.toIntArray()
    ) { _, id ->
      when (id) {
        R.id.moko_opt_channel_copy_link -> {
          if (!username.isNullOrEmpty()) {
            UI.copyText(tdlib.tMeUrl(username), R.string.CopiedLink)
          }
        }
        R.id.moko_opt_channel_change -> {
          openChannelPicker(controller, tdlib, chat.id)
        }
        R.id.moko_opt_channel_remove -> {
          setPersonalChat(controller, tdlib, 0L)
        }
      }
      true
    }
    return true
  }

  @JvmStatic
  fun openChannelPicker(
    controller: ViewController<*>,
    tdlib: Tdlib,
    currentChatId: Long
  ) {
    tdlib.send(TdApi.GetSuitablePersonalChats()) { chats, error ->
      controller.runOnUiThreadOptional {
        if (error != null) {
          UI.showToast(TD.toErrorString(error), Toast.LENGTH_SHORT)
          return@runOnUiThreadOptional
        }
        val chatIds = chats?.chatIds ?: LongArray(0)
        if (chatIds.isEmpty()) {
          UI.showToast(R.string.moko_no_suitable_channels, Toast.LENGTH_SHORT)
          return@runOnUiThreadOptional
        }

        val ids = mutableListOf<Int>()
        val titles = mutableListOf<String>()
        val colors = mutableListOf<Int>()
        val icons = mutableListOf<Int>()

        chatIds.forEachIndexed { index, chatId ->
          val ch = tdlib.chat(chatId)
          val baseTitle = ch?.title?.takeIf { it.isNotEmpty() } ?: "Channel #$chatId"
          val members = tdlib.chatMemberCount(chatId)
          val suffix = if (members > 0) " (${Lang.pluralMembers(members, 0, true)})" else ""
          val prefix = if (chatId == currentChatId) "✓ " else ""
          ids += index + 1
          titles += "$prefix$baseTitle$suffix"
          colors += if (chatId == currentChatId) ViewController.OptionColor.BLUE else ViewController.OptionColor.NORMAL
          icons += R.drawable.baseline_bullhorn_24
        }

        if (currentChatId != 0L) {
          ids += R.id.moko_opt_channel_remove
          titles += Lang.getString(R.string.Remove)
          colors += ViewController.OptionColor.RED
          icons += R.drawable.baseline_delete_24
        }

        controller.showOptions(
          Lang.getString(R.string.moko_select_channel),
          ids.toIntArray(),
          titles.toTypedArray(),
          colors.toIntArray(),
          icons.toIntArray()
        ) { _, id ->
          if (id == R.id.moko_opt_channel_remove) {
            setPersonalChat(controller, tdlib, 0L)
          } else {
            val idx = id - 1
            if (idx in chatIds.indices) {
              setPersonalChat(controller, tdlib, chatIds[idx])
            }
          }
          true
        }
      }
    }
  }

  @JvmStatic
  fun setPersonalChat(
    controller: ViewController<*>,
    tdlib: Tdlib,
    chatId: Long
  ) {
    tdlib.send(TdApi.SetPersonalChat(chatId)) { _, error ->
      if (error != null) {
        controller.runOnUiThreadOptional {
          UI.showToast(TD.toErrorString(error), Toast.LENGTH_SHORT)
        }
      }
    }
  }
}
