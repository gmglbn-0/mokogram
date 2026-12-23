package dev.mokogram

import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.unsorted.AppContext
import tgx.td.isPinned

object MokoNotifications {
  @JvmStatic
  fun isSilentPinnedNotification(notification: TdApi.Notification): Boolean {
    if (!notification.isSilent) return false
    return when (notification.type.constructor) {
      TdApi.NotificationTypeNewMessage.CONSTRUCTOR ->
        (notification.type as TdApi.NotificationTypeNewMessage).message.content.isPinned()
      TdApi.NotificationTypeNewPushMessage.CONSTRUCTOR ->
        (notification.type as TdApi.NotificationTypeNewPushMessage).content.isPinned()
      else -> false
    }
  }

  @JvmStatic
  fun shouldIgnore(notification: TdApi.Notification): Boolean {
    return MokoPrefs.isDisableSilentPinNotificationsEnabled(AppContext.get()) &&
      isSilentPinnedNotification(notification)
  }
}
