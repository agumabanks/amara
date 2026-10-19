package co.sanaa.agent.modules

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.work.WorkKind
import org.json.JSONObject
import java.time.*

/** Due work is demand; only a canonical VERIFIED business receipt is progress.
 * Persistent per-channel/shop clocks survive restart. Health checks and manager
 * messages never count as business output, and output never implies income. */
class BusinessProgressMonitor(context: Context) {
    private val prefs = context.getSharedPreferences("business_progress", Context.MODE_PRIVATE)
    private val workRefs = context.getSharedPreferences("business_progress_work_refs", Context.MODE_PRIVATE)
    data class Policy(val enabled: Boolean, val alwaysOn: Boolean, val quietStart: String, val quietEnd: String, val pauseFrom: Long = 0L, val pauseUntil: Long = 0L)
    private fun label(kind: WorkKind, payload: JSONObject): String? = when {
        payload.optBoolean("manager_report") || payload.optBoolean("prepare_only") || payload.optBoolean("detect_account_only") -> null
        kind == WorkKind.TIKTOK_POST_PUBLISH -> "TikTok posts"
        kind == WorkKind.TIKTOK_STORY_PUBLISH -> "TikTok Stories"
        kind == WorkKind.YOUTUBE_SHORT_PUBLISH -> "YouTube Shorts"
        kind == WorkKind.INSTAGRAM_PUBLISH -> "Instagram publications"
        kind == WorkKind.WA_BROADCAST && payload.optBoolean("status_media") -> "WhatsApp Status"
        kind == WorkKind.WA_BROADCAST -> "WhatsApp group promotions"
        kind == WorkKind.WA_REPLY_INBOUND -> "WhatsApp customer replies"
        kind == WorkKind.WA_FOLLOWUP || kind == WorkKind.WA_MEETING_REMINDER -> "WhatsApp follow-ups"
        else -> null
    }
    private fun account(kind:WorkKind,payload:JSONObject):String = when(kind) {
        WorkKind.INSTAGRAM_PUBLISH -> payload.optString("instagram_account")
        WorkKind.YOUTUBE_SHORT_PUBLISH -> payload.optString("youtube_channel")
        else -> payload.optString("posting_account",payload.optString("youtube_channel",payload.optString("instagram_account")))
    }
    private fun shop(kind:WorkKind,payload:JSONObject):String = when(kind) {
        WorkKind.INSTAGRAM_PUBLISH, WorkKind.YOUTUBE_SHORT_PUBLISH -> payload.optString("shop_scope")
        else -> payload.optString("posting_shop",payload.optString("shop_scope"))
    }
    private fun destination(kind:WorkKind,payload:JSONObject):String = payload.optString("group_target").ifBlank { account(kind,payload) }
    private fun scope(kind: WorkKind, payload: JSONObject): String? = label(kind, payload)?.let {
        ContentHashing.hash(it + "|" + shop(kind,payload) + "|" +
            account(kind,payload) + "|" + payload.optString("group_id", payload.optString("group_target")))
    }
    /** Rebind only the exact copied-source key; retain its history and elapsed demand. */
    private fun inheritedRow(kind:WorkKind,payload:JSONObject,key:String):JSONObject? {
        if(kind !in setOf(WorkKind.INSTAGRAM_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH))return null
        val old=ContentHashing.hash(label(kind,payload)+"|"+
            payload.optString("posting_shop",payload.optString("shop_scope"))+"|"+
            payload.optString("posting_account",payload.optString("youtube_channel",payload.optString("instagram_account")))+"|"+
            payload.optString("group_id",payload.optString("group_target")))
        if(old==key)return null
        return read(old)?.takeIf { it.optString("kind")==kind.name &&
            it.optString("shopScope")==shop(kind,payload) }?.let {
            JSONObject(it.toString()).apply {
                // Source-platform identity cannot certify a result on another
                // destination. Keep unresolved demand but no inherited success.
                if(!it.optString("account").removePrefix("@").equals(account(kind,payload).removePrefix("@"),true))
                    put("lastVerifiedAt",0L)
            }
        }
    }
    @Synchronized fun demand(kind: WorkKind, payload: JSONObject, now: Long = System.currentTimeMillis(), workKey: String = "") {
        val key = scope(kind, payload) ?: return
        if (workKey.isNotBlank()) {
            val ref=ContentHashing.hash(workKey)
            if (!workRefs.contains(ref)) check(workRefs.edit().putString(ref,
                JSONObject().put("scope",key).put("at",now).toString()).commit())
            val excess=workRefs.all.entries.sortedByDescending {
                runCatching { JSONObject(it.value.toString()).optLong("at") }.getOrDefault(0L)
            }.drop(512)
            if (excess.isNotEmpty()) workRefs.edit().apply { excess.forEach { remove(it.key) } }.commit()
        }
        val row = read(key) ?: inheritedRow(kind,payload,key) ?: JSONObject().put("label", label(kind, payload)).put("kind", kind.name)
            .put("lastVerifiedAt", 0L).put("elapsedMs", 0L).put("lastObservedAt", now)
        if (row.optLong("demandAt") == 0L) row.put("demandAt", now).put("elapsedMs", 0L).put("lastObservedAt", now)
        row.put("shopScope", shop(kind,payload))
            .put("account", account(kind,payload))
        row.put("destination",co.sanaa.agent.core.Redactor.redact(destination(kind,payload)).take(80))
        save(key, row)
    }
    @Synchronized fun verified(kind: WorkKind, payload: JSONObject, now: Long = System.currentTimeMillis(), workKey: String = "") {
        val key = scope(kind, payload) ?: return
        if (workKey.isNotBlank()) {
            val ref=ContentHashing.hash(workKey)
            val original=runCatching { JSONObject(workRefs.getString(ref,"{}")!!).optString("scope") }.getOrDefault("")
            if (original.isNotBlank() && original != key) read(original)?.let { previous ->
                // Binding can add the verified shop/account after admission. Settle
                // this exact work's provisional demand without attributing output to another tenant.
                previous.put("demandAt",0L).put("elapsedMs",0L).put("lastObservedAt",now)
                save(original,previous)
            }
            workRefs.edit().remove(ref).commit()
        }
        val row = read(key) ?: JSONObject().put("label", label(kind, payload)).put("kind", kind.name)
        row.put("shopScope",shop(kind,payload))
            .put("account",account(kind,payload))
        row.put("lastVerifiedAt", now).put("demandAt", 0L).put("elapsedMs", 0L).put("lastObservedAt", now)
        save(key, row)
    }
    /** Calling repeatedly cannot reset a failed task's clock. Disabled time is
     * excluded once observed; scheduled quiet time is excluded even across process death. */
    @Synchronized fun snapshot(now: Long, policy: (WorkKind, String, String, String) -> Policy): List<Map<String, Any>> =
        prefs.all.keys.sorted().mapNotNull { key ->
            val row = read(key) ?: return@mapNotNull null
            val kind = runCatching { WorkKind.valueOf(row.getString("kind")) }.getOrNull() ?: return@mapNotNull null
            val p = policy(kind, row.optString("label"), row.optString("shopScope"), row.optString("account"))
            val last = row.optLong("lastObservedAt", now)
            val backwards = last > now
            var elapsed = row.optLong("elapsedMs")
            if (row.optLong("demandAt") > 0 && p.enabled && row.optBoolean("enabled", true) && !backwards)
                elapsed += eligibleMillis(last, now, p) -
                    if (p.pauseFrom > 0 && p.pauseUntil >= p.pauseFrom) eligibleMillis(maxOf(last, p.pauseFrom), minOf(now, p.pauseUntil), p) else 0L
            val quiet = !p.alwaysOn && inQuiet(LocalTime.now(Clock.fixed(Instant.ofEpochMilli(now), ZoneId.systemDefault())), p)
            val status = when {
                !p.enabled -> "DISABLED"
                row.optLong("demandAt") == 0L -> "WAITING_FOR_DUE_WORK"
                quiet -> "QUIET_HOURS"
                backwards -> "CLOCK_CHANGED"
                elapsed >= ESCALATE_MS -> "NEEDS_OWNER"
                elapsed >= STALLED_MS -> "STALLED"
                else -> "WORK_DUE"
            }
            row.put("elapsedMs", elapsed).put("lastObservedAt", now).put("enabled", p.enabled)
            save(key, row)
            mapOf("scope" to key, "destination" to row.optString("destination"), "channel" to row.optString("label"), "status" to status,
                "lastVerifiedAt" to row.optLong("lastVerifiedAt"), "expectedWorkSince" to row.optLong("demandAt"),
                "eligibleMinutesWithoutResult" to elapsed / 60_000L,
                "incomeStatus" to "Not inferred from activity")
        }
    /** Remove orphan demand clocks when all actual work has settled or been filed.
     * This is scheduling reconciliation, never a successful business receipt. */
    @Synchronized fun reconcileWorkDemand(queue: co.sanaa.agent.core.work.WorkQueue, now: Long) {
        val active=queue.withMediaCleanupReferences { rows -> rows.filter { it.status in setOf("PENDING","IN_FLIGHT","NEEDS_REVIEW") } }
        val scopes=active.mapNotNull { row ->
            runCatching { scope(WorkKind.valueOf(row.kind),JSONObject(row.payload)) }.getOrNull()
        }.toMutableSet()
        active.forEach { row ->
            val original=runCatching { JSONObject(workRefs.getString(ContentHashing.hash(row.key),"{}")!!).optString("scope") }.getOrDefault("")
            if(original.isNotBlank()) scopes.add(original)
        }
        for(key in prefs.all.keys) if(key !in scopes) read(key)?.takeIf { it.optLong("demandAt")>0 }?.let { row ->
            row.put("demandAt",0L).put("elapsedMs",0L).put("lastObservedAt",now)
                .put("demandFiledAt",now).put("demandDisposition","No queued obligation remains; consult task and customer recovery history. No result claimed.")
            save(key,row)
        }
    }

