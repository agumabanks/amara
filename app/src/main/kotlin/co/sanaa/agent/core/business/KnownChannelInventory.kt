package co.sanaa.agent.core.business

import android.content.Context
import android.content.pm.PackageManager

/** An app's presence grants no account ownership, automation or advertising authority. */
class KnownChannelInventory(context: Context, private val probe: ((String) -> Presence)? = null) {
    enum class Presence { INSTALLED, DISABLED, NOT_AVAILABLE, UNKNOWN }
    private val packages = context.packageManager
    private fun presence(name: String): Presence = try {
        probe?.invoke(name) ?: if (packages.getApplicationInfo(name, PackageManager.MATCH_DISABLED_COMPONENTS).enabled) Presence.INSTALLED else Presence.DISABLED
    } catch (_: PackageManager.NameNotFoundException) { Presence.NOT_AVAILABLE }
      catch (_: Exception) { Presence.UNKNOWN }

    fun snapshot(now: Long = System.currentTimeMillis()): List<Map<String, Any>> = candidates.map { (channel, pkg) ->
        mapOf("channel" to channel, "package" to pkg, "presence" to presence(pkg).name,
            "observedAt" to now, "accountVerified" to false, "presenceGrantsPublishing" to false,
            "paidAdsAvailable" to false)
    }
    companion object {
        val candidates = listOf("WhatsApp" to "com.whatsapp", "WhatsApp Business" to "com.whatsapp.w4b",
            "TikTok" to "com.zhiliaoapp.musically", "Instagram" to "com.instagram.android",
            "YouTube" to "com.google.android.youtube", "LinkedIn" to "com.linkedin.android", "X" to "com.twitter.android")
    }
}
