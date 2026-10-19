package co.sanaa.agent.actions

import android.graphics.BitmapFactory
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.withTimeoutOrNull

/** One process-owned recognizer avoids repeated model warm-up. At most one native
 * task owns a bitmap; its completion callback releases it even after cancellation. */
private object LocalTextEngine {
    val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val busy=AtomicBoolean(false)
    val callbacks=Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable,"amara-local-text").apply { isDaemon=true }
    }
}

internal class LocalScreenText(private val actions: AccessibilityActions) {
    data class Line(val text: String, val bounds: Rect)
    private var lastCaptureAt=0L
    suspend fun read(expectedPackage: String): List<Line> {
        val wait=400L-(android.os.SystemClock.elapsedRealtime()-lastCaptureAt)
        if(wait>0) kotlinx.coroutines.delay(wait)
        val before=actions.snapshot()
        if(before.packageName!=expectedPackage)return emptyList()
        if(co.sanaa.agent.core.ProtectedScreenClassifier.classify(before.visibleText)!=null)return emptyList()
        val window=actions.foregroundRoot()?.windowId ?: return emptyList()
        if(!LocalTextEngine.busy.compareAndSet(false,true)) {
            actions.localTextDiagnostic("reader_busy");return emptyList()
        }
        lastCaptureAt=android.os.SystemClock.elapsedRealtime()
        val file=try { actions.captureScreenshot("local_text").path?.let(::File) }
            catch(error:Exception) { LocalTextEngine.busy.set(false);throw error }
        if(file==null) {LocalTextEngine.busy.set(false);actions.localTextDiagnostic("capture_unavailable");return emptyList()}
        val bitmap=BitmapFactory.decodeFile(file.absolutePath);file.delete()
        if(bitmap==null) {LocalTextEngine.busy.set(false);actions.localTextDiagnostic("bitmap_unreadable");return emptyList()}
        val task=try { LocalTextEngine.recognizer.process(InputImage.fromBitmap(bitmap,0)) }
            catch(error:Exception) { bitmap.recycle();LocalTextEngine.busy.set(false);throw error }
        // Cancellation never recycles a bitmap still in use by ML Kit. Its task
        // retains ownership and cleans up on completion without Android UI callbacks.
        val result=withTimeoutOrNull(20_000L) {
            awaitLocalTextTask(task,LocalTextEngine.callbacks) {
                bitmap.recycle();LocalTextEngine.busy.set(false)
            }
        }
        if(result==null) {actions.localTextDiagnostic("recognition_timeout",20_000);return emptyList()}
        val after=actions.snapshot()
        val elapsed=android.os.SystemClock.elapsedRealtime()-lastCaptureAt
        val sameWindow=actions.foregroundRoot()?.windowId==window && after.packageName==expectedPackage
        val fresh=LocalTextFreshness.accept(elapsed,sameWindow,before.signature==after.signature)
        val lines=if(fresh)result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { Line(line.text,Rect(it)) }
        } else emptyList()
        actions.localTextDiagnostic(if(fresh) "ready" else "scene_changed_or_stale",elapsed,sameWindow,lines.size)
        return lines
    }
    suspend fun tap(expectedPackage: String,label:String):Boolean {
        val a=read(expectedPackage).singleOrNull { it.text.equals(label,true) } ?: return false
        val b=read(expectedPackage).singleOrNull { it.text.equals(label,true) } ?: return false
        if(kotlin.math.abs(a.bounds.centerX()-b.bounds.centerX())>8 || kotlin.math.abs(a.bounds.centerY()-b.bounds.centerY())>8)return false
        return actions.snapshot().packageName==expectedPackage && actions.tapByPosition(b.bounds.centerX(),b.bounds.centerY())
    }
}
