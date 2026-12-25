package dev.mokogram.whisper

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder

/**
 * Decodes local voice notes (.ogg/Opus) and round videos (.mp4/AAC) into
 * 16 kHz mono float32 PCM normalized to [-1f, 1f] for whisper.cpp.
 */
object MokoAudioDecoder {

  private const val TARGET_SAMPLE_RATE = 16000
  private const val TIMEOUT_US = 10_000L

  fun decodeToPcm16k(filePath: String): FloatArray {
    val file = File(filePath)
    if (!file.exists() || file.length() <= 0L) {
      throw IllegalArgumentException("Audio file does not exist: $filePath")
    }

    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      extractor.setDataSource(filePath)
      var audioTrackIndex = -1
      var audioFormat: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val format = extractor.getTrackFormat(i)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
        if (mime.startsWith("audio/")) {
          audioTrackIndex = i
          audioFormat = format
          break
        }
      }
      if (audioTrackIndex < 0 || audioFormat == null) {
        throw IllegalStateException("No audio track found in $filePath")
      }

      extractor.selectTrack(audioTrackIndex)
      val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
      var sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
        audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      } else {
        48000
      }
      var channelCount = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
        audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
      } else {
        1
      }

      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(audioFormat, null, null, 0)
      codec.start()

      val monoBuffer = FloatArrayBuilder(16000 * 10)
      val bufferInfo = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false

      while (!outputDone) {
        if (!inputDone) {
          val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
          if (inputIndex >= 0) {
            val inputBuffer = codec.getInputBuffer(inputIndex)
            if (inputBuffer != null) {
              val sampleSize = extractor.readSampleData(inputBuffer, 0)
              if (sampleSize < 0) {
                codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                inputDone = true
              } else {
                codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                extractor.advance()
              }
            }
          }
        }

        val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
        when {
          outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            val outFormat = codec.outputFormat
            if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
              sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
            if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
              channelCount = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
          }
          outputIndex >= 0 -> {
            val outBuffer = codec.getOutputBuffer(outputIndex)
            if (outBuffer != null && bufferInfo.size > 0) {
              outBuffer.position(bufferInfo.offset)
              outBuffer.limit(bufferInfo.offset + bufferInfo.size)
              val shortBuf = outBuffer.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
              val totalShorts = shortBuf.remaining()
              val channels = channelCount.coerceAtLeast(1)
              val frames = totalShorts / channels
              monoBuffer.ensureCapacity(frames)
              if (channels == 1) {
                for (f in 0 until frames) {
                  monoBuffer.append(shortBuf.get() / 32768.0f)
                }
              } else {
                for (f in 0 until frames) {
                  var sum = 0f
                  for (ch in 0 until channels) {
                    sum += shortBuf.get() / 32768.0f
                  }
                  monoBuffer.append(sum / channels)
                }
              }
            }
            codec.releaseOutputBuffer(outputIndex, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              outputDone = true
            }
          }
        }
      }

      val mono = monoBuffer.toFloatArray()
      return resampleLinear(mono, sampleRate, TARGET_SAMPLE_RATE)
    } finally {
      try {
        codec?.stop()
      } catch (_: Throwable) {
      }
      try {
        codec?.release()
      } catch (_: Throwable) {
      }
      try {
        extractor.release()
      } catch (_: Throwable) {
      }
    }
  }

  private fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
    if (input.isEmpty() || srcRate <= 0 || srcRate == dstRate) {
      return input
    }
    val ratio = srcRate.toDouble() / dstRate.toDouble()
    val outLength = (input.size / ratio).toInt().coerceAtLeast(1)
    val output = FloatArray(outLength)
    val maxIdx = input.size - 1
    for (i in 0 until outLength) {
      val srcPos = i * ratio
      val idx = srcPos.toInt()
      val frac = (srcPos - idx).toFloat()
      val s0 = input[idx.coerceAtMost(maxIdx)]
      val s1 = input[(idx + 1).coerceAtMost(maxIdx)]
      output[i] = s0 + (s1 - s0) * frac
    }
    return output
  }

  private class FloatArrayBuilder(initialCapacity: Int) {
    private var data = FloatArray(initialCapacity.coerceAtLeast(1024))
    private var size = 0

    fun ensureCapacity(additional: Int) {
      val needed = size + additional
      if (needed > data.size) {
        var newCap = data.size * 2
        while (newCap < needed) {
          newCap *= 2
        }
        data = data.copyOf(newCap)
      }
    }

    fun append(value: Float) {
      if (size >= data.size) {
        data = data.copyOf(data.size * 2)
      }
      data[size++] = value
    }

    fun toFloatArray(): FloatArray = data.copyOf(size)
  }
}
