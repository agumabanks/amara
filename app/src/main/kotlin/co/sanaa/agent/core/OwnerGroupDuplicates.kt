package co.sanaa.agent.core

/** Explicit owner statement only; matching names alone never consolidate identities. */
internal object OwnerGroupDuplicates {
    private val syntax=Regex("^Confirm duplicate group entries are the same WhatsApp group: (.+)$")
    fun target(command:String):String?=syntax.matchEntire(command.trim())?.groupValues?.get(1)
        ?.takeIf { it.isNotBlank() && !it.contains('\n') }

    fun reviewPairs(entries: List<DirectoryEntry>): Map<String, String> {
        val groups = entries.filter { it.isGroup }
        return groups.filter { it.displayName.isNotBlank() }.groupBy { it.displayName }.values
            .filter { pair -> pair.size == 2 && pair.all {
                it.normalizedPhone == null && it.revocationEvidence == null && it.ambiguity != Ambiguity.AMBIGUOUS_NUMBER
            } && groups.count { group ->
                (group.aliases + group.displayName).any { it.equals(pair.first().displayName.trim(), ignoreCase = true) }
            } == 2 }
            .flatMap { (first, second) -> listOf(first.id to second.id, second.id to first.id) }.toMap()
    }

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
        confirmSelected(runtime, canonical.id, duplicate.id, name)
        return "Confirmed the two saved entries for $name are one group. Its saved interval and rules are retained; old entries and delivery history remain available. No promotion was sent by this cleanup."
    }

    fun confirmSelected(runtime: AgentRuntime, keepId: String, duplicateId: String, name: String) {
        require(name.isNotBlank() && reviewPairs(runtime.contacts.listAll())[keepId] == duplicateId) {
            "The saved group entries changed. Refresh the groups and compare them again."
        }
        runtime.contacts.confirmSameGroup(keepId, duplicateId, name)
        runtime.evaluation.record("owner_group_duplicate_confirmed",ContentHashing.hash(keepId),org.json.JSONObject()
            .put("duplicate_id_hash",ContentHashing.hash(duplicateId)).put("historical_rows_retained",true)
            .put("delivery_verified",false).put("send_attempted",false))
    }
}
