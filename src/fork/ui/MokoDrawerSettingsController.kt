package dev.mokogram.ui

import android.content.Context
import android.view.View
import dev.mokogram.MokoPrefs
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Lets users hide/show and reorder navigation drawer items.
 */
class MokoDrawerSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener, View.OnLongClickListener {

  private lateinit var adapter: SettingsAdapter

  private data class DrawerEntry(val key: String, val itemId: Int, val titleRes: Int)

  private val entriesByKey = mapOf(
    "contacts" to DrawerEntry("contacts", R.id.moko_btn_drawer_contacts, R.string.Contacts),
    "calls" to DrawerEntry("calls", R.id.moko_btn_drawer_calls, R.string.Calls),
    "saved" to DrawerEntry("saved", R.id.moko_btn_drawer_saved, R.string.SavedMessages),
    "downloads" to DrawerEntry("downloads", R.id.moko_btn_drawer_downloads, R.string.moko_downloads_title),
    "invite" to DrawerEntry("invite", R.id.moko_btn_drawer_invite, R.string.InviteFriends),
    "help" to DrawerEntry("help", R.id.moko_btn_drawer_help, R.string.Help),
    "night" to DrawerEntry("night", R.id.moko_btn_drawer_night, R.string.NightMode),
  )

  private val keyById = entriesByKey.values.associate { it.itemId to it.key }

  override fun getId(): Int = R.id.moko_controller_drawer_settings

  override fun getName(): CharSequence = Lang.getString(R.string.moko_drawer_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        val key = keyById[item.id] ?: return
        view.toggler.setRadioEnabled(!MokoPrefs.isDrawerItemHidden(context, key), isUpdate)
      }
    }
    adapter.setOnLongClickListener(this)
    rebuildItems()
    recyclerView.adapter = adapter
  }

  private fun rebuildItems() {
    val items = mutableListOf<ListItem>()
    items.add(ListItem(ListItem.TYPE_EMPTY_OFFSET_SMALL))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))

    val order = MokoPrefs.getDrawerOrder(context).filter { entriesByKey.containsKey(it) }
    order.forEachIndexed { index, key ->
      val entry = entriesByKey[key] ?: return@forEachIndexed
      if (index > 0) {
        items.add(ListItem(ListItem.TYPE_SEPARATOR))
      }
      items.add(ListItem(ListItem.TYPE_RADIO_SETTING, entry.itemId, 0, entry.titleRes))
    }

    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
    items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_drawer_hint))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    items.add(ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_drawer_reset, 0, R.string.moko_drawer_reset))
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))

    adapter.setItems(items, false)
  }

  override fun onClick(v: View) {
    if (v.id == R.id.moko_btn_drawer_reset) {
      MokoPrefs.resetDrawer(context)
      rebuildItems()
      UI.showToast(R.string.moko_drawer_reset_done, 0)
      return
    }
    val key = keyById[v.id] ?: return
    val visible = adapter.toggleView(v)
    MokoPrefs.setDrawerItemHidden(context, key, !visible)
  }

  override fun onLongClick(v: View): Boolean {
    val key = keyById[v.id] ?: return false
    val order = MokoPrefs.getDrawerOrder(context).toMutableList()
    val idx = order.indexOf(key)
    if (idx == -1) return false

    val options = mutableListOf<Pair<Int, String>>()
    if (idx > 0) options += 1 to Lang.getString(R.string.moko_drawer_move_up)
    if (idx < order.lastIndex) options += 2 to Lang.getString(R.string.moko_drawer_move_down)
    if (options.isEmpty()) return false

    val ids = options.map { it.first }.toIntArray()
    val labels = options.map { it.second }.toTypedArray()

    showOptions(null, ids, labels, null, null) { _, actionId ->
      val current = MokoPrefs.getDrawerOrder(context).toMutableList()
      val pos = current.indexOf(key)
      if (actionId == 1 && pos > 0) {
        current.removeAt(pos)
        current.add(pos - 1, key)
        MokoPrefs.setDrawerOrder(context, current)
        rebuildItems()
      } else if (actionId == 2 && pos in 0 until current.lastIndex) {
        current.removeAt(pos)
        current.add(pos + 1, key)
        MokoPrefs.setDrawerOrder(context, current)
        rebuildItems()
      }
      true
    }
    return true
  }
}
