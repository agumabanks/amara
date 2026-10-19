package co.sanaa.agent.actions

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import org.json.JSONObject

/** A failed reversible candidate must not occupy every later scheduled opportunity.
 * The cache never authorizes dispatch: bound media is still fully validated. */
class CatalogueMediaAvailability(context: Context) {
    private val prefs=context.getSharedPreferences("catalogue_media_availability",Context.MODE_PRIVATE)
    fun remembered(fingerprint: String, now: Long=System.currentTimeMillis()): Boolean? {
        val row=runCatching { JSONObject(prefs.getString(ContentHashing.hash(fingerprint),null) ?: return null) }.getOrNull() ?: return null
        val at=row.optLong("at");val ttl=if(row.optBoolean("ready")) 5*60_000L else 60*60_000L
        if(at<=0 || now<at || now-at>=ttl) return null
        return row.optBoolean("ready")
    }
    @Synchronized fun record(fingerprint: String, ready: Boolean, now: Long=System.currentTimeMillis()) {
        val key=ContentHashing.hash(fingerprint)
        check(prefs.edit().putString(key,JSONObject().put("ready",ready).put("at",now).toString()).commit())
        val excess=prefs.all.entries.sortedByDescending {
            runCatching { JSONObject(it.value.toString()).optLong("at") }.getOrDefault(0L)
        }.drop(128)
        if(excess.isNotEmpty()) check(prefs.edit().apply { excess.forEach { remove(it.key) } }.commit())
    }
}
