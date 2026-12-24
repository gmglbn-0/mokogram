package dev.mokogram

import android.content.Context
import android.widget.Toast
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.data.TGMessage
import org.thunderdog.challegram.data.TGMessageMedia
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.unsorted.Settings
import tgx.td.textOrCaption
import java.util.concurrent.atomic.AtomicInteger

/**
 * Additional message swipe quick actions (Edit, Saved Messages, Copy) and shared settings UI.
 */
object MokoSwipeActions {
  private val generationCounter = AtomicInteger(0)

  @JvmStatic
  fun getGeneration(): Int = generationCounter.get()

  @JvmStatic
  fun bumpGeneration() {
    generationCounter.incrementAndGet()
  }

  @JvmStatic
  fun hasLeftSwipeActions(context: Context): Boolean = false

  @JvmStatic
  fun formatSummary(context: Context): String {
    val parts = ArrayList<String>(5)
    if (Settings.instance().needChatQuickReply()) {
      parts.add(Lang.getString(R.string.QuickActionSettingReply))
    }
    if (MokoPrefs.isQuickActionEditEnabled(context)) {
      parts.add(Lang.getString(R.string.edit))
    }
    if (MokoPrefs.isQuickActionCopyEnabled(context)) {
      parts.add(Lang.getString(R.string.Copy))
    }
    if (Settings.instance().needChatQuickShare()) {
      parts.add(Lang.getString(R.string.QuickActionSettingShare))
    }
    if (MokoPrefs.isQuickActionSavedMessagesEnabled(context)) {
      parts.add(Lang.getString(R.string.SavedMessages))
    }
    if (parts.isEmpty()) {
      return Lang.getString(R.string.QuickActionSettingNone)
    }
    val separator = Lang.getConcatSeparator()
    val builder = StringBuilder()
    for (i in parts.indices) {
      if (i > 0) builder.append(separator)
      builder.append(parts[i])
    }
    return builder.toString()
  }

  @JvmStatic
  fun showDialog(controller: ViewController<*>, onUpdated: Runnable) {
    val context = controller.context()
    val items = arrayOf(
      ListItem(
        ListItem.TYPE_CHECKBOX_OPTION,
        R.id.btn_messageReply,
        0,
        R.string.Reply,
        R.id.btn_messageReply,
        Settings.instance().needChatQuickReply()
      ),
      ListItem(
        ListItem.TYPE_CHECKBOX_OPTION,
        R.id.btn_messageEdit,
        0,
        R.string.edit,
        R.id.btn_messageEdit,
        MokoPrefs.isQuickActionEditEnabled(context)
      ),
      ListItem(
        ListItem.TYPE_CHECKBOX_OPTION,
        R.id.btn_messageCopy,
        0,
        R.string.Copy,
        R.id.btn_messageCopy,
        MokoPrefs.isQuickActionCopyEnabled(context)
      ),
      ListItem(
        ListItem.TYPE_CHECKBOX_OPTION,
        R.id.btn_messageShare,
        0,
        R.string.Share,
        R.id.btn_messageShare,
        Settings.instance().needChatQuickShare()
      ),
      ListItem(
        ListItem.TYPE_CHECKBOX_OPTION,
        R.id.btn_savedMessages,
        0,
        R.string.SavedMessages,
        R.id.btn_savedMessages,
        MokoPrefs.isQuickActionSavedMessagesEnabled(context)
      )
    )
    controller.showSettings(R.id.btn_chatSwipes, items) { _, result ->
      val shareEnabled = result.get(R.id.btn_messageShare) == R.id.btn_messageShare
      val replyEnabled = result.get(R.id.btn_messageReply) == R.id.btn_messageReply
      val editEnabled = result.get(R.id.btn_messageEdit) == R.id.btn_messageEdit
      val copyEnabled = result.get(R.id.btn_messageCopy) == R.id.btn_messageCopy
      val savedEnabled = result.get(R.id.btn_savedMessages) == R.id.btn_savedMessages

      Settings.instance().setDisableChatQuickActions(!shareEnabled, !replyEnabled)
      MokoPrefs.setQuickActionEditEnabled(context, editEnabled)
      MokoPrefs.setQuickActionCopyEnabled(context, copyEnabled)
      MokoPrefs.setQuickActionSavedMessagesEnabled(context, savedEnabled)
      bumpGeneration()
      onUpdated.run()
    }
  }

  @JvmStatic
  fun editMessage(message: TGMessage) {
    var target: TdApi.Message? = null
    if (message is TGMessageMedia) {
      val captionMessageId = message.captionMessageId
      if (captionMessageId != 0L) {
        target = message.getMessage(captionMessageId)
      }
    }
    if (target == null) {
      target = message.newestMessage
    }
    val editingMessage = target ?: return
    message.getMessageWithProperties(editingMessage) { msgWithProps ->
      message.runOnUiThreadOptional {
        message.messagesController().editMessage(msgWithProps)
      }
    }
  }

  @JvmStatic
  fun copyMessage(message: TGMessage) {
    var target: TdApi.Message? = null
    if (message is TGMessageMedia) {
      val captionMessageId = message.captionMessageId
      if (captionMessageId != 0L) {
        target = message.getMessage(captionMessageId)
      }
    }
    if (target == null) {
      target = message.newestMessage
    }
    val text = if (message.isTranslated) {
      message.translatedText
    } else {
      target?.content.textOrCaption()
    }
    if (text != null) {
      UI.copyText(TD.toCopyText(text), R.string.CopiedText)
    }
  }

  @JvmStatic
  fun forwardToSavedMessages(tdlib: Tdlib, fromChatId: Long, messages: Array<TdApi.Message>?) {
    if (messages == null || messages.isEmpty()) return
    val messageIds = LongArray(messages.size) { messages[it].id }
    val sendForward = Runnable {
      val selfChatId = tdlib.selfChatId()
      if (selfChatId == 0L) return@Runnable
      tdlib.client().send(
        TdApi.ForwardMessages(selfChatId, null, fromChatId, messageIds, null, false, false)
      ) { result ->
        if (result.constructor == TdApi.Messages.CONSTRUCTOR) {
          UI.showToast(R.string.moko_swipe_saved_done, Toast.LENGTH_SHORT)
        } else if (result.constructor == TdApi.Error.CONSTRUCTOR) {
          UI.showError(result)
        }
      }
    }
    if (tdlib.selfChat() != null) {
      sendForward.run()
    } else {
      tdlib.client().send(TdApi.CreatePrivateChat(tdlib.myUserId(), false)) { result ->
        if (result.constructor == TdApi.Chat.CONSTRUCTOR) {
          sendForward.run()
        } else if (result.constructor == TdApi.Error.CONSTRUCTOR) {
          UI.showError(result)
        }
      }
    }
  }
}
