package dev.mokogram.theme

import android.graphics.Color
import android.os.Build
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import org.thunderdog.challegram.R
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.theme.PropertyId
import org.thunderdog.challegram.theme.ThemeDelegate
import org.thunderdog.challegram.theme.ThemeId
import org.thunderdog.challegram.theme.ThemeInherited
import org.thunderdog.challegram.unsorted.AppContext

/**
 * Dynamic Material You (Monet) Light, Dark, and AMOLED themes for Mokogram.
 * Uses Android 12+ (API 31+) system wallpaper palettes with a clean Material 3 fallback.
 */
object MokoMonetThemes {
  const val MONET_LIGHT = 101
  const val MONET_DARK = 102
  const val MONET_AMOLED = 103

  private val lightTheme by lazy { MonetLightTheme() }
  private val darkTheme by lazy { MonetDarkTheme() }
  private val amoledTheme by lazy { MonetAmoledTheme() }

  @JvmStatic
  fun isMonetTheme(themeId: Int): Boolean =
    themeId == MONET_LIGHT || themeId == MONET_DARK || themeId == MONET_AMOLED

  @JvmStatic
  fun getTheme(themeId: Int): ThemeDelegate = when (themeId) {
    MONET_LIGHT -> lightTheme
    MONET_DARK -> darkTheme
    MONET_AMOLED -> amoledTheme
    else -> throw IllegalArgumentException("Not a Monet themeId: $themeId")
  }

  @JvmStatic
  @StringRes
  fun getThemeNameRes(themeId: Int): Int = when (themeId) {
    MONET_LIGHT -> R.string.moko_theme_monet_light
    MONET_DARK -> R.string.moko_theme_monet_dark
    MONET_AMOLED -> R.string.moko_theme_monet_amoled
    else -> 0
  }

  @JvmStatic
  @ColorId
  fun getCircleColorId(themeId: Int): Int = when (themeId) {
    MONET_LIGHT -> ColorId.themeBlue
    MONET_DARK -> ColorId.themeNightBlue
    MONET_AMOLED -> ColorId.themeNightBlack
    else -> ColorId.themeBlue
  }

  @JvmStatic
  fun getMonetThemeIds(): IntArray = intArrayOf(MONET_LIGHT, MONET_DARK, MONET_AMOLED)

