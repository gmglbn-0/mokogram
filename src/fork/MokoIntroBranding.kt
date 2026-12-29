package dev.mokogram

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * Provides Mokogram-branded title and OpenGL textures for the onboarding (IntroController) screen.
 */
object MokoIntroBranding {
  private const val COLOR_BG = 0xFF1C2430.toInt()
  private const val COLOR_FG = 0xFFF5F7FA.toInt()
  private const val COLOR_RING = 0x2EF5F7FA

  // IntroRenderer.c defines telegram_plane as 82x74 dp with anchor = (6, -5, 0).
  // After translating by (-anchor.x, -anchor.y), the center of telegram_sphere (0, 0)
  // corresponds to (41 + 6, 37 - 5) = (47, 32) in the 82x74 texture space.
  private const val PLANE_QUAD_WIDTH_DP = 82f
  private const val PLANE_QUAD_HEIGHT_DP = 74f
  private const val PLANE_CENTER_X_DP = 47f
  private const val PLANE_CENTER_Y_DP = 32f

  // Bounding box of the katakana モコ strokes in moko_launcher_foreground.xml (108x108 viewport,
  // strokeWidth = 4.6): X in [24.7, 81.3] (center 53.0, width 56.6), Y in [38.7, 71.3] (center 55.0).
  private const val LOGO_CENTER_X = 53f
  private const val LOGO_CENTER_Y = 55f
  private const val LOGO_SPAN_WIDTH = 56.6f
  private const val LOGO_STROKE_WIDTH = 4.6f
  private const val TARGET_LOGO_WIDTH_DP = 66f

  @JvmStatic
  fun getPage1Title(): String = MokoConfig.APP_NAME

  /**
   * Draws the circular Mokogram badge background using a local Paint instance (thread-safe on
   * the GL thread, avoiding the shared Paints.fillingPaint race condition).
   */
  @JvmStatic
  fun createSphereBitmap(sizePx: Int): Bitmap {
    val size = sizePx.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = size / 2f
    val strokeWidth = size * 0.015f

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = COLOR_BG
    }
    canvas.drawCircle(center, center, center - strokeWidth * 0.5f, fillPaint)

    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      this.strokeWidth = strokeWidth
      color = COLOR_RING
    }
    canvas.drawCircle(center, center, center - strokeWidth * 0.5f, ringPaint)

    return bitmap
  }

  /**
   * Draws the katakana モコ mark into a texture sized for IntroRenderer's telegram_plane quad,
   * pre-offset so it sits dead-center inside telegram_sphere.
   */
  @JvmStatic
  fun createLogoBitmap(widthPx: Int, heightPx: Int): Bitmap {
    val width = widthPx.coerceAtLeast(1)
    val height = heightPx.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val pxPerDpX = width / PLANE_QUAD_WIDTH_DP
    val pxPerDpY = height / PLANE_QUAD_HEIGHT_DP
    val cxPx = PLANE_CENTER_X_DP * pxPerDpX
    val cyPx = PLANE_CENTER_Y_DP * pxPerDpY
    val scaleX = (TARGET_LOGO_WIDTH_DP / LOGO_SPAN_WIDTH) * pxPerDpX
    val scaleY = (TARGET_LOGO_WIDTH_DP / LOGO_SPAN_WIDTH) * pxPerDpY

    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      color = COLOR_FG
      strokeWidth = LOGO_STROKE_WIDTH
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }

    val logoPath = Path().apply {
      // Katakana モ (Mo)
      moveTo(31f, 41f)
      lineTo(50f, 41f)

      moveTo(27f, 53f)
      lineTo(53f, 53f)

      moveTo(40f, 41f)
      lineTo(40f, 64f)
      quadTo(40f, 69f, 45f, 69f)
      lineTo(51f, 69f)

      // Katakana コ (Ko)
      moveTo(61f, 41f)
      lineTo(79f, 41f)
      lineTo(79f, 69f)

      moveTo(60f, 69f)
      lineTo(79f, 69f)
    }

    canvas.save()
    canvas.translate(cxPx, cyPx)
    canvas.scale(scaleX, scaleY)
    canvas.translate(-LOGO_CENTER_X, -LOGO_CENTER_Y)
    canvas.drawPath(logoPath, strokePaint)
    canvas.restore()

    return bitmap
  }
}
