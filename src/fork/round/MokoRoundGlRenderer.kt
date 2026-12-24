package dev.mokogram.round

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.RequiresApi
import org.thunderdog.challegram.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Pure EGL14 / OpenGL ES 2.0 dual-surface renderer for Pro Round Videos:
 * - Single EGL14 context shared cleanly across preview TextureView + MediaCodec input Surface
 * - 1:1 aspect-preserving center-crop with subtle supersampling sharpen filter on encoder pass
 * - Smooth 180ms FBO freeze + crossfade during mid-recording Front <-> Rear camera switches
 * - Monotonic presentation timestamps (SystemClock.elapsedRealtimeNanos) for 0ms A/V drift
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class MokoRoundGlRenderer(
  private val mirrorFrontOutput: Boolean,
  private val onFirstFrameRendered: () -> Unit
) {

  private var glThread: HandlerThread? = null
  private var glHandler: Handler? = null

  private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
  private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
  private var eglConfig: EGLConfig? = null
  private var previewSurface: EGLSurface = EGL14.EGL_NO_SURFACE
  private var encoderSurface: EGLSurface = EGL14.EGL_NO_SURFACE

  private var previewWidth: Int = 0
  private var previewHeight: Int = 0
  private var encoderSize: Int = MokoRoundConfig.RES_ULTRA

  // Sensor frame params
  private var cameraWidth: Int = 0
  private var cameraHeight: Int = 0
  private var cameraRotationDegrees: Int = 90
  private var isFrontFacing: Boolean = true

  // Camera OES texture & SurfaceTexture
  private var oesTextureId: Int = 0
  private var cameraSurfaceTexture: SurfaceTexture? = null

  // Frozen FBO texture for zero-black-frame camera-switch crossfade
  private var fboId: Int = 0
  private var frozenTextureId: Int = 0
  private var hasFrozenFrame: Boolean = false
  private var crossfadeStartMs: Long = 0L
  private var awaitingNewCameraFrame: Boolean = false

  // Programs
  private var oesProgram: Int = 0
  private var oesPosLoc: Int = 0
  private var oesTexLoc: Int = 0
  private var oesMvpLoc: Int = 0
  private var oesStLoc: Int = 0
  private var oesAlphaLoc: Int = 0
  private var oesTexelLoc: Int = 0
  private var oesSharpenLoc: Int = 0

  private var tex2dProgram: Int = 0
  private var tex2dPosLoc: Int = 0
  private var tex2dTexLoc: Int = 0
  private var tex2dMvpLoc: Int = 0

  private val mvpMatrix = FloatArray(16)
  private val stMatrix = FloatArray(16)
  private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

  private val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
    .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
      put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
      position(0)
    }

  private val texBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
    .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
      put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
      position(0)
    }

  private var encoder: MokoRoundEncoder? = null
  private var recordingStartNs: Long = 0L
  private var lastPtsNs: Long = -1L
  private var firstFrameNotified: Boolean = false

  @Volatile
  private var released: Boolean = false

  fun init(previewSurfaceTexture: SurfaceTexture, viewWidth: Int, viewHeight: Int): SurfaceTexture? {
    released = false
    val thread = HandlerThread("MokoRoundGL")
    thread.start()
    glThread = thread
    val handler = Handler(thread.looper)
    glHandler = handler

    previewWidth = viewWidth
    previewHeight = viewHeight

    val latch = CountDownLatch(1)
    var createdTexture: SurfaceTexture? = null
    handler.post {
      try {
        initEgl(previewSurfaceTexture)
        initProgramsAndTextures()
        createdTexture = createNewCameraSurfaceTexture()
      } catch (t: Throwable) {
        Log.e(Log.TAG_ROUND, "Failed to init MokoRoundGlRenderer", t)
      } finally {
        latch.countDown()
      }
    }
    latch.await(2, TimeUnit.SECONDS)
    return createdTexture
  }

  fun updatePreviewSize(width: Int, height: Int) {
    glHandler?.post {
      previewWidth = width
      previewHeight = height
    }
  }

  fun updateCameraFormat(width: Int, height: Int, rotationDegrees: Int, frontFacing: Boolean) {
    glHandler?.post {
      cameraWidth = width
      cameraHeight = height
      cameraRotationDegrees = rotationDegrees
      isFrontFacing = frontFacing
    }
  }

  /**
   * Freezes the current camera frame into an FBO texture and creates a fresh SurfaceTexture
   * for the incoming camera so switching cameras never flashes black.
   */
  fun prepareCameraSwitch(): SurfaceTexture? {
    val handler = glHandler ?: return null
    val latch = CountDownLatch(1)
    var freshTexture: SurfaceTexture? = null
    handler.post {
      try {
        if (!released && eglDisplay != EGL14.EGL_NO_DISPLAY && previewSurface != EGL14.EGL_NO_SURFACE) {
          EGL14.eglMakeCurrent(eglDisplay, previewSurface, previewSurface, eglContext)
          captureCurrentFrameToFbo()
          awaitingNewCameraFrame = true
          crossfadeStartMs = 0L

          cameraSurfaceTexture?.setOnFrameAvailableListener(null)
          cameraSurfaceTexture?.release()
          cameraSurfaceTexture = null

          if (oesTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
          }
          freshTexture = createNewCameraSurfaceTexture()
        }
      } catch (t: Throwable) {
        Log.w(Log.TAG_ROUND, "prepareCameraSwitch failed", t)
      } finally {
        latch.countDown()
      }
    }
    latch.await(1500, TimeUnit.MILLISECONDS)
    return freshTexture
  }

  fun attachEncoder(roundEncoder: MokoRoundEncoder, inputSurface: Surface, size: Int, baseClockNs: Long) {
    glHandler?.post {
      if (released || eglDisplay == EGL14.EGL_NO_DISPLAY) return@post
      encoder = roundEncoder
      encoderSize = size
      recordingStartNs = baseClockNs
      lastPtsNs = -1L
      try {
        if (encoderSurface != EGL14.EGL_NO_SURFACE) {
          EGL14.eglDestroySurface(eglDisplay, encoderSurface)
          encoderSurface = EGL14.EGL_NO_SURFACE
        }
        val attribs = intArrayOf(EGL14.EGL_NONE)
        encoderSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, inputSurface, attribs, 0)
      } catch (t: Throwable) {
        Log.e(Log.TAG_ROUND, "Failed to create encoder EGLSurface", t)
        encoderSurface = EGL14.EGL_NO_SURFACE
      }
    }
  }

  fun detachEncoder(onDetached: (() -> Unit)? = null) {
    val handler = glHandler
    if (handler == null) {
      onDetached?.invoke()
      return
    }
    handler.post {
      encoder = null
      if (eglDisplay != EGL14.EGL_NO_DISPLAY && encoderSurface != EGL14.EGL_NO_SURFACE) {
        if (previewSurface != EGL14.EGL_NO_SURFACE) {
          EGL14.eglMakeCurrent(eglDisplay, previewSurface, previewSurface, eglContext)
        } else {
          EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        }
        EGL14.eglDestroySurface(eglDisplay, encoderSurface)
        encoderSurface = EGL14.EGL_NO_SURFACE
      }
      onDetached?.invoke()
    }
  }

  fun release() {
    if (released) return
    released = true
    val handler = glHandler
    val thread = glThread
    glHandler = null
    glThread = null
    if (handler != null && thread != null) {
      handler.post {
        try {
          cameraSurfaceTexture?.setOnFrameAvailableListener(null)
          cameraSurfaceTexture?.release()
          cameraSurfaceTexture = null

          if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (encoderSurface != EGL14.EGL_NO_SURFACE) {
              EGL14.eglDestroySurface(eglDisplay, encoderSurface)
              encoderSurface = EGL14.EGL_NO_SURFACE
            }
            if (previewSurface != EGL14.EGL_NO_SURFACE) {
              EGL14.eglDestroySurface(eglDisplay, previewSurface)
              previewSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
              EGL14.eglDestroyContext(eglDisplay, eglContext)
              eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
          }
        } catch (t: Throwable) {
          Log.w(Log.TAG_ROUND, "Error releasing GL renderer", t)
        } finally {
          thread.quitSafely()
        }
      }
    }
  }

  private fun initEgl(previewSt: SurfaceTexture) {
    eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    val version = IntArray(2)
    EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

    val attribList = intArrayOf(
      EGL14.EGL_RED_SIZE, 8,
      EGL14.EGL_GREEN_SIZE, 8,
      EGL14.EGL_BLUE_SIZE, 8,
      EGL14.EGL_ALPHA_SIZE, 8,
      EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
      EGL_RECORDABLE_ANDROID, 1,
      EGL14.EGL_NONE
    )
    val configs = arrayOfNulls<EGLConfig>(1)
    val numConfigs = IntArray(1)
    EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
    eglConfig = configs[0] ?: throw RuntimeException("Unable to choose EGL14 config")

    val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
    eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
    if (eglContext == EGL14.EGL_NO_CONTEXT) {
      throw RuntimeException("Unable to create EGL14 context")
    }

    previewSurface = EGL14.eglCreateWindowSurface(
      eglDisplay, eglConfig, previewSt, intArrayOf(EGL14.EGL_NONE), 0
    )
    EGL14.eglMakeCurrent(eglDisplay, previewSurface, previewSurface, eglContext)
  }

  private fun initProgramsAndTextures() {
    oesProgram = linkProgram(VERTEX_SHADER, FRAGMENT_OES_SHARPEN_SHADER)
    oesPosLoc = GLES20.glGetAttribLocation(oesProgram, "aPosition")
    oesTexLoc = GLES20.glGetAttribLocation(oesProgram, "aTextureCoord")
    oesMvpLoc = GLES20.glGetUniformLocation(oesProgram, "uMVPMatrix")
    oesStLoc = GLES20.glGetUniformLocation(oesProgram, "uSTMatrix")
    oesAlphaLoc = GLES20.glGetUniformLocation(oesProgram, "uAlpha")
    oesTexelLoc = GLES20.glGetUniformLocation(oesProgram, "uTexelSize")
    oesSharpenLoc = GLES20.glGetUniformLocation(oesProgram, "uSharpen")

    tex2dProgram = linkProgram(VERTEX_SHADER, FRAGMENT_2D_SHADER)
    tex2dPosLoc = GLES20.glGetAttribLocation(tex2dProgram, "aPosition")
    tex2dTexLoc = GLES20.glGetAttribLocation(tex2dProgram, "aTextureCoord")
    tex2dMvpLoc = GLES20.glGetUniformLocation(tex2dProgram, "uMVPMatrix")

    // Prepare FBO + 2D texture for camera-switch freeze/crossfade
    val fbos = IntArray(1)
    val texs = IntArray(1)
    GLES20.glGenFramebuffers(1, fbos, 0)
    GLES20.glGenTextures(1, texs, 0)
    fboId = fbos[0]
    frozenTextureId = texs[0]

    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, frozenTextureId)
    GLES20.glTexImage2D(
      GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
      FBO_SIZE, FBO_SIZE, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
    )
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
    GLES20.glFramebufferTexture2D(
      GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
      GLES20.GL_TEXTURE_2D, frozenTextureId, 0
    )
    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
  }

  private fun createNewCameraSurfaceTexture(): SurfaceTexture {
    val tex = IntArray(1)
    GLES20.glGenTextures(1, tex, 0)
    oesTextureId = tex[0]
    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
    GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
    GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

    val st = SurfaceTexture(oesTextureId)
    st.setOnFrameAvailableListener({ onFrameAvailable(st) }, glHandler)
    cameraSurfaceTexture = st
    return st
  }

  private fun captureCurrentFrameToFbo() {
    if (oesTextureId == 0 || cameraWidth <= 0 || cameraHeight <= 0) return
    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
    GLES20.glViewport(0, 0, FBO_SIZE, FBO_SIZE)
    computeCenterCropMatrix(mvpMatrix, mirrorX = false)
    drawOesQuad(mvpMatrix, alpha = 1f, sharpen = 0f)
    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    hasFrozenFrame = true
  }

  private fun onFrameAvailable(st: SurfaceTexture) {
    if (released || st !== cameraSurfaceTexture || eglDisplay == EGL14.EGL_NO_DISPLAY) return
    if (previewSurface == EGL14.EGL_NO_SURFACE) return

    EGL14.eglMakeCurrent(eglDisplay, previewSurface, previewSurface, eglContext)
    try {
      st.updateTexImage()
      st.getTransformMatrix(stMatrix)
    } catch (_: Throwable) {
      return
    }

    val nowMs = SystemClock.uptimeMillis()
    if (awaitingNewCameraFrame) {
      awaitingNewCameraFrame = false
      crossfadeStartMs = nowMs
    }

    val alpha = if (hasFrozenFrame && crossfadeStartMs > 0L) {
      val elapsed = (nowMs - crossfadeStartMs).toFloat() / CROSSFADE_DURATION_MS
      if (elapsed >= 1f) {
        hasFrozenFrame = false
        crossfadeStartMs = 0L
        1f
      } else {
        elapsed.coerceIn(0f, 1f)
      }
    } else {
      1f
    }

    // 1. Render to preview TextureView (Camera2 stMatrix already mirrors front camera for natural selfie preview)
    if (previewWidth > 0 && previewHeight > 0) {
      GLES20.glViewport(0, 0, previewWidth, previewHeight)
      computeCenterCropMatrix(mvpMatrix, mirrorX = false)
      drawComposite(mvpMatrix, alpha, sharpen = 0f)
      EGL14.eglSwapBuffers(eglDisplay, previewSurface)
    }

    if (!firstFrameNotified) {
      firstFrameNotified = true
      onFirstFrameRendered()
    }

    // 2. Render to MediaCodec input surface if actively recording
    val activeEncoder = encoder
    if (activeEncoder != null && encoderSurface != EGL14.EGL_NO_SURFACE) {
      val nowNs = SystemClock.elapsedRealtimeNanos()
      var ptsNs = (nowNs - recordingStartNs).coerceAtLeast(0L)
      if (ptsNs <= lastPtsNs) {
        ptsNs = lastPtsNs + 1_000_000L
      }
      lastPtsNs = ptsNs

      EGL14.eglMakeCurrent(eglDisplay, encoderSurface, encoderSurface, eglContext)
      GLES20.glViewport(0, 0, encoderSize, encoderSize)
      // Camera2 stMatrix already mirrors front camera: undo it when mirrorFrontOutput is OFF
      val flipForUnmirror = isFrontFacing && !mirrorFrontOutput
      computeCenterCropMatrix(mvpMatrix, mirrorX = flipForUnmirror)
      drawComposite(mvpMatrix, alpha, sharpen = 0.16f)
      EGLExt.eglPresentationTimeANDROID(eglDisplay, encoderSurface, ptsNs)
      EGL14.eglSwapBuffers(eglDisplay, encoderSurface)

      activeEncoder.drainVideoEncoder(endOfStream = false)
    }
  }

  private fun computeCenterCropMatrix(outMatrix: FloatArray, mirrorX: Boolean) {
    Matrix.setIdentityM(outMatrix, 0)
    if (cameraWidth > 0 && cameraHeight > 0) {
      val rotated = (cameraRotationDegrees % 180) != 0
      val effW = if (rotated) cameraHeight.toFloat() else cameraWidth.toFloat()
      val effH = if (rotated) cameraWidth.toFloat() else cameraHeight.toFloat()
      val vScaleX = if (effW > effH) effW / effH else 1f
      val vScaleY = if (effH > effW) effH / effW else 1f
      Matrix.scaleM(outMatrix, 0, if (mirrorX) -vScaleX else vScaleX, vScaleY, 1f)
    } else if (mirrorX) {
      Matrix.scaleM(outMatrix, 0, -1f, 1f, 1f)
    }
  }

  private fun drawComposite(mvp: FloatArray, alpha: Float, sharpen: Float) {
    if (hasFrozenFrame && alpha < 1f) {
      drawFrozen2dQuad()
      GLES20.glEnable(GLES20.GL_BLEND)
      GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
      drawOesQuad(mvp, alpha, sharpen)
      GLES20.glDisable(GLES20.GL_BLEND)
    } else {
      drawOesQuad(mvp, 1f, sharpen)
    }
  }

  private fun drawFrozen2dQuad() {
    GLES20.glUseProgram(tex2dProgram)
    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, frozenTextureId)
    GLES20.glUniformMatrix4fv(tex2dMvpLoc, 1, false, identityMatrix, 0)

    GLES20.glEnableVertexAttribArray(tex2dPosLoc)
    GLES20.glVertexAttribPointer(tex2dPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
    GLES20.glEnableVertexAttribArray(tex2dTexLoc)
    GLES20.glVertexAttribPointer(tex2dTexLoc, 2, GLES20.GL_FLOAT, false, 0, texBuffer)

    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

    GLES20.glDisableVertexAttribArray(tex2dPosLoc)
    GLES20.glDisableVertexAttribArray(tex2dTexLoc)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
  }

  private fun drawOesQuad(mvp: FloatArray, alpha: Float, sharpen: Float) {
    GLES20.glUseProgram(oesProgram)
    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)

    GLES20.glUniformMatrix4fv(oesMvpLoc, 1, false, mvp, 0)
    GLES20.glUniformMatrix4fv(oesStLoc, 1, false, stMatrix, 0)
    GLES20.glUniform1f(oesAlphaLoc, alpha)
    val tx = if (cameraWidth > 0) 1f / cameraWidth else 1f / 1280f
    val ty = if (cameraHeight > 0) 1f / cameraHeight else 1f / 720f
    GLES20.glUniform2f(oesTexelLoc, tx, ty)
    GLES20.glUniform1f(oesSharpenLoc, sharpen)

    GLES20.glEnableVertexAttribArray(oesPosLoc)
    GLES20.glVertexAttribPointer(oesPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
    GLES20.glEnableVertexAttribArray(oesTexLoc)
    GLES20.glVertexAttribPointer(oesTexLoc, 2, GLES20.GL_FLOAT, false, 0, texBuffer)

    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

    GLES20.glDisableVertexAttribArray(oesPosLoc)
    GLES20.glDisableVertexAttribArray(oesTexLoc)
    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
  }

  private fun linkProgram(vertSrc: String, fragSrc: String): Int {
    val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
    val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
    val prog = GLES20.glCreateProgram()
    GLES20.glAttachShader(prog, vs)
    GLES20.glAttachShader(prog, fs)
    GLES20.glLinkProgram(prog)
    val status = IntArray(1)
    GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
    if (status[0] == 0) {
      val log = GLES20.glGetProgramInfoLog(prog)
      GLES20.glDeleteProgram(prog)
      throw RuntimeException("GL program link failed: $log")
    }
    return prog
  }

  private fun compileShader(type: Int, src: String): Int {
    val shader = GLES20.glCreateShader(type)
    GLES20.glShaderSource(shader, src)
    GLES20.glCompileShader(shader)
    val status = IntArray(1)
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
      val log = GLES20.glGetShaderInfoLog(shader)
      GLES20.glDeleteShader(shader)
      throw RuntimeException("GL shader compile failed: $log")
    }
    return shader
  }

  companion object {
    private const val EGL_RECORDABLE_ANDROID = 0x3142
    private const val FBO_SIZE = 640
    private const val CROSSFADE_DURATION_MS = 180f

    private const val VERTEX_SHADER = """
      uniform mat4 uMVPMatrix;
      uniform mat4 uSTMatrix;
      attribute vec4 aPosition;
      attribute vec4 aTextureCoord;
      varying vec2 vTextureCoord;
      void main() {
        gl_Position = uMVPMatrix * aPosition;
        vTextureCoord = (uSTMatrix * aTextureCoord).xy;
      }
    """

    private const val FRAGMENT_OES_SHARPEN_SHADER = """
      #extension GL_OES_EGL_image_external : require
      precision mediump float;
      varying vec2 vTextureCoord;
      uniform samplerExternalOES sTexture;
      uniform float uAlpha;
      uniform vec2 uTexelSize;
      uniform float uSharpen;
      void main() {
        vec3 c = texture2D(sTexture, vTextureCoord).rgb;
        if (uSharpen > 0.001) {
          vec3 n = texture2D(sTexture, vTextureCoord + vec2(0.0, uTexelSize.y)).rgb;
          vec3 s = texture2D(sTexture, vTextureCoord - vec2(0.0, uTexelSize.y)).rgb;
          vec3 e = texture2D(sTexture, vTextureCoord + vec2(uTexelSize.x, 0.0)).rgb;
          vec3 w = texture2D(sTexture, vTextureCoord - vec2(uTexelSize.x, 0.0)).rgb;
          vec3 avg = (n + s + e + w) * 0.25;
          c = clamp(c + (c - avg) * uSharpen, 0.0, 1.0);
        }
        gl_FragColor = vec4(c, uAlpha);
      }
    """

    private const val FRAGMENT_2D_SHADER = """
      precision mediump float;
      varying vec2 vTextureCoord;
      uniform sampler2D sTexture;
      void main() {
        gl_FragColor = texture2D(sTexture, vTextureCoord);
      }
    """
  }
}
