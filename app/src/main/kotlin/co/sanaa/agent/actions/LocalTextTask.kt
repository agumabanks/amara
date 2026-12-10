package co.sanaa.agent.actions
import com.google.android.gms.tasks.Task
import java.util.concurrent.Executor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun <T> awaitLocalTextTask(task:Task<T>,callbacks:Executor,finished:()->Unit):T =
    suspendCancellableCoroutine { continuation ->
        // Register cleanup first, including when the task completed before registration.
        task.addOnCompleteListener(callbacks) { finished() }
        task.addOnSuccessListener(callbacks) { value -> if(continuation.isActive)continuation.resume(value) }
        task.addOnFailureListener(callbacks) { error -> if(continuation.isActive)continuation.resumeWithException(error) }
        task.addOnCanceledListener(callbacks) { continuation.cancel() }
    }
internal object LocalTextFreshness {
    fun accept(elapsedMs:Long,sameWindow:Boolean,sameScene:Boolean):Boolean =
        sameWindow && elapsedMs in 0..30_000 && (elapsedMs<=5_000 || sameScene)
}
