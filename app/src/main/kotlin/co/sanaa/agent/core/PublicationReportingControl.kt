package co.sanaa.agent.core

import android.content.Context
import org.json.JSONObject

/** Missing preference stays enabled for continuity with the already-reporting build288. Reads never persist defaults. */
class PublicationReportingControl(private val context:Context) {
    fun enabled():Boolean {
        // Read the committed flag without a preference cache or directory creation.
        // The diagnostic receiver runs separately, so ordinary SharedPreferences caching is unsafe.
        val file=java.io.File(context.applicationInfo.dataDir,"shared_prefs/publication_reporting_control.xml")
        val source=if(file.isFile)file else java.io.File(file.path+".bak").takeIf {it.isFile} ?: return true
        return runCatching {
            check(source.length() in 1..8192)
            source.inputStream().use { input ->
                val parser=android.util.Xml.newPullParser();parser.setInput(input,"UTF-8")
                var value=true
                while(parser.eventType!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if(parser.eventType==org.xmlpull.v1.XmlPullParser.START_TAG && parser.name=="boolean" &&
                        parser.getAttributeValue(null,"name")=="publication_reporting_enabled")
                        value=parser.getAttributeValue(null,"value")=="true"
                    parser.next()
                }
                value
            }
        }.getOrDefault(false)
    }
    fun setEnabled(value:Boolean) { check(context.getSharedPreferences("publication_reporting_control",Context.MODE_PRIVATE)
        .edit().putBoolean("publication_reporting_enabled",value).commit()) }
    fun <T> ifEnabled(block:()->T):T? = if(enabled())block() else null
    fun holds(payload:JSONObject):Boolean = !enabled() && isReporting(payload)
    fun isReporting(payload:JSONObject):Boolean {
        if(!payload.optBoolean("manager_report"))return false
        if(payload.optBoolean("publication_reporting") || source(payload.optString("report_source")))return true
        val rows=payload.optJSONArray("digest_rows") ?: return false
        val prefs=context.getSharedPreferences("manager_digest",Context.MODE_PRIVATE)
        return (0 until rows.length()).any { index ->
            val saved=prefs.getString(rows.optString(index),null)
            saved?.let { runCatching { source(JSONObject(it).optString("source")) }.getOrDefault(false) } == true
        }
    }
    companion object {
        fun source(value:String)=value=="publication-history-v1" || value.startsWith("publication-age:")
        fun unavailable():Map<String,Any?> = mapOf("available" to false)
    }
}
