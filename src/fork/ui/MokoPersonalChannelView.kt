package dev.mokogram.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import me.vkryl.core.lambda.Destroyable
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.support.RippleSupport
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.theme.Theme
import org.thunderdog.challegram.theme.ThemeInvalidateListener
import org.thunderdog.challegram.tool.Fonts
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.widget.AvatarView
import org.thunderdog.challegram.widget.NoScrollTextView
import tgx.td.textOrCaption
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Profile personal channel row displayed directly under the user profile header,
 * flush above the Info rows (no shadow gap between channel and @username).
 *
 * Variant 3 layout:
 * - Left 73dp column: 36dp channel avatar centered on the 30dp axis of profile icons (12dp start margin)
 * - Right column (aligned strictly at 73dp, matching SettingView):
 *   - Row 1: Channel title + compact subscriber count pill (with right padding to clear the FAB)
 *   - Row 2: 1-line last post preview (left) + last post timestamp (right)
 */
class MokoPersonalChannelView(
  context: Context,
  themeProvider: ViewController<*>
) : LinearLayout(context), Destroyable, ThemeInvalidateListener {

  companion object {
    const val CUSTOM_VIEW_TYPE = 101
    private const val FIXED_HEIGHT_DP = 72f

    @JvmStatic
    fun measureHeight(): Int = Screen.dp(FIXED_HEIGHT_DP)

    private fun formatCompactCount(count: Int): String {
      return when {
        count >= 1_000_000 -> {
          val v = count / 1_000_000.0
          if (v >= 10.0) String.format(Locale.US, "%.0fM", v)
          else String.format(Locale.US, "%.1fM", v).removeSuffix(".0M").let { if (it.endsWith("M")) it else "${it}M" }
        }
        count >= 10_000 -> String.format(Locale.US, "%.0fK", count / 1_000.0)
        count >= 1_000 -> {
          val v = count / 1_000.0
          val s = String.format(Locale.US, "%.1f", v)
          if (s.endsWith(".0")) "${s.dropLast(2)}K" else "${s}K"
        }
        else -> count.toString()
      }
    }
  }

  private val avatarView: AvatarView
  private val titleView: TextView
  private val subscribersPill: TextView
  private val pillDrawable: GradientDrawable
  private val previewView: TextView
  private val dateView: TextView

  init {
    orientation = HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    layoutParams = RecyclerView.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      measureHeight()
    )
    setPadding(0, Screen.dp(10f), Screen.dp(16f), Screen.dp(10f))
    RippleSupport.setSimpleWhiteBackground(this, themeProvider)
    themeProvider.addThemeInvalidateListener(this)

    // Left 73dp column matching SettingView; 36dp avatar at 12dp start margin centers on the 30dp icon axis
    val avatarContainer = FrameLayout(context).apply {
      layoutParams = LayoutParams(Screen.dp(73f), ViewGroup.LayoutParams.MATCH_PARENT)
    }
    avatarView = AvatarView(context).apply {
      val size = Screen.dp(36f)
      layoutParams = FrameLayout.LayoutParams(size, size, Gravity.START or Gravity.CENTER_VERTICAL).apply {
        marginStart = Screen.dp(12f)
      }
    }
    avatarContainer.addView(avatarView)
    addView(avatarContainer)

    // Right content column
    val textCol = LinearLayout(context).apply {
      orientation = VERTICAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    titleView = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoMedium()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
      setTextColor(Theme.getColor(ColorId.text))
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      )
    }
    themeProvider.addThemeTextColorListener(titleView, ColorId.text)

    pillDrawable = GradientDrawable().apply {
      cornerRadius = Screen.dp(6f).toFloat()
      setColor(withAlpha(Theme.getColor(ColorId.textLight), 0x22))
    }

    subscribersPill = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoMedium()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
      setTextColor(Theme.getColor(ColorId.textLight))
      maxLines = 1
      background = pillDrawable
      setPadding(Screen.dp(6f), Screen.dp(1.5f), Screen.dp(6f), Screen.dp(1.5f))
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply {
        marginStart = Screen.dp(6f)
      }
    }
    themeProvider.addThemeTextColorListener(subscribersPill, ColorId.textLight)

    // Title + pill row: hugs short titles, ellipsizes long titles while keeping the pill visible
    val titleRow = object : LinearLayout(context) {
      override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        if (availWidth > 0 && subscribersPill.visibility == View.VISIBLE) {
          subscribersPill.measure(
            MeasureSpec.makeMeasureSpec(availWidth, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
          )
          val pillSpace = subscribersPill.measuredWidth + Screen.dp(6f)
          titleView.maxWidth = (availWidth - pillSpace).coerceAtLeast(0)
        } else if (availWidth > 0) {
          titleView.maxWidth = availWidth
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
      }
    }.apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      // Leave room on the top-right for the overlapping profile message FAB
      setPaddingRelative(0, 0, Screen.dp(46f), 0)
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      )
    }
    titleRow.addView(titleView)
    titleRow.addView(subscribersPill)
    textCol.addView(titleRow)

    // Bottom row: 1-line post preview (left) + timestamp (right)
    val bottomRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply {
        topMargin = Screen.dp(3f)
      }
    }

    previewView = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoRegular()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
      setTextColor(Theme.getColor(ColorId.textLight))
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    themeProvider.addThemeTextColorListener(previewView, ColorId.textLight)

    dateView = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoRegular()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
      setTextColor(Theme.getColor(ColorId.textLight))
      maxLines = 1
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply {
        marginStart = Screen.dp(8f)
      }
    }
    themeProvider.addThemeTextColorListener(dateView, ColorId.textLight)

    bottomRow.addView(previewView)
    bottomRow.addView(dateView)
    textCol.addView(bottomRow)

    addView(textCol)
  }

  private fun withAlpha(color: Int, alpha: Int): Int =
    (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

  override fun onThemeInvalidate(isTempUpdate: Boolean) {
    pillDrawable.setColor(withAlpha(Theme.getColor(ColorId.textLight), 0x22))
    subscribersPill.invalidate()
  }

  fun setChannel(tdlib: Tdlib, chat: TdApi.Chat?, lastMessage: TdApi.Message?) {
    avatarView.setChat(tdlib, chat)
    if (chat == null) {
      titleView.text = ""
      subscribersPill.visibility = View.GONE
      dateView.visibility = View.GONE
      previewView.text = ""
      return
    }

    titleView.text = chat.title ?: ""

    val memberCount = tdlib.chatMemberCount(chat.id)
    if (memberCount > 0) {
      subscribersPill.text = formatCompactCount(memberCount)
      subscribersPill.visibility = View.VISIBLE
    } else {
      subscribersPill.visibility = View.GONE
    }

    val effectiveMsg = lastMessage ?: chat.lastMessage
    if (effectiveMsg != null && effectiveMsg.date > 0) {
      dateView.text = Lang.timeOrDateShort(effectiveMsg.date.toLong(), TimeUnit.SECONDS)
      dateView.visibility = View.VISIBLE
    } else {
      dateView.visibility = View.GONE
    }

    previewView.text = buildPreviewText(tdlib, chat, effectiveMsg)
  }

  private fun buildPreviewText(tdlib: Tdlib, chat: TdApi.Chat, msg: TdApi.Message?): CharSequence {
    if (msg != null) {
      val text = msg.content.textOrCaption()?.text
        ?.replace('\n', ' ')
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
      if (!text.isNullOrEmpty()) {
        return text
      }
      val mediaLabel = getMediaLabel(msg.content)
      if (mediaLabel != null) {
        return mediaLabel
      }
    }
    val username = tdlib.chatUsername(chat.id)
    if (!username.isNullOrEmpty()) {
      return "@$username"
    }
    return Lang.getString(R.string.Channel)
  }

  private fun getMediaLabel(content: TdApi.MessageContent?): String? {
    return when (content) {
      is TdApi.MessagePhoto -> Lang.getString(R.string.Photo)
      is TdApi.MessageVideo -> Lang.getString(R.string.Video)
      is TdApi.MessageAnimation -> Lang.getString(R.string.Gif)
      is TdApi.MessageVoiceNote -> Lang.getString(R.string.Voice)
      is TdApi.MessageVideoNote -> Lang.getString(R.string.ChatContentRoundVideo)
      is TdApi.MessageAudio -> {
        val title = content.audio.title
        if (!title.isNullOrEmpty()) title else Lang.getString(R.string.Audio)
      }
      is TdApi.MessageDocument -> {
        val name = content.document.fileName
        if (!name.isNullOrEmpty()) name else Lang.getString(R.string.File)
      }
      is TdApi.MessageSticker -> {
        val emoji = content.sticker.emoji
        if (!emoji.isNullOrEmpty()) "$emoji ${Lang.getString(R.string.Sticker)}" else Lang.getString(R.string.Sticker)
      }
      is TdApi.MessagePoll -> content.poll.question.text.ifEmpty { Lang.getString(R.string.Poll) }
      else -> null
    }
  }

  override fun performDestroy() {
    avatarView.performDestroy()
  }
}
