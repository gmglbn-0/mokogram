package dev.mokogram

import android.content.Context
import org.thunderdog.challegram.R
import org.thunderdog.challegram.ui.ListItem

/**
 * Applies user-configured visibility and ordering to Telegram X's navigation drawer items.
 */
object MokoDrawerManager {
  private val idToKey: Map<Int, String> = mapOf(
    R.id.btn_contacts to "contacts",
    R.id.btn_calls to "calls",
    R.id.btn_savedMessages to "saved",
    R.id.moko_btn_downloads to "downloads",
    R.id.btn_settings to "settings",
    R.id.btn_invite to "invite",
    R.id.btn_help to "help",
    R.id.btn_night to "night"
  )

  @JvmStatic
  fun apply(context: Context, items: MutableList<ListItem>) {
    val managed = LinkedHashMap<String, ListItem>()
    var firstManagedIndex = -1
    var i = 0
    while (i < items.size) {
      val item = items[i]
      val key = idToKey[item.id]
      if (key != null) {
        if (firstManagedIndex == -1) firstManagedIndex = i
        managed[key] = item
        items.removeAt(i)
      } else {
        i++
      }
    }

    if (firstManagedIndex == -1 || managed.isEmpty()) return

    val ordered = mutableListOf<ListItem>()
    for (key in MokoPrefs.getDrawerOrder(context)) {
      val item = managed.remove(key) ?: continue
      if (!MokoPrefs.isDrawerItemHidden(context, key)) {
        ordered.add(item)
      }
    }
    for ((key, item) in managed) {
      if (!MokoPrefs.isDrawerItemHidden(context, key)) {
        ordered.add(item)
      }
    }

    val insertAt = firstManagedIndex.coerceIn(0, items.size)
    items.addAll(insertAt, ordered)
  }
}
