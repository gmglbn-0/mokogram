package dev.mokogram.round

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.RequiresApi
import org.thunderdog.challegram.Log
import org.thunderdog.challegram.video.Mp4Output
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Continuous hardware H.264 (High Profile) + 48 kHz AAC-LC encoder backed by Telegram X's
 * streaming Mp4OutputImpl so TDLib PreliminaryUploadFile works seamlessly while recording.
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class MokoRoundEncoder(
  private val outputFile: File,
  private val resolution: Int,
  private val targetFps: Int,
  private val videoBitrate: Int,
  private val audioBitrate: Int,
  private val onProgress: (readyBytes: Long) -> Unit,
  private val onFinished: (fileSize: Long, durationMs: Long) -> Unit
) {

  private var videoCodec: MediaCodec? = null
  private var audioCodec: MediaCodec? = null
  private var audioRecord: AudioRecord? = null
  private var inputSurface: Surface? = null
  private var mp4Output: Mp4Output? = null

  private val muxerLock = Any()
  private var videoTrackIndex = -1
  private var audioTrackIndex = -1

  private val videoBufferInfo = MediaCodec.BufferInfo()
  private val audioBufferInfo = MediaCodec.BufferInfo()

  private val running = AtomicBoolean(false)
  private var audioThread: Thread? = null

  var baseClockNs: Long = 0L
    private set
  private var startUptimeMs: Long = 0L
  private var lastReportedBytes: Long = 0L

  @SuppressLint("MissingPermission")
  fun start(): Surface {
    val vCodec = createAndConfigureVideoCodec()
    val surf = vCodec.createInputSurface()
    vCodec.start()
    videoCodec = vCodec
    inputSurface = surf

    val sampleRate = setupAudioRecordAndCodec()
    Log.i(
      Log.TAG_ROUND,
      "MokoRoundEncoder started: %dx%d @ %dfps, vBitrate=%d, aBitrate=%d, sampleRate=%d",
      resolution, resolution, targetFps, videoBitrate, audioBitrate, sampleRate
    )

    mp4Output = Mp4Output.valueOf(outputFile, resolution, resolution)

    baseClockNs = SystemClock.elapsedRealtimeNanos()
    startUptimeMs = SystemClock.uptimeMillis()
    running.set(true)

    audioRecord?.startRecording()
    audioThread = Thread(::audioLoop, "MokoRoundAudio").apply { start() }

    return surf
  }

  private fun createAndConfigureVideoCodec(): MediaCodec {
    // Try H.264 High Profile first for maximum sharpness/efficiency, then fall back to default profile
    val tryHighProfile = {
      val codec = MediaCodec.createEncoderByType(VIDEO_MIME)
      val format = MediaFormat.createVideoFormat(VIDEO_MIME, resolution, resolution).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, videoBitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
        val level = if (resolution >= 640 && targetFps >= 55) {
          MediaCodecInfo.CodecProfileLevel.AVCLevel4
        } else {
          MediaCodecInfo.CodecProfileLevel.AVCLevel32
        }
        setInteger(MediaFormat.KEY_LEVEL, level)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
          setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        }
      }
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      codec
    }

    return try {
      tryHighProfile()
    } catch (t: Throwable) {
      Log.w(Log.TAG_ROUND, "H.264 High Profile rejected by device, falling back to default AVC", t)
      val codec = MediaCodec.createEncoderByType(VIDEO_MIME)
      val format = MediaFormat.createVideoFormat(VIDEO_MIME, resolution, resolution).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, videoBitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
      }
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      codec
    }
  }

  @SuppressLint("MissingPermission")
  private fun setupAudioRecordAndCodec(): Int {
    val sampleRates = intArrayOf(MokoRoundConfig.AUDIO_SAMPLE_RATE, 44_100, 22_050)
    val sources = intArrayOf(MediaRecorder.AudioSource.CAMCORDER, MediaRecorder.AudioSource.MIC)
    var chosenRate = 48_000
    var recorder: AudioRecord? = null

    outer@ for (source in sources) {
      for (rate in sampleRates) {
        val minBuf = AudioRecord.getMinBufferSize(
          rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) continue
        val bufSize = maxOf(minBuf * 4, 2048 * 8)
        try {
          val candidate = AudioRecord(
            source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize
          )
          if (candidate.state == AudioRecord.STATE_INITIALIZED) {
            recorder = candidate
            chosenRate = rate
            break@outer
          } else {
            candidate.release()
          }
        } catch (_: Throwable) {
          // Try next combo
        }
      }
    }

    audioRecord = recorder ?: throw IllegalStateException("Unable to initialize AudioRecord")

    val aFormat = MediaFormat.createAudioFormat(AUDIO_MIME, chosenRate, 1).apply {
      setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
      setInteger(MediaFormat.KEY_BIT_RATE, audioBitrate)
      setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
    }
    val aCodec = MediaCodec.createEncoderByType(AUDIO_MIME)
    aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    aCodec.start()
    audioCodec = aCodec
    return chosenRate
  }

  /**
   * Drains video encoder output. Must be called from the GL thread.
   */
  fun drainVideoEncoder(endOfStream: Boolean) {
    val codec = videoCodec ?: return
    if (endOfStream) {
      try {
        codec.signalEndOfInputStream()
      } catch (_: Throwable) {
      }
    }

    while (true) {
      val status = try {
        codec.dequeueOutputBuffer(videoBufferInfo, if (endOfStream) 10_000L else 0L)
      } catch (_: Throwable) {
        break
      }
      if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
        if (!endOfStream) break
      } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        synchronized(muxerLock) {
          if (videoTrackIndex < 0) {
            try {
              videoTrackIndex = mp4Output?.addTrack(codec.outputFormat, false) ?: -1
            } catch (t: Throwable) {
              Log.e(Log.TAG_ROUND, "Failed to add video track", t)
            }
          }
        }
      } else if (status >= 0) {
        val data = codec.getOutputBuffer(status)
        if (data != null && videoBufferInfo.size > 0 && (videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
          synchronized(muxerLock) {
            if (videoTrackIndex >= 0) {
              try {
                if (mp4Output?.writeSampleData(videoTrackIndex, data, videoBufferInfo, true) == true) {
                  notifyProgressIfNeeded()
                }
              } catch (t: Throwable) {
                Log.w(Log.TAG_ROUND, "Error writing video sample", t)
              }
            }
          }
        }
        codec.releaseOutputBuffer(status, false)
        if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
          break
        }
      }
    }
  }

  private fun audioLoop() {
    val rec = audioRecord ?: return
    val codec = audioCodec ?: return
    val pcmBuf = ByteArray(2048)

    try {
      while (running.get()) {
        val read = rec.read(pcmBuf, 0, pcmBuf.size)
        if (read > 0) {
          val ptsUs = ((SystemClock.elapsedRealtimeNanos() - baseClockNs) / 1000L).coerceAtLeast(0L)
          queueAudioInput(codec, pcmBuf, read, ptsUs, false)
          drainAudioEncoder(codec, false)
        }
      }
      // Signal EOS to audio codec
      val endPtsUs = ((SystemClock.elapsedRealtimeNanos() - baseClockNs) / 1000L).coerceAtLeast(0L)
      queueAudioInput(codec, pcmBuf, 0, endPtsUs, true)
      drainAudioEncoder(codec, true)
    } catch (t: Throwable) {
      Log.w(Log.TAG_ROUND, "Audio encoding loop interrupted", t)
    } finally {
      try { rec.stop() } catch (_: Throwable) {}
      try { rec.release() } catch (_: Throwable) {}
    }
  }

  private fun queueAudioInput(codec: MediaCodec, data: ByteArray, size: Int, ptsUs: Long, eos: Boolean) {
    val idx = codec.dequeueInputBuffer(10_000L)
    if (idx >= 0) {
      val buf = codec.getInputBuffer(idx)
      buf?.clear()
      if (size > 0) {
        buf?.put(data, 0, size)
      }
      codec.queueInputBuffer(
        idx, 0, size, ptsUs,
        if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
      )
    }
  }

  private fun drainAudioEncoder(codec: MediaCodec, endOfStream: Boolean) {
    while (true) {
      val status = codec.dequeueOutputBuffer(audioBufferInfo, if (endOfStream) 10_000L else 0L)
      if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
        if (!endOfStream) break
      } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        synchronized(muxerLock) {
          if (audioTrackIndex < 0) {
            try {
              audioTrackIndex = mp4Output?.addTrack(codec.outputFormat, true) ?: -1
            } catch (t: Throwable) {
              Log.e(Log.TAG_ROUND, "Failed to add audio track", t)
            }
          }
        }
      } else if (status >= 0) {
        val data = codec.getOutputBuffer(status)
        if (data != null && audioBufferInfo.size > 0 && (audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
          synchronized(muxerLock) {
            if (audioTrackIndex >= 0) {
              try {
                if (mp4Output?.writeSampleData(audioTrackIndex, data, audioBufferInfo, false) == true) {
                  notifyProgressIfNeeded()
                }
              } catch (t: Throwable) {
                Log.w(Log.TAG_ROUND, "Error writing audio sample", t)
              }
            }
          }
        }
        codec.releaseOutputBuffer(status, false)
        if ((audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
          break
        }
      }
    }
  }

  private fun notifyProgressIfNeeded() {
    val len = outputFile.length()
    if (len > lastReportedBytes + 32_768L) {
      lastReportedBytes = len
      onProgress(len)
    }
  }

  /**
   * Finalizes both encoders and MP4 muxer. Call from a background thread AFTER detaching
   * the encoder surface from the GL renderer (or let stop() drain EOS).
   */
  fun stop(saveResult: Boolean) {
    if (!running.getAndSet(false)) {
      return
    }
    val durationMs = (SystemClock.uptimeMillis() - startUptimeMs).coerceAtLeast(0L)

    try {
      audioThread?.join(1500L)
    } catch (_: InterruptedException) {
    }
    audioThread = null

    try {
      drainVideoEncoder(endOfStream = true)
    } catch (_: Throwable) {
    }

    try { videoCodec?.stop() } catch (_: Throwable) {}
    try { videoCodec?.release() } catch (_: Throwable) {}
    videoCodec = null

    try { audioCodec?.stop() } catch (_: Throwable) {}
    try { audioCodec?.release() } catch (_: Throwable) {}
    audioCodec = null

    try { inputSurface?.release() } catch (_: Throwable) {}
    inputSurface = null

    var finalSize = -1L
    synchronized(muxerLock) {
      try {
        mp4Output?.finishMovie()
      } catch (t: Throwable) {
        Log.e(Log.TAG_ROUND, "Failed to finish MP4 movie", t)
      }
      mp4Output = null
    }

    if (saveResult && outputFile.exists() && outputFile.length() > 0L) {
      finalSize = outputFile.length()
    } else {
      try { outputFile.delete() } catch (_: Throwable) {}
      finalSize = -1L
    }

    onFinished(finalSize, durationMs)
  }

  companion object {
    private const val VIDEO_MIME = "video/avc"
    private const val AUDIO_MIME = "audio/mp4a-latm"
  }
}
