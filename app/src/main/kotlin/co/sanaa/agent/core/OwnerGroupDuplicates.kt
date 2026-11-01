package co.sanaa.agent.core

/** Explicit owner statement only; matching names alone never consolidate identities. */
internal object OwnerGroupDuplicates {
    private val syntax=Regex("^Confirm duplicate group entries are the same WhatsApp group: (.+)$")
    fun target(command:String):String?=syntax.matchEntire(command.trim())?.groupValues?.get(1)
        ?.takeIf { it.isNotBlank() && !it.contains('\n') }

    fun confirm(runtime:AgentRuntime,name:String):String {
        val entries=runtime.contacts.listAll().filter { it.isGroup && it.displayName==name }
        require(entries.size==2) { "Exactly two saved groups with that complete name are required" }
        // Keep one existing complete settings record. Never combine conflicting owner rules,
        // intervals or a disabled promotion setting into a broader destination permission.
        val settings=entries.associateWith { runtime.groupSettings.row(it) }
        for(field in listOf("intervalMinutes","purpose","rules","offerKeywords","replyKeywords","listen","reply","promote")) {
            require(settings.values.map {it[field]}.distinct().size==1) {
                "Saved group settings differ; review $field before combining the entries" }
        }
        val canonical=entries.maxWith(compareBy<DirectoryEntry> {
            (settings.getValue(it)["lastAttempt"] as? Number)?.toLong() ?: 0L
        }.thenBy { if(it.source==EntrySource.OWNER_CREATED) 1 else 0 }.thenBy { it.id })
        val duplicate=entries.single { it.id!=canonical.id }
        runtime.contacts.confirmSameGroup(canonical.id,duplicate.id,name)
        runtime.evaluation.record("owner_group_duplicate_confirmed",ContentHashing.hash(canonical.id),org.json.JSONObject()
            .put("duplicate_id_hash",ContentHashing.hash(duplicate.id)).put("historical_rows_retained",true)
            .put("delivery_verified",false).put("send_attempted",false))
        return "Confirmed the two saved entries for $name are one group. Its saved interval and rules are retained; old entries and delivery history remain available. No promotion was sent by this cleanup."
    }
}
