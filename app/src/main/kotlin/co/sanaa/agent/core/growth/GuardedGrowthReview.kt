package co.sanaa.agent.core.growth

import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** A read-only diagnostic must not terminate the autonomous process when its shop is held. */
object GuardedGrowthReview {
    sealed interface Outcome {
        data class Complete(val report: JSONObject) : Outcome
        data class Held(val reasonCode: String) : Outcome
    }
    suspend fun run(review: suspend () -> JSONObject): Outcome = try {
        Outcome.Complete(review())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Outcome.Held(error.javaClass.simpleName)
    }
}
