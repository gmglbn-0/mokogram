package dev.mokogram.round

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import dev.mokogram.MokoPrefs

/**
 * Configuration presets and Camera2 capability detection for Mokogram's opt-in
 * Pro Round Videos recorder.
 */
object MokoRoundConfig {
  const val RES_STANDARD = 384
  const val RES_HIGH = 480
  const val RES_ULTRA = 640 // Hard ceiling enforced by TDLib VideoNotesManager (<= 640)
  const val CAPTURE_RES_1080 = 1080

  const val FPS_30 = 30
  const val FPS_60 = 60

  const val AUDIO_BITRATE_STANDARD = 64_000
  const val AUDIO_BITRATE_HIGH = 128_000
  const val AUDIO_SAMPLE_RATE = 48_000

  @JvmStatic
  fun isCamera2Supported(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      return false
    }
    return try {
      val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
      manager.cameraIdList.isNotEmpty()
    } catch (_: Throwable) {
      false
    }
  }

  @JvmStatic
  fun isCamera2LegacyOnly(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      return true
    }
    return try {
      val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return true
      val ids = manager.cameraIdList
      if (ids.isEmpty()) return true
      ids.all { id ->
        val level = manager.getCameraCharacteristics(id)
          .get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
        level == null || level == CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
      }
    } catch (_: Throwable) {
      true
    }
  }

  @JvmStatic
  fun shouldUseProRecorder(context: Context): Boolean {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP &&
      MokoPrefs.isProRoundRecorderEnabled(context) &&
      isCamera2Supported(context)
  }

  @JvmStatic
  fun getResolution(context: Context): Int {
    return when (MokoPrefs.getRoundVideoResolution(context)) {
      RES_STANDARD -> RES_STANDARD
      RES_HIGH -> RES_HIGH
      else -> RES_ULTRA
    }
  }

  @JvmStatic
  fun getTargetFps(context: Context): Int {
    return if (MokoPrefs.getRoundVideoFps(context) == FPS_30) FPS_30 else FPS_60
  }

  @JvmStatic
  fun getVideoBitrate(resolution: Int, fps: Int): Int {
    val highFps = fps >= 50
    return when (resolution) {
      RES_STANDARD -> if (highFps) 1_600_000 else 1_000_000
      RES_HIGH -> if (highFps) 2_400_000 else 1_500_000
      else -> if (highFps) 3_500_000 else 2_200_000
    }
  }

  @JvmStatic
  fun getCaptureBitrate1080(fps: Int): Int {
    return if (fps >= 50) 8_500_000 else 5_500_000
  }

  @JvmStatic
  fun getAudioBitrate(context: Context): Int {
    return if (MokoPrefs.isRoundAudioHighQuality(context)) {
      AUDIO_BITRATE_HIGH
    } else {
      AUDIO_BITRATE_STANDARD
    }
  }
}
