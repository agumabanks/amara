package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.TerminalShopIdentity
import java.io.File
import java.security.MessageDigest

/** Device opt-in for Group Status only. The owner approves the exact exclusions
 * file; any change needs a new opt-in. Never migrate receipt/history enrollment. */
internal object GroupStatusEnrollment {
    private val digest = Regex("[0-9a-f]{64}")
    private val scopePattern = Regex("[1-9][0-9]*:[1-9][0-9]*")

    private fun optedIn(context: Context) =
        File(context.noBackupFilesDir, "group-status-follow-shop-v1").exists()

    private fun followsShop(context: Context): Boolean = runCatching {
        val dir = context.noBackupFilesDir
        val marker = File(dir, "group-status-follow-shop-v1")
        if (!marker.isFile) return false
        val approved = marker.readText().trim()
        val exclusions = File(dir, "group-status-exclusions")
        if (!digest.matches(approved) || !exclusions.isFile) return false
        val bytes = exclusions.readBytes()
        if (!bytes.toString(Charsets.UTF_8).lines().filter { it.isNotEmpty() }.all(digest::matches)) return false
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        hash.joinToString("") { "%02x".format(it) } == approved
    }.getOrDefault(false)

    fun enabled(context: Context, scope: String): Boolean {
        if (!scopePattern.matches(scope) || TerminalShopIdentity.observedScopeHint(context) != scope) return false
        return if (optedIn(context)) followsShop(context) else DistributionHistory.enabled(context, scope)
    }

    /** Only the background scheduler resolves the signed identity. UI hints
     * cannot authorize a job. Dispatch independently verifies the same shop. */
    fun resolve(context: Context, verifiedShop: () -> String): String? {
        // The last observation may belong to a different login. Check device
        // enrollment first, then evaluate the approved scope against live proof.
        if (optedIn(context)) {
            if (!followsShop(context)) return null
        } else if (!File(context.noBackupFilesDir, "distribution-v1").isFile) return null
        val current = try {
            verifiedShop()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        return current.takeIf { enabled(context, it) }
    }
}
