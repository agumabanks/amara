package co.sanaa.agent.core.work
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction

/** A busy device is a deferral, not a failed cleanup or permission to alter active deliveries. */
internal class MaintenanceDeferred(val reason:String):IllegalStateException(reason)
internal object MaintenanceReadiness {
    fun blocker(ownerOn:Boolean,running:Int,effects:List<SideEffectTransaction>):String? = when {
        !ownerOn -> "owner_off"
        running>0 || effects.any { it.state in setOf(SideEffectState.CLAIMED,SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING) } -> "waiting_for_current_work"
        else -> null
    }
    fun shouldRetry(result:NightlyDoctorResult)=!result.ran && result.reason=="waiting_for_current_work"
}
