package co.sanaa.agent.core

/** Observational handover notice; never grants permission or claims a queued job. */
internal object OwnerDeviceRequest {
    private data class Request(val readyAt:Long,val observedAt:Long)
    @Volatile private var request:Request?=null
    fun waiting(readyAt:Long,now:Long=System.currentTimeMillis()) { request=Request(readyAt,now) }
    fun clear() { request=null }
    fun secondsRemaining(now:Long=System.currentTimeMillis(),interactionRemaining:Long=DeviceActivityMonitor.idleRemainingMillis(now)):Int? {
        val r=request ?: return null
        if(now-r.observedAt !in 0..45_000L)return null
        return ((maxOf(r.readyAt-now,interactionRemaining,0L)+999L)/1000L).toInt()
    }
}
