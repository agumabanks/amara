package co.sanaa.agent.core.work
/** One recalibration for a real owner pause, never from initial startup or a repeated ON write. */
internal object OwnerResumePolicy {
    fun needsCalibration(offAt:Long,onAt:Long,calibratedAt:Long):Boolean =
        offAt>0 && onAt>offAt && onAt>calibratedAt
}
