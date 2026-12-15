package com.example.statusicons

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var master: Switch
    private var syncing = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(s: String, size: Float = 14f, bold: Boolean = false) =
        TextView(this).apply {
            text = s
            setTextColor(Color.WHITE)
            textSize = size
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        askPerms()
        val p = Store.prefs(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(48))
        }
        col.addView(label("Status icons", 24f, true))
        col.addView(label("X / Y: 0-300 (about 50-250 is on screen, 150 = centre)\nZ: size %, 100 = normal", 13f))

        master = Switch(this).apply {
            text = "Show icons on screen"
            setTextColor(Color.WHITE)
            textSize = 18f
            setOnCheckedChangeListener { _, on ->
                if (!syncing) {
                    if (on) startOverlay() else stopOverlay()
                }
            }
        }
        col.addView(master)

        val preview = Switch(this).apply {
            text = "Preview mode (show every icon)"
            setTextColor(Color.WHITE)
            isChecked = p.getBoolean("preview", false)
            setOnCheckedChangeListener { _, on -> p.edit().putBoolean("preview", on).apply() }
        }
        col.addView(preview)

        for (d in Icons.all) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(0xFF1C1C1E.toInt())
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }
            val toggle = Switch(this).apply {
                text = d.label
                setTextColor(Color.WHITE)
                textSize = 16f
                isChecked = Store.enabled(this@MainActivity, d)
                setOnCheckedChangeListener { _, on ->
                    p.edit().putBoolean(d.id + "_on", on).apply()
                }
            }
            card.addView(toggle)
            slider(card, d, "x", "X", d.defX)
            slider(card, d, "y", "Y", d.defY)
            slider(card, d, "z", "Z (size)", 100f)
            col.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            )
        }

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(col)
        })
    }

    override fun onResume() {
        super.onResume()
        syncing = true
        master.isChecked = OverlayService.running
        syncing = false
    }

    private fun slider(parent: LinearLayout, d: IconDef, key: String, name: String, def: Float) {
        val p = Store.prefs(this)
        val prefKey = d.id + "_" + key
        val tv = label("", 13f)
        val sb = SeekBar(this)
        sb.max = 3000
        sb.progress = (p.getFloat(prefKey, def) * 10).roundToInt()
        tv.text = name + "  " + String.format("%.1f", sb.progress / 10f)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) {
                tv.text = name + "  " + String.format("%.1f", v / 10f)
                if (fromUser) p.edit().putFloat(prefKey, v / 10f).apply()
            }

            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        parent.addView(tv)
        parent.addView(sb)
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Allow 'Display over other apps', then switch on again",
                Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            syncing = true
            master.isChecked = false
            syncing = false
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
    }

    private fun stopOverlay() {
        stopService(Intent(this, OverlayService::class.java))
    }

    private fun askPerms() {
        val need = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.READ_PHONE_STATE)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) {
            need.add("android.permission.POST_NOTIFICATIONS")
        }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }
}
