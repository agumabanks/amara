package co.sanaa.agent.core

import android.content.Context

/** Owner-only durable hold. Never changed by remote config or recovery. */
class OwnerPower(context: Context) {
    private val prefs = context.getSharedPreferences("owner_power", Context.MODE_PRIVATE)
    fun isOn(): Boolean = prefs.getBoolean("on", true)
    fun lastOffAt(): Long = prefs.getLong("last_off_at", 0L)
    fun lastOnAt(): Long = prefs.getLong("last_on_at", 0L)
    fun setOn(value: Boolean) {
        check(prefs.edit().putBoolean("on", value).putLong(if (value) "last_on_at" else "last_off_at", System.currentTimeMillis()).commit()) { "Could not persist owner power state" }
    }
}
