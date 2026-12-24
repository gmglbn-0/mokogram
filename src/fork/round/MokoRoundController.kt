package dev.mokogram.round

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import dev.mokogram.MokoPrefs
import me.vkryl.android.AnimatorUtils
import me.vkryl.android.widget.FrameLayoutFix
import org.thunderdog.challegram.BaseActivity
import org.thunderdog.challegram.Log
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Background
import org.thunderdog.challegram.player.RecordBackgroundView
import org.thunderdog.challegram.player.RecordControllerButton
import org.thunderdog.challegram.player.RoundVideoRecorder
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.theme.Theme
import org.thunderdog.challegram.tool.Fonts
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.unsorted.Settings
import org.thunderdog.challegram.widget.CircleFrameLayout
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Self-contained controller that bridges Camera2 + OpenGL ES + MediaCodec encoding and
 * authentic Telegram X recorder UI overlays (quality/FPS pill, optical lens switcher,
 * flash / front screen ring-light button, pinch-to-zoom, and double-tap-to-flip) into
 * [org.thunderdog.challegram.player.RecordAudioVideoController].
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class MokoRoundController(
  private val activity: BaseActivity,
  private val callbacks: Callbacks
) : TextureView.SurfaceTextureListener, MokoRoundCamera2.Listener {

  interface Callbacks {
    fun onProCameraReady()
    fun onProCameraSwitched(isForward: Boolean, toFrontFacing: Boolean)
    fun onProCameraFallbackToLegacy(reason: String)
  }

  private var textureView: TextureView? = null
  private var videoLayout: CircleFrameLayout? = null
  private var rootLayout: FrameLayoutFix? = null
  private var backgroundView: RecordBackgroundView? = null

  // Authentic TGX UI overlays
  private var topBadgeView: TextView? = null
  private var lensBarView: LinearLayout? = null
  private var flashButtonWrap: RecordControllerButton? = null
  private var flashIconView: ImageView? = null

  private var camera2: MokoRoundCamera2? = null
  private var glRenderer: MokoRoundGlRenderer? = null
  private var encoder: MokoRoundEncoder? = null

  private var activeResolution: Int = MokoRoundConfig.RES_ULTRA
  private var activeTargetFps: Int = MokoRoundConfig.FPS_60
  private var negotiatedFps: Int = MokoRoundConfig.FPS_60
  private var supersampleOnSend: Boolean = false
  private var activeTransformer: Transformer? = null

  private var isFrontFacing: Boolean = true
  private var hasRearFlashUnit: Boolean = false
  private var flashOrRingLightOn: Boolean = false
  private var hasBoostedBrightness: Boolean = false
  private var savedWindowBrightness: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

  private var currentLenses: List<MokoRoundCamera2.LensOption> = emptyList()
  private var activeLensIndex: Int = 0
  private var minZoom: Float = 1f
  private var maxZoom: Float = 1f
  private var currentZoom: Float = 1f
  private var zoomAnimator: ValueAnimator? = null

  private var pendingKey: String? = null
  private var pendingDelegate: RoundVideoRecorder.Delegate? = null
  private var pendingOutputPath: String? = null

  @Volatile
  private var isCapturing: Boolean = false
  @Volatile
  private var isDestroyed: Boolean = false

  private var readyDispatched: Boolean = false
  private var lastVisibilityFactor: Float = 0f

  private val scaleDetector = ScaleGestureDetector(
    activity,
    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
      override fun onScale(detector: ScaleGestureDetector): Boolean {
        if (maxZoom <= minZoom) return false
        cancelZoomAnimation()
        currentZoom = (currentZoom * detector.scaleFactor).coerceIn(minZoom, maxZoom)
        camera2?.setZoomRatio(currentZoom)
        syncActiveLensHighlightFromZoom(currentZoom)
        return true
      }
    }
  )

  private val gestureDetector = GestureDetector(
    activity,
    object : GestureDetector.SimpleOnGestureListener() {
      override fun onDoubleTap(e: MotionEvent): Boolean {
        if (MokoPrefs.isRoundDoubleTapFlipEnabled(activity)) {
          switchCamera()
          return true
        }
        return false
      }
    }
  )

  fun getActiveResolution(): Int = activeResolution

  fun isActive(): Boolean = !isDestroyed && textureView != null

  /**
   * Attaches the Camera2 TextureView inside [circleLayout] and mounts authentic TGX
   * overlay controls onto [root].
   */
  fun prepare(
    circleLayout: CircleFrameLayout,
    root: FrameLayoutFix,
    bgView: RecordBackgroundView
  ) {
    isDestroyed = false
    readyDispatched = false
    flashOrRingLightOn = false
    this.videoLayout = circleLayout
    this.rootLayout = root
    this.backgroundView = bgView

    activeResolution = MokoRoundConfig.getResolution(activity)
    activeTargetFps = MokoRoundConfig.getTargetFps(activity)
    negotiatedFps = activeTargetFps
    supersampleOnSend = MokoPrefs.isRoundSupersampleOnSendEnabled(activity)
    isFrontFacing = !Settings.instance().startRoundWithRear()

    // 1. Add Camera2 TextureView to CircleFrameLayout (at index 1, above placeholder & below preview)
    val tv = TextureView(activity).apply {
      layoutParams = FrameLayoutFix.newParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
      surfaceTextureListener = this@MokoRoundController
      setOnTouchListener { _, event ->
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        true
      }
    }
    textureView = tv
    val insertIndex = minOf(1, circleLayout.childCount)
    circleLayout.addView(tv, insertIndex)

    // 2. Mount authentic TGX overlays
    mountOverlays(root)
    updateThemeColors()
    updateOverlayLayout(lastVisibilityFactor)

    // If TextureView is already available (rare), kick off immediately
    if (tv.isAvailable && tv.surfaceTexture != null) {
      onSurfaceTextureAvailable(tv.surfaceTexture!!, tv.width, tv.height)
    }
  }

  private fun mountOverlays(root: FrameLayoutFix) {
    // Top minimal quality/FPS pill tucked cleanly inside the top of the circle (never overlaps progress ring)
    val badge = TextView(activity).apply {
      typeface = Fonts.getRobotoMedium()
      setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f)
      setTextColor(Color.WHITE)
      setPadding(Screen.dp(8f), Screen.dp(2.5f), Screen.dp(8f), Screen.dp(2.5f))
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = Screen.dp(10f).toFloat()
        setColor(0x59000000)
      }
      text = formatBadgeText(activeTargetFps)
      alpha = 0f
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        elevation = Screen.dp(3f).toFloat()
        translationZ = Screen.dp(3f).toFloat()
      }
      layoutParams = FrameLayoutFix.newParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.CENTER_HORIZONTAL or Gravity.TOP
      )
    }
    topBadgeView = badge
    root.addView(badge)

    // Lens switcher capsule (0.5x / 1x / 2x) directly under the circle
    val lensBar = LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER
      setPadding(Screen.dp(3f), Screen.dp(3f), Screen.dp(3f), Screen.dp(3f))
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = Screen.dp(18f).toFloat()
        setColor(0x66000000)
      }
      alpha = 0f
      visibility = View.GONE
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        elevation = Screen.dp(2f).toFloat()
        translationZ = Screen.dp(2f).toFloat()
      }
      layoutParams = FrameLayoutFix.newParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.CENTER_HORIZONTAL or Gravity.TOP
      )
    }
    lensBarView = lensBar
    root.addView(lensBar)

    // Flash / Front Screen Ring-Light button using exact TGX RecordControllerButton
    val flashIcon = ImageView(activity).apply {
      scaleType = ImageView.ScaleType.CENTER
      setImageResource(R.drawable.baseline_flash_off_24)
      layoutParams = FrameLayoutFix.newParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
    }
    flashIconView = flashIcon

    val flashWrap = RecordControllerButton(activity).apply {
      init(null)
      addView(flashIcon)
      setOnClickListener { toggleFlashOrRingLight() }
      alpha = 0f
    }
    flashButtonWrap = flashWrap
    root.addView(flashWrap)
  }

  fun updateThemeColors() {
    flashButtonWrap?.invalidate()
    updateFlashIconAppearance()
    if (!flashOrRingLightOn) {
      backgroundView?.setBackgroundColor(Theme.getColor(ColorId.previewBackground))
    }
  }

  /**
   * Synchronizes overlay positions and alpha with [RecordAudioVideoController]'s own animations.
   */
  fun updateOverlayLayout(
    videoRange: Float,
    buttonScale: Float = 1f,
    rightColumnCenterX: Float = -1f,
    flashTargetY: Float = -1f
  ) {
    lastVisibilityFactor = videoRange
    val circle = videoLayout ?: return

    val circleTop = circle.translationY
    val circleHeight = circle.measuredHeight
    val overlayAlpha = videoRange.coerceIn(0f, 1f)

    topBadgeView?.let { badge ->
      badge.alpha = overlayAlpha
      if (circleHeight > 0) {
        badge.translationY = circleTop + Screen.dp(10f)
      }
    }

    lensBarView?.let { bar ->
      bar.alpha = if (currentLenses.size > 1) overlayAlpha else 0f
      if (circleHeight > 0) {
        bar.translationY = circleTop + circleHeight + Screen.dp(14f)
      }
    }

    flashButtonWrap?.let { btn ->
      val visible = isFrontFacing || hasRearFlashUnit
      btn.alpha = if (visible) overlayAlpha else 0f
      btn.scaleX = buttonScale
      btn.scaleY = buttonScale
      if (rightColumnCenterX >= 0f && btn.measuredWidth > 0) {
        btn.translationX = rightColumnCenterX - btn.measuredWidth / 2f
      }
      if (flashTargetY >= 0f) {
        btn.translationY = flashTargetY
      }
    }
  }

  fun getFlashButtonHeight(): Int {
    val btn = flashButtonWrap ?: return 0
    return if (isFrontFacing || hasRearFlashUnit) btn.measuredHeight else 0
  }

  override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
    if (isDestroyed) return
    val mirrorOut = MokoPrefs.isRoundMirrorFrontEnabled(activity)
    val renderer = MokoRoundGlRenderer(mirrorFrontOutput = mirrorOut) {
      UI.post {
        if (!isDestroyed && !readyDispatched) {
          readyDispatched = true
          callbacks.onProCameraReady()
        }
      }
    }
    glRenderer = renderer
    val camSt = renderer.init(surface, width, height)
    if (camSt == null) {
      triggerFallback("GL init returned null SurfaceTexture")
      return
    }

    val cam = MokoRoundCamera2(activity, this)
    camera2 = cam
    cam.start(
      surfaceTexture = camSt,
      preferFront = isFrontFacing,
      resolution = activeResolution,
      fps = activeTargetFps,
      stabilization = MokoPrefs.isRoundStabilizationEnabled(activity)
    )
  }

  override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
    glRenderer?.updatePreviewSize(width, height)
  }

  override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
    return true
  }

  override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
    // Driven by GL thread
  }

  override fun onCameraConfigured(
    previewWidth: Int,
    previewHeight: Int,
    rotationDegrees: Int,
    isFrontFacing: Boolean,
    negotiatedFps: Int,
    lenses: List<MokoRoundCamera2.LensOption>,
    activeLensIndex: Int,
    minZoom: Float,
    maxZoom: Float,
    hasFlashUnit: Boolean
  ) {
    this.isFrontFacing = isFrontFacing
    this.negotiatedFps = negotiatedFps
    this.currentLenses = lenses
    this.activeLensIndex = activeLensIndex
    this.minZoom = minZoom
    this.maxZoom = maxZoom
    this.currentZoom = lenses.getOrNull(activeLensIndex)?.zoomRatio ?: 1f
    this.hasRearFlashUnit = hasFlashUnit

    glRenderer?.updateCameraFormat(previewWidth, previewHeight, rotationDegrees, isFrontFacing)

    UI.post {
      if (isDestroyed) return@post
      topBadgeView?.text = formatBadgeText(negotiatedFps)
      rebuildLensButtons()
      updateFlashIconAppearance()
      // If we switched away from front camera while ring-light was on, restore scrim/brightness
      if (!isFrontFacing && flashOrRingLightOn) {
        setRingLightVisuals(false)
        camera2?.setTorchEnabled(true)
      } else if (isFrontFacing && flashOrRingLightOn) {
        setRingLightVisuals(true)
      }
    }
  }

  override fun onCameraError(reason: String, throwable: Throwable?) {
    Log.e(Log.TAG_ROUND, "MokoRoundCamera2 error: %s", throwable, reason)
    if (!isCapturing) {
      triggerFallback(reason)
    }
  }

  private fun triggerFallback(reason: String) {
    UI.post {
      if (isDestroyed) return@post
      Log.w(Log.TAG_ROUND, "Pro Round Recorder falling back to stock legacy recorder: %s", reason)
      destroy()
      callbacks.onProCameraFallbackToLegacy(reason)
    }
  }

  fun switchCamera() {
    if (isDestroyed) return
    val cam = camera2 ?: return
    val renderer = glRenderer ?: return
    if (!cam.hasMultipleFacings()) return

    val nextFront = !isFrontFacing
    cancelZoomAnimation()
    playCircleFlipAnimation()

    val freshSt = renderer.prepareCameraSwitch() ?: return
    if (cam.switchFacing(freshSt)) {
      isFrontFacing = nextFront
      callbacks.onProCameraSwitched(true, nextFront)
      if (flashOrRingLightOn) {
        if (nextFront) {
          setRingLightVisuals(true)
        } else {
          setRingLightVisuals(false)
        }
      }
    }
  }

  private fun playCircleFlipAnimation() {
    val circle = videoLayout ?: return
    val half = ObjectAnimator.ofFloat(circle, View.ROTATION_Y, 0f, 90f).apply {
      duration = 120L
      interpolator = AnimatorUtils.ACCELERATE_INTERPOLATOR
      addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
          circle.rotationY = -90f
          ObjectAnimator.ofFloat(circle, View.ROTATION_Y, -90f, 0f).apply {
            duration = 140L
            interpolator = AnimatorUtils.DECELERATE_INTERPOLATOR
            start()
          }
        }
      })
    }
    half.start()
  }

  private fun toggleFlashOrRingLight() {
    if (isDestroyed) return
    flashOrRingLightOn = !flashOrRingLightOn
    flashButtonWrap?.setActive(flashOrRingLightOn, true)
    updateFlashIconAppearance()

    if (isFrontFacing) {
      setRingLightVisuals(flashOrRingLightOn)
    } else {
      setRingLightVisuals(false)
      camera2?.setTorchEnabled(flashOrRingLightOn)
    }
  }

  private fun setRingLightVisuals(enabled: Boolean) {
    val bg = backgroundView
    val window = activity.window
    if (enabled) {
      bg?.setBackgroundColor(0xF6FFF8EE.toInt())
      if (window != null) {
        val lp = window.attributes
        if (!hasBoostedBrightness) {
          savedWindowBrightness = lp.screenBrightness
          hasBoostedBrightness = true
        }
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        window.attributes = lp
      }
    } else {
      bg?.setBackgroundColor(Theme.getColor(ColorId.previewBackground))
      if (window != null && hasBoostedBrightness) {
        val lp = window.attributes
        lp.screenBrightness = savedWindowBrightness
        window.attributes = lp
        hasBoostedBrightness = false
      }
    }
  }

  private fun updateFlashIconAppearance() {
    val icon = flashIconView ?: return
    icon.setImageResource(
      if (flashOrRingLightOn) R.drawable.baseline_flash_on_24 else R.drawable.baseline_flash_off_24
    )
    icon.setColorFilter(
      if (flashOrRingLightOn) Color.WHITE else Theme.iconColor()
    )
  }

  private fun rebuildLensButtons() {
    val bar = lensBarView ?: return
    bar.removeAllViews()
    if (currentLenses.size <= 1) {
      bar.visibility = View.GONE
      return
    }
    bar.visibility = View.VISIBLE
    bar.alpha = lastVisibilityFactor

    currentLenses.forEachIndexed { index, lens ->
      val active = index == activeLensIndex
      val btn = TextView(activity).apply {
        text = lens.label
        typeface = Fonts.getRobotoMedium()
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
        gravity = Gravity.CENTER
        minWidth = Screen.dp(34f)
        height = Screen.dp(28f)
        setPadding(Screen.dp(6f), 0, Screen.dp(6f), 0)
        setTextColor(if (active) 0xFF141B24.toInt() else Color.WHITE)
        background = if (active) {
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = Screen.dp(14f).toFloat()
            setColor(0xEBFFFFFF.toInt())
          }
        } else {
          null
        }
        setOnClickListener {
          val wasDiscrete = currentLenses.getOrNull(activeLensIndex)?.discreteCameraId != null
          activeLensIndex = index
          if (lens.discreteCameraId != null || wasDiscrete) {
            cancelZoomAnimation()
            currentZoom = lens.zoomRatio
            camera2?.selectLens(index) { glRenderer?.prepareCameraSwitch() }
          } else {
            animateZoomTo(lens.zoomRatio)
          }
          rebuildLensButtons()
        }
      }
      bar.addView(btn)
    }
  }

  private fun animateZoomTo(targetZoom: Float) {
    val clampedTarget = targetZoom.coerceIn(minZoom, maxZoom)
    val startZoom = currentZoom.coerceIn(minZoom, maxZoom)
    cancelZoomAnimation()
    if (kotlin.math.abs(clampedTarget - startZoom) < 0.01f) {
      currentZoom = clampedTarget
      camera2?.setZoomRatio(clampedTarget)
      return
    }
    val logStart = kotlin.math.ln(startZoom.toDouble())
    val logEnd = kotlin.math.ln(clampedTarget.toDouble())
    zoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = 220L
      interpolator = AnimatorUtils.DECELERATE_INTERPOLATOR
      addUpdateListener { anim ->
        val t = anim.animatedValue as Float
        val z = kotlin.math.exp(logStart + (logEnd - logStart) * t).toFloat()
          .coerceIn(minZoom, maxZoom)
        currentZoom = z
        camera2?.setZoomRatio(z)
      }
      start()
    }
  }

  private fun cancelZoomAnimation() {
    zoomAnimator?.cancel()
    zoomAnimator = null
  }

  private fun syncActiveLensHighlightFromZoom(zoom: Float) {
    if (currentLenses.size <= 1) return
    val closest = currentLenses.indices.minByOrNull { idx ->
      kotlin.math.abs(currentLenses[idx].zoomRatio - zoom)
    } ?: return
    if (closest != activeLensIndex) {
      activeLensIndex = closest
      UI.post { rebuildLensButtons() }
    }
  }

  private fun formatBadgeText(fps: Int): String {
    return if (supersampleOnSend) {
      "1080→${activeResolution}p · $fps"
    } else {
      "${activeResolution}p · $fps"
    }
  }

  // Recording Entry Points (matching RoundVideoRecorder.Delegate contract)

  fun startCapture(key: String?, delegate: RoundVideoRecorder.Delegate?, outputPath: String?) {
    if (isCapturing || isDestroyed || key == null || delegate == null || outputPath == null) return
    isCapturing = true
    pendingKey = key
    pendingDelegate = delegate
    pendingOutputPath = outputPath

    val targetRes = activeResolution
    val fps = negotiatedFps
    val use1080 = supersampleOnSend
    val captureRes = if (use1080) MokoRoundConfig.CAPTURE_RES_1080 else targetRes
    val vBitrate = if (use1080) {
      MokoRoundConfig.getCaptureBitrate1080(fps)
    } else {
      MokoRoundConfig.getVideoBitrate(targetRes, fps)
    }
    val aBitrate = MokoRoundConfig.getAudioBitrate(activity)
    val finalFile = File(outputPath)
    val recordFile = if (use1080) File("$outputPath.1080.mp4") else finalFile

    Background.instance().post {
      if (!isCapturing || isDestroyed) return@post
      try {
        val enc = MokoRoundEncoder(
          outputFile = recordFile,
          resolution = captureRes,
          targetFps = fps,
          videoBitrate = vBitrate,
          audioBitrate = aBitrate,
          onProgress = { bytes ->
            if (!use1080) {
              UI.post { delegate.onVideoRecordProgress(key, bytes) }
            }
          },
          onFinished = { fileSize, durationMs ->
            if (use1080 && fileSize > 0L && recordFile.exists()) {
              transcodeSupersampledOnMain(
                sourceFile = recordFile,
                destFile = finalFile,
                targetRes = targetRes,
                targetFps = fps,
                durationMs = durationMs,
                key = key,
                delegate = delegate
              )
            } else {
              if (use1080) {
                try { recordFile.delete() } catch (_: Throwable) {}
              }
              UI.post {
                delegate.onVideoRecordingFinished(key, fileSize, durationMs, TimeUnit.MILLISECONDS)
              }
            }
          }
        )
        val inputSurface = enc.start()
        encoder = enc
        glRenderer?.attachEncoder(enc, inputSurface, captureRes, enc.baseClockNs)
        val startMs = android.os.SystemClock.uptimeMillis()
        UI.post {
          delegate.onVideoRecordingStarted(key, startMs)
        }
      } catch (t: Throwable) {
        Log.e(Log.TAG_ROUND, "Failed to start MokoRoundEncoder", t)
        isCapturing = false
        if (use1080) {
          try { recordFile.delete() } catch (_: Throwable) {}
        }
        UI.post {
          delegate.onVideoRecordingFinished(key, -1L, -1L, null)
        }
      }
    }
  }

  private fun transcodeSupersampledOnMain(
    sourceFile: File,
    destFile: File,
    targetRes: Int,
    targetFps: Int,
    durationMs: Long,
    key: String,
    delegate: RoundVideoRecorder.Delegate
  ) {
    UI.post {
      try {
        if (destFile.exists()) {
          destFile.delete()
        }
        val targetBitrate = MokoRoundConfig.getVideoBitrate(targetRes, targetFps)
        val encoderFactory = DefaultEncoderFactory.Builder(activity)
          .setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder()
              .setBitrate(targetBitrate)
              .build()
          )
          .build()

        val transformer = Transformer.Builder(activity)
          .setVideoMimeType(MimeTypes.VIDEO_H264)
          .setAudioMimeType(MimeTypes.AUDIO_AAC)
          .setEncoderFactory(encoderFactory)
          .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
              activeTransformer = null
              try { sourceFile.delete() } catch (_: Throwable) {}
              val finalSize = if (destFile.exists()) destFile.length() else -1L
              delegate.onVideoRecordingFinished(key, finalSize, durationMs, TimeUnit.MILLISECONDS)
            }

            override fun onError(
              composition: Composition,
              exportResult: ExportResult,
              exportException: ExportException
            ) {
              activeTransformer = null
              Log.e(Log.TAG_ROUND, "1080p->%dp round video transcode failed", exportException, targetRes)
              try { sourceFile.delete() } catch (_: Throwable) {}
              try { destFile.delete() } catch (_: Throwable) {}
              delegate.onVideoRecordingFinished(key, -1L, -1L, null)
            }
          })
          .build()

        activeTransformer = transformer
        val mediaItem = MediaItem.fromUri(sourceFile.toURI().toString())
        val effects = Effects(
          emptyList(),
          listOf(Presentation.createForWidthAndHeight(targetRes, targetRes, Presentation.LAYOUT_SCALE_TO_FIT))
        )
        val edited = EditedMediaItem.Builder(mediaItem)
          .setEffects(effects)
          .build()
        transformer.start(edited, destFile.absolutePath)
      } catch (t: Throwable) {
        activeTransformer = null
        Log.e(Log.TAG_ROUND, "Failed to start Media3 Transformer", t)
        try { sourceFile.delete() } catch (_: Throwable) {}
        delegate.onVideoRecordingFinished(key, -1L, -1L, null)
      }
    }
  }

  fun finishCapture(key: String?, saveResult: Boolean) {
    if (!isCapturing) return
    isCapturing = false
    val resolvedKey = key ?: pendingKey
    val activeEnc = encoder
    encoder = null

    if (activeEnc != null) {
      val renderer = glRenderer
      if (renderer != null) {
        renderer.detachEncoder {
          Background.instance().post {
            activeEnc.stop(saveResult)
          }
        }
      } else {
        Background.instance().post {
          activeEnc.stop(saveResult)
        }
      }
    } else {
      val del = pendingDelegate
      if (resolvedKey != null) {
        UI.post { del?.onVideoRecordingFinished(resolvedKey, -1L, -1L, null) }
      }
    }
  }

  fun destroy() {
    if (isDestroyed) return
    isDestroyed = true

    if (isCapturing) {
      finishCapture(pendingKey ?: "", false)
    }

    setRingLightVisuals(false)
    flashOrRingLightOn = false
    cancelZoomAnimation()

    camera2?.close()
    camera2 = null

    glRenderer?.release()
    glRenderer = null

    textureView?.let { tv ->
      tv.surfaceTextureListener = null
      (tv.parent as? ViewGroup)?.removeView(tv)
    }
    textureView = null

    topBadgeView?.let { (it.parent as? ViewGroup)?.removeView(it) }
    topBadgeView = null

    lensBarView?.let { (it.parent as? ViewGroup)?.removeView(it) }
    lensBarView = null

    flashButtonWrap?.let { (it.parent as? ViewGroup)?.removeView(it) }
    flashButtonWrap = null
    flashIconView = null

    videoLayout?.rotationY = 0f
    videoLayout = null
    rootLayout = null
    backgroundView = null
    pendingDelegate = null
    pendingKey = null
    pendingOutputPath = null
  }
}
