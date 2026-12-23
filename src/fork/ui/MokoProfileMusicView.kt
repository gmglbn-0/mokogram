package dev.mokogram.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import me.vkryl.core.lambda.Destroyable
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.player.TGPlayerController
import org.thunderdog.challegram.support.RippleSupport
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.theme.Theme
import org.thunderdog.challegram.theme.ThemeInvalidateListener
import org.thunderdog.challegram.tool.Fonts
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.widget.NoScrollTextView

/**
 * Slim single-row profile music bar placed directly under the Bio section in ProfileController.
 *
 * - Tapping the circular play/pause button always plays/pauses the displayed track.
 * - Tapping the row opens the full profile playlist sheet when there are multiple tracks,
 *   or plays/pauses directly when there is a single track.
 * - When multiple tracks exist, displays a plain "+N" text counter on the right (no chip).
 */
class MokoProfileMusicView(
  context: Context,
  themeProvider: ViewController<*>
) : FrameLayout(context), Destroyable, ThemeInvalidateListener,
  TGPlayerController.TrackChangeListener, TGPlayerController.TrackListener {

  companion object {
    const val CUSTOM_VIEW_TYPE = 102
    private const val FIXED_HEIGHT_DP = 58f

    @JvmStatic
    fun measureHeight(): Int = Screen.dp(FIXED_HEIGHT_DP)
  }

  private val playBgDrawable: GradientDrawable
  private val playButton: ImageView
  private val titleView: TextView
  private val subtitleView: TextView
  private val extraCountView: TextView
  private val progressView: View

  private var boundTdlib: Tdlib? = null
  private var firstAudio: TdApi.Audio? = null
  private var allAudios: List<TdApi.Audio> = emptyList()
  private var totalCount: Int = 0
  private var onOpenPlaylist: (() -> Unit)? = null

  private var displayedAudio: TdApi.Audio? = null
  private var listenedMessage: TdApi.Message? = null
  private var isRegisteredGlobal = false

  private var currentState: Int = TGPlayerController.STATE_NONE
  private var currentProgress: Float = 0f
  private var currentPositionMs: Long = -1L

  init {
    layoutParams = RecyclerView.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      measureHeight()
    )
    RippleSupport.setSimpleWhiteBackground(this, themeProvider)
    themeProvider.addThemeInvalidateListener(this)

    val row = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPaddingRelative(Screen.dp(12f), 0, Screen.dp(16f), 0)
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
    }

    playBgDrawable = GradientDrawable().apply {
      shape = GradientDrawable.OVAL
      setColor(Theme.getColor(ColorId.textLink))
    }

    val btnSize = Screen.dp(36f)
    playButton = ImageView(context).apply {
      layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).apply {
        marginEnd = Screen.dp(25f)
      }
      scaleType = ImageView.ScaleType.CENTER
      background = playBgDrawable
      setImageResource(R.drawable.moko_ic_play_20)
      setOnClickListener {
        val tdlib = boundTdlib ?: return@setOnClickListener
        val audio = displayedAudio ?: firstAudio ?: return@setOnClickListener
        MokoProfileMusicHelper.playOrPause(tdlib, audio, effectiveAudios())
      }
    }
    row.addView(playButton)

    val textCol = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    titleView = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoMedium()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
      setTextColor(Theme.getColor(ColorId.text))
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
    }
    themeProvider.addThemeTextColorListener(titleView, ColorId.text)

    subtitleView = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoRegular()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
      setTextColor(Theme.getColor(ColorId.textLight))
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply {
        topMargin = Screen.dp(1f)
      }
    }
    themeProvider.addThemeTextColorListener(subtitleView, ColorId.textLight)

    textCol.addView(titleView)
    textCol.addView(subtitleView)
    row.addView(textCol)

    extraCountView = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoMedium()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
      setTextColor(Theme.getColor(ColorId.textLight))
      maxLines = 1
      visibility = View.GONE
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply {
        marginStart = Screen.dp(12f)
      }
    }
    themeProvider.addThemeTextColorListener(extraCountView, ColorId.textLight)
    row.addView(extraCountView)

    addView(row)

    progressView = View(context).apply {
      setBackgroundColor(Theme.getColor(ColorId.textLink))
      pivotX = 0f
      scaleX = 0f
      visibility = View.INVISIBLE
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        Screen.dp(2f),
        Gravity.BOTTOM
      )
    }
    addView(progressView)

    setOnClickListener {
      val tdlib = boundTdlib ?: return@setOnClickListener
      val count = effectiveTotalCount()
      if (count > 1) {
        onOpenPlaylist?.invoke()
      } else {
        val audio = displayedAudio ?: firstAudio ?: return@setOnClickListener
        MokoProfileMusicHelper.playOrPause(tdlib, audio, effectiveAudios())
      }
    }
  }

  private fun effectiveAudios(): List<TdApi.Audio> {
    if (allAudios.isNotEmpty()) return allAudios
    val first = firstAudio
    return if (first != null) listOf(first) else emptyList()
  }

  private fun effectiveTotalCount(): Int {
    val listSize = allAudios.size
    val minCount = if (firstAudio != null) 1 else 0
    return maxOf(totalCount, listSize, minCount)
  }

  fun setMusic(
    tdlib: Tdlib,
    firstAudio: TdApi.Audio?,
    audios: List<TdApi.Audio>?,
    totalCount: Int,
    onOpenPlaylist: (() -> Unit)?
  ) {
    if (boundTdlib != null && boundTdlib !== tdlib) {
      unregisterListeners()
    }
    this.boundTdlib = tdlib
    this.firstAudio = firstAudio
    this.allAudios = audios ?: emptyList()
    this.totalCount = totalCount
    this.onOpenPlaylist = onOpenPlaylist

    registerGlobalListenerIfNeeded()
    syncActiveTrackFromPlayer()
    updateUi()
  }

  private fun registerGlobalListenerIfNeeded() {
    val tdlib = boundTdlib ?: return
    if (!isRegisteredGlobal) {
      tdlib.context().player().addTrackChangeListener(this)
      isRegisteredGlobal = true
    }
  }

  private fun bindTrackListener(audio: TdApi.Audio?) {
    val tdlib = boundTdlib
    val prevMsg = listenedMessage
    if (tdlib != null && prevMsg != null) {
      tdlib.context().player().removeTrackListener(tdlib, prevMsg, this)
      listenedMessage = null
    }
    if (tdlib != null && audio != null) {
      val msg = MokoProfileMusicHelper.toFakeMessage(audio)
      tdlib.context().player().addTrackListener(tdlib, msg, this)
      listenedMessage = msg
    }
  }

  private fun unregisterListeners() {
    val tdlib = boundTdlib ?: return
    val prevMsg = listenedMessage
    if (prevMsg != null) {
      tdlib.context().player().removeTrackListener(tdlib, prevMsg, this)
      listenedMessage = null
    }
    if (isRegisteredGlobal) {
      tdlib.context().player().removeTrackChangeListener(this)
      isRegisteredGlobal = false
    }
  }

  private fun syncActiveTrackFromPlayer() {
    val tdlib = boundTdlib ?: return
    val player = tdlib.context().player()
    val candidates = effectiveAudios()

    var matchedAudio: TdApi.Audio? = null
    var matchedState = TGPlayerController.STATE_NONE
    var matchedPos = -1L
    var matchedDur = -1L

    for (audio in candidates) {
      val msg = MokoProfileMusicHelper.toFakeMessage(audio)
      val state = player.getPlayState(tdlib, msg)
      if (state != TGPlayerController.STATE_NONE) {
        matchedAudio = audio
        matchedState = state
        matchedPos = player.getPlayPosition(tdlib, msg)
        matchedDur = player.getPlayDuration(tdlib, msg)
        break
      }
    }

    val nextDisplayed = matchedAudio ?: firstAudio ?: candidates.firstOrNull()
    val changedAudio = !MokoProfileMusicHelper.isSameAudio(displayedAudio, nextDisplayed)
    displayedAudio = nextDisplayed
    currentState = matchedState
    currentPositionMs = matchedPos
    currentProgress = if (matchedState != TGPlayerController.STATE_NONE && matchedPos >= 0 && matchedDur > 0) {
      (matchedPos.toFloat() / matchedDur.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

    if (changedAudio || listenedMessage == null) {
      bindTrackListener(displayedAudio)
    }
  }

  private fun updateUi() {
    val audio = displayedAudio
    if (audio == null) {
      titleView.text = ""
      subtitleView.text = ""
      extraCountView.visibility = View.GONE
      progressView.visibility = View.INVISIBLE
      return
    }

    val isPlaying = currentState == TGPlayerController.STATE_PLAYING
    val isActive = currentState == TGPlayerController.STATE_PLAYING || currentState == TGPlayerController.STATE_PAUSED

    playButton.setImageResource(if (isPlaying) R.drawable.moko_ic_pause_20 else R.drawable.moko_ic_play_20)

    titleView.text = MokoProfileMusicHelper.displayTitle(audio)
    titleView.setTextColor(Theme.getColor(if (isPlaying) ColorId.textLink else ColorId.text))

    val performer = MokoProfileMusicHelper.displayPerformer(audio)
    val durationStr = MokoProfileMusicHelper.formatDuration(audio.duration)
    subtitleView.text = if (isActive && currentPositionMs >= 0L) {
      val elapsedStr = MokoProfileMusicHelper.formatDuration((currentPositionMs / 1000L).toInt())
      "$performer · $elapsedStr / $durationStr"
    } else {
      "$performer · $durationStr"
    }

    val count = effectiveTotalCount()
    if (count > 1) {
      extraCountView.text = "+${count - 1}"
      extraCountView.visibility = View.VISIBLE
    } else {
      extraCountView.visibility = View.GONE
    }

    if (isActive && currentProgress > 0f) {
      progressView.visibility = View.VISIBLE
      progressView.pivotX = 0f
      progressView.scaleX = currentProgress
    } else {
      progressView.scaleX = 0f
      progressView.visibility = View.INVISIBLE
    }
  }

  override fun onThemeInvalidate(isTempUpdate: Boolean) {
    val accent = Theme.getColor(ColorId.textLink)
    playBgDrawable.setColor(accent)
    playButton.invalidate()
    progressView.setBackgroundColor(accent)
    titleView.setTextColor(Theme.getColor(if (currentState == TGPlayerController.STATE_PLAYING) ColorId.textLink else ColorId.text))
  }

  override fun onTrackChanged(
    tdlib: Tdlib,
    newTrack: TdApi.Message?,
    fileId: Int,
    state: Int,
    progress: Float,
    byUser: Boolean
  ) {
    if (tdlib !== boundTdlib) return
    post {
      syncActiveTrackFromPlayer()
      updateUi()
    }
  }

  override fun onTrackStateChanged(
    tdlib: Tdlib,
    chatId: Long,
    messageId: Long,
    fileId: Int,
    state: Int
  ) {
    if (tdlib !== boundTdlib) return
    post {
      currentState = state
      if (state == TGPlayerController.STATE_NONE) {
        currentProgress = 0f
        currentPositionMs = -1L
      }
      updateUi()
    }
  }

  override fun onTrackPlayProgress(
    tdlib: Tdlib,
    chatId: Long,
    messageId: Long,
    fileId: Int,
    progress: Float,
    position: Long,
    totalDuration: Long,
    isBuffering: Boolean
  ) {
    if (tdlib !== boundTdlib) return
    post {
      currentProgress = progress.coerceIn(0f, 1f)
      currentPositionMs = position
      updateUi()
    }
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    if (boundTdlib != null) {
      registerGlobalListenerIfNeeded()
      syncActiveTrackFromPlayer()
      updateUi()
    }
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    unregisterListeners()
  }

  override fun performDestroy() {
    unregisterListeners()
    boundTdlib = null
    onOpenPlaylist = null
  }
}
