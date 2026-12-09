package com.contoh.pesanterhapus

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Membaca notifikasi WhatsApp yang muncul di HP ini (izin "Akses notifikasi" yang Anda berikan sendiri)
 * dan menyimpan teksnya secara lokal. Jika kemudian WhatsApp mengganti pesan itu menjadi
 * "Pesan ini telah dihapus", pesan asli yang tersimpan ditandai sebagai dihapus.
 */
class WaListenerService : NotificationListenerService() {

    private val packages = setOf("com.whatsapp", "com.whatsapp.w4b")

    private val deletedMarkers = listOf(
        "this message was deleted",
        "pesan ini telah dihapus",
        "pesan ini dihapus",
        "este mensaje fue eliminado",
        "message supprimé",
        "diese nachricht wurde gelöscht"
    )

    private val summaryRegex = Regex("""^\d+\s+(new messages?|pesan baru|messages?)\b.*""", RegexOption.IGNORE_CASE)

    private fun isDeletedText(t: String): Boolean {
        val l = t.lowercase()
        return deletedMarkers.any { l.contains(it) }
    }

    @Suppress("DEPRECATION")
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in packages) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras
        val chat = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: ex.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim()
        if (chat.isNullOrEmpty()) return

        val store = MessageStore(this)
        val items = ArrayList<Triple<String, String, Long>>() // sender, text, time

        val arr = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (arr != null && arr.isNotEmpty()) {
            for (p in arr) {
                val b = p as? Bundle ?: continue
                val text = b.getCharSequence("text")?.toString() ?: continue
                val ts = b.getLong("time", sbn.postTime)
                val sender = b.getCharSequence("sender")?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: chat
                items.add(Triple(sender, text, ts))
            }
        } else {
            val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
            if (summaryRegex.matches(text.trim())) return
            items.add(Triple(chat, text, sbn.postTime))
        }

        for ((sender, text, ts) in items) {
            val t = text.trim()
            if (t.isEmpty()) continue
            if (isDeletedText(t)) {
                if (!store.markDeletedByTs(chat, ts)) store.markLatestDeleted(chat)
            } else {
                store.insert(chat, sender, t, ts)
            }
        }
    }
}
