package co.sanaa.agent.core

import android.content.ContentProviderClient
import android.content.Context
import android.net.Uri
import android.os.DeadObjectException

/** Terminal may restart independently; its death must not kill Amara's process. */
internal object TerminalProviderAccess {
    fun <R> read(context: Context, uri: Uri, operation: (ContentProviderClient) -> R): R =
        withFreshClient({ context.contentResolver.acquireUnstableContentProviderClient(uri) }, operation)

    /** Only read/identity-refresh operations use this bounded provider-death retry. */
    internal fun <C : AutoCloseable, R> withFreshClient(acquire: () -> C?, operation: (C) -> R): R {
        repeat(2) { attempt ->
            try {
                val client = checkNotNull(acquire()) { "Terminal provider unavailable; open Terminal to restore its session." }
                return client.use(operation)
            } catch (dead: DeadObjectException) {
                if (attempt == 1) throw dead
            }
        }
        error("Terminal provider unavailable")
    }
}
