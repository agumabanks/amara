package co.sanaa.agent.actions

import android.graphics.BitmapFactory
import android.os.Looper
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** Reads only downloaded catalogue pixels on the device; no model upload. */
internal object LocalStampPhotoText {
    fun matches(bytes: ByteArray, expected: String): Boolean {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Photo wording check must run off the UI thread" }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val task = try { recognizer.process(InputImage.fromBitmap(bitmap, 0)) }
        catch(error: Exception) { recognizer.close();bitmap.recycle();throw error }
        // On timeout the task owns the bitmap until completion; never recycle
        // a buffer while the recognizer is still reading it.
        task.addOnCompleteListener(Executor { it.run() }) { recognizer.close();bitmap.recycle() }
        return try {
            val text = Tasks.await(task, 8, TimeUnit.SECONDS).text
            co.sanaa.agent.modules.StampPhotoWording.matches(expected, text)
        } catch(interrupted: InterruptedException) {
            Thread.currentThread().interrupt();throw interrupted
        } catch(cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch(_: Exception) { false }
    }
}
