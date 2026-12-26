package co.sanaa.agent.core

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Default-off local diagnostic; no screen navigation, action or verification authority. */
class YouTubeFailureCapture(private val context:Context) {
    fun prune(now:Long=System.currentTimeMillis(),maxFiles:Int=20) {
        if(!PublicationReportingControl(context).enabled())return
        val directory=File(context.filesDir,"youtube-verification-failures")
        directory.listFiles().orEmpty().filter {it.name.endsWith(".json") && now>=it.lastModified() && now-it.lastModified()>7L*86_400_000}.forEach {it.delete()}
        directory.listFiles().orEmpty().filter {it.name.endsWith(".json")}.sortedBy {it.lastModified()}.dropLast(maxFiles).forEach {it.delete()}
    }
    fun enabled()=PublicationReportingControl(context).enabled() && context.getSharedPreferences("publication_diagnostics",Context.MODE_PRIVATE).getBoolean("youtube_failure_capture",false)
    fun setEnabled(value:Boolean) { if(!PublicationReportingControl(context).enabled())return;check(context.getSharedPreferences("publication_diagnostics",Context.MODE_PRIVATE).edit().putBoolean("youtube_failure_capture",value).commit()) }
    fun capture(effectKey:String,expectedAccount:String,root:AccessibilityNodeInfo?,now:Long=System.currentTimeMillis()):Boolean {
        if(!PublicationReportingControl(context).enabled() || !enabled() || root==null || root.packageName?.toString()!="com.google.android.youtube")return false
        val nodes=JSONArray();val text=JSONArray();var visited=0;var chars=0
        fun visit(node:AccessibilityNodeInfo,depth:Int) {
            if(++visited>1000 || chars>=48_000 || depth>32 || node.isEditable || node.isPassword)return
            if(node.packageName?.toString()!="com.google.android.youtube")return
            val value=Redactor.redactForExport(listOfNotNull(node.text?.toString(),node.contentDescription?.toString()).joinToString(" ")).take(300)
            chars+=value.length
            nodes.put(JSONObject().put("depth",depth).put("class",node.className?.toString().orEmpty().take(100))
                .put("text",value).put("clickable",node.isClickable).put("visible",node.isVisibleToUser))
            if(value.isNotBlank())text.put(value)
            for(i in 0 until node.childCount) {
                if(visited>=1000 || chars>=48_000)break
                node.getChild(i)?.let { child -> try {visit(child,depth+1)} finally {@Suppress("DEPRECATION") child.recycle()} }
            }
        }
        visit(root,0)
        val directory=File(context.filesDir,"youtube-verification-failures").apply {check(isDirectory || mkdirs())}
        prune(now,19)
        check(directory.listFiles().orEmpty().count {it.name.endsWith(".json")}<20) {"Diagnostic retention is unavailable"}
        val payload=JSONObject().put("effect_key_hash",PublicationEvidenceView.sha(effectKey))
            .put("expected_account",Redactor.redactForExport(expectedAccount)).put("account_verified",false)
            .put("captured_at",now).put("package","com.google.android.youtube").put("evidence_method","diagnostic-only")
            .put("publication_verified",false).put("screen_text",text).put("accessibility_tree",nodes)
            .put("truncated",visited>=1000 || chars>=48_000)
        val atomic=AtomicFile(File(directory,"${PublicationEvidenceView.sha(effectKey)}-$now.json"));val stream=atomic.startWrite()
        try {stream.write(payload.toString().toByteArray(Charsets.UTF_8));atomic.finishWrite(stream)}catch(error:Exception) {atomic.failWrite(stream);throw error}
        return true
    }
}
