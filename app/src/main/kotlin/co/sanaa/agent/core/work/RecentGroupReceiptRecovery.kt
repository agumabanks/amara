package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.BoundTikTokMedia
import co.sanaa.agent.actions.WhatsAppGroupReceipt
import co.sanaa.agent.core.*
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Called only by an already queued read-only inspection. No dispatch or ledger mutation. */
internal class RecentGroupReceiptRecovery(private val context: Context) {
    companion object {
        fun matches(effect: SideEffectTransaction, id: String, target: String, scope: String,
                    payload: JSONObject, digest: String, occurrences: Int): Boolean {
            val caption = payload.optString("message")
            val parts = effect.idempotencyKey.split(':')
            return id.isNotBlank() && target.isNotBlank() && scope.isNotBlank() && caption.isNotBlank() &&
                parts.size == 3 && parts[0] == "wa-group-period" && parts[1].toLongOrNull() != null &&
                parts[2] == ContentHashing.hash("$id:$target") && occurrences == 1 &&
                effect.state == SideEffectState.UNCERTAIN && effect.capability == CapabilityIds.BROADCAST_GROUP_WHATSAPP &&
                effect.target == target && payload.optString("group_id") == id && payload.optString("group_target") == target &&
                payload.optString("shop_scope") == scope && digest.matches(Regex("[0-9a-f]{64}")) &&
                effect.contentHash == ContentHashing.hash("$caption\nphoto-sha256:$digest")
        }
    }

    suspend fun inspect(runtime: AgentRuntime, actions: AccessibilityActions, entry: DirectoryEntry,
                        scope: String, effect: SideEffectTransaction, allowed: () -> Boolean) {
        val key = effect.idempotencyKey
        val id = entry.id
        val target = entry.displayName
        val archive = OwnerBacklogArchive(context)
        val records = runtime.groupReconciliation
        fun eligible() = runtime.groupSettings.row(entry).let { row ->
            row["paused"] == true && row["lastWorkKey"] == key && row["lastDispatchState"] == "UNCERTAIN" &&
                entry.canMonitor && runtime.groupSettings.allows(entry, "listen") && allowed() &&
                !DeviceActivityMonitor.isUserLikelyActive() && runtime.currentShopScope() == scope &&
                !archive.recorded(effect) && records.recordsForEffect(key).isEmpty()
        }
        if (scope.isBlank() || effect.state != SideEffectState.UNCERTAIN ||
            System.currentTimeMillis() - effect.createdAt !in 0L..14_400_000L || !eligible()) return
        val payload = runtime.workQueue.boundPayload(key) ?: return
        val caption = payload.optString("message")
        if (caption.isBlank()) return
        val directory = File(context.filesDir, "whatsapp-bound-media")
        val binding = File(directory, BoundTikTokMedia.sha256(key.toByteArray()) + ".binding")
        if (binding.length() != 64L) return
        val digest = binding.readText(Charsets.US_ASCII)
        val occurrences = runtime.workQueue.readableDatabase.rawQuery(
            "SELECT payload FROM work_items WHERE kind='WA_BROADCAST'", null).use { rows ->
            var matches = 0
            val wanted = ContentHashing.hash(caption)
            while (rows.moveToNext()) {
                val p = JSONObject(rows.getString(0))
                if ((p.optString("group_id") == id || p.optString("group_target") == target) &&
                    ContentHashing.hash(p.optString("message")) == wanted && ++matches > 1) break
            }
            matches
        }
        if (!matches(effect, id, target, scope, payload, digest, occurrences)) return
        val file = File(directory, "$digest.jpg")
        if (!file.isFile || file.length() !in 1L..40L*1024*1024 || BoundTikTokMedia.sha256(file) != digest) return
        if (!eligible() || !actions.openWhatsAppGroup(id, target)) return
        fun read() = actions.foregroundRoot()?.let(actions::tikTokSoundFrame)?.let {
            WhatsAppGroupReceipt.read(it, target, caption, effect.createdAt, effect.updatedAt,
                System.currentTimeMillis(), ZoneId.systemDefault())
        }
        var previous: WhatsAppGroupReceipt.Proof? = null
        repeat(8) { observation ->
            delay(450)
            val proof = read()
            if (observation == 1 && previous == null && proof == null && eligible())
                actions.revealClippedReceipt(target, caption)
            if (observation == 3 && previous == null && proof == null && eligible()) {
                // In busy groups the original ad may already be above the viewport.
                // A search result is a locator only. Re-read all proof on the chat.
                actions.locatePhotoCaptionInChat(target, caption)
            }
            if (proof != null && previous == proof) {
                if (!eligible() || runtime.memory.findSideEffectTransaction(key) != effect ||
                    runtime.workQueue.boundPayload(key)?.optString("message") != caption) return
                val at = System.currentTimeMillis()
                val record = GroupEffectReconciliation.ReconciliationRecord(
                    records.newReconciliationId(key, at), key, key, ContentHashing.hash(id), ContentHashing.hash(scope),
                    "com.whatsapp", ContentHashing.hash(caption), digest, effect.createdAt, at,
                    GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED,
                    GroupEffectReconciliation.EvidenceType.UI_READ_VERIFICATION,
                    ContentHashing.hash("$key:$digest:$proof:$at"), "Exact group photo, full caption, attempt minute and outgoing marker observed twice")
                if (!records.boundDeliveryProof(record, effect, id, scope, caption)) return
                records.append(record)
                runtime.evaluation.record("whatsapp_group_late_receipt", key, JSONObject()
                    .put("outgoing_marker", proof.status).put("dispatch_started", false).put("original_receipt_changed", false))
                return
            }
            previous = proof
        }
    }
}
