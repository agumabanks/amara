package co.sanaa.agent.api

/** Process-local scheduling only. Secret values and per-key state never leave memory. */
internal class GroqCredentialPool(private val clock: () -> Long = System::currentTimeMillis) {
    private val coolingUntil = mutableMapOf<String, Long>()
    private val rejected = mutableSetOf<String>()
    private var next = 0

    @Synchronized fun ordered(configured: List<String>): List<String> {
        val keys = configured.distinct()
        coolingUntil.keys.retainAll(keys.toSet())
        rejected.retainAll(keys.toSet())
        if (keys.isEmpty()) return emptyList()
        val start = next % keys.size
        next = (start + 1) % keys.size
        val now = clock()
        return (keys.drop(start) + keys.take(start)).filter { key ->
            key !in rejected && (coolingUntil[key] ?: 0L) <= now
        }
    }

    /** Null means at least one credential can be tried now. */
    @Synchronized fun waitMillis(configured: List<String>): Long? {
        val keys = configured.distinct()
        if (keys.isEmpty()) return null
        val now = clock()
        if (keys.any { it !in rejected && (coolingUntil[it] ?: 0L) <= now }) return null
        return keys.filterNot { it in rejected }.mapNotNull { coolingUntil[it] }
            .minOrNull()?.let { (it - now).coerceAtLeast(1L) }
    }

    @Synchronized fun allRejected(configured: List<String>): Boolean =
        configured.isNotEmpty() && configured.all { it in rejected }

    @Synchronized fun rateLimited(key: String, retryAfterMs: Long?) {
        val wait = (retryAfterMs ?: DEFAULT_COOLDOWN_MS).coerceIn(DEFAULT_COOLDOWN_MS, MAX_COOLDOWN_MS)
        val now = clock()
        coolingUntil[key] = if (now > Long.MAX_VALUE - wait) Long.MAX_VALUE else now + wait
    }

    @Synchronized fun unauthorized(key: String) { rejected.add(key) }

    @Synchronized fun succeeded(key: String) {
        coolingUntil.remove(key)
        rejected.remove(key)
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 60_000L
        const val MAX_COOLDOWN_MS = 3_600_000L
    }
}