  @ColorInt
  private fun sysColor(@ColorRes resId: Int, @ColorInt fallback: Int): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      return try {
        AppContext.get().getColor(resId)
      } catch (_: Throwable) {
        fallback
      }
    }
    return fallback
  }

  private fun a1_100() = sysColor(android.R.color.system_accent1_100, 0xFFD3E3FD.toInt())
  private fun a1_200() = sysColor(android.R.color.system_accent1_200, 0xFFA8C7FA.toInt())
  private fun a1_300() = sysColor(android.R.color.system_accent1_300, 0xFF7CACF8.toInt())
  private fun a1_500() = sysColor(android.R.color.system_accent1_500, 0xFF1B6EF3.toInt())
  private fun a1_600() = sysColor(android.R.color.system_accent1_600, 0xFF0B57D0.toInt())
  private fun a1_700() = sysColor(android.R.color.system_accent1_700, 0xFF0842A0.toInt())
  private fun a1_800() = sysColor(android.R.color.system_accent1_800, 0xFF062E6F.toInt())
  private fun a1_900() = sysColor(android.R.color.system_accent1_900, 0xFF041E49.toInt())

  private fun a2_100() = sysColor(android.R.color.system_accent2_100, 0xFFC2E7FF.toInt())
  private fun a2_700() = sysColor(android.R.color.system_accent2_700, 0xFF004A77.toInt())
  private fun a2_800() = sysColor(android.R.color.system_accent2_800, 0xFF003355.toInt())

  private fun n1_10() = sysColor(android.R.color.system_neutral1_10, 0xFFFCFCFF.toInt())
  private fun n1_50() = sysColor(android.R.color.system_neutral1_50, 0xFFF0F4F9.toInt())
  private fun n1_100() = sysColor(android.R.color.system_neutral1_100, 0xFFE3E8EF.toInt())
  private fun n1_200() = sysColor(android.R.color.system_neutral1_200, 0xFFC4C7C5.toInt())
  private fun n1_700() = sysColor(android.R.color.system_neutral1_700, 0xFF3C4043.toInt())
  private fun n1_800() = sysColor(android.R.color.system_neutral1_800, 0xFF282A2D.toInt())
  private fun n1_900() = sysColor(android.R.color.system_neutral1_900, 0xFF1B1C1E.toInt())

  private fun n2_50() = sysColor(android.R.color.system_neutral2_50, 0xFFEFF3FA.toInt())
  private fun n2_100() = sysColor(android.R.color.system_neutral2_100, 0xFFE1E6F0.toInt())
  private fun n2_700() = sysColor(android.R.color.system_neutral2_700, 0xFF44474E.toInt())
  private fun n2_800() = sysColor(android.R.color.system_neutral2_800, 0xFF2D3036.toInt())
  private fun n2_900() = sysColor(android.R.color.system_neutral2_900, 0xFF191C20.toInt())

  @ColorInt
  private fun alpha(a: Float, @ColorInt color: Int): Int {
    val alphaByte = (a.coerceIn(0f, 1f) * 255f).toInt()
    return (color and 0x00FFFFFF) or (alphaByte shl 24)
  }

  @ColorInt
  private fun blend(@ColorInt from: Int, @ColorInt to: Int, ratio: Float): Int {
    val t = ratio.coerceIn(0f, 1f)
    val inv = 1f - t
    val a = (Color.alpha(from) * inv + Color.alpha(to) * t).toInt()
    val r = (Color.red(from) * inv + Color.red(to) * t).toInt()
    val g = (Color.green(from) * inv + Color.green(to) * t).toInt()
    val b = (Color.blue(from) * inv + Color.blue(to) * t).toInt()
    return Color.argb(a, r, g, b)
  }

  private class MonetLightTheme : ThemeInherited(MONET_LIGHT, ThemeId.BLUE) {
    override fun getProperty(propertyId: Int): Float = when (propertyId) {
      PropertyId.DARK -> 0f
      PropertyId.WALLPAPER_USAGE_ID -> 0f
      else -> super.getProperty(propertyId)
    }

    override fun getDefaultWallpaper(): String? = null

    @ColorInt
    override fun getColor(colorId: Int): Int {
      val accent = a1_600()
      val accentSoft = a1_100()
      val surface = n1_10()
      val surfaceVariant = n2_50()
      val divider = n2_100()
      return when (colorId) {
        ColorId.themeBlue -> accent
        ColorId.headerBackground,
        ColorId.headerBarCallActive,
        ColorId.passcode,
        ColorId.badge,
        ColorId.headerBadge,
        ColorId.checkActive,
        ColorId.controlActive,
        ColorId.iconActive,
        ColorId.chatSendButton,
        ColorId.togglerActive,
        ColorId.togglerPositive,
        ColorId.sliderActive,
        ColorId.inputActive,
        ColorId.progress,
        ColorId.promo,
        ColorId.online,
        ColorId.ticks,
        ColorId.ticksRead,
        ColorId.chatListAction,
        ColorId.chatListVerify,
        ColorId.circleButtonTheme,
        ColorId.circleButtonActive,
        ColorId.headerButton,
        ColorId.fillingPositive,
        ColorId.bubbleOut_fillingPositive,
        ColorId.bubbleIn_fillingPositive,
        ColorId.bubbleOut_ticks,
        ColorId.bubbleOut_ticksRead,
        ColorId.bubbleOut_chatVerticalLine,
        ColorId.messageVerticalLine,
        ColorId.textLink,
        ColorId.bubbleIn_textLink,
        ColorId.bubbleOut_textLink,
        ColorId.messageAuthor,
        ColorId.bubbleOut_messageAuthor,
        ColorId.profileSectionActive,
        ColorId.profileSectionActiveContent,
        ColorId.seekDone,
        ColorId.waveformActive,
        ColorId.bubbleOut_waveformActive -> accent

        ColorId.togglerActiveBackground,
        ColorId.togglerPositiveBackground -> alpha(0.45f, accent)

        ColorId.textLinkPressHighlight,
        ColorId.bubbleIn_textLinkPressHighlight,
        ColorId.bubbleOut_textLinkPressHighlight,
        ColorId.seekReady -> alpha(0.25f, accent)

        ColorId.filling,
        ColorId.overlayFilling,
        ColorId.headerLightBackground,
        ColorId.bubbleIn_background -> surface

        ColorId.background,
        ColorId.chatBackground,
        ColorId.chatKeyboard -> surfaceVariant

        ColorId.fillingPressed -> n1_50()
        ColorId.separator,
        ColorId.chatSeparator,
        ColorId.bubble_chatSeparator,
        ColorId.bubbleIn_outline,
        ColorId.bubbleIn_separator,
        ColorId.bubbleOut_outline,
        ColorId.bubbleOut_separator -> divider

        ColorId.bubbleOut_background -> accentSoft
        ColorId.bubbleOut_pressed -> a2_100()
        ColorId.bubbleOut_file -> a1_500()
        ColorId.file -> accent
        ColorId.unread -> n1_50()
        ColorId.unreadText -> accent

        else -> super.getColor(colorId)
      }
    }
  }

  private class MonetDarkTheme : ThemeInherited(MONET_DARK, ThemeId.NIGHT_BLUE) {
    override fun getProperty(propertyId: Int): Float = when (propertyId) {
      PropertyId.DARK -> 1f
      PropertyId.WALLPAPER_USAGE_ID -> 1f
      else -> super.getProperty(propertyId)
    }

    override fun getDefaultWallpaper(): String? = null

    @ColorInt
    override fun getColor(colorId: Int): Int {
      val accent = a1_200()
      val onAccent = a1_900()
      val bg = blend(n1_900(), Color.BLACK, 0.35f)
      val surface = n1_900()
      val surfaceElevated = n2_800()
      val bubbleOut = a2_800()
      return when (colorId) {
        ColorId.themeNightBlue -> accent

        ColorId.background,
        ColorId.chatBackground,
        ColorId.chatKeyboard -> bg

        ColorId.filling,
        ColorId.overlayFilling -> surface

        ColorId.fillingPressed -> surfaceElevated

        ColorId.headerBackground,
        ColorId.headerLightBackground,
        ColorId.passcode,
        ColorId.bubbleIn_background,
        ColorId.chatKeyboardButton,
        ColorId.unread,
        ColorId.circleButtonChat,
        ColorId.circleButtonOverlay,
        ColorId.circleButtonRegular -> surfaceElevated

        ColorId.bubbleOut_background -> bubbleOut
        ColorId.bubbleOut_pressed -> a2_700()
        ColorId.bubbleOut_file -> a1_700()

        ColorId.separator,
        ColorId.chatSeparator,
        ColorId.bubble_chatSeparator,
        ColorId.bubbleIn_outline,
        ColorId.bubbleIn_separator,
        ColorId.bubbleOut_outline,
        ColorId.bubbleOut_separator -> blend(surface, Color.BLACK, 0.45f)

        ColorId.badge,
        ColorId.headerBadge,
        ColorId.checkActive,
        ColorId.controlActive,
        ColorId.iconActive,
        ColorId.chatSendButton,
        ColorId.togglerActive,
        ColorId.togglerPositive,
        ColorId.sliderActive,
        ColorId.inputActive,
        ColorId.progress,
        ColorId.promo,
        ColorId.online,
        ColorId.ticks,
        ColorId.ticksRead,
        ColorId.chatListAction,
        ColorId.chatListVerify,
        ColorId.circleButtonTheme,
        ColorId.circleButtonActive,
        ColorId.headerButton,
        ColorId.fillingPositive,
        ColorId.bubbleOut_fillingPositive,
        ColorId.bubbleIn_fillingPositive,
        ColorId.bubbleOut_ticks,
        ColorId.bubbleOut_ticksRead,
        ColorId.bubbleOut_chatVerticalLine,
        ColorId.messageVerticalLine,
        ColorId.textLink,
        ColorId.bubbleIn_textLink,
        ColorId.bubbleOut_textLink,
        ColorId.messageAuthor,
        ColorId.bubbleOut_messageAuthor,
        ColorId.profileSectionActive,
        ColorId.profileSectionActiveContent,
        ColorId.seekDone,
        ColorId.waveformActive,
        ColorId.bubbleOut_waveformActive,
        ColorId.unreadText -> accent

        ColorId.badgeText,
        ColorId.checkContent,
        ColorId.controlContent,
        ColorId.circleButtonActiveIcon,
        ColorId.headerButtonIcon,
        ColorId.fillingPositiveContent,
        ColorId.bubbleOut_fillingPositiveContent,
        ColorId.bubbleIn_fillingPositiveContent,
        ColorId.promoContent,
        ColorId.togglerPositiveContent -> onAccent

        ColorId.togglerActiveBackground,
        ColorId.togglerPositiveBackground -> alpha(0.45f, accent)

        ColorId.textLinkPressHighlight,
        ColorId.bubbleIn_textLinkPressHighlight,
        ColorId.bubbleOut_textLinkPressHighlight,
        ColorId.seekReady -> alpha(0.25f, accent)

        ColorId.file -> a1_300()
        ColorId.sliderInactive,
        ColorId.waveformInactive,
        ColorId.bubbleOut_waveformInactive -> n2_700()

        else -> super.getColor(colorId)
      }
    }
  }

  private class MonetAmoledTheme : ThemeInherited(MONET_AMOLED, ThemeId.NIGHT_BLACK) {
    override fun getProperty(propertyId: Int): Float = when (propertyId) {
      PropertyId.DARK -> 1f
      PropertyId.WALLPAPER_USAGE_ID -> 1f
      else -> super.getProperty(propertyId)
    }

    override fun getDefaultWallpaper(): String? = null

    @ColorInt
    override fun getColor(colorId: Int): Int {
      val accent = a1_200()
      val onAccent = a1_900()
      val surface = blend(n2_900(), Color.BLACK, 0.35f)
      val surfaceElevated = n2_900()
      val bubbleOut = a1_900()
      return when (colorId) {
        ColorId.themeNightBlack -> accent

        ColorId.background,
        ColorId.filling,
        ColorId.chatBackground,
        ColorId.chatKeyboard,
        ColorId.separator,
        ColorId.chatSeparator,
        ColorId.bubble_chatSeparator,
        ColorId.bubbleIn_outline,
        ColorId.bubbleIn_separator,
        ColorId.bubbleOut_outline,
        ColorId.bubbleOut_separator -> Color.BLACK

        ColorId.fillingPressed -> surface

        ColorId.headerBackground,
        ColorId.headerLightBackground,
        ColorId.passcode,
        ColorId.bubbleIn_background,
        ColorId.overlayFilling,
        ColorId.chatKeyboardButton,
        ColorId.unread,
        ColorId.circleButtonChat,
        ColorId.circleButtonOverlay,
        ColorId.circleButtonRegular -> surfaceElevated

        ColorId.bubbleOut_background -> bubbleOut
        ColorId.bubbleOut_pressed -> a1_800()
        ColorId.bubbleOut_file -> a1_700()

        ColorId.badge,
        ColorId.headerBadge,
        ColorId.checkActive,
        ColorId.controlActive,
        ColorId.iconActive,
        ColorId.chatSendButton,
        ColorId.togglerActive,
        ColorId.togglerPositive,
        ColorId.sliderActive,
        ColorId.inputActive,
        ColorId.progress,
        ColorId.promo,
        ColorId.online,
        ColorId.ticks,
        ColorId.ticksRead,
        ColorId.chatListAction,
        ColorId.chatListVerify,
        ColorId.circleButtonTheme,
        ColorId.circleButtonActive,
        ColorId.headerButton,
        ColorId.fillingPositive,
        ColorId.bubbleOut_fillingPositive,
        ColorId.bubbleIn_fillingPositive,
        ColorId.bubbleOut_ticks,
        ColorId.bubbleOut_ticksRead,
        ColorId.bubbleOut_chatVerticalLine,
        ColorId.messageVerticalLine,
        ColorId.textLink,
        ColorId.bubbleIn_textLink,
        ColorId.bubbleOut_textLink,
        ColorId.messageAuthor,
        ColorId.bubbleOut_messageAuthor,
        ColorId.profileSectionActive,
        ColorId.profileSectionActiveContent,
        ColorId.seekDone,
        ColorId.waveformActive,
        ColorId.bubbleOut_waveformActive,
        ColorId.unreadText -> accent

        ColorId.badgeText,
        ColorId.checkContent,
        ColorId.controlContent,
        ColorId.circleButtonActiveIcon,
        ColorId.headerButtonIcon,
        ColorId.fillingPositiveContent,
        ColorId.bubbleOut_fillingPositiveContent,
        ColorId.bubbleIn_fillingPositiveContent,
        ColorId.promoContent,
        ColorId.togglerPositiveContent -> onAccent

        ColorId.togglerActiveBackground,
        ColorId.togglerPositiveBackground -> alpha(0.45f, accent)

        ColorId.textLinkPressHighlight,
        ColorId.bubbleIn_textLinkPressHighlight,
        ColorId.bubbleOut_textLinkPressHighlight,
        ColorId.seekReady -> alpha(0.25f, accent)

        ColorId.file -> a1_300()
        ColorId.sliderInactive,
        ColorId.waveformInactive,
        ColorId.bubbleOut_waveformInactive -> n1_700()

        else -> super.getColor(colorId)
      }
    }
  }
}