    private fun read(key: String): JSONObject? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }
    private fun save(key: String, row: JSONObject) { check(prefs.edit().putString(key, row.toString()).commit()) }
    companion object {
        /** Matches queue admission: WhatsApp always-on applies to inbound replies;
         * group promotions and follow-ups retain their planned quiet hours. */
        fun channelAlwaysOn(kind: WorkKind, tikTok: Boolean, whatsApp: Boolean): Boolean = when (kind) {
            WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_STORY_PUBLISH, WorkKind.TIKTOK_COMMENT_REPLY -> tikTok
            WorkKind.YOUTUBE_SHORT_PUBLISH -> true
            WorkKind.WA_REPLY_INBOUND -> whatsApp
            else -> false
        }
        fun verifiedBusinessReceipt(status: String, capability: String): Boolean = status == "VERIFIED" && capability in setOf(
            co.sanaa.agent.core.CapabilityIds.POST_TIKTOK, co.sanaa.agent.core.CapabilityIds.POST_TIKTOK_STORY,
            co.sanaa.agent.core.CapabilityIds.POST_YOUTUBE_SHORT, co.sanaa.agent.core.CapabilityIds.POST_INSTAGRAM, co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP,
            co.sanaa.agent.core.CapabilityIds.FOLLOW_UP_WHATSAPP, co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_STATUS)
        const val STALLED_MS = 2 * 60 * 60_000L
        const val ESCALATE_MS = 3 * 60 * 60_000L
        private fun quietTimes(p: Policy) = Pair(
            runCatching { LocalTime.parse(p.quietStart) }.getOrDefault(LocalTime.of(22, 0)),
            runCatching { LocalTime.parse(p.quietEnd) }.getOrDefault(LocalTime.of(6, 30)))
        private fun inQuiet(time: LocalTime, p: Policy): Boolean {
            val (start, end) = quietTimes(p)
            return if (start <= end) time >= start && time < end else time >= start || time < end
        }
        fun eligibleMillis(from: Long, to: Long, p: Policy): Long {
            if (!p.enabled || to <= from) return 0L
            if (p.alwaysOn) return to - from
            val zone = ZoneId.systemDefault()
            val (start, end) = quietTimes(p)
            if (start == end) return to - from
            // Thirty-two days is already far beyond escalation. Bound old/corrupt
            // clocks instead of walking years of dates on a health thread.
            val begin = maxOf(from, to - 32L * 24 * 60 * 60_000L)
            var eligible = to - begin
            var day = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate().minusDays(1)
            val finalDay = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
            while (!day.isAfter(finalDay)) {
                val a = day.atTime(start).atZone(zone).toInstant().toEpochMilli()
                val b = (if (start > end) day.plusDays(1) else day).atTime(end).atZone(zone).toInstant().toEpochMilli()
                eligible -= (minOf(to, b) - maxOf(begin, a)).coerceAtLeast(0L)
                day = day.plusDays(1)
            }
            return eligible.coerceAtLeast(0L)
        }
    }
}
