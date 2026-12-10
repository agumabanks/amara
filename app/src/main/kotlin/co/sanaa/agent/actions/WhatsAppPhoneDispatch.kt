package co.sanaa.agent.actions

/** A wa.me launch alone never authorizes typing into the foreground window. */
internal object WhatsAppPhoneDispatch {
    suspend fun send(phone: String, openVerified: suspend (String) -> Boolean,
        dispatch: suspend (String) -> Boolean): Boolean {
        val target = WhatsAppTargetMatching.phone(phone) ?: return false
        if (!openVerified(target)) return false
        return dispatch(target)
    }
}
