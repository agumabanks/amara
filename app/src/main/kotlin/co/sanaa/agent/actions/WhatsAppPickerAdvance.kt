package co.sanaa.agent.actions

/** Selection can settle slowly on low-memory phones. Wait for the next control,
 * but stop after the first accepted external Send: never tap a second time. */
internal object WhatsAppPickerAdvance {
    enum class Result { DISPATCHED, PREVIEW, NOT_READY }
    suspend fun await(permitted: () -> Boolean, send: () -> Boolean, next: () -> Boolean, settle: suspend () -> Unit): Result {
        repeat(24) {
            if(!permitted()) return Result.NOT_READY
            if(send()) return Result.DISPATCHED
            if(next()) return Result.PREVIEW
            settle()
        }
        return Result.NOT_READY
    }
}
