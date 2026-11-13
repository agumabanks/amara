package co.sanaa.agent.api

/** Only irreversible credential aliases and cooldown deadlines may be persisted. */
internal class GroqCredentialPool(restored: Map<String, Long> = emptyMap(),
    private val save: (Map<String, Long>) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val coolingUntil = restored.filter { (alias, until) ->
        alias.matches(Regex("[a-f0-9]{64}")) && until > clock() && until - clock() <= MAX_COOLDOWN_MS
    }.toMutableMap()
    private val rejected = mutableSetOf<String>()
    private var next = 0

    /** Moving an existing key between lanes must retain its known provider wait. */
    @Synchronized fun inheritKnownWaits(values:Map<String,Long>) {
        val now=clock();var changed=false
        values.forEach {(id,until)->
            if(id.matches(Regex("[a-f0-9]{64}")) && until>now && until-now<=MAX_COOLDOWN_MS &&
                until>(coolingUntil[id] ?: 0L)) {coolingUntil[id]=until;changed=true}
        }
        if(changed)save(coolingUntil.toMap())
    }

    @Synchronized fun ordered(configured: List<String>): List<String> {
        val keys = configured.distinct()
        if (coolingUntil.keys.retainAll(keys.map(::alias).toSet())) save(coolingUntil.toMap())
        rejected.retainAll(keys.toSet())
        if (keys.isEmpty()) return emptyList()
        val start = next % keys.size
        next = (start + 1) % keys.size
        val now = clock()
        return (keys.drop(start) + keys.take(start)).filter { key ->
            key !in rejected && (coolingUntil[alias(key)] ?: 0L) <= now
        }
    }

    /** Null means at least one credential can be tried now. */
    @Synchronized fun waitMillis(configured: List<String>): Long? {
        val keys = configured.distinct()
        if (keys.isEmpty()) return null
        val now = clock()
        if (keys.any { it !in rejected && (coolingUntil[alias(it)] ?: 0L) <= now }) return null
        return keys.filterNot { it in rejected }.mapNotNull { coolingUntil[alias(it)] }
            .minOrNull()?.let { (it - now).coerceAtLeast(1L) }
    }

    @Synchronized fun allRejected(configured: List<String>): Boolean =
        configured.isNotEmpty() && configured.all { it in rejected }

    data class RateLimitStatus(val configuredKeyCount: Int, val rateLimitedKeyCount: Int, val retryAfterMs: Long) {
        val allRateLimited: Boolean get() = configuredKeyCount > 0 && configuredKeyCount == rateLimitedKeyCount
    }

    /** Observation only: never rotates, prunes, probes, or exports a credential. */
    @Synchronized fun rateLimitStatus(configured: List<String>): RateLimitStatus {
        val keys = configured.distinct()
        val now = clock()
        val waits = keys.filterNot { it in rejected }.mapNotNull { key ->
            coolingUntil[alias(key)]?.takeIf { it > now }?.let { it - now }
        }
        return RateLimitStatus(keys.size, waits.size, waits.minOrNull() ?: 0L)
    }

    @Synchronized fun rateLimited(key: String, retryAfterMs: Long?) {
        val wait = retryAfterMs?.takeIf {it>0}?.coerceIn(1_000L,MAX_COOLDOWN_MS) ?: DEFAULT_COOLDOWN_MS
        val now = clock()
        coolingUntil[alias(key)] = if (now > Long.MAX_VALUE - wait) Long.MAX_VALUE else now + wait
        save(coolingUntil.toMap())
    }

    @Synchronized fun unauthorized(key: String) { rejected.add(key) }

    @Synchronized fun succeeded(key: String) {
        if (coolingUntil.remove(alias(key)) != null) save(coolingUntil.toMap())
        rejected.remove(key)
    }

    companion object {
        private fun alias(key: String): String = ModelGateway.sha256Hex(key)
        const val DEFAULT_COOLDOWN_MS = 60_000L
        const val MAX_COOLDOWN_MS = 3_600_000L
    }
}
