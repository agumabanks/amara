package co.sanaa.agent.core

import android.database.sqlite.SQLiteDatabaseLockedException
import android.util.Log

/** In-memory next-call observation only: no DB/file writes, timers, locking changes or retries. */
object PublicationReportingLocks {
    data class Event(val component:String,val outcome:String,val stack:List<String>)
    private val pending=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    internal var sink:(Event)->Unit = { event -> Log.w("PublicationReporting", "component=${event.component}; outcome=${event.outcome}; stack=${event.stack.joinToString(" <- ")}") }
    private fun emit(event:Event) { runCatching {sink(event)} }
    fun <T> observe(component:String,successful:(T)->Boolean={true},block:()->T):T {
        val previous=if(component=="health-refresh")setOf("startup-cutover",component) else setOf(component)
        val prior=previous.filter {pending.remove(it)}
        try {
            val result=block()
            prior.forEach {emit(Event(it,(if(successful(result))"next-cycle-recovered:" else "next-cycle-not-recovered:")+component,emptyList()))}
            return result
        } catch(error:Exception) {
            prior.forEach {emit(Event(it,"next-cycle-not-recovered:$component",emptyList()))}
            if(error is SQLiteDatabaseLockedException) {
                pending.add(component)
                emit(Event(component,"locked",error.stackTrace.take(6).map { "${it.className}.${it.methodName}:${it.lineNumber}" }))
            }
            throw error
        }
    }
    internal fun reset() {pending.clear()}
}
