package dev.mokogram.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import dev.mokogram.MokoPrefs
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.theme.ColorId
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingHolder
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Lets users hide/show and drag-to-reorder navigation drawer items.
 */
class MokoDrawerSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener, View.OnLongClickListener {

  private lateinit var adapter: SettingsAdapter
  private lateinit var itemTouchHelper: ItemTouchHelper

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

  @SuppressLint("ClickableViewAccessibility")
  private val dragHandleTouchListener = View.OnTouchListener { view, event ->
    if (event.actionMasked == MotionEvent.ACTION_DOWN && view is SettingView) {
      val nameStart = view.measuredNameStart
      val onHandle = if (Lang.rtl()) event.x > view.width - nameStart else event.x < nameStart
      if (onHandle) {
        startDrag(recyclerView.getChildViewHolder(view))
      }
    }
    false
  }

  override fun getId(): Int = R.id.moko_controller_drawer_settings

  override fun getName(): CharSequence = Lang.getString(R.string.moko_drawer_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    val itemAnimator = recyclerView.itemAnimator
    if (itemAnimator is SimpleItemAnimator) {
      itemAnimator.supportsChangeAnimations = false
    }

    adapter = object : SettingsAdapter(this) {
      @SuppressLint("ClickableViewAccessibility")
      override fun initCustom(parent: ViewGroup, customViewType: Int): SettingHolder {
        val settingView = SettingView(parent.context, tdlib)
        settingView.setType(SettingView.TYPE_RADIO)
        settingView.checkRtl(false)
        settingView.addThemeListeners(this@MokoDrawerSettingsController)
        settingView.setOnClickListener(this@MokoDrawerSettingsController)
        settingView.setOnLongClickListener(this@MokoDrawerSettingsController)
        settingView.setOnTouchListener(dragHandleTouchListener)
        return SettingHolder(settingView)
      }

      override fun modifyCustom(
        holder: SettingHolder,
        position: Int,
        item: ListItem,
        customViewType: Int,
        view: View,
        isUpdate: Boolean
      ) {
        val settingView = view as SettingView
        val key = keyById[item.id] ?: return
        settingView.setIcon(item.iconResource)
        settingView.setIconColorId(ColorId.icon)
        settingView.setName(item.stringResource)
        settingView.setEnabled(true)
        settingView.isClickable = true
        settingView.isLongClickable = true
        settingView.toggler.setRadioEnabled(!MokoPrefs.isDrawerItemHidden(context, key), isUpdate)
      }
    }

    itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
      override fun isLongPressDragEnabled(): Boolean = false

      override fun isItemViewSwipeEnabled(): Boolean = false

      override fun getMovementFlags(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder
      ): Int {
        return if (isDraggableHolder(viewHolder)) {
          makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
        } else {
          0
        }
      }

      override fun canDropOver(
        recyclerView: RecyclerView,
        current: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
      ): Boolean {
        return isDraggableHolder(current) && isDraggableHolder(target)
      }

      override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
      ): Boolean {
        val fromPos = viewHolder.bindingAdapterPosition
        val toPos = target.bindingAdapterPosition
        if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION) {
          return false
        }
        val items = adapter.items
        if (fromPos !in items.indices || toPos !in items.indices) {
          return false
        }
        if (!keyById.containsKey(items[fromPos].id) || !keyById.containsKey(items[toPos].id)) {
          return false
        }
        adapter.moveItem(fromPos, toPos, true)
        return true
      }

      override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
          viewHolder.itemView.elevation = Screen.dp(4f).toFloat()
          viewHolder.itemView.alpha = 0.94f
        }
      }

      override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        viewHolder.itemView.elevation = 0f
        viewHolder.itemView.alpha = 1f
        persistOrderFromAdapter()
      }

      override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        // Swipe disabled.
      }
    })
    itemTouchHelper.attachToRecyclerView(recyclerView)

    rebuildItems()
    recyclerView.adapter = adapter
  }

  private fun isDraggableHolder(holder: RecyclerView.ViewHolder?): Boolean {
    val item = holder?.itemView?.tag as? ListItem ?: return false
    return keyById.containsKey(item.id)
  }

  private fun startDrag(holder: RecyclerView.ViewHolder?) {
    if (!isDraggableHolder(holder) || holder == null) return
    holder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    itemTouchHelper.startDrag(holder)
  }

  private fun persistOrderFromAdapter() {
    val visibleOrder = adapter.items.mapNotNull { keyById[it.id] }
    if (visibleOrder.isEmpty()) return
    val previousOrder = MokoPrefs.getDrawerOrder(context)
    val settingsIndex = previousOrder.indexOf("settings")
    val newOrder = visibleOrder.toMutableList()
    if (settingsIndex != -1 && !newOrder.contains("settings")) {
      newOrder.add(settingsIndex.coerceIn(0, newOrder.size), "settings")
    }
    MokoPrefs.setDrawerOrder(context, newOrder)
  }

  private fun rebuildItems() {
    val items = mutableListOf<ListItem>()
    items.add(ListItem(ListItem.TYPE_EMPTY_OFFSET_SMALL))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))

    val order = MokoPrefs.getDrawerOrder(context).filter { entriesByKey.containsKey(it) }
    order.forEach { key ->
      val entry = entriesByKey[key] ?: return@forEach
      items.add(ListItem(VIEW_TYPE_DRAWER_ITEM, entry.itemId, R.drawable.baseline_drag_handle_24, entry.titleRes))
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
    if (!keyById.containsKey(v.id)) return false
    startDrag(recyclerView.getChildViewHolder(v))
    return true
  }

  companion object {
    private const val VIEW_TYPE_DRAWER_ITEM = ListItem.TYPE_CUSTOM
  }
}
