package dev.mokogram.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.Toast
import dev.mokogram.MokoBackupManager
import dev.mokogram.MokoPrefs
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Backup & reset screen:
 * - Telegram Cloud Storage API sync / restore / delete
 * - Local JSON export / import via Storage Access Framework
 * - Reset Mokogram preferences
 */
class MokoBackupController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener {

  companion object {
    private const val REQ_EXPORT_SETTINGS = 20401
    private const val REQ_IMPORT_SETTINGS = 20402
  }

  private lateinit var adapter: SettingsAdapter
  private var isSyncing = false
  private var isRestoring = false
  private var isDeleting = false

  override fun getId(): Int = R.id.moko_controller_backup

  override fun getName(): CharSequence = Lang.getString(R.string.moko_backup_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    MokoBackupManager.ensureAutoSyncListener(context)

    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          R.id.moko_btn_cloud_sync -> {
            view.toggler.setRadioEnabled(MokoPrefs.isCloudSyncEnabled(context), isUpdate)
            view.setData(buildCloudSyncSubtitle())
          }
          R.id.moko_btn_cloud_sync_now -> {
            val busy = isSyncing || isRestoring || isDeleting
            view.setEnabledAnimated(!busy, isUpdate)
            view.setName(if (isSyncing) R.string.moko_backup_syncing else R.string.moko_backup_sync_now)
          }
          R.id.moko_btn_cloud_restore -> {
            val busy = isSyncing || isRestoring || isDeleting
            view.setEnabledAnimated(!busy, isUpdate)
            view.setName(if (isRestoring) R.string.moko_backup_restoring else R.string.moko_backup_restore_cloud)
          }
          R.id.moko_btn_cloud_delete -> {
            val busy = isSyncing || isRestoring || isDeleting
            view.setEnabledAnimated(!busy, isUpdate)
            view.setIconColorId(ColorId.iconNegative)
          }
          R.id.moko_btn_reset -> {
            view.setIconColorId(ColorId.iconNegative)
          }
        }
      }
    }

    val items = listOf(
      ListItem(
        ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER,
        R.id.moko_btn_cloud_sync,
        R.drawable.baseline_cloud_download_24,
        R.string.moko_backup_cloud_sync
      ),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(
        ListItem.TYPE_SETTING,
        R.id.moko_btn_cloud_sync_now,
        R.drawable.baseline_sync_24,
        R.string.moko_backup_sync_now
      ),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(
        ListItem.TYPE_SETTING,
        R.id.moko_btn_cloud_restore,
        R.drawable.baseline_cloud_download_24,
        R.string.moko_backup_restore_cloud
      ),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(
        ListItem.TYPE_SETTING,
        R.id.moko_btn_cloud_delete,
        R.drawable.baseline_delete_24,
        R.string.moko_backup_delete_cloud
      ).setTextColorId(ColorId.textNegative),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM),
      ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_backup_cloud_note),

      ListItem(ListItem.TYPE_SHADOW_TOP),
      ListItem(
        ListItem.TYPE_SETTING,
        R.id.moko_btn_export_settings,
        R.drawable.baseline_share_24,
        R.string.moko_backup_export
      ),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(
        ListItem.TYPE_SETTING,
        R.id.moko_btn_import_settings,
        R.drawable.baseline_file_download_24,
        R.string.moko_backup_import
      ),
      ListItem(ListItem.TYPE_SEPARATOR),
      ListItem(
        ListItem.TYPE_SETTING,
        R.id.moko_btn_reset,
        R.drawable.baseline_undo_24,
        R.string.moko_backup_reset
      ).setTextColorId(ColorId.textNegative),
      ListItem(ListItem.TYPE_SHADOW_BOTTOM)
    )

    adapter.setItems(items, false)
    recyclerView.adapter = adapter

    // Refresh cloud backup timestamp in background when opening the screen.
    refreshCloudMetaSilent()
  }

  override fun destroy() {
    super.destroy()
    context().putActivityResultHandler(REQ_EXPORT_SETTINGS, null)
    context().putActivityResultHandler(REQ_IMPORT_SETTINGS, null)
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_btn_cloud_sync -> toggleCloudSync()
      R.id.moko_btn_cloud_sync_now -> performSyncNow()
      R.id.moko_btn_cloud_restore -> confirmRestoreFromCloud()
      R.id.moko_btn_cloud_delete -> confirmDeleteCloudBackup()
      R.id.moko_btn_export_settings -> launchExportPicker()
      R.id.moko_btn_import_settings -> launchImportPicker()
      R.id.moko_btn_reset -> showResetConfirmation()
    }
  }

  private fun buildCloudSyncSubtitle(): String {
    val user = tdlib.myUser()
    val accountName = if (user != null) {
      TD.getUserName(user).ifBlank { "Account" }
    } else {
      "Account"
    }
    val lastAt = MokoPrefs.getCloudSyncLastBackupAt(context)
    val status = if (lastAt > 0L) {
      Lang.getString(R.string.moko_backup_last_backup, MokoBackupManager.formatTimestamp(lastAt))
    } else {
      Lang.getString(R.string.moko_backup_not_backed_up)
    }
    return "$accountName · $status"
  }

  private fun refreshCloudRows() {
    if (!::adapter.isInitialized) return
    adapter.updateValuedSettingById(R.id.moko_btn_cloud_sync)
    adapter.updateValuedSettingById(R.id.moko_btn_cloud_sync_now)
    adapter.updateValuedSettingById(R.id.moko_btn_cloud_restore)
    adapter.updateValuedSettingById(R.id.moko_btn_cloud_delete)
  }

  private fun refreshCloudMetaSilent() {
    MokoBackupManager.fetchCloudMeta(tdlib) { meta, err ->
      if (err != null) return@fetchCloudMeta
      val updatedAt = meta?.updatedAt ?: 0L
      if (updatedAt > 0L && updatedAt != MokoPrefs.getCloudSyncLastBackupAt(context)) {
        MokoPrefs.setCloudSyncLastBackupAt(context, updatedAt)
        runOnUiThreadOptional { refreshCloudRows() }
      }
    }
  }

  private fun toggleCloudSync() {
    val newEnabled = !MokoPrefs.isCloudSyncEnabled(context)
    MokoPrefs.setCloudSyncEnabled(context, newEnabled)
    adapter.updateValuedSettingById(R.id.moko_btn_cloud_sync)
    if (!newEnabled) return

    MokoBackupManager.ensureAutoSyncListener(context)
    val localLastAt = MokoPrefs.getCloudSyncLastBackupAt(context)
    if (localLastAt > 0L) {
      performSyncNow()
      return
    }

    // Avoid blindly overwriting an existing cloud backup on a fresh device.
    MokoBackupManager.fetchCloudMeta(tdlib) { meta, err ->
      runOnUiThreadOptional {
        if (err == null && meta != null && meta.updatedAt > 0L) {
          MokoPrefs.setCloudSyncLastBackupAt(context, meta.updatedAt)
          refreshCloudRows()
          UI.showToast(R.string.moko_backup_cloud_found, Toast.LENGTH_LONG)
        } else {
          performSyncNow()
        }
      }
    }
  }

  private fun performSyncNow() {
    if (isSyncing || isRestoring || isDeleting) return
    isSyncing = true
    refreshCloudRows()
    MokoBackupManager.syncToCloud(context, tdlib) { _, err ->
      runOnUiThreadOptional {
        isSyncing = false
        refreshCloudRows()
        if (err != null) {
          UI.showToast(err, Toast.LENGTH_SHORT)
        } else {
          UI.showToast(R.string.moko_backup_sync_done, Toast.LENGTH_SHORT)
        }
      }
    }
  }

  private fun confirmRestoreFromCloud() {
    if (isSyncing || isRestoring || isDeleting) return
    isRestoring = true
    refreshCloudRows()
    MokoBackupManager.fetchCloudMeta(tdlib) { meta, err ->
      runOnUiThreadOptional {
        isRestoring = false
        refreshCloudRows()
        if (err != null) {
          UI.showToast(err, Toast.LENGTH_SHORT)
          return@runOnUiThreadOptional
        }
        if (meta == null || meta.chunks <= 0) {
          UI.showToast(R.string.moko_backup_not_backed_up, Toast.LENGTH_SHORT)
          return@runOnUiThreadOptional
        }
        val dateLabel = if (meta.updatedAt > 0L) {
          MokoBackupManager.formatTimestamp(meta.updatedAt)
        } else {
          "Telegram Cloud"
        }
        val options = Options.Builder()
          .title(Lang.getString(R.string.moko_backup_restore_confirm))
          .info(Lang.getString(R.string.moko_backup_restore_confirm_note, dateLabel))
          .item(
            OptionItem(
              R.id.btn_done,
              Lang.getString(R.string.moko_backup_restore_action),
              OptionColor.BLUE,
              R.drawable.baseline_cloud_download_24
            )
          )
          .cancelItem()
          .build()

        showOptions(options) { _, id ->
          if (id == R.id.btn_done) {
            performRestoreFromCloud()
          }
          true
        }
      }
    }
  }

  private fun performRestoreFromCloud() {
    if (isSyncing || isRestoring || isDeleting) return
    isRestoring = true
    refreshCloudRows()
    MokoBackupManager.restoreFromCloud(context, tdlib) { result, err ->
      runOnUiThreadOptional {
        isRestoring = false
        refreshCloudRows()
        if (err != null || result == null) {
          UI.showToast(err ?: "Failed to restore", Toast.LENGTH_SHORT)
        } else {
          UI.showToast(
            Lang.getString(R.string.moko_backup_restore_done, result.appliedCount),
            Toast.LENGTH_SHORT
          )
        }
      }
    }
  }

  private fun confirmDeleteCloudBackup() {
    if (isSyncing || isRestoring || isDeleting) return
    val options = Options.Builder()
      .title(Lang.getString(R.string.moko_backup_delete_confirm))
      .info(Lang.getString(R.string.moko_backup_delete_confirm_note))
      .item(
        OptionItem(
          R.id.btn_done,
          Lang.getString(R.string.moko_backup_delete_action),
          OptionColor.RED,
          R.drawable.baseline_delete_24
        )
      )
      .cancelItem()
      .build()

    showOptions(options) { _, id ->
      if (id == R.id.btn_done) {
        isDeleting = true
        refreshCloudRows()
        MokoBackupManager.deleteCloudBackup(context, tdlib) { _, err ->
          runOnUiThreadOptional {
            isDeleting = false
            refreshCloudRows()
            if (err != null) {
              UI.showToast(err, Toast.LENGTH_SHORT)
            } else {
              UI.showToast(R.string.moko_backup_delete_done, Toast.LENGTH_SHORT)
            }
          }
        }
      }
      true
    }
  }

  private fun launchExportPicker() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
      UI.showToast("Export requires Android 4.4+", Toast.LENGTH_SHORT)
      return
    }
    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      type = "application/json"
      putExtra(Intent.EXTRA_TITLE, MokoBackupManager.defaultExportFileName())
    }
    context().putActivityResultHandler(REQ_EXPORT_SETTINGS) { _, resultCode, data ->
      context().putActivityResultHandler(REQ_EXPORT_SETTINGS, null)
      if (resultCode != Activity.RESULT_OK) return@putActivityResultHandler
      val uri = data?.data ?: return@putActivityResultHandler
      writeBackupToUri(uri)
    }
    try {
      context().startActivityForResult(intent, REQ_EXPORT_SETTINGS)
    } catch (t: Throwable) {
      context().putActivityResultHandler(REQ_EXPORT_SETTINGS, null)
      UI.showToast(t.message ?: "Unable to open file picker", Toast.LENGTH_SHORT)
    }
  }

  private fun writeBackupToUri(uri: Uri) {
    try {
      val json = MokoBackupManager.exportToJson(context)
      context.contentResolver.openOutputStream(uri)?.use { out ->
        out.write(json.toByteArray(Charsets.UTF_8))
        out.flush()
      } ?: throw IllegalStateException("Unable to open output stream")
      UI.showToast(R.string.moko_backup_export_done, Toast.LENGTH_SHORT)
    } catch (t: Throwable) {
      UI.showToast(t.message ?: "Failed to export settings", Toast.LENGTH_SHORT)
    }
  }

  private fun launchImportPicker() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
      UI.showToast("Import requires Android 4.4+", Toast.LENGTH_SHORT)
      return
    }
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      type = "*/*"
      putExtra(
        Intent.EXTRA_MIME_TYPES,
        arrayOf("application/json", "text/plain", "application/octet-stream")
      )
    }
    context().putActivityResultHandler(REQ_IMPORT_SETTINGS) { _, resultCode, data ->
      context().putActivityResultHandler(REQ_IMPORT_SETTINGS, null)
      if (resultCode != Activity.RESULT_OK) return@putActivityResultHandler
      val uri = data?.data ?: return@putActivityResultHandler
      confirmAndReadBackupFromUri(uri)
    }
    try {
      context().startActivityForResult(intent, REQ_IMPORT_SETTINGS)
    } catch (t: Throwable) {
      context().putActivityResultHandler(REQ_IMPORT_SETTINGS, null)
      UI.showToast(t.message ?: "Unable to open file picker", Toast.LENGTH_SHORT)
    }
  }

  private fun confirmAndReadBackupFromUri(uri: Uri) {
    val rawJson = try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        input.readBytes().toString(Charsets.UTF_8)
      } ?: throw IllegalStateException("Unable to read selected file")
    } catch (t: Throwable) {
      UI.showToast(t.message ?: "Failed to read backup file", Toast.LENGTH_SHORT)
      return
    }

    val options = Options.Builder()
      .title(Lang.getString(R.string.moko_backup_import_confirm))
      .info(Lang.getString(R.string.moko_backup_import_confirm_note))
      .item(
        OptionItem(
          R.id.btn_done,
          Lang.getString(R.string.moko_backup_restore_action),
          OptionColor.BLUE,
          R.drawable.baseline_file_download_24
        )
      )
      .cancelItem()
      .build()

    showOptions(options) { _, id ->
      if (id == R.id.btn_done) {
        val result = MokoBackupManager.importFromJson(context, rawJson)
        result.fold(
          onSuccess = { restored ->
            UI.showToast(
              Lang.getString(R.string.moko_backup_restore_done, restored.appliedCount),
              Toast.LENGTH_SHORT
            )
          },
          onFailure = { t ->
            UI.showToast(t.message ?: "Invalid backup file", Toast.LENGTH_SHORT)
          }
        )
      }
      true
    }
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
        UI.showToast(R.string.moko_reset_prefs_done, Toast.LENGTH_SHORT)
      }
      true
    }
  }
}
