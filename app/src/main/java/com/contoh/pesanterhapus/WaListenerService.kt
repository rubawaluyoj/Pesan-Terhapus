package com.contoh.pesanterhapus

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Membaca notifikasi WhatsApp yang muncul di HP ini (izin "Akses notifikasi" yang Anda berikan sendiri)
 * dan menyimpan teks serta gambar pratinjau dari notifikasi secara lokal. Jika kemudian WhatsApp
 * mengganti pesan itu menjadi "Pesan ini telah dihapus", pesan asli yang tersimpan ditandai dihapus.
 */
class WaListenerService : NotificationListenerService() {

    private data class Item(
        val sender: String,
        val text: String,
        val ts: Long,
        val uri: Uri?,
        val type: String?
    )

    private val packages = setOf("com.whatsapp", "com.whatsapp.w4b")

    private val deletedMarkers = listOf(
        "this message was deleted",
        "pesan ini telah dihapus",
        "pesan ini dihapus",
        "este mensaje fue eliminado",
        "message supprimé",
        "diese nachricht wurde gelöscht"
    )

    private val mediaHints = listOf("📷", "photo", "foto", "image", "gambar")

    private val summaryRegex = Regex("""^\d+\s+(new messages?|pesan baru|messages?)\b.*""", RegexOption.IGNORE_CASE)

    private fun isDeletedText(t: String): Boolean {
        val l = t.lowercase()
        return deletedMarkers.any { l.contains(it) }
    }

    private fun looksLikePhoto(t: String): Boolean {
        val l = t.lowercase()
        return mediaHints.any { l.contains(it) }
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
        val items = ArrayList<Item>()

        val arr = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (arr != null && arr.isNotEmpty()) {
            for (p in arr) {
                val b = p as? Bundle ?: continue
                val text = b.getCharSequence("text")?.toString() ?: continue
                val ts = b.getLong("time", sbn.postTime)
                val sender = b.getCharSequence("sender")?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: chat
                val uri = try { b.getParcelable<Uri>("uri") } catch (_: Exception) { null }
                items.add(Item(sender, text, ts, uri, b.getString("type")))
            }
        } else {
            val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
            if (summaryRegex.matches(text.trim())) return
            items.add(Item(chat, text, sbn.postTime, null, null))
        }

        for ((idx, item) in items.withIndex()) {
            val t = item.text.trim()
            if (t.isEmpty()) continue
            if (isDeletedText(t)) {
                if (!store.markDeletedByTs(chat, item.ts)) store.markLatestDeleted(chat)
                continue
            }
            store.insert(chat, item.sender, t, item.ts)

            if (!store.hasImage(chat, item.ts)) {
                var bmp: Bitmap? = null
                // 1) URI gambar yang ikut di pesan (kualitas lebih baik, jika boleh diakses)
                if (item.uri != null && item.type?.startsWith("image/") == true) {
                    bmp = loadFromUri(item.uri)
                }
                // 2) Gambar pratinjau di notifikasi (hanya untuk pesan terakhir yang tampak seperti foto)
                if (bmp == null && idx == items.lastIndex && looksLikePhoto(t)) {
                    bmp = loadPicture(ex)
                }
                if (bmp != null) {
                    val path = saveBitmap(store, bmp, chat, item.ts)
                    if (path != null) store.setImage(chat, item.ts, t, path)
                }
            }
        }
    }

    private fun loadFromUri(uri: Uri): Bitmap? = try {
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
    } catch (_: Exception) {
        null
    }

    @Suppress("DEPRECATION")
    private fun loadPicture(ex: Bundle): Bitmap? {
        try {
            val pic = ex.getParcelable<Parcelable>(Notification.EXTRA_PICTURE)
            if (pic is Bitmap) return pic
            if (Build.VERSION.SDK_INT >= 31) {
                val ic = ex.getParcelable<Parcelable>(Notification.EXTRA_PICTURE_ICON)
                if (ic is Icon) {
                    val d = ic.loadDrawable(this) ?: return null
                    return drawableToBitmap(d)
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    private fun drawableToBitmap(d: Drawable): Bitmap? {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val w = d.intrinsicWidth.coerceAtLeast(1)
        val h = d.intrinsicHeight.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, w, h)
        d.draw(c)
        return bmp
    }

    private fun saveBitmap(store: MessageStore, bmp: Bitmap, chat: String, ts: Long): String? = try {
        val f = File(store.imageDir(), "${ts}_${abs(chat.hashCode())}.jpg")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        f.absolutePath
    } catch (_: Exception) {
        null
    }
}