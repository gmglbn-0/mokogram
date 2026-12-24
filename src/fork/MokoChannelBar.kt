package dev.mokogram

import android.content.Context
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.chat.ChatBottomBarView
import org.thunderdog.challegram.core.Lang
import java.util.concurrent.atomic.AtomicInteger

/**
 * Resolves customizable actions for channel bottom bars.
 */
object MokoChannelBar {
  const val KEY_DISCUSS = "discuss"
  const val KEY_MUTE = "mute"
  const val KEY_DIRECT_MESSAGES = "direct_messages"
  const val KEY_SEARCH = "search"

  private val generationCounter = AtomicInteger(0)

  @JvmStatic
  fun getGeneration(): Int = generationCounter.get()

  @JvmStatic
  fun bumpGeneration() {
    generationCounter.incrementAndGet()
  }

  @JvmStatic
  fun buildActions(
    context: Context,
    linkedChatId: Long,
    notificationsEnabled: Boolean,
    hasDirectMessages: Boolean,
    directMessagesChatId: Long,
    canSearch: Boolean
  ): List<ChatBottomBarView.Action> {
    if (MokoPrefs.isChannelBarHidden(context)) {
      return emptyList()
    }
    val actions = ArrayList<ChatBottomBarView.Action>(4)
    for (key in MokoPrefs.getChannelBarOrder(context)) {
      if (!MokoPrefs.isChannelBarActionEnabled(context, key)) continue
      when (key) {
        KEY_DISCUSS -> {
          if (linkedChatId != 0L) {
            actions.add(
              ChatBottomBarView.Action(
                R.id.btn_openLinkedChat,
                Lang.getString(R.string.Discuss),
                null,
                R.drawable.baseline_chat_bubble_24,
                linkedChatId
              )
            )
          }
        }
        KEY_MUTE -> {
          actions.add(
            ChatBottomBarView.Action(
              R.id.btn_mute,
              Lang.getString(if (notificationsEnabled) R.string.Mute else R.string.Unmute),
              null,
              if (notificationsEnabled) R.drawable.baseline_notifications_off_24 else R.drawable.baseline_notifications_active_24,
              0L
            )
          )
        }
        KEY_DIRECT_MESSAGES -> {
          if (hasDirectMessages) {
            actions.add(
              ChatBottomBarView.Action(
                R.id.btn_openDirectMessages,
                Lang.getString(R.string.DirectMessages),
                Lang.getString(R.string.Message),
                R.drawable.baseline_forum_24,
                directMessagesChatId
              )
            )
          }
        }
        KEY_SEARCH -> {
          if (canSearch) {
            actions.add(
              ChatBottomBarView.Action(
                R.id.btn_search,
                Lang.getString(R.string.Search),
                null,
                R.drawable.baseline_search_24,
                0L
              )
            )
          }
        }
      }
    }
    return actions
  }

  @JvmStatic
  fun formatSummary(context: Context): String {
    if (MokoPrefs.isChannelBarHidden(context)) {
      return Lang.getString(R.string.moko_channel_bar_summary_hidden)
    }
    val parts = ArrayList<String>(4)
    for (key in MokoPrefs.getChannelBarOrder(context)) {
      if (!MokoPrefs.isChannelBarActionEnabled(context, key)) continue
      val labelRes = when (key) {
        KEY_DISCUSS -> R.string.Discuss
        KEY_MUTE -> R.string.Mute
        KEY_DIRECT_MESSAGES -> R.string.DirectMessages
        KEY_SEARCH -> R.string.Search
        else -> 0
      }
      if (labelRes != 0) {
        parts.add(Lang.getString(labelRes))
      }
    }
    if (parts.isEmpty()) {
      return Lang.getString(R.string.moko_channel_bar_summary_hidden)
    }
    val separator = Lang.getConcatSeparator()
    val builder = StringBuilder()
    for (i in parts.indices) {
      if (i > 0) builder.append(separator)
      builder.append(parts[i])
    }
    return builder.toString()
  }
}
