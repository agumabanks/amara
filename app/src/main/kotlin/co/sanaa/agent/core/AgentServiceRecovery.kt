package co.sanaa.agent.core

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import co.sanaa.agent.services.AgentService

/** Restore Android's foreground host before waiting for durable runtime startup.
 * Owner-off and unfinished setup do not start work; a running host is reused. */
internal object AgentServiceRecovery {
    fun ensure(context: Context): Boolean {
        if(!OwnerPower(context).isOn() || !context.getSharedPreferences("agent_ui",Context.MODE_PRIVATE)
                .getBoolean("setup_complete",false)) return false
        val running=(context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
            .getRunningServices(Int.MAX_VALUE).any { it.service.className==AgentService::class.java.name }
        if(running) return true
        return runCatching {
            ContextCompat.startForegroundService(context,Intent(context,AgentService::class.java));true
        }.getOrElse {
            android.util.Log.w("SanaaStartup","Foreground host start failed: ${it.javaClass.simpleName}")
            false
        }
    }
}
