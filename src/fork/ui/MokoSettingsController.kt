package dev.mokogram.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import dev.mokogram.MokoConfig
import dev.mokogram.MokoPrefs
import dev.mokogram.round.MokoRoundConfig
import org.thunderdog.challegram.BuildConfig
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.telegram.TdlibUi
import org.thunderdog.challegram.tool.Strings
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.unsorted.Settings
import org.thunderdog.challegram.util.AppUpdater
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Category Hub for Mokogram settings.
 */
class MokoSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener, AppUpdater.Listener {

  private lateinit var adapter: SettingsAdapter
  private var manualUpdateCheck = false

  override fun getId(): Int = R.id.moko_controller_settings

  override fun getName(): CharSequence = Lang.getString(R.string.moko_settings_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          R.id.moko_cat_appearance -> view.setData(buildAppearanceSummary())
          R.id.moko_cat_chats -> view.setData(buildChatsSummary())
          R.id.moko_cat_media -> view.setData(buildMediaSummary())
          R.id.moko_cat_links_privacy -> view.setData(buildLinksPrivacySummary())
          R.id.moko_cat_notifications_network -> view.setData(buildNotificationsNetworkSummary())
          R.id.moko_btn_downloads -> view.setData(Lang.getString(R.string.moko_downloads_desc))
          R.id.moko_btn_about -> view.setData("v${resolveInstalledVersionName()} · ${MokoConfig.APP_ID}")
          R.id.moko_btn_check_updates -> bindUpdateRow(view, isUpdate)
          R.id.moko_btn_github -> view.setData(MokoConfig.GITHUB_REPO)
        }
      }
    }

    val items = listOf(
      ListItem(ListItem.TYPE_HEADER_PADDED, 0, 0, R.string.moko_section_categories),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_cat_appearance, R.drawable.baseline_palette_24, R.string.moko_cat_appearance),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_cat_chats, R.drawable.baseline_chat_bubble_24, R.string.moko_cat_chats),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_cat_media, R.drawable.baseline_camera_alt_24, R.string.moko_cat_media),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_cat_links_privacy, R.drawable.baseline_lock_24, R.string.moko_cat_links_privacy),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_cat_notifications_network, R.drawable.baseline_notifications_24, R.string.moko_cat_notifications_network),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_tools),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_downloads, R.drawable.baseline_file_download_24, R.string.moko_downloads_title),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),

      ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_section_about),
      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_about, R.drawable.moko_ic_logo_24, R.string.moko_about_version),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_check_updates, R.drawable.baseline_system_update_24, R.string.CheckForUpdates),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_github, R.drawable.baseline_github_24, R.string.moko_about_github),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_reset, R.drawable.baseline_undo_24, R.string.moko_reset_prefs),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
    )

    adapter.setItems(items, false)
    recyclerView.adapter = adapter
    context().appUpdater().addListener(this)
  }

  override fun destroy() {
    super.destroy()
    context().appUpdater().removeListener(this)
  }

  override fun onFocus() {
    super.onFocus()
    refreshCategorySummaries()
  }

  private fun refreshCategorySummaries() {
    if (!::adapter.isInitialized) return
    adapter.updateValuedSettingById(R.id.moko_cat_appearance)
    adapter.updateValuedSettingById(R.id.moko_cat_chats)
    adapter.updateValuedSettingById(R.id.moko_cat_media)
    adapter.updateValuedSettingById(R.id.moko_cat_links_privacy)
    adapter.updateValuedSettingById(R.id.moko_cat_notifications_network)
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_cat_appearance -> {
        navigateTo(MokoSettingsCategoryController(context, tdlib, MokoSettingsCategoryController.Category.APPEARANCE))
      }
      R.id.moko_cat_chats -> {
        navigateTo(MokoSettingsCategoryController(context, tdlib, MokoSettingsCategoryController.Category.CHATS))
      }
      R.id.moko_cat_media -> {
        navigateTo(MokoSettingsCategoryController(context, tdlib, MokoSettingsCategoryController.Category.MEDIA))
      }
      R.id.moko_cat_links_privacy -> {
        navigateTo(MokoSettingsCategoryController(context, tdlib, MokoSettingsCategoryController.Category.LINKS_PRIVACY))
      }
      R.id.moko_cat_notifications_network -> {
        navigateTo(MokoSettingsCategoryController(context, tdlib, MokoSettingsCategoryController.Category.NOTIFICATIONS_NETWORK))
      }
      R.id.moko_btn_downloads -> {
        navigateTo(MokoDownloadsController(context, tdlib))
      }
      R.id.moko_btn_check_updates -> {
        val updater = context().appUpdater()
        when (updater.state()) {
          AppUpdater.State.NONE -> {
            manualUpdateCheck = true
            updater.checkForUpdates()
          }
          AppUpdater.State.AVAILABLE -> updater.downloadUpdate()
          AppUpdater.State.READY_TO_INSTALL -> updater.installUpdate()
        }
      }
      R.id.moko_btn_github -> {
        tdlib.ui().openUrl(this, MokoConfig.GITHUB_URL, TdlibUi.UrlOpenParameters().disableInstantView())
      }
      R.id.moko_btn_reset -> {
        showResetConfirmation()
      }
    }
  }

  private fun bindUpdateRow(view: SettingView, isUpdate: Boolean) {
    val updater = context().appUpdater()
    when (updater.state()) {
      AppUpdater.State.NONE -> {
        view.setEnabledAnimated(true, isUpdate)
        view.setName(R.string.CheckForUpdates)
        view.setData("@${BuildConfig.TELEGRAM_UPDATES_CHANNEL}")
      }
      AppUpdater.State.CHECKING -> {
        view.setEnabledAnimated(false, isUpdate)
        view.setName(R.string.CheckingForUpdates)
        view.setData("@${BuildConfig.TELEGRAM_UPDATES_CHANNEL}")
      }
      AppUpdater.State.AVAILABLE -> {
        view.setEnabledAnimated(true, isUpdate)
        val version = updater.displayVersion()
        val bytesToDownload = updater.totalBytesToDownload() - updater.bytesDownloaded()
        view.setName(
          if (bytesToDownload > 0) {
            Lang.getStringBold(R.string.DownloadUpdateSize, Strings.buildSize(bytesToDownload))
          } else {
            Lang.getString(R.string.DownloadUpdate)
          }
        )
        view.setData(if (!version.isNullOrEmpty()) "v$version" else "@${BuildConfig.TELEGRAM_UPDATES_CHANNEL}")
      }
      AppUpdater.State.DOWNLOADING -> {
        view.setEnabledAnimated(false, isUpdate)
        view.setName(Lang.getDownloadProgress(updater.bytesDownloaded(), updater.totalBytesToDownload(), true))
        val version = updater.displayVersion()
        view.setData(if (!version.isNullOrEmpty()) "v$version" else "@${BuildConfig.TELEGRAM_UPDATES_CHANNEL}")
      }
      AppUpdater.State.READY_TO_INSTALL -> {
        view.setEnabledAnimated(true, isUpdate)
        view.setName(R.string.InstallUpdate)
        val version = updater.displayVersion()
        view.setData(if (!version.isNullOrEmpty()) "v$version" else "@${BuildConfig.TELEGRAM_UPDATES_CHANNEL}")
      }
    }
  }

  override fun onAppUpdateStateChanged(state: Int, oldState: Int, isApk: Boolean) {
    if (!::adapter.isInitialized) return
    if (oldState == AppUpdater.State.CHECKING && state == AppUpdater.State.NONE) {
      if (manualUpdateCheck) {
        manualUpdateCheck = false
        UI.showToast(R.string.moko_ota_up_to_date, 0)
      }
      runOnUiThread({ adapter.updateValuedSettingById(R.id.moko_btn_check_updates) }, 250)
    } else {
      if (state != AppUpdater.State.CHECKING) {
        manualUpdateCheck = false
      }
      adapter.updateValuedSettingById(R.id.moko_btn_check_updates)
    }
  }

  override fun onAppUpdateDownloadProgress(bytesDownloaded: Long, totalBytesToDownload: Long) {
    if (!::adapter.isInitialized) return
    adapter.updateValuedSettingById(R.id.moko_btn_check_updates)
  }

  private fun showResetConfirmation() {
    val options = Options.Builder()
      .title(Lang.getString(R.string.moko_reset_prefs_confirm))
      .info(Lang.getString(R.string.moko_reset_prefs_confirm_note))
      .item(
        OptionItem(
          R.id.btn_done,
          Lang.getString(R.string.moko_reset_prefs_action),
          OptionColor.RED,
          R.drawable.baseline_undo_24
        )
      )
      .cancelItem()
      .build()

    showOptions(options) { _, id ->
      if (id == R.id.btn_done) {
        MokoPrefs.resetAll(context)
        refreshCategorySummaries()
        UI.showToast(R.string.moko_reset_prefs_done, 0)
      }
      true
    }
  }

  private fun buildAppearanceSummary(): String {
    val parts = mutableListOf<String>()
    if (MokoPrefs.isSquareAvatarsEnabled(context)) {
      parts.add(Lang.getString(R.string.moko_pref_square_avatars))
    }
    if (MokoPrefs.isDeclutterUiEnabled(context)) {
      parts.add("Declutter UI")
    }
    when (MokoPrefs.getPredictiveBackMode(context)) {
      MokoPrefs.PREDICTIVE_BACK_MATERIAL3 -> parts.add("Material 3 back")
      MokoPrefs.PREDICTIVE_BACK_OFF -> parts.add("Back off")
    }
    if (MokoPrefs.isChannelBarHidden(context)) {
      parts.add("Channel bar hidden")
    }
    return if (parts.isEmpty()) {
      Lang.getString(R.string.moko_cat_appearance_desc)
    } else {
      parts.take(3).joinToString(" · ")
    }
  }

  private fun buildChatsSummary(): String {
    val parts = mutableListOf<String>()
    when (MokoPrefs.getTranscriptionMode(context)) {
      MokoPrefs.TRANSCRIPTION_MODE_AUTO -> parts.add("Transcriptions (Auto)")
      MokoPrefs.TRANSCRIPTION_MODE_TELEGRAM -> parts.add("Transcriptions (Telegram)")
      MokoPrefs.TRANSCRIPTION_MODE_LOCAL -> parts.add("Transcriptions (Whisper)")
    }
    val stickerScale = MokoPrefs.getStickerScalePercent(context)
    if (stickerScale != MokoPrefs.DEFAULT_STICKER_SCALE_PERCENT) {
      parts.add("Stickers $stickerScale%")
    }
    val quickCount = listOf(
      MokoPrefs.isQuickActionEditEnabled(context),
      MokoPrefs.isQuickActionSavedMessagesEnabled(context),
      MokoPrefs.isQuickActionCopyEnabled(context)
    ).count { it }
    if (quickCount > 0) {
      parts.add(if (quickCount == 1) "1 quick action" else "$quickCount quick actions")
    }
    if (MokoPrefs.isShowMessageSecondsEnabled(context)) {
      parts.add("Seconds")
    }
    if (MokoPrefs.isHideStickerTimestampsEnabled(context)) {
      parts.add("Clean stickers")
    }
    return if (parts.isEmpty()) {
      Lang.getString(R.string.moko_cat_chats_desc)
    } else {
      parts.take(4).joinToString(" · ")
    }
  }

  private fun buildMediaSummary(): String {
    val parts = mutableListOf<String>()
    if (MokoPrefs.isHighResPhotosEnabled(context)) {
      parts.add("High-res photos")
    }
    if (MokoRoundConfig.shouldUseProRecorder(context)) {
      parts.add("Round ${MokoRoundConfig.getResolution(context)}p ${MokoRoundConfig.getTargetFps(context)} FPS")
    }
    return if (parts.isEmpty()) {
      Lang.getString(R.string.moko_cat_media_desc)
    } else {
      parts.joinToString(" · ")
    }
  }

  private fun buildLinksPrivacySummary(): String {
    val parts = mutableListOf<String>()
    if (Settings.instance().needHidePhoneNumber()) {
      parts.add("Phone hidden")
    }
    if (MokoPrefs.isDeclutterLinksEnabled(context)) {
      parts.add("Declutter links")
    }
    if (MokoPrefs.isWebPreviewReplacementsEnabled(context)) {
      parts.add("Web previews on")
    }
    return if (parts.isEmpty()) {
      Lang.getString(R.string.moko_cat_links_privacy_desc)
    } else {
      parts.take(3).joinToString(" · ")
    }
  }

  private fun buildNotificationsNetworkSummary(): String {
    val parts = mutableListOf<String>()
    if (MokoPrefs.isDisableSilentPinNotificationsEnabled(context)) {
      parts.add("No silent pins")
    }
    if (MokoPrefs.isVpnBypassProxyEnabled(context)) {
      parts.add("VPN bypass")
    }
    if (MokoPrefs.isBackgroundConnectionEnabled(context)) {
      parts.add("Background alive")
    }
    return if (parts.isEmpty()) {
      Lang.getString(R.string.moko_cat_notifications_network_desc)
    } else {
      parts.take(3).joinToString(" · ")
    }
  }

  @Suppress("DEPRECATION")
  private fun resolveInstalledVersionName(): String {
    return try {
      val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
          context.packageName,
          PackageManager.PackageInfoFlags.of(0)
        )
      } else {
        context.packageManager.getPackageInfo(context.packageName, 0)
      }
      info.versionName?.takeIf { it.isNotEmpty() } ?: BuildConfig.VERSION_NAME
    } catch (_: Throwable) {
      BuildConfig.VERSION_NAME
    }
  }
}
