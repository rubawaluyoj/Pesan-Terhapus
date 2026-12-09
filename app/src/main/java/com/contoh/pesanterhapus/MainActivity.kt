package com.contoh.pesanterhapus

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.format.DateFormat
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageView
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
    private val cache = LruCache<String, Bitmap>(40)

    private inner class Row(c: Context) : LinearLayout(c) {
        val tv = TextView(c).apply { textSize = 15f }
        val iv = ImageView(c).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_START
            maxHeight = 700
            visibility = View.GONE
        }

        init {
            orientation = VERTICAL
            setPadding(32, 24, 32, 24)
            addView(tv)
            addView(iv, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun thumb(path: String): Bitmap? {
        cache.get(path)?.let { return it }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = maxOf(1, bounds.outWidth / 600) }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
        cache.put(path, bmp)
        return bmp
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = data.size
        override fun getItem(i: Int) = data[i]
        override fun getItemId(i: Int) = data[i].id
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val row = (v as? Row) ?: Row(this@MainActivity)
            val m = data[i]
            val time = DateFormat.format("dd MMM HH:mm", Date(m.ts))
            val who = if (m.sender == m.chat) m.chat else "${m.chat} · ${m.sender}"
            val flag = if (m.deleted) "🚫 DIHAPUS  " else ""
            val hint = if (m.img != null) "\n(ketuk foto untuk memperbesar)" else ""
            row.tv.text = "$flag$who  ($time)\n${m.body}$hint"

            val bmp = m.img?.let { thumb(it) }
            if (bmp != null) {
                row.iv.setImageBitmap(bmp)
                row.iv.visibility = View.VISIBLE
            } else {
                row.iv.setImageDrawable(null)
                row.iv.visibility = View.GONE
            }
            row.setBackgroundColor(if (m.deleted) Color.parseColor("#FDECEA") else Color.TRANSPARENT)
            return row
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
        val btnClear = Button(this).apply {
            text = "Kosongkan"
            setOnClickListener { store.clear(); cache.evictAll(); refresh() }
        }
        listOf(btnDeleted, btnAll, btnClear).forEach {
            row.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(row)

        list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, i, _ ->
                data.getOrNull(i)?.img?.let {
                    startActivity(Intent(this@MainActivity, ImageActivity::class.java).putExtra("path", it))
                }
            }
        }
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