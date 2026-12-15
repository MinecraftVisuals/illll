package com.example.statusicons

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.max
import kotlin.math.roundToInt

class OverlayService : Service() {

    companion object {
        @Volatile
        var running = false
    }

    private lateinit var wm: WindowManager
    private lateinit var root: FrameLayout
    private lateinit var winLp: WindowManager.LayoutParams
    private val views = HashMap<String, ImageView>()
    private val cache = HashMap<String, Bitmap>()
    private val handler = Handler(Looper.getMainLooper())
    private var added = false

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1500)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        refresh()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("overlay", "Status icons", NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, "overlay")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Status icons running")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        root = FrameLayout(this)
        val size = screenSize()
        winLp = WindowManager.LayoutParams(
            size.first, size.second,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        winLp.gravity = Gravity.TOP or Gravity.START
        winLp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try {
            wm.addView(root, winLp)
            added = true
        } catch (e: Throwable) {
            stopSelf()
            return
        }
        Store.prefs(this).registerOnSharedPreferenceChangeListener(prefListener)
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handler.removeCallbacks(ticker)
        if (added) handler.post(ticker)
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refresh()
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(ticker)
        try {
            Store.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (e: Throwable) {
        }
        if (added) {
            try {
                wm.removeView(root)
            } catch (e: Throwable) {
            }
        }
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            return Pair(b.width(), b.height())
        }
        val m = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(m)
        return Pair(m.widthPixels, m.heightPixels)
    }

    private fun bitmap(path: String): Bitmap? {
        cache[path]?.let { return it }
        return try {
            val b = assets.open(path).use { BitmapFactory.decodeStream(it) }
            if (b != null) {
                b.setHasMipMap(true)
                cache[path] = b
            }
            b
        } catch (e: Exception) {
            null
        }
    }

    private fun refresh() {
        if (!added) return
        try {
            val size = screenSize()
            val w = size.first.toFloat()
            val h = size.second.toFloat()
            if (winLp.width != size.first || winLp.height != size.second) {
                winLp.width = size.first
                winLp.height = size.second
                wm.updateViewLayout(root, winLp)
            }

            // Landscape: hide every icon. Portrait: they come back.
            if (size.first > size.second) {
                for (iv in views.values) iv.visibility = View.GONE
                return
            }

            val preview = Store.prefs(this).getBoolean("preview", false)
            val density = resources.displayMetrics.density

            for (d in Icons.all) {
                var iv = views[d.id]
                val v = if (Store.enabled(this, d)) State.variant(this, d.id, preview) else -1
                if (v < 0) {
                    iv?.visibility = View.GONE
                    continue
                }
                val bmp = bitmap(d.files[v.coerceIn(0, d.files.size - 1)])
                if (bmp == null) {
                    iv?.visibility = View.GONE
                    continue
                }
                if (iv == null) {
                    iv = ImageView(this)
                    iv.scaleType = ImageView.ScaleType.FIT_XY
                    root.addView(iv, FrameLayout.LayoutParams(1, 1))
                    views[d.id] = iv
                }
                if (iv.tag !== bmp) {
                    iv.setImageBitmap(bmp)
                    iv.tag = bmp
                }
                val scale = 20f * density / 512f * (Store.z(this, d) / 100f)
                val pw = max(1, (bmp.width * scale).roundToInt())
                val ph = max(1, (bmp.height * scale).roundToInt())
                val lp = iv.layoutParams as FrameLayout.LayoutParams
                if (lp.width != pw || lp.height != ph) {
                    lp.width = pw
                    lp.height = ph
                    iv.layoutParams = lp
                }
                val cx = (-0.25f + Store.x(this, d) / 200f) * w
                val cy = (-0.25f + Store.y(this, d) / 200f) * h
                iv.translationX = cx - pw / 2f
                iv.translationY = cy - ph / 2f
                iv.visibility = View.VISIBLE
            }
        } catch (e: Throwable) {
        }
    }
}
