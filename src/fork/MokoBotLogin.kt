package dev.mokogram

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.navigation.ViewController
import org.thunderdog.challegram.telegram.Tdlib
import org.thunderdog.challegram.tool.Screen
import org.thunderdog.challegram.tool.UI

/**
 * Prompts for a Telegram Bot API token and authenticates via TDLib CheckAuthenticationBotToken.
 */
object MokoBotLogin {
  @JvmStatic
  fun show(controller: ViewController<*>, tdlib: Tdlib) {
    val context = controller.context()
    val input = EditText(context).apply {
      hint = Lang.getString(R.string.moko_bot_login_hint)
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
      setSingleLine(true)
    }

    val container = FrameLayout(context).apply {
      val pad = Screen.dp(20f)
      setPadding(pad, Screen.dp(8f), pad, 0)
      addView(input)
    }

    AlertDialog.Builder(context)
      .setTitle(Lang.getString(R.string.moko_bot_login_title))
      .setView(container)
      .setPositiveButton(Lang.getString(R.string.moko_bot_login_action)) { _, _ ->
        val token = input.text?.toString()?.trim().orEmpty()
        if (token.isEmpty()) {
          UI.showToast(R.string.moko_bot_login_empty, 0)
          return@setPositiveButton
        }
        tdlib.send(TdApi.CheckAuthenticationBotToken(token)) { _, error ->
          if (error != null) {
            UI.post {
              UI.showToast(TD.toErrorString(error), 0)
            }
          }
        }
      }
      .setNegativeButton(android.R.string.cancel, null)
      .show()
  }
}
