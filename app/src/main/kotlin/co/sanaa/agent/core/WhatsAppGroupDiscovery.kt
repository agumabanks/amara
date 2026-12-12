package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.actions.WhatsAppReservedGroupTarget
import co.sanaa.agent.actions.WhatsAppTargetMatching
import org.json.JSONArray
import org.json.JSONObject

/** Group-only discovery staging. Finding a group never grants permission to read, reply or send. */
internal class WhatsAppGroupDiscovery(context:Context, private val now:()->Long=System::currentTimeMillis) {
    private val prefs=context.getSharedPreferences("whatsapp_group_discovery",Context.MODE_PRIVATE)
    private fun valid(name:String)=name.length in 1..200 && name.none(Char::isISOControl) &&
        !WhatsAppReservedGroupTarget.matches(name) && !WhatsAppTargetMatching.isTruncated(name) &&
        Redactor.redactCredentialShapes(name)==name
    private fun matches(entries:List<DirectoryEntry>,name:String)=entries.filter { entry ->
        entry.isGroup && (entry.aliases+entry.displayName).any { WhatsAppTargetMatching.matches(it,name) }
    }
    @Synchronized fun record(names:List<String>, duplicates:Set<String>, complete:Boolean, knownNames:List<String> = emptyList()) {
        val rows=names.map(String::trim).filter(::valid).distinct().take(500)
        val known=knownNames.map(String::trim).filter(::valid).distinct()
            .filterNot { name -> rows.any { WhatsAppTargetMatching.matches(it,name) } }.take(500-rows.size)
        check(prefs.edit().putString("names",JSONArray(rows).toString())
            .putString("known_names",JSONArray(known).toString())
            .putString("duplicates",JSONArray(duplicates.filter(::valid)).toString())
            .putLong("at",now()).putBoolean("complete",complete && names.size<=500 && known.isEmpty()).commit())
    }
    private fun names(key:String)=JSONArray(prefs.getString(key,"[]")!!).let { values ->
        (0 until values.length()).map { values.getString(it) }
    }
    private fun fresh():Boolean = prefs.getLong("at",0).let { it>0 && now()-it in 0..15*60_000L }
    @Synchronized fun snapshot(directory:ContactDirectory):Map<String,Any> {
        val duplicates=names("duplicates")
        val saved=directory.listAll()
        val observed=names("names")
        val rows=(observed+names("known_names")).distinct().map { name ->
            val entries=matches(saved,name)
            val entry=entries.singleOrNull()
            val state=when {
                name !in observed && (entry==null || entry.revocationEvidence==REMOVED) -> "review"
                duplicates.any { WhatsAppTargetMatching.matches(it,name) } || entries.size>1 ||
                    entry?.ambiguity?.let { it!=Ambiguity.UNIQUE }==true -> "review"
                entry?.revocationEvidence==REMOVED -> "removed"
                entry?.revocationEvidence!=null -> "revoked"
                entry!=null && !WhatsAppTargetMatching.matches(entry.displayName,name) -> "review"
                entry!=null -> "managed"
                else -> "new"
            }
            mapOf("name" to name,"state" to state,"id" to entry?.id.orEmpty(),"observedGroup" to (name in observed))
        }
        return mapOf("groups" to rows,"at" to prefs.getLong("at",0),"fresh" to fresh(),
            "complete" to prefs.getBoolean("complete",false))
    }
    @Synchronized fun add(directory:ContactDirectory,raw:String,observed:Boolean):DirectoryEntry {
        val name=raw.trim()
        require(valid(name)) {"Enter the complete WhatsApp group name."}
        if(observed) {
            check(fresh() && name in names("names")) {"Discover groups again before adding this result."}
        }
        check(names("duplicates").none { WhatsAppTargetMatching.matches(it,name) }) {"Two groups share this name. Review the exact destination in WhatsApp."}
        val entries=matches(directory.listAll(),name)
        check(entries.size<=1 && entries.none { it.ambiguity!=Ambiguity.UNIQUE }) {"This name matches multiple saved groups. Review the entries first."}
        val existing=entries.singleOrNull()
        if(existing!=null) {
            check(WhatsAppTargetMatching.matches(existing.displayName,name)) {"This group is saved under a different name. Review it in Groups."}
            check(existing.revocationEvidence==null || existing.revocationEvidence==REMOVED) {"This group has revoked access. Review its permissions first."}
            if(existing.revocationEvidence==REMOVED) {
                // Explicitly restoring the list entry restores no permissions.
                check(directory.authorizeLevel(existing.id,ContactPermission.NONE))
            }
            return requireNotNull(directory.byId(existing.id))
        }
        return directory.upsert(DirectoryEntry("",name,null,emptySet(),true,
            if(observed)EntrySource.WHATSAPP else EntrySource.OWNER_CREATED,
            if(observed)now() else null,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            ContactDirectoryStore.operationsForLevel(ContactPermission.NONE),
            if(observed)"Complete group name observed on WhatsApp group profile icon" else "Owner supplied group name; WhatsApp identity not yet checked",null))
    }
    companion object { const val REMOVED="Owner removed from WhatsApp groups" }
}
