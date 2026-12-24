package dev.mokogram.round

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.WindowManager
import androidx.annotation.RequiresApi
import org.thunderdog.challegram.Log
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Camera2 session manager for Pro Round Videos:
 * - Negotiates 60 FPS AE ranges with graceful 30-60 / 30 FPS fallback
 * - Selects supersampled sensor output sizes (>= targetResolution)
 * - Supports logical multi-camera optical zoom (0.5x / 1x / 2x / 3x) and discrete ultra-wide fallback
 * - Enables Preview/Video EIS + OIS when available
 * - Supports Rear Torch and safe async camera switching
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class MokoRoundCamera2(
  private val context: Context,
  private val listener: Listener
) {

  data class LensOption(
    val label: String,
    val zoomRatio: Float,
    val discreteCameraId: String? = null
  )

  interface Listener {
    fun onCameraConfigured(
      previewWidth: Int,
      previewHeight: Int,
      rotationDegrees: Int,
      isFrontFacing: Boolean,
      negotiatedFps: Int,
      lenses: List<LensOption>,
      activeLensIndex: Int,
      minZoom: Float,
      maxZoom: Float,
      hasFlashUnit: Boolean
    )

    fun onCameraError(reason: String, throwable: Throwable?)
  }

  private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

  private var thread: HandlerThread? = null
  private var handler: Handler? = null

  private var cameraDevice: CameraDevice? = null
  private var captureSession: CameraCaptureSession? = null
  private var requestBuilder: CaptureRequest.Builder? = null
  private var targetSurface: Surface? = null

  private var currentCameraId: String? = null
  private var frontCameraId: String? = null
  private var rearMainCameraId: String? = null
  private var rearUltraWideCameraId: String? = null

  private var isFrontFacing: Boolean = true
  private var currentCharacteristics: CameraCharacteristics? = null
  private var activeArraySize: Rect? = null
  private var minZoomRatio: Float = 1f
  private var maxZoomRatio: Float = 1f
  private var currentZoomRatio: Float = 1f
  private var torchEnabled: Boolean = false
  private var currentLenses: List<LensOption> = emptyList()
  private var currentLensIndex: Int = 0

  @Volatile
  private var generation: Int = 0

  @Volatile
  private var closed: Boolean = false

  private var targetResolution: Int = MokoRoundConfig.RES_ULTRA
  private var targetFps: Int = MokoRoundConfig.FPS_60
  private var enableStabilization: Boolean = true

  init {
    discoverCameras()
  }

  private fun discoverCameras() {
    try {
      var bestRearId: String? = null
      var bestRearFocal = Float.MAX_VALUE
      val rearCandidates = mutableListOf<Pair<String, Float>>()

      for (id in cameraManager.cameraIdList) {
        val chars = cameraManager.getCameraCharacteristics(id)
        val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
        if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
          if (frontCameraId == null) {
            frontCameraId = id
          }
        } else if (facing == CameraCharacteristics.LENS_FACING_BACK) {
          val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
          val focal = focals?.firstOrNull() ?: 4.0f
          rearCandidates.add(id to focal)
          if (bestRearId == null) {
            bestRearId = id
            bestRearFocal = focal
          }
        }
      }

      rearMainCameraId = bestRearId
      // Check for a discrete ultra-wide camera ID on devices that don't merge UW into logical zoom < 1.0
      if (bestRearId != null && rearCandidates.size > 1) {
        val mainChars = cameraManager.getCameraCharacteristics(bestRearId)
        val hasLogicalWide = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          val range = mainChars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
          range != null && range.lower < 0.9f
        } else {
          false
        }
        if (!hasLogicalWide) {
          val widest = rearCandidates
            .filter { it.first != bestRearId && it.second < bestRearFocal * 0.72f }
            .minByOrNull { it.second }
          rearUltraWideCameraId = widest?.first
        }
      }
    } catch (t: Throwable) {
      Log.w(Log.TAG_ROUND, "Failed to discover Camera2 devices", t)
    }
  }

  fun hasMultipleFacings(): Boolean = frontCameraId != null && rearMainCameraId != null

  fun isFront(): Boolean = isFrontFacing

  fun start(
    surfaceTexture: SurfaceTexture,
    preferFront: Boolean,
    resolution: Int,
    fps: Int,
    stabilization: Boolean
  ) {
    closed = false
    targetResolution = resolution
    targetFps = fps
    enableStabilization = stabilization
    isFrontFacing = if (preferFront && frontCameraId != null) true else rearMainCameraId == null

    ensureThread()
    val cameraId = resolvePrimaryCameraId(isFrontFacing)
    if (cameraId == null) {
      listener.onCameraError("No Camera2 device available", null)
      return
    }
    openCameraInternal(cameraId, surfaceTexture, initialZoom = 1f)
  }

  fun switchFacing(newSurfaceTexture: SurfaceTexture): Boolean {
    if (!hasMultipleFacings() || closed) return false
    isFrontFacing = !isFrontFacing
    torchEnabled = false
    val cameraId = resolvePrimaryCameraId(isFrontFacing) ?: return false
    openCameraInternal(cameraId, newSurfaceTexture, initialZoom = 1f)
    return true
  }

  fun selectLens(index: Int, newSurfaceTextureProvider: () -> SurfaceTexture?) {
    val lenses = currentLenses
    if (index !in lenses.indices || closed) return
    val option = lenses[index]
    currentLensIndex = index

    if (option.discreteCameraId != null && option.discreteCameraId != currentCameraId) {
      val st = newSurfaceTextureProvider() ?: return
      openCameraInternal(option.discreteCameraId, st, initialZoom = 1f)
    } else if (option.discreteCameraId == null && currentCameraId != resolvePrimaryCameraId(isFrontFacing)) {
      val mainId = resolvePrimaryCameraId(isFrontFacing) ?: return
      val st = newSurfaceTextureProvider() ?: return
      openCameraInternal(mainId, st, initialZoom = option.zoomRatio)
    } else {
      setZoomRatio(option.zoomRatio)
    }
  }

  fun setZoomRatio(zoom: Float) {
    val h = handler ?: return
    h.post {
      if (closed) return@post
      val clamped = zoom.coerceIn(minZoomRatio, maxZoomRatio)
      currentZoomRatio = clamped
      val builder = requestBuilder ?: return@post
      val session = captureSession ?: return@post
      applyZoomToBuilder(builder, clamped)
      try {
        session.setRepeatingRequest(builder.build(), null, h)
      } catch (t: Throwable) {
        Log.w(Log.TAG_ROUND, "Failed to update zoom ratio", t)
      }
    }
  }

  fun setTorchEnabled(enabled: Boolean) {
    val h = handler ?: return
    h.post {
      if (closed || isFrontFacing) return@post
      val hasFlash = currentCharacteristics?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
      if (!hasFlash) return@post
      torchEnabled = enabled
      val builder = requestBuilder ?: return@post
      val session = captureSession ?: return@post
      builder.set(
        CaptureRequest.FLASH_MODE,
        if (enabled) CameraMetadata.FLASH_MODE_TORCH else CameraMetadata.FLASH_MODE_OFF
      )
      try {
        session.setRepeatingRequest(builder.build(), null, h)
      } catch (t: Throwable) {
        Log.w(Log.TAG_ROUND, "Failed to update torch state", t)
      }
    }
  }

  fun close() {
    closed = true
    generation++
    val h = handler
    val t = thread
    handler = null
    thread = null
    if (h != null && t != null) {
      h.post {
        closeCameraSync()
        t.quitSafely()
      }
    }
  }

  private fun ensureThread() {
    if (thread == null) {
      val t = HandlerThread("MokoRoundCam2")
      t.start()
      thread = t
      handler = Handler(t.looper)
    }
  }

  private fun resolvePrimaryCameraId(front: Boolean): String? {
    return if (front) frontCameraId ?: rearMainCameraId else rearMainCameraId ?: frontCameraId
  }

  @SuppressLint("MissingPermission")
  private fun openCameraInternal(cameraId: String, surfaceTexture: SurfaceTexture, initialZoom: Float) {
    val h = handler ?: return
    val myGen = ++generation
    h.post {
      if (closed || myGen != generation) return@post
      closeCameraSync()
      try {
        val chars = cameraManager.getCameraCharacteristics(cameraId)
        currentCameraId = cameraId
        currentCharacteristics = chars
        activeArraySize = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)

        // Zoom range & optical lens options
        configureZoomAndLenses(chars, cameraId, initialZoom)

        // Pick best supersampled size & FPS range
        val chosenSize = pickBestSize(chars, targetResolution, targetFps)
        val fpsRange = pickBestFpsRange(chars, chosenSize, targetFps)
        val negotiatedFps = if (fpsRange.upper >= 55) 60 else fpsRange.upper

        surfaceTexture.setDefaultBufferSize(chosenSize.width, chosenSize.height)
        val surface = Surface(surfaceTexture)
        targetSurface = surface

        val sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val displayRotation = getDisplayRotationDegrees()
        val rotation = computeRelativeRotation(sensorOrientation, displayRotation, isFrontFacing)
        val hasFlash = !isFrontFacing && (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true)

        listener.onCameraConfigured(
          previewWidth = chosenSize.width,
          previewHeight = chosenSize.height,
          rotationDegrees = rotation,
          isFrontFacing = isFrontFacing,
          negotiatedFps = negotiatedFps,
          lenses = currentLenses,
          activeLensIndex = currentLensIndex,
          minZoom = minZoomRatio,
          maxZoom = maxZoomRatio,
          hasFlashUnit = hasFlash
        )

        cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
          override fun onOpened(camera: CameraDevice) {
            if (closed || myGen != generation) {
              try { camera.close() } catch (_: Throwable) {}
              return
            }
            cameraDevice = camera
            createCaptureSession(camera, surface, chars, fpsRange, myGen)
          }

          override fun onDisconnected(camera: CameraDevice) {
            try { camera.close() } catch (_: Throwable) {}
            if (cameraDevice === camera) cameraDevice = null
          }

          override fun onError(camera: CameraDevice, error: Int) {
            try { camera.close() } catch (_: Throwable) {}
            if (cameraDevice === camera) cameraDevice = null
            if (!closed && myGen == generation) {
              listener.onCameraError("CameraDevice error=$error", null)
            }
          }
        }, h)
      } catch (t: Throwable) {
        Log.e(Log.TAG_ROUND, "Failed to open Camera2 id=%s", t, cameraId)
        if (!closed && myGen == generation) {
          listener.onCameraError("openCamera failed", t)
        }
      }
    }
  }

  @Suppress("DEPRECATION")
  private fun createCaptureSession(
    camera: CameraDevice,
    surface: Surface,
    chars: CameraCharacteristics,
    fpsRange: Range<Int>,
    myGen: Int
  ) {
    val h = handler ?: return
    try {
      val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
      builder.addTarget(surface)
      builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
      builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
      builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
      builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
      builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
      builder.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_FAST)
      builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST)

      if (enableStabilization) {
        applyStabilization(builder, chars)
      }
      applyZoomToBuilder(builder, currentZoomRatio)
      if (torchEnabled && !isFrontFacing && chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
        builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
      }

      requestBuilder = builder

      camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
          if (closed || myGen != generation) {
            try { session.close() } catch (_: Throwable) {}
            return
          }
          captureSession = session
          try {
            session.setRepeatingRequest(builder.build(), null, h)
          } catch (t: Throwable) {
            Log.e(Log.TAG_ROUND, "setRepeatingRequest failed", t)
            listener.onCameraError("setRepeatingRequest failed", t)
          }
        }

        override fun onConfigureFailed(session: CameraCaptureSession) {
          if (!closed && myGen == generation) {
            listener.onCameraError("CameraCaptureSession configure failed", null)
          }
        }
      }, h)
    } catch (t: Throwable) {
      Log.e(Log.TAG_ROUND, "createCaptureSession failed", t)
      if (!closed && myGen == generation) {
        listener.onCameraError("createCaptureSession failed", t)
      }
    }
  }

  private fun applyStabilization(builder: CaptureRequest.Builder, chars: CameraCharacteristics) {
    val videoModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
    val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)

    val supportsPreviewStab = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      videoModes != null &&
      videoModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)

    if (supportsPreviewStab && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      builder.set(
        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
        CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
      )
    } else if (videoModes != null && videoModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)) {
      builder.set(
        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
        CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
      )
    }

    if (oisModes != null && oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
      builder.set(
        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
        CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
      )
    }
  }

  private fun configureZoomAndLenses(chars: CameraCharacteristics, cameraId: String, initialZoom: Float) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val range = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
      minZoomRatio = range?.lower ?: 1f
      maxZoomRatio = (range?.upper ?: 1f).coerceAtMost(8f)
    } else {
      minZoomRatio = 1f
      maxZoomRatio = (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f).coerceAtMost(6f)
    }
    currentZoomRatio = initialZoom.coerceIn(minZoomRatio, maxZoomRatio)

    val lenses = mutableListOf<LensOption>()
    if (!isFrontFacing) {
      if (minZoomRatio < 0.9f) {
        val label = if (minZoomRatio <= 0.55f) "0.5×" else String.format("%.1f×", minZoomRatio)
        lenses.add(LensOption(label, minZoomRatio, null))
      } else if (rearUltraWideCameraId != null) {
        lenses.add(LensOption("0.5×", 1f, rearUltraWideCameraId))
      }
      lenses.add(LensOption("1×", 1f, null))
      if (maxZoomRatio >= 2.0f) {
        lenses.add(LensOption("2×", 2f, null))
      }
      if (maxZoomRatio >= 8.0f) {
        lenses.add(LensOption("3×", 3f, null))
      }
    } else {
      if (minZoomRatio < 0.92f) {
        val label = String.format("%.1f×", minZoomRatio)
        lenses.add(LensOption(label, minZoomRatio, null))
        lenses.add(LensOption("1×", 1f, null))
      }
    }

    currentLenses = lenses
    currentLensIndex = if (cameraId == rearUltraWideCameraId) {
      0
    } else {
      lenses.indexOfFirst { it.discreteCameraId == null && abs(it.zoomRatio - currentZoomRatio) < 0.15f }
        .takeIf { it >= 0 }
        ?: lenses.indexOfFirst { it.label == "1×" }.coerceAtLeast(0)
    }
  }

  private fun applyZoomToBuilder(builder: CaptureRequest.Builder, zoom: Float) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
    } else {
      val active = activeArraySize ?: return
      if (zoom <= 1f) {
        builder.set(CaptureRequest.SCALER_CROP_REGION, active)
      } else {
        val cropW = (active.width() / zoom).roundToInt()
        val cropH = (active.height() / zoom).roundToInt()
        val dx = (active.width() - cropW) / 2
        val dy = (active.height() - cropH) / 2
        builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(dx, dy, dx + cropW, dy + cropH))
      }
    }
  }

  private fun pickBestSize(chars: CameraCharacteristics, targetRes: Int, wantFps: Int): Size {
    val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
      ?: return Size(1280, 720)
    val sizes = map.getOutputSizes(SurfaceTexture::class.java) ?: return Size(1280, 720)

    val want60 = wantFps >= 55
    val candidates = sizes.filter { s ->
      val shortSide = min(s.width, s.height)
      val longSide = max(s.width, s.height)
      shortSide >= targetRes && longSide <= 2560
    }.ifEmpty {
      sizes.filter { max(it.width, it.height) <= 2560 }.ifEmpty { sizes.toList() }
    }

    // Prefer sizes capable of 60fps when requested, targeting 1080p+ short side for sharp zoom & supersampling
    val fpsFiltered = if (want60) {
      candidates.filter { s ->
        val minDurNs = try {
          map.getOutputMinFrameDuration(SurfaceTexture::class.java, s)
        } catch (_: Throwable) {
          0L
        }
        minDurNs == 0L || minDurNs <= 17_000_000L
      }.ifEmpty { candidates }
    } else {
      candidates
    }

    return fpsFiltered.minByOrNull { s ->
      val shortSide = min(s.width, s.height)
      val longSide = max(s.width, s.height)
      val aspectPenalty = (longSide.toFloat() / shortSide.toFloat() - 1f) * 260f
      // Target 1080p short side (e.g. 1440x1080 or 1920x1080) for crisp digital zoom and supersampling
      val idealShort = max(targetRes, 1080)
      val sizePenalty = abs(shortSide - idealShort).toFloat()
      sizePenalty + aspectPenalty
    } ?: Size(1920, 1080)
  }

  private fun pickBestFpsRange(chars: CameraCharacteristics, size: Size, wantFps: Int): Range<Int> {
    val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
      ?: return Range(30, 30)
    val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
    val minDurNs = try {
      map?.getOutputMinFrameDuration(SurfaceTexture::class.java, size) ?: 0L
    } catch (_: Throwable) {
      0L
    }
    val sizeSupports60 = minDurNs == 0L || minDurNs <= 17_000_000L

    if (wantFps >= 55 && sizeSupports60) {
      // Priority: [60, 60] locked -> [30, 60] adaptive -> highest range with upper >= 55
      ranges.firstOrNull { it.lower >= 55 && it.upper >= 55 }?.let { return it }
      ranges.firstOrNull { it.lower >= 24 && it.upper >= 55 }?.let { return it }
      ranges.filter { it.upper >= 55 }.maxByOrNull { it.lower }?.let { return it }
    }

    ranges.firstOrNull { it.lower == 30 && it.upper == 30 }?.let { return it }
    ranges.firstOrNull { it.lower in 15..30 && it.upper == 30 }?.let { return it }
    return ranges.maxByOrNull { it.upper * 100 + it.lower } ?: Range(30, 30)
  }

  @Suppress("DEPRECATION")
  private fun getDisplayRotationDegrees(): Int {
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return 0
    return when (wm.defaultDisplay?.rotation) {
      Surface.ROTATION_90 -> 90
      Surface.ROTATION_180 -> 180
      Surface.ROTATION_270 -> 270
      else -> 0
    }
  }

  private fun computeRelativeRotation(sensorOrientation: Int, displayRotation: Int, front: Boolean): Int {
    return if (front) {
      (sensorOrientation + displayRotation) % 360
    } else {
      (sensorOrientation - displayRotation + 360) % 360
    }
  }

  private fun closeCameraSync() {
    try { captureSession?.close() } catch (_: Throwable) {}
    captureSession = null
    requestBuilder = null
    try { cameraDevice?.close() } catch (_: Throwable) {}
    cameraDevice = null
    try { targetSurface?.release() } catch (_: Throwable) {}
    targetSurface = null
  }
}
