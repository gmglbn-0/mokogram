package dev.mokogram.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import dev.mokogram.MokoLinkProcessor
import dev.mokogram.MokoPrefs
import org.thunderdog.challegram.R
import org.thunderdog.challegram.component.base.SettingView
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI
import org.thunderdog.challegram.ui.ListItem
import org.thunderdog.challegram.ui.RecyclerViewController
import org.thunderdog.challegram.ui.SettingsAdapter
import org.thunderdog.challegram.v.CustomRecyclerView

/**
 * Configures regex URL replacements for web previews and pasted links.
 */
class MokoWebPreviewSettingsController(context: Context, tdlib: Tdlib) :
  RecyclerViewController<Void>(context, tdlib), View.OnClickListener, View.OnLongClickListener {

  private lateinit var adapter: SettingsAdapter

  override fun getId(): Int = R.id.moko_controller_web_preview

  override fun getName(): CharSequence = Lang.getString(R.string.moko_web_preview_title)

  override fun onCreateView(context: Context, recyclerView: CustomRecyclerView) {
    adapter = object : SettingsAdapter(this) {
      override fun setValuedSetting(item: ListItem, view: SettingView, isUpdate: Boolean) {
        when (item.id) {
          R.id.moko_btn_web_preview_enable -> {
            view.setOnLongClickListener(null)
            view.toggler.setRadioEnabled(MokoPrefs.isWebPreviewReplacementsEnabled(context), isUpdate)
          }
          R.id.moko_btn_web_preview_paste -> {
            view.setOnLongClickListener(null)
            view.toggler.setRadioEnabled(MokoPrefs.isWebPreviewReplaceOnPasteEnabled(context), isUpdate)
          }
          R.id.moko_btn_web_preview_rule -> {
            view.setData(item.stringValue ?: "")
            view.setOnLongClickListener(this@MokoWebPreviewSettingsController)
          }
          else -> {
            view.setOnLongClickListener(null)
          }
        }
      }
    }

    rebuildItems()
    recyclerView.adapter = adapter
  }

  private fun rebuildItems() {
    val items = mutableListOf<ListItem>()
    items.add(ListItem(ListItem.TYPE_EMPTY_OFFSET_SMALL))
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    items.add(ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_web_preview_enable, 0, R.string.moko_web_preview_enable))
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))
    items.add(ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.moko_web_preview_note))

    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    items.add(ListItem(ListItem.TYPE_RADIO_SETTING, R.id.moko_btn_web_preview_paste, 0, R.string.moko_web_preview_paste))
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))

    val rules = MokoPrefs.getWebPreviewRules(context)
    items.add(ListItem(ListItem.TYPE_SHADOW_TOP))
    rules.forEachIndexed { index, rule ->
      if (index > 0) {
        items.add(ListItem(ListItem.TYPE_SEPARATOR))
      }
      items.add(
        ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.moko_btn_web_preview_rule, 0, rule.pattern)
          .setIntValue(index)
          .setStringValue(rule.replacement)
      )
    }
    if (rules.isNotEmpty()) {
      items.add(ListItem(ListItem.TYPE_SEPARATOR))
    }
    items.add(ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_web_preview_add, R.drawable.baseline_add_24, R.string.moko_web_preview_add))
    items.add(ListItem(ListItem.TYPE_SEPARATOR))
    items.add(ListItem(ListItem.TYPE_SETTING, R.id.moko_btn_web_preview_reset, R.drawable.baseline_replay_24, R.string.moko_web_preview_reset))
    items.add(ListItem(ListItem.TYPE_SHADOW_BOTTOM))

    adapter.setItems(items, false)
  }

  override fun onClick(v: View) {
    when (v.id) {
      R.id.moko_btn_web_preview_enable -> {
        MokoPrefs.setWebPreviewReplacementsEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_web_preview_paste -> {
        MokoPrefs.setWebPreviewReplaceOnPasteEnabled(context, adapter.toggleView(v))
      }
      R.id.moko_btn_web_preview_rule -> {
        val item = v.tag as? ListItem ?: return
        showRuleDialog(item.intValue)
      }
      R.id.moko_btn_web_preview_add -> {
        showRuleDialog(-1)
      }
      R.id.moko_btn_web_preview_reset -> {
        MokoPrefs.resetWebPreviewRules(context)
        rebuildItems()
        UI.showToast(R.string.moko_web_preview_reset_done, 0)
      }
    }
  }

  override fun onLongClick(v: View): Boolean {
    if (v.id != R.id.moko_btn_web_preview_rule) return false
    val item = v.tag as? ListItem ?: return false
    val index = item.intValue
    val rules = MokoPrefs.getWebPreviewRules(context)
    if (index !in rules.indices) return false

    val options = Options.Builder()
      .title(Lang.getString(R.string.moko_web_preview_delete_confirm))
      .info(rules[index].pattern)
      .item(
        OptionItem(
          R.id.btn_done,
          Lang.getString(R.string.moko_web_preview_delete),
          OptionColor.RED,
          R.drawable.baseline_delete_24
        )
      )
      .cancelItem()
      .build()

    showOptions(options) { _, id ->
      if (id == R.id.btn_done) {
        val updated = MokoPrefs.getWebPreviewRules(context).toMutableList()
        if (index in updated.indices) {
          updated.removeAt(index)
          MokoPrefs.setWebPreviewRules(context, updated)
          rebuildItems()
        }
      }
      true
    }
    return true
  }

  private fun showRuleDialog(editIndex: Int) {
    val rules = MokoPrefs.getWebPreviewRules(context)
    val existing = if (editIndex in rules.indices) rules[editIndex] else null

    val patternInput = EditText(context).apply {
      hint = Lang.getString(R.string.moko_web_preview_pattern_hint)
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      setSingleLine(true)
      if (existing != null) setText(existing.pattern)
    }

    val replacementInput = EditText(context).apply {
      hint = Lang.getString(R.string.moko_web_preview_replacement_hint)
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      setSingleLine(true)
      if (existing != null) setText(existing.replacement)
    }

    val container = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      val pad = Screen.dp(20f)
      setPadding(pad, Screen.dp(8f), pad, 0)
      addView(patternInput)
      addView(replacementInput)
    }

    val builder = AlertDialog.Builder(context)
      .setTitle(Lang.getString(if (existing != null) R.string.moko_web_preview_edit else R.string.moko_web_preview_add))
      .setView(container)
      .setPositiveButton(android.R.string.ok) { _, _ ->
        val pattern = patternInput.text?.toString()?.trim().orEmpty()
        val replacement = replacementInput.text?.toString()?.trim().orEmpty()
        val error = MokoLinkProcessor.validateRule(pattern, replacement)
        if (error != null) {
          UI.showToast(Lang.getString(R.string.moko_web_preview_invalid_regex, error), 0)
          return@setPositiveButton
        }
        val updated = rules.toMutableList()
        val newRule = MokoPrefs.WebPreviewRule(pattern, replacement)
        if (editIndex in updated.indices) {
          updated[editIndex] = newRule
        } else {
          updated.add(newRule)
        }
        MokoPrefs.setWebPreviewRules(context, updated)
        rebuildItems()
      }
      .setNegativeButton(android.R.string.cancel, null)

    if (existing != null) {
      builder.setNeutralButton(Lang.getString(R.string.moko_web_preview_delete)) { _, _ ->
        val updated = rules.toMutableList()
        if (editIndex in updated.indices) {
          updated.removeAt(editIndex)
          MokoPrefs.setWebPreviewRules(context, updated)
          rebuildItems()
        }
      }
    }

    builder.show()
  }
}
