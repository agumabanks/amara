package co.sanaa.agent.core.owner

import android.app.Activity
import android.os.Bundle
import android.graphics.BitmapFactory
import android.view.WindowManager
import android.widget.*
import co.sanaa.agent.core.shorts.YouTubePolicyStore
import java.io.File
import kotlinx.coroutines.*

/** Local owner display only. No notice controls, network sharing, clipboard or hold-release action. */
class PolicyEvidenceActivity:Activity() {
    private var admitted=false
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        title="Amara policy evidence — owner only"
        if(state!=null || intent.getStringExtra("ticket").isNullOrBlank()) { finish();return }
        setContentView(TextView(this).apply { text="Amara policy evidence — owner only\nOpening private evidence…";textSize=18f })
        scope.launch {
            val evidence=withContext(Dispatchers.IO) { runCatching { YouTubePolicyStore(this@PolicyEvidenceActivity).evidence() }.getOrNull() }
            if(evidence==null || !OwnerEvidenceAccess.consume(intent.getStringExtra("ticket"),evidence.fingerprint)) { finish();return@launch }
            admitted=true
            display(evidence)
        }
    }
    private fun display(evidence:YouTubePolicyStore.Evidence) {
        val content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(24,24,24,24) }
        fun text(value:String) { content.addView(TextView(this).apply { this.text=value;textSize=18f;setPadding(0,12,0,12);setTextIsSelectable(false) }) }
        text(title.toString())
        text("YouTube remains held. This screen cannot appeal, start training, dismiss a notice, release jobs or retry content.")
        text(if(evidence.detectedAt>0) "Captured: ${java.util.Date(evidence.detectedAt)}" else "No captured policy notice is available. Policy state remains unknown.")
        text(evidence.text ?: if(evidence.evidenceUnavailable) "Exact notice text could not be decrypted. Evidence is UNCERTAIN." else "No exact notice text was captured.")
        val screenshot=safeScreenshot(filesDir,evidence.screenshot)
        val bitmap=screenshot?.let { file ->
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeFile(file.path,bounds)
            if(bounds.outWidth !in 1..10000 || bounds.outHeight !in 1..10000)null else {
                val opts=BitmapFactory.Options();while(maxOf(bounds.outWidth,bounds.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1800)
                    opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
                BitmapFactory.decodeFile(file.path,opts)
            }
        }
        if(bitmap!=null)content.addView(ImageView(this).apply { setImageBitmap(bitmap);adjustViewBounds=true;contentDescription="Captured YouTube policy screen" })
        else text("Screenshot unavailable or unsafe to open. ${evidence.screenshotFailure ?: "Capture could not be verified."}")
        content.addView(Button(this).apply { text="Close evidence viewer";setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(content) })
    }
    // Leaving the protected screen ends viewing; recreation never silently authenticates again.
    override fun onPause() { super.onPause();finish() }
    override fun onDestroy() { scope.cancel();if(admitted)OwnerEvidenceAccess.close();super.onDestroy() }
    companion object {
        internal fun safeScreenshot(filesDir:File,path:String?):File?=runCatching {
            if(path.isNullOrBlank())return null
            val root=File(filesDir.canonicalFile,"evidence/screenshots")
            if(root.canonicalFile!=root)return null
            val supplied=File(path).absoluteFile
            val relative=supplied.relativeTo(filesDir.absoluteFile)
            if(relative.parent!="evidence/screenshots")return null
            val actual=supplied.canonicalFile
            actual.takeIf { File(filesDir.canonicalFile,relative.path)==actual && actual.parentFile==root && actual.isFile && actual.length() in 1..20_000_000 }
        }.getOrNull()
    }
}
