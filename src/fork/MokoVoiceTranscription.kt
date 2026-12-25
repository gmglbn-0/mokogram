package dev.mokogram

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.theme.Theme
import org.thunderdog.challegram.tool.Drawables
import org.thunderdog.challegram.tool.Paints
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI
import java.util.concurrent.ConcurrentHashMap

/**
 * Native Telegram Premium / TDLib speech recognition helper for voice notes
 * ([TdApi.MessageVoiceNote]) and round video notes ([TdApi.MessageVideoNote]).
 */
object MokoVoiceTranscription {

  const val STATE_IDLE = 0
  const val STATE_PENDING = 1
  const val STATE_EXPANDED = 2
  const val STATE_COLLAPSED = 3
  const val STATE_ERROR = 4

  private val collapsedMap = ConcurrentHashMap<String, Boolean>()
  private val localPendingMap = ConcurrentHashMap<String, Boolean>()
  private val localErrorMap = ConcurrentHashMap<String, String>()
  private val trialLeftByAccount = ConcurrentHashMap<Int, Int>()

  private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
  }
  private val tmpRect = RectF()
  private var cachedTranscribeIcon: Drawable? = null
  private var cachedArrowDownIcon: Drawable? = null

  private fun key(chatId: Long, messageId: Long): String = "$chatId:$messageId"

  private fun alphaColor(alpha: Float, color: Int): Int {
    val clamped = alpha.coerceIn(0f, 1f)
    val a = (Color.alpha(color) * clamped).toInt().coerceIn(0, 255)
    return (color and 0x00FFFFFF) or (a shl 24)
  }

  @JvmStatic
  fun onTrialUpdate(accountId: Int, leftCount: Int) {
    trialLeftByAccount[accountId] = leftCount
  }

  @JvmStatic
  fun canShowButton(
    tdlib: Tdlib?,
    message: TdApi.Message?,
    result: TdApi.SpeechRecognitionResult?
  ): Boolean {
    if (tdlib == null || message == null) return false
    if (message.chatId == 0L || message.id == 0L) return false
    if (message.sendingState != null) return false
    if (TD.isSelfDestructTypeImmediately(message)) return false
    if (result != null) return true
    if (tdlib.hasPremium()) return true
    val trialLeft = trialLeftByAccount[tdlib.id()] ?: 0
    return trialLeft > 0
  }

  @JvmStatic
  fun onServerResultUpdated(chatId: Long, messageId: Long, result: TdApi.SpeechRecognitionResult?) {
    if (result != null) {
      val k = key(chatId, messageId)
      localPendingMap.remove(k)
      localErrorMap.remove(k)
    }
  }

  @JvmStatic
  fun isCollapsed(chatId: Long, messageId: Long): Boolean {
    return collapsedMap[key(chatId, messageId)] == true
  }

  @JvmStatic
  fun setCollapsed(chatId: Long, messageId: Long, collapsed: Boolean) {
    val k = key(chatId, messageId)
    if (collapsed) {
      collapsedMap[k] = true
    } else {
      collapsedMap.remove(k)
    }
  }

  @JvmStatic
  fun getButtonState(
    chatId: Long,
    messageId: Long,
    result: TdApi.SpeechRecognitionResult?
  ): Int {
    val k = key(chatId, messageId)
    if (localPendingMap[k] == true) {
      return STATE_PENDING
    }
    if (result != null) {
      return when (result.constructor) {
        TdApi.SpeechRecognitionResultPending.CONSTRUCTOR -> STATE_PENDING
        TdApi.SpeechRecognitionResultText.CONSTRUCTOR -> {
          if (isCollapsed(chatId, messageId)) STATE_COLLAPSED else STATE_EXPANDED
        }
        TdApi.SpeechRecognitionResultError.CONSTRUCTOR -> STATE_ERROR
        else -> STATE_IDLE
      }
    }
    if (localErrorMap.containsKey(k)) {
      return STATE_ERROR
    }
    return STATE_IDLE
  }

  @JvmStatic
  fun isErrorState(
    chatId: Long,
    messageId: Long,
    result: TdApi.SpeechRecognitionResult?
  ): Boolean {
    return getButtonState(chatId, messageId, result) == STATE_ERROR
  }

  @JvmStatic
  fun getDisplayText(
    chatId: Long,
    messageId: Long,
    result: TdApi.SpeechRecognitionResult?
  ): String? {
    val k = key(chatId, messageId)
    if (localPendingMap[k] == true && result == null) {
      return Lang.getString(R.string.moko_transcribe_pending)
    }
    if (result != null) {
      return when (result.constructor) {
        TdApi.SpeechRecognitionResultPending.CONSTRUCTOR -> {
          val partial = (result as TdApi.SpeechRecognitionResultPending).partialText
          if (partial.isNullOrEmpty()) {
            Lang.getString(R.string.moko_transcribe_pending)
          } else {
            "$partial…"
          }
        }
        TdApi.SpeechRecognitionResultText.CONSTRUCTOR -> {
          if (isCollapsed(chatId, messageId)) {
            null
          } else {
            val text = (result as TdApi.SpeechRecognitionResultText).text?.trim()
            if (text.isNullOrEmpty()) Lang.getString(R.string.moko_transcribe_empty) else text
          }
        }
        TdApi.SpeechRecognitionResultError.CONSTRUCTOR -> {
          if (isCollapsed(chatId, messageId)) {
            null
          } else {
            formatError((result as TdApi.SpeechRecognitionResultError).error)
          }
        }
        else -> null
      }
    }
    val localErr = localErrorMap[k]
    if (localErr != null && !isCollapsed(chatId, messageId)) {
      return localErr
    }
    return null
  }

  private fun formatError(error: TdApi.Error?): String {
    val msg = error?.message ?: ""
    return when {
      msg.contains("MSG_VOICE_TOO_LONG", ignoreCase = true) ->
        Lang.getString(R.string.moko_transcribe_too_long)
      msg.contains("PREMIUM_ACCOUNT_REQUIRED", ignoreCase = true) ->
        Lang.getString(R.string.moko_transcribe_premium_required)
      msg.isNotEmpty() -> msg
      else -> Lang.getString(R.string.moko_transcribe_error)
    }
  }

  /**
   * Handles a tap on the transcribe pill button.
   * Calls [onUiStateChanged] on the UI thread whenever local state (pending/collapsed/error) changes.
   */
  @JvmStatic
  fun onButtonClick(
    tdlib: Tdlib?,
    chatId: Long,
    messageId: Long,
    result: TdApi.SpeechRecognitionResult?,
    onUiStateChanged: Runnable?
  ) {
    if (tdlib == null || chatId == 0L || messageId == 0L) return
    val state = getButtonState(chatId, messageId, result)
    when (state) {
      STATE_PENDING -> {
        // Already transcribing; ignore duplicate taps.
      }
      STATE_EXPANDED -> {
        setCollapsed(chatId, messageId, true)
        onUiStateChanged?.run()
      }
      STATE_COLLAPSED -> {
        setCollapsed(chatId, messageId, false)
        onUiStateChanged?.run()
      }
      STATE_IDLE, STATE_ERROR -> {
        val k = key(chatId, messageId)
        setCollapsed(chatId, messageId, false)
        localErrorMap.remove(k)
        localPendingMap[k] = true
        onUiStateChanged?.run()
        tdlib.send(TdApi.RecognizeSpeech(chatId, messageId)) { obj, error ->
          if (error != null) {
            localPendingMap.remove(k)
            val errText = formatError(error)
            localErrorMap[k] = errText
            UI.post {
              onUiStateChanged?.run()
            }
          }
          // On Ok, TDLib emits UpdateMessageContent with SpeechRecognitionResultPending/Text/Error.
        }
      }
    }
  }

  @JvmStatic
  fun getButtonWidth(): Int = Screen.dp(32f)

  @JvmStatic
  fun getButtonHeight(): Int = Screen.dp(25f)

  @JvmStatic
  fun getButtonMarginStart(): Int = Screen.dp(8f)

  @JvmStatic
  fun getAccentColor(isOutgoingBubble: Boolean): Int {
    return Theme.getColor(if (isOutgoingBubble) ColorId.bubbleOut_waveformActive else ColorId.waveformActive)
  }

  private fun getTranscribeDrawable(): Drawable? {
    var d = cachedTranscribeIcon
    if (d == null) {
      d = Drawables.get(R.drawable.moko_baseline_transcribe_18)
      cachedTranscribeIcon = d
    }
    return d
  }

  private fun getArrowDownDrawable(): Drawable? {
    var d = cachedArrowDownIcon
    if (d == null) {
      d = Drawables.get(R.drawable.baseline_keyboard_arrow_down_24)
      cachedArrowDownIcon = d
    }
    return d
  }

  /**
   * Draws a sleek, borderless Telegram X style transcribe pill button.
   * [expandFactor] in [0f, 1f] smoothly rotates the chevron between collapsed (0) and expanded (1).
   */
  @JvmStatic
  fun drawButton(
    view: View?,
    c: Canvas,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    state: Int,
    expandFactor: Float,
    isOutgoingBubble: Boolean,
    useOverlayPill: Boolean,
    pillBgColor: Int,
    pillIconColor: Int,
    alpha: Float
  ) {
    if (alpha <= 0f) return
    val accent = getAccentColor(isOutgoingBubble)
    val radius = if (useOverlayPill) (bottom - top) * 0.5f else Screen.dp(7f).toFloat()

    tmpRect.set(left, top, right, bottom)
    if (useOverlayPill && pillBgColor != 0) {
      fillPaint.color = alphaColor(alpha, pillBgColor)
    } else {
      fillPaint.color = alphaColor(0.14f * alpha, accent)
    }
    c.drawRoundRect(tmpRect, radius, radius, fillPaint)

    val cx = (left + right) * 0.5f
    val cy = (top + bottom) * 0.5f
    val baseIconColor = if (state == STATE_ERROR) {
      Theme.getColor(ColorId.textNegative)
    } else if (useOverlayPill && pillIconColor != 0) {
      pillIconColor
    } else {
      accent
    }
    val iconColor = alphaColor(alpha, baseIconColor)

    when (state) {
      STATE_PENDING -> {
        strokePaint.color = iconColor
        strokePaint.strokeWidth = Screen.dp(1.65f).toFloat()
        val r = Screen.dp(6f).toFloat()
        val angle = ((SystemClock.uptimeMillis() % 850L) / 850f) * 360f
        tmpRect.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(tmpRect, angle, 250f, false, strokePaint)
        view?.postInvalidateOnAnimation()
      }
      STATE_EXPANDED, STATE_COLLAPSED -> {
        val d = getArrowDownDrawable()
        if (d != null) {
          val w = d.minimumWidth
          val h = d.minimumHeight
          val save = c.save()
          val rotation = 180f * expandFactor.coerceIn(0f, 1f)
          if (rotation != 0f) {
            c.rotate(rotation, cx, cy)
          }
          Drawables.draw(c, d, cx - w * 0.5f, cy - h * 0.5f, Paints.getPorterDuffPaint(iconColor))
          c.restoreToCount(save)
        }
      }
      else -> {
        val d = getTranscribeDrawable()
        if (d != null) {
          val w = d.minimumWidth
          val h = d.minimumHeight
          Drawables.draw(c, d, cx - w * 0.5f, cy - h * 0.5f, Paints.getPorterDuffPaint(iconColor))
        }
      }
    }
  }

  /**
   * Draws a subtle horizontal divider between the voice waveform row and the transcript text
   * inside a chat bubble.
   */
  @JvmStatic
  fun drawBubbleDivider(
    c: Canvas,
    left: Float,
    right: Float,
    y: Float,
    isOutgoingBubble: Boolean,
    alpha: Float
  ) {
    if (alpha <= 0f) return
    val accent = getAccentColor(isOutgoingBubble)
    fillPaint.color = alphaColor(0.16f * alpha, accent)
    c.drawRect(left, y, right, y + Screen.dp(0.75f), fillPaint)
  }

  /**
   * Draws the vertical 2dp accent bar on the left of the transcript text in bubbleless mode.
   */
  @JvmStatic
  fun drawBubblelessAccentBar(
    c: Canvas,
    left: Float,
    top: Float,
    bottom: Float,
    isOutgoingBubble: Boolean,
    alpha: Float
  ) {
    if (alpha <= 0f || bottom <= top) return
    val accent = getAccentColor(isOutgoingBubble)
    val barWidth = Screen.dp(2f).toFloat()
    fillPaint.color = alphaColor(0.85f * alpha, accent)
    tmpRect.set(left, top, left + barWidth, bottom)
    c.drawRoundRect(tmpRect, barWidth * 0.5f, barWidth * 0.5f, fillPaint)
  }

  /**
   * Draws the rounded bubble card beneath a round video note in bubble mode.
   */
  @JvmStatic
  fun drawRoundTranscriptCard(
    c: Canvas,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    isOutgoingBubble: Boolean,
    outlineColor: Int,
    alpha: Float
  ) {
    if (alpha <= 0f) return
    val radius = Screen.dp(Theme.getBubbleDefaultRadius()).toFloat()
    val bg = Theme.getColor(if (isOutgoingBubble) ColorId.bubbleOut_background else ColorId.bubbleIn_background)
    fillPaint.color = alphaColor(alpha, bg)
    tmpRect.set(left, top, right, bottom)
    c.drawRoundRect(tmpRect, radius, radius, fillPaint)
    val outlineSize = Theme.getBubbleOutlineSize()
    if (outlineColor != 0 && outlineSize > 0f) {
      borderPaint.color = alphaColor(alpha, outlineColor)
      borderPaint.strokeWidth = Screen.dp(outlineSize).toFloat()
      c.drawRoundRect(tmpRect, radius, radius, borderPaint)
    }
  }
}
