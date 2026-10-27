package co.sanaa.agent.core.owner

import android.os.SystemClock
import java.util.UUID

/** Short-lived presentation admission, issued only in the native authenticated callback. */
internal class OwnerEvidenceTickets {
    private var pending:Ticket?=null
    private var visible=false
    private var lastOpened=-1L
    private class Ticket(val token:String,val fingerprint:String,val created:Long)
    @Synchronized fun issue(fingerprint:String,now:Long=SystemClock.elapsedRealtime()):String {
        require(fingerprint.matches(Regex("[a-f0-9]{64}")) && now>=0)
        check(!visible) { "OWNER_EVIDENCE_BUSY" }
        return UUID.randomUUID().toString().also { pending=Ticket(it,fingerprint,now) }
    }
    @Synchronized fun consume(token:String?,fingerprint:String,now:Long=SystemClock.elapsedRealtime()):Boolean {
        val ticket=pending ?: return false
        pending=null
        if(visible || token!=ticket.token || fingerprint!=ticket.fingerprint || now<ticket.created || now-ticket.created>=120000)return false
        visible=true;lastOpened=now;return true
    }
    @Synchronized fun close() { visible=false }
    @Synchronized fun showing()=visible
    @Synchronized fun crossed(startedAt:Long)=visible || lastOpened>=startedAt
}

internal object OwnerEvidenceAccess {
    private val tickets=OwnerEvidenceTickets()
    fun issue(fingerprint:String,now:Long=SystemClock.elapsedRealtime())=tickets.issue(fingerprint,now)
    fun consume(token:String?,fingerprint:String,now:Long=SystemClock.elapsedRealtime())=tickets.consume(token,fingerprint,now)
    fun close()=tickets.close()
    fun showing()=tickets.showing()
    fun crossed(startedAt:Long)=tickets.crossed(startedAt)
}
