package com.kayra.assistant.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentLinkedDeque

class KayraNotificationListener : NotificationListenerService() {

    data class ReplyableNotif(
        val key: String,
        val packageName: String,
        val sender: String,
        val action: Notification.Action,
        val remoteInput: RemoteInput
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notif = sbn?.notification ?: return
        val actions = notif.actions ?: return
        val title = notif.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "Unknown"

        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            val textInput = remoteInputs.firstOrNull { it.allowFreeFormInput }
            if (textInput != null) {
                recentReplies.removeAll { it.key == sbn.key }
                recentReplies.addFirst(
                    ReplyableNotif(
                        key = sbn.key,
                        packageName = sbn.packageName,
                        sender = title,
                        action = action,
                        remoteInput = textInput
                    )
                )
                while (recentReplies.size > 15) recentReplies.removeLast()
                break
            }
        }
    }

    companion object {
        private val recentReplies = ConcurrentLinkedDeque<ReplyableNotif>()

        fun replyToLatest(senderHint: String, message: String): Boolean {
            val target = if (senderHint.isBlank()) {
                recentReplies.peekFirst()
            } else {
                recentReplies.firstOrNull { it.sender.contains(senderHint, ignoreCase = true) }
                    ?: recentReplies.peekFirst()
            } ?: return false

            return try {
                val intent = Intent()
                val bundle = Bundle().apply {
                    putCharSequence(target.remoteInput.resultKey, message)
                }
                RemoteInput.addResultsToIntent(arrayOf(target.remoteInput), intent, bundle)
                target.action.actionIntent.send(null, 0, intent)
                true
            } catch (e: Exception) {
                false
            }
        }
    }
}
