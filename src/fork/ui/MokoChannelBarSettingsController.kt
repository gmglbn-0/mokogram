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
import dev.mokogram.MokoChannelBar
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
 * Lets users hide, toggle, and drag-to-reorder channel bottom bar actions.
 */
class MokoChannelBarSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener, View.OnLongClickListener {

  private lateinit var adapter: SettingsAdapter
  private lateinit var itemTouchHelper: ItemTouchHelper

  private data class ActionEntry(val key: String, val itemId: Int, val titleRes: Int)

  private val entriesByKey = mapOf(
    MokoChannelBar.KEY_DISCUSS to ActionEntry(
      MokoChannelBar.KEY_DISCUSS,
      R.id.moko_btn_channel_bar_discuss,
      R.string.Discuss
    ),
    MokoChannelBar.KEY_MUTE to ActionEntry(
      MokoChannelBar.KEY_MUTE,
      R.id.moko_btn_channel_bar_mute,
      R.string.moko_channel_bar_action_mute
    ),
    MokoChannelBar.KEY_DIRECT_MESSAGES to ActionEntry(
      MokoChannelBar.KEY_DIRECT_MESSAGES,
      R.id.moko_btn_channel_bar_direct_messages,
      R.string.DirectMessages
    ),
    MokoChannelBar.KEY_SEARCH to ActionEntry(
      MokoChannelBar.KEY_SEARCH,
      R.id.moko_btn_channel_bar_search,
      R.string.Search
    ),
  )

  private val keyById = entriesByKey.values.associate { it.itemId to it.key }

  @SuppressLint("ClickableViewAccessibility")
  private val dragHandleTouchListener = View.OnTouchListener { view, event ->
    if (event.actionMasked == MotionEvent.ACTION_DOWN && view is SettingView && !MokoPrefs.isChannelBarHidden(context)) {
      val nameStart = view.measuredNameStart
      val onHandle = if (Lang.rtl()) event.x > view.width - nameStart else event.x < nameStart
      if (onHandle) {
        startDrag(recyclerView.getChildViewHolder(view))
      }
    }
    false
  }

  override fun getId(): Int = R.id.moko_controller_channel_bar

  override fun getName(): CharSequence = Lang.getString(R.string.moko_channel_bar_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    val itemAnimator = recyclerView.itemAnimator
    if (itemAnimator is SimpleItemAnimator) {
      itemAnimator.supportsChangeAnimations = false
    }

    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        if (item.id == R.id.moko_btn_channel_bar_hide) {
          view.toggler.setRadioEnabled(MokoPrefs.isChannelBarHidden(context), isUpdate)
        }
      }

      @SuppressLint("ClickableViewAccessibility")
      override fun initCustom(parent: ViewGroup, customViewType: Int): SettingHolder {
        val settingView = SettingView(parent.context, tdlib)
        settingView.setType(SettingView.TYPE_RADIO)
        settingView.checkRtl(false)
        settingView.addThemeListeners(this@MokoChannelBarSettingsController)
        settingView.setOnClickListener(this@MokoChannelBarSettingsController)
        settingView.setOnLongClickListener(this@MokoChannelBarSettingsController)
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
        val hidden = MokoPrefs.isChannelBarHidden(context)
        settingView.setIcon(item.iconResource)
        settingView.setIconColorId(ColorId.icon)
        settingView.setName(item.stringResource)
        settingView.setEnabled(!hidden)
        settingView.isClickable = !hidden
        settingView.isLongClickable = !hidden
        settingView.alpha = if (hidden) 0.5f else 1f
        settingView.toggler.setRadioEnabled(MokoPrefs.isChannelBarActionEnabled(context, key), isUpdate)
      }
    }

    itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
      override fun isLongPressDragEnabled(): Boolean = false

      override fun isItemViewSwipeEnabled(): Boolean = false

      override fun getMovementFlags(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder
      ): Int {
        return if (!MokoPrefs.isChannelBarHidden(context) && isDraggableHolder(viewHolder)) {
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
        viewHolder.itemView.alpha = if (MokoPrefs.isChannelBarHidden(context)) 0.5f else 1f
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
    if (MokoPrefs.isChannelBarHidden(context) || !isDraggableHolder(holder) || holder == null) return
    holder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    itemTouchHelper.startDrag(holder)
  }

  private fun persistOrderFromAdapter() {
    val order = adapter.items.mapNotNull { keyById[it.id] }
    if (order.isEmpty()) return
    MokoPrefs.setChannelBarOrder(context, order)
  }

  private fun rebuildItems() {
    val items = mutableListOf<ListItem>()
    items.add(ListItem(ListItem.TYPE_EMPTY_OFFSET_SMALL))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    items.add(ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_channel_bar_hide, 0, R.string.moko_channel_bar_hide))
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
    items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_channel_bar_hide_note))

    items.add(ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.moko_channel_bar_section_actions))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    val order = MokoPrefs.getChannelBarOrder(context).filter { entriesByKey.containsKey(it) }
    order.forEach { key ->
      val entry = entriesByKey[key] ?: return@forEach
      items.add(ListItem(VIEW_TYPE_ACTION_ITEM, entry.itemId, R.drawable.baseline_drag_handle_24, entry.titleRes))
    }
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
    items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_channel_bar_hint))

    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    items.add(ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_channel_bar_reset, 0, R.string.moko_channel_bar_reset))
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))

    adapter.setItems(items, false)
  }

  private fun refreshActionRows() {
    entriesByKey.values.forEach { entry ->
      val index = adapter.indexOfViewById(entry.itemId)
      if (index != -1) {
        adapter.notifyItemChanged(index)
      }
    }
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_btn_channel_bar_hide -> {
        val hidden = adapter.toggleView(v)
        MokoPrefs.setChannelBarHidden(context, hidden)
        refreshActionRows()
      }
      R.id.moko_btn_channel_bar_reset -> {
        MokoPrefs.resetChannelBar(context)
        rebuildItems()
        UI.showToast(R.string.moko_channel_bar_reset_done, 0)
      }
      else -> {
        if (MokoPrefs.isChannelBarHidden(context)) return
        val key = keyById[v.id] ?: return
        val enabled = adapter.toggleView(v)
        MokoPrefs.setChannelBarActionEnabled(context, key, enabled)
      }
    }
  }

  override fun onLongClick(v: View): Boolean {
    if (MokoPrefs.isChannelBarHidden(context) || !keyById.containsKey(v.id)) return false
    startDrag(recyclerView.getChildViewHolder(v))
    return true
  }

  companion object {
    private const val VIEW_TYPE_ACTION_ITEM = ListItem.TYPE_CUSTOM
  }
}
