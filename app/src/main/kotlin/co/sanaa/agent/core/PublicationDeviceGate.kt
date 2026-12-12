package co.sanaa.agent.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import co.sanaa.agent.core.work.BatteryWorkHold

/** Re-read physical conditions immediately before dispatch; temperature is not an admission gate. */
class PublicationDeviceGate(private val context: Context) {
    fun blocker(): String? {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level.toLong() * 100 / scale).toInt() else -1
        val held = BatteryWorkHold(context).observe(percent)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val online = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        return reason(percent, online, held)
    }
    fun blocker(capability: String): String? = if (capability in publications) blocker() else null
    companion object {
        val publications = setOf(CapabilityIds.POST_TIKTOK, CapabilityIds.POST_TIKTOK_STORY,
            CapabilityIds.POST_YOUTUBE_SHORT, CapabilityIds.POST_INSTAGRAM, CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            CapabilityIds.POST_WHATSAPP_STATUS, CapabilityIds.POST_WHATSAPP_GROUP_STATUS, CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,
            CapabilityIds.SHARE_SOKO_STUDIO_AD)
        fun reason(percent: Int, online: Boolean, held: Boolean = false): String? = when {
            percent in 0..15 || held -> "publication_battery_at_or_below_15"
            !online -> "publication_internet_unavailable"
            else -> null
        }
    }
}
