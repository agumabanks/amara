package co.sanaa.agent.actions

import java.text.Normalizer

internal object VerifiedTextEntry {
    enum class Outcome { VERIFIED, FIELD_UNAVAILABLE, FIELD_CHANGED, UNCONFIRMED }

    fun same(left: String, right: String): Boolean =
        Normalizer.normalize(left, Normalizer.Form.NFC) == Normalizer.normalize(right, Normalizer.Form.NFC)

    /** Read a fresh, role-bound field after each edit. A delayed keyboard or owner takeover
     * can invalidate an otherwise successful ACTION_SET_TEXT acknowledgement. */
    suspend fun enter(
        expected: String,
        owned: () -> Boolean,
        read: () -> String?,
        write: () -> Boolean,
        refocusAndWrite: () -> Boolean,
        settle: suspend () -> Unit,
        matches: (String, String) -> Boolean = ::same,
        cycles: Int = 24,
        recoveryAfter: Int = 4,
    ): Outcome {
        if (!owned()) return Outcome.FIELD_UNAVAILABLE
        val original = read() ?: return Outcome.FIELD_UNAVAILABLE
        repeat(cycles.coerceIn(1, 32)) { tick ->
            if (!owned()) return Outcome.FIELD_UNAVAILABLE
            val value = read() ?: return Outcome.FIELD_UNAVAILABLE
            if (matches(value, expected)) return Outcome.VERIFIED
            if (!matches(value, original)) return Outcome.FIELD_CHANGED
            when (tick) {
                0 -> write()
                recoveryAfter.coerceIn(1, 8) -> refocusAndWrite()
            }
            settle()
        }
        if (!owned()) return Outcome.FIELD_UNAVAILABLE
        val last = read() ?: return Outcome.FIELD_UNAVAILABLE
        return when {
            matches(last, expected) -> Outcome.VERIFIED
            matches(last, original) -> Outcome.UNCONFIRMED
            else -> Outcome.FIELD_CHANGED
        }
    }
}
