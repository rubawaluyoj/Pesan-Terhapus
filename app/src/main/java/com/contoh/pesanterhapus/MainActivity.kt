package com.contoh.pesanterhapus

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.util.Date

class MainActivity : Activity() {

    private lateinit var store: MessageStore
    private lateinit var status: TextView
    private lateinit var list: ListView
    private lateinit var btnAll: Button
    private lateinit var btnDeleted: Button
    private var onlyDeleted = true
    private var data: List<Msg> = emptyList()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = data.size
        override fun getItem(i: Int) = data[i]
        override fun getItemId(i: Int) = data[i].id
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val tv = (v as? TextView) ?: TextView(this@MainActivity).apply {
                setPadding(32, 24, 32, 24)
                textSize = 15f
            }
            val m = data[i]
            val time = DateFormat.format("dd MMM HH:mm", Date(m.ts))
            val who = if (m.sender == m.chat) m.chat else "${m.chat} · ${m.sender}"
            val flag = if (m.deleted) "🚫 DIHAPUS  " else ""
            tv.text = "$flag$who  ($time)\n${m.body}"
            tv.setBackgroundColor(if (m.deleted) Color.parseColor("#FDECEA") else Color.TRANSPARENT)
            return tv
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MessageStore(this)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }

        status = TextView(this).apply { textSize = 14f }
        root.addView(status)

        val btnAccess = Button(this).apply {
            text = "Buka pengaturan akses notifikasi"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        root.addView(btnAccess)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnDeleted = Button(this).apply { text = "Dihapus"; setOnClickListener { onlyDeleted = true; refresh() } }
        btnAll = Button(this).apply { text = "Semua"; setOnClickListener { onlyDeleted = false; refresh() } }
        val btnClear = Button(this).apply { text = "Kosongkan"; setOnClickListener { store.clear(); refresh() } }
        listOf(btnDeleted, btnAll, btnClear).forEach {
            row.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(row)

        list = ListView(this).apply { adapter = this@MainActivity.adapter }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun accessEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return s.contains(packageName)
    }

    private fun refresh() {
        val enabled = accessEnabled()
        status.text = if (enabled) {
            "Akses notifikasi: AKTIF. Pesan WhatsApp yang masuk akan disimpan di HP ini."
        } else {
            "Akses notifikasi: BELUM AKTIF. Aktifkan dulu agar pesan bisa tersimpan."
        }
        if (enabled) {
            // minta sistem menyambungkan ulang layanan bila sempat terputus
            try {
                NotificationListenerService.requestRebind(ComponentName(this, WaListenerService::class.java))
            } catch (_: Exception) {
            }
        }
        data = store.list(onlyDeleted)
        btnDeleted.isEnabled = !onlyDeleted
        btnAll.isEnabled = onlyDeleted
        adapter.notifyDataSetChanged()
    }
}
