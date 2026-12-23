package dev.mokogram.ui

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.player.TGPlayerController
import org.thunderdog.challegram.support.RippleSupport
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.theme.Theme
import org.thunderdog.challegram.tool.Fonts
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.widget.NoScrollTextView
import org.thunderdog.challegram.widget.PopupLayout

/**
 * Bottom sheet displaying all profile audio tracks for a user.
 * Tapping any row plays/pauses it through TGPlayerController with the full profile playlist.
 */
object MokoProfileMusicSheet {

  @JvmStatic
  fun show(
    controller: ViewController<*>,
    tdlib: Tdlib,
    userId: Long,
    userName: String?,
    initialAudios: List<TdApi.Audio>,
    totalCount: Int
  ) {
    val context = controller.context()
    val popupLayout = PopupLayout(context)
    popupLayout.setHideKeyboard()

    val audios = ArrayList<TdApi.Audio>(initialAudios)
    var effectiveTotal = maxOf(totalCount, audios.size)

    val cornerRadius = Screen.dp(16f).toFloat()
    val rootBg = GradientDrawable().apply {
      setColor(Theme.getColor(ColorId.filling))
      cornerRadii = floatArrayOf(
        cornerRadius, cornerRadius,
        cornerRadius, cornerRadius,
        0f, 0f,
        0f, 0f
      )
    }

    val sheetRoot = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      background = rootBg
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      )
    }

    // Drag handle
    val handleWrap = FrameLayout(context).apply {
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        Screen.dp(16f)
      )
    }
    val handleDrawable = GradientDrawable().apply {
      setColor(Theme.getColor(ColorId.separator))
      setCornerRadius(Screen.dp(2f).toFloat())
    }
    val handleBar = View(context).apply {
      background = handleDrawable
      layoutParams = FrameLayout.LayoutParams(Screen.dp(36f), Screen.dp(4f), Gravity.CENTER)
    }
    handleWrap.addView(handleBar)
    sheetRoot.addView(handleWrap)

    // Header row
    val headerRow = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(Screen.dp(16f), Screen.dp(4f), Screen.dp(8f), Screen.dp(12f))
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      )
    }

    val headerTextCol = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    val headerTitle = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoMedium()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
      setTextColor(Theme.getColor(ColorId.text))
      text = Lang.getString(R.string.moko_profile_music_title)
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
    }

    val headerSubtitle = NoScrollTextView(context).apply {
      typeface = Fonts.getRobotoRegular()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
      setTextColor(Theme.getColor(ColorId.textLight))
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).apply {
        topMargin = Screen.dp(2f)
      }
    }

    fun updateSubtitle() {
      val countText = MokoProfileMusicHelper.formatTrackCount(effectiveTotal)
      val name = userName?.trim()
      headerSubtitle.text = if (!name.isNullOrEmpty()) "$name · $countText" else countText
    }
    updateSubtitle()

    headerTextCol.addView(headerTitle)
    headerTextCol.addView(headerSubtitle)
    headerRow.addView(headerTextCol)

    val closeButton = ImageView(context).apply {
      val size = Screen.dp(40f)
      layoutParams = LinearLayout.LayoutParams(size, size)
      scaleType = ImageView.ScaleType.CENTER
      setImageResource(R.drawable.baseline_close_24)
      colorFilter = PorterDuffColorFilter(Theme.getColor(ColorId.icon), PorterDuff.Mode.SRC_IN)
      setOnClickListener { popupLayout.hideWindow(true) }
    }
    headerRow.addView(closeButton)
    sheetRoot.addView(headerRow)

    // Divider
    val divider = View(context).apply {
      setBackgroundColor(Theme.getColor(ColorId.separator))
      layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(0.5f))
    }
    sheetRoot.addView(divider)

    // Track RecyclerView
    val adapter = TrackAdapter(context, tdlib, audios)
    val recyclerView = RecyclerView(context).apply {
      layoutManager = LinearLayoutManager(context)
      this.adapter = adapter
      overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
      setPadding(0, Screen.dp(4f), 0, Screen.dp(12f))
      clipToPadding = false
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        1f
      )
    }
    sheetRoot.addView(recyclerView)

    val player = tdlib.context().player()
    val trackChangeListener = object : TGPlayerController.TrackChangeListener {
      override fun onTrackChanged(
        t: Tdlib,
        newTrack: TdApi.Message?,
        fileId: Int,
        state: Int,
        progress: Float,
        byUser: Boolean
      ) {
        if (t === tdlib) {
          recyclerView.post { adapter.notifyDataSetChanged() }
        }
      }
    }
    player.addTrackChangeListener(trackChangeListener)

    popupLayout.setDismissListener {
      player.removeTrackChangeListener(trackChangeListener)
      adapter.release()
    }

    // Load full list if we don't have all tracks yet
    if (audios.size < effectiveTotal || audios.isEmpty()) {
      tdlib.send(TdApi.GetUserProfileAudios(userId, 0, 100)) { obj, _ ->
        if (obj != null) {
          val fetched = obj.audios?.toList() ?: emptyList()
          val total = maxOf(obj.totalCount, fetched.size)
          recyclerView.post {
            if (fetched.isNotEmpty()) {
              audios.clear()
              audios.addAll(fetched)
              effectiveTotal = total
              updateSubtitle()
              adapter.notifyDataSetChanged()
            }
          }
        }
      }
    }

    val rowHeight = Screen.dp(58f)
    val headerHeight = Screen.dp(74f)
    val desiredHeight = headerHeight + rowHeight * maxOf(effectiveTotal, 1).coerceAtMost(7) + Screen.dp(16f)
    val maxHeight = (Screen.currentHeight() * 0.75f).toInt()
    val popupHeight = minOf(desiredHeight, maxHeight)

    popupLayout.showSimplePopupView(sheetRoot, popupHeight)
  }

  private class TrackAdapter(
    private val context: Context,
    private val tdlib: Tdlib,
    private val audios: List<TdApi.Audio>
  ) : RecyclerView.Adapter<TrackViewHolder>() {

    private val holders = LinkedHashSet<TrackViewHolder>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackViewHolder {
      val holder = TrackViewHolder(context, tdlib)
      holders.add(holder)
      return holder
    }

    override fun onBindViewHolder(holder: TrackViewHolder, position: Int) {
      holder.bind(audios[position], audios)
    }

    override fun onViewRecycled(holder: TrackViewHolder) {
      super.onViewRecycled(holder)
      holder.unbind()
    }

    override fun getItemCount(): Int = audios.size

    fun release() {
      for (h in holders) {
        h.unbind()
      }
      holders.clear()
    }
  }

  private class TrackViewHolder(
    context: Context,
    private val tdlib: Tdlib
  ) : RecyclerView.ViewHolder(FrameLayout(context)), TGPlayerController.TrackListener {

    private val root: FrameLayout = itemView as FrameLayout
    private val playButton: ImageView
    private val titleView: TextView
    private val performerView: TextView
    private val durationView: TextView
    private val progressView: View

    private var boundAudio: TdApi.Audio? = null
    private var boundAllAudios: List<TdApi.Audio> = emptyList()
    private var listenedMsg: TdApi.Message? = null
    private var playState: Int = TGPlayerController.STATE_NONE
    private var playProgress: Float = 0f
    private var playPositionMs: Long = -1L

    init {
      root.layoutParams = RecyclerView.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        Screen.dp(58f)
      )
      RippleSupport.setTransparentSelector(root)

      val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(Screen.dp(16f), 0, Screen.dp(16f), 0)
        layoutParams = FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT
        )
      }

      val btnBg = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Theme.getColor(ColorId.textLink))
      }
      val btnSize = Screen.dp(38f)
      playButton = ImageView(context).apply {
        layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).apply {
          marginEnd = Screen.dp(14f)
        }
        scaleType = ImageView.ScaleType.CENTER
        background = btnBg
        setImageResource(R.drawable.moko_ic_play_20)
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

      performerView = NoScrollTextView(context).apply {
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

      textCol.addView(titleView)
      textCol.addView(performerView)
      row.addView(textCol)

      durationView = NoScrollTextView(context).apply {
        typeface = Fonts.getRobotoRegular()
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
        setTextColor(Theme.getColor(ColorId.textLight))
        maxLines = 1
        layoutParams = LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT,
          ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
          marginStart = Screen.dp(12f)
        }
      }
      row.addView(durationView)

      root.addView(row)

      progressView = View(context).apply {
        setBackgroundColor(Theme.getColor(ColorId.textLink))
        pivotX = 0f
        scaleX = 0f
        visibility = View.INVISIBLE
        layoutParams = FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          Screen.dp(2f),
          Gravity.BOTTOM
        )
      }
      root.addView(progressView)

      root.setOnClickListener {
        val audio = boundAudio ?: return@setOnClickListener
        MokoProfileMusicHelper.playOrPause(tdlib, audio, boundAllAudios)
      }
    }

    fun bind(audio: TdApi.Audio, allAudios: List<TdApi.Audio>) {
      unbind()
      boundAudio = audio
      boundAllAudios = allAudios

      val msg = MokoProfileMusicHelper.toFakeMessage(audio)
      val player = tdlib.context().player()
      player.addTrackListener(tdlib, msg, this)
      listenedMsg = msg

      playState = player.getPlayState(tdlib, msg)
      playPositionMs = player.getPlayPosition(tdlib, msg)
      val dur = player.getPlayDuration(tdlib, msg)
      playProgress = if (playState != TGPlayerController.STATE_NONE && playPositionMs >= 0 && dur > 0) {
        (playPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
      } else {
        0f
      }
      updateUi()
    }

    fun unbind() {
      val prev = listenedMsg
      if (prev != null) {
        tdlib.context().player().removeTrackListener(tdlib, prev, this)
        listenedMsg = null
      }
      boundAudio = null
    }

    private fun updateUi() {
      val audio = boundAudio ?: return
      val isPlaying = playState == TGPlayerController.STATE_PLAYING
      val isActive = isPlaying || playState == TGPlayerController.STATE_PAUSED

      playButton.setImageResource(if (isPlaying) R.drawable.moko_ic_pause_20 else R.drawable.moko_ic_play_20)
      titleView.text = MokoProfileMusicHelper.displayTitle(audio)
      titleView.setTextColor(Theme.getColor(if (isActive) ColorId.textLink else ColorId.text))
      performerView.text = MokoProfileMusicHelper.displayPerformer(audio)

      durationView.text = if (isActive && playPositionMs >= 0L) {
        MokoProfileMusicHelper.formatDuration((playPositionMs / 1000L).toInt())
      } else {
        MokoProfileMusicHelper.formatDuration(audio.duration)
      }
      durationView.setTextColor(Theme.getColor(if (isActive) ColorId.textLink else ColorId.textLight))

      if (isActive && playProgress > 0f) {
        progressView.visibility = View.VISIBLE
        progressView.pivotX = 0f
        progressView.scaleX = playProgress
      } else {
        progressView.scaleX = 0f
        progressView.visibility = View.INVISIBLE
      }
    }

    override fun onTrackStateChanged(
      t: Tdlib,
      chatId: Long,
      messageId: Long,
      fileId: Int,
      state: Int
    ) {
      if (t !== tdlib) return
      root.post {
        playState = state
        if (state == TGPlayerController.STATE_NONE) {
          playProgress = 0f
          playPositionMs = -1L
        }
        updateUi()
      }
    }

    override fun onTrackPlayProgress(
      t: Tdlib,
      chatId: Long,
      messageId: Long,
      fileId: Int,
      progress: Float,
      position: Long,
      totalDuration: Long,
      isBuffering: Boolean
    ) {
      if (t !== tdlib) return
      root.post {
        playProgress = progress.coerceIn(0f, 1f)
        playPositionMs = position
        updateUi()
      }
    }
  }
}
