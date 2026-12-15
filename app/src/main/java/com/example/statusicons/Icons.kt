package com.example.statusicons

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.MediaRouter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.provider.Settings
import android.telephony.TelephonyManager
import java.net.NetworkInterface

class IconDef(
    val id: String,
    val label: String,
    val defX: Float,
    val defY: Float,
    val files: List<String>
)

object Icons {
    val all = listOf(
        IconDef("cell", "Signal (cell)", 202f, 54f, (0..4).map { "cell$it.png" }),
        IconDef("wifi", "Wi-Fi", 218f, 54f, (0..4).map { "wifi$it.png" }),
        IconDef("battery", "Battery", 236f, 54f, listOf("battery0.png")),
        IconDef("bluetooth", "Bluetooth", 180f, 54f, listOf("indicators/14.png")),
        IconDef("call", "Phone call", 86f, 54f, listOf("indicators/19.png")),
        IconDef("airplane", "Airplane mode", 102f, 54f, listOf("indicators/25.png")),
        IconDef("hotspot", "Hotspot", 118f, 54f, listOf("indicators/32.png")),
        IconDef("airplay", "Screen mirroring", 134f, 54f, listOf("indicators/34.png"))
    )
}

object Store {
    fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences("icons", Context.MODE_PRIVATE)

    fun enabled(c: Context, d: IconDef) = prefs(c).getBoolean(d.id + "_on", true)
    fun x(c: Context, d: IconDef) = prefs(c).getFloat(d.id + "_x", d.defX)
    fun y(c: Context, d: IconDef) = prefs(c).getFloat(d.id + "_y", d.defY)
    fun z(c: Context, d: IconDef) = prefs(c).getFloat(d.id + "_z", 100f)
}

object State {
    // Returns which picture to show (index into files), or -1 to hide the icon.
    fun variant(c: Context, id: String, preview: Boolean): Int {
        if (preview) return if (id == "cell" || id == "wifi") 4 else 0
        return try {
            when (id) {
                "cell" -> cellLevel(c)
                "wifi" -> wifiLevel(c)
                "battery" -> 0
                "bluetooth" -> if (bluetoothOn(c)) 0 else -1
                "call" -> if (inCall(c)) 0 else -1
                "airplane" -> if (airplane(c)) 0 else -1
                "hotspot" -> if (hotspot(c)) 0 else -1
                "airplay" -> if (mirroring(c)) 0 else -1
                else -> -1
            }
        } catch (e: Throwable) {
            if (id == "cell" || id == "wifi") 0 else -1
        }
    }

    private fun airplane(c: Context) =
        Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

    private fun cellLevel(c: Context): Int {
        if (airplane(c)) return 0
        val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        if (tm.simState != TelephonyManager.SIM_STATE_READY) return 0
        val ss = tm.signalStrength ?: return 0
        return ss.level.coerceIn(0, 4)
    }

    @Suppress("DEPRECATION")
    private fun wifiLevel(c: Context): Int {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val connected = cm.allNetworks.any {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (!connected) return 0
        val wm = c.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val rssi = wm.connectionInfo.rssi
        return WifiManager.calculateSignalLevel(rssi, 4) + 1 // 1..4
    }

    private fun bluetoothOn(c: Context): Boolean {
        return try {
            val bm = c.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            bm.adapter?.isEnabled == true
        } catch (e: Throwable) {
            Settings.Global.getInt(c.contentResolver, "bluetooth_on", 0) == 1
        }
    }

    private fun inCall(c: Context): Boolean {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun hotspot(c: Context): Boolean {
        try {
            val wm = c.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val m = wm.javaClass.getDeclaredMethod("isWifiApEnabled")
            m.isAccessible = true
            if (m.invoke(wm) as Boolean) return true
        } catch (e: Throwable) {
        }
        try {
            val list = NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
            for (ni in list) {
                val n = ni.name
                val tether = n.startsWith("ap") || n.startsWith("swlan") ||
                        n.startsWith("softap") || n.startsWith("rndis") || n.startsWith("bt-pan")
                if (tether && ni.isUp && ni.inetAddresses.hasMoreElements()) return true
            }
        } catch (e: Throwable) {
        }
        return false
    }

    private fun mirroring(c: Context): Boolean {
        val dm = c.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        if (dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).isNotEmpty()) return true
        val mr = c.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
        return mr.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO).presentationDisplay != null
    }
}
