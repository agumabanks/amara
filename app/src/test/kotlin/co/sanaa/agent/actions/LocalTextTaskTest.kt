package co.sanaa.agent.actions
import com.google.android.gms.tasks.TaskCompletionSource
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test
class LocalTextTaskTest {
    private val direct=Executor { it.run() }
    @Test fun aMissingCallbackCannotHoldTheJobPastItsTimeout()=runBlocking {
        val source=TaskCompletionSource<String>();val cleaned=AtomicInteger()
        val result=withTimeoutOrNull(40L) { awaitLocalTextTask(source.task,direct) { cleaned.incrementAndGet() } }
        assertNull(result);assertEquals(0,cleaned.get())
        source.setResult("late result")
        assertEquals(1,cleaned.get())
    }
    @Test fun completedTaskReturnsItsResultAndReleasesResources()=runBlocking {
        val source=TaskCompletionSource<String>();val cleaned=AtomicInteger();source.setResult("ok")
        assertEquals("ok",awaitLocalTextTask(source.task,direct) { cleaned.incrementAndGet() })
        assertEquals(1,cleaned.get())
    }
    @Test fun aLateFailureAfterCancellationAlsoCleansUpOnce()=runBlocking {
        val source=TaskCompletionSource<String>();val cleaned=AtomicInteger()
        assertNull(withTimeoutOrNull(40L) { awaitLocalTextTask(source.task,direct) { cleaned.incrementAndGet() } })
        source.setException(IllegalStateException("late"));assertEquals(1,cleaned.get())
    }
    @Test fun slowReadRequiresTheSameWindowAndUnchangedScene() {
        assertTrue(LocalTextFreshness.accept(12_000,true,true))
        assertFalse(LocalTextFreshness.accept(12_000,true,false))
        assertFalse(LocalTextFreshness.accept(1_000,false,true))
        assertFalse(LocalTextFreshness.accept(30_001,true,true))
    }
}
