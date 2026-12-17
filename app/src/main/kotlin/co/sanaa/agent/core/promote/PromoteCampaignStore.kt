package co.sanaa.agent.core.promote

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/** Durable local campaign and slot ledger. Claims are atomic and idempotent. */
class PromoteCampaignStore(context: Context) :
    SQLiteOpenHelper(context, "amara_promote.db", null, 1), java.io.Closeable {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE campaigns (id TEXT PRIMARY KEY, payload TEXT NOT NULL, status TEXT NOT NULL, updated_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE campaign_slots (campaign_id TEXT NOT NULL, slot_index INTEGER NOT NULL, target_key TEXT NOT NULL, claimed_at INTEGER NOT NULL, outcome TEXT NOT NULL DEFAULT 'CLAIMED', detail TEXT NOT NULL DEFAULT '', PRIMARY KEY(campaign_id,slot_index), FOREIGN KEY(campaign_id) REFERENCES campaigns(id) ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX campaign_slots_outcome ON campaign_slots(campaign_id,outcome)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) db.execSQL("CREATE TABLE IF NOT EXISTS campaign_observations (campaign_id TEXT PRIMARY KEY, observation_id TEXT NOT NULL, shop_scope TEXT NOT NULL, observed_at INTEGER NOT NULL, payload TEXT NOT NULL)")
    }

    private fun <T> transaction(action: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try { val value = action(db); db.setTransactionSuccessful(); return value }
        finally { db.endTransaction() }
    }

    /** Current observations coalesce durably; old campaigns are never scanned or backfilled. */
    private fun observe(db: SQLiteDatabase, campaign: PromoteCampaign, now: Long = System.currentTimeMillis()) {
        if (campaign.shopScope.isBlank()) return
        val progress = PromoteProgress.from(campaign, slots(campaign.id), now)
        val facts = JSONObject().put("campaign_status", campaign.status.name.lowercase())
            .put("starts_at_ms", campaign.startsAtMillis).put("ends_at_ms", campaign.endsAtMillis)
            .put("planned_count", progress.planned).put("verified_count", progress.verified)
            .put("uncertain_count", progress.uncertain).put("failed_count", progress.failed)
            .put("held_count", progress.held).put("missed_count", progress.missed).put("pending_count", progress.pending)
        if(campaign.status==PromoteStatus.ACTIVE && campaign.validationError()==null) {
            val claimed=claimedIndexes(campaign.id)
            PromoteSchedule.slots(campaign).firstOrNull { it.index !in claimed && it.scheduledAtMillis>=now }
                ?.let { facts.put("next_ad_at_ms",it.scheduledAtMillis) }
        }
        db.insertWithOnConflict("campaign_observations", null, ContentValues().apply {
            put("campaign_id", campaign.id); put("observation_id", java.util.UUID.randomUUID().toString())
            put("shop_scope", campaign.shopScope); put("observed_at", now); put("payload", facts.toString())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    data class Observation(val campaignId: String, val id: String, val scope: String, val at: Long, val facts: JSONObject)
    fun hasPendingObservations(): Boolean = readableDatabase.rawQuery("SELECT 1 FROM campaign_observations LIMIT 1",null).use { it.moveToFirst() }
    fun pendingObservations(scope: String? = null): List<Observation> = readableDatabase.rawQuery(
        "SELECT campaign_id,observation_id,shop_scope,observed_at,payload FROM campaign_observations" +
            (if(scope==null) "" else " WHERE shop_scope=?") + " ORDER BY observed_at LIMIT 20",scope?.let { arrayOf(it) },
    ).use { c -> buildList { while(c.moveToNext()) add(Observation(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), JSONObject(c.getString(4)))) } }
    fun acknowledgeObservation(id: String) = writableDatabase.delete("campaign_observations", "observation_id=?", arrayOf(id)) == 1

    /** Explicit current-state sync; does not rewrite a legacy campaign or its historical outcomes. */
    @Synchronized fun queueCurrentProgress(id: String, verifiedScope: String): Boolean = transaction { db ->
        val current=campaign(id) ?: return@transaction false
        if(verifiedScope.isBlank() || (current.shopScope.isNotBlank() && current.shopScope!=verifiedScope)) return@transaction false
        observe(db,current.copy(shopScope=verifiedScope))
        true
    }

    @Synchronized
    fun save(campaign: PromoteCampaign): Boolean {
        require(campaign.status == PromoteStatus.DRAFT) { "Create campaigns as drafts, then activate them through the guarded status action." }
        require(campaign.draftValidationError() == null) { campaign.draftValidationError().orEmpty() }
        return transaction { db ->
            val saved = db.insertWithOnConflict("campaigns", null, ContentValues().apply {
                put("id", campaign.id); put("payload", encode(campaign).toString()); put("status", campaign.status.name); put("updated_at", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_IGNORE) != -1L
            if(saved) observe(db, campaign)
            saved
        }
    }

    @Synchronized fun campaign(id: String): PromoteCampaign? = readableDatabase.rawQuery(
        "SELECT payload FROM campaigns WHERE id=?", arrayOf(id),
    ).use { c -> if(c.moveToFirst()) decode(JSONObject(c.getString(0))) else null }
    /** Skip completed history, remote identity refresh and contact scans on idle cycles.
     * Paused campaigns still need expiry even when there are no active campaigns. */
    @Synchronized internal fun activeFor(destination: PromoteDestination, now: Long): List<PromoteCampaign> {
        val open = readableDatabase.rawQuery(
            "SELECT payload FROM campaigns WHERE status IN ('ACTIVE','PAUSED') ORDER BY updated_at DESC", null
        ).use { c -> buildList { while(c.moveToNext()) add(decode(JSONObject(c.getString(0)))) } }
        if (open.any { it.endsAtMillis <= now }) settleExpired(now)
        return open.filter { it.status == PromoteStatus.ACTIVE && it.startsAtMillis <= now &&
            now < it.endsAtMillis && it.targets.any { target -> target.destination == destination } }
    }

    @Synchronized fun campaigns(): List<PromoteCampaign> = readableDatabase.rawQuery(
        "SELECT payload FROM campaigns ORDER BY updated_at DESC", null,
    ).use { c -> buildList { while(c.moveToNext()) add(decode(JSONObject(c.getString(0)))) } }

    @Synchronized
    fun setStatus(id: String, status: PromoteStatus, activationAt: Long? = null, initialTargets: List<PromoteTarget>? = null): Boolean = transaction { db ->
        val stored = campaign(id) ?: return@transaction false
        val campaign = if (initialTargets == null) stored else {
            if (stored.uploadedOffer == null || stored.status != PromoteStatus.DRAFT ||
                status != PromoteStatus.ACTIVE || initialTargets.isEmpty()) return@transaction false
            stored.copy(targets=initialTargets,targetAdCount=initialTargets.size)
        }
        val allowed = when(campaign.status) {
            PromoteStatus.DRAFT -> status in setOf(PromoteStatus.ACTIVE, PromoteStatus.CANCELLED)
            PromoteStatus.ACTIVE -> status in setOf(PromoteStatus.PAUSED, PromoteStatus.COMPLETED, PromoteStatus.CANCELLED)
            PromoteStatus.PAUSED -> status in setOf(PromoteStatus.ACTIVE, PromoteStatus.CANCELLED)
            PromoteStatus.COMPLETED, PromoteStatus.CANCELLED -> false
        }
        if(!allowed) return@transaction false
        val now = System.currentTimeMillis()
        val next = campaign.copy(status=status, startsAtMillis=if(campaign.status==PromoteStatus.DRAFT &&
            campaign.startOnActivation && status==PromoteStatus.ACTIVE) maxOf(now, activationAt ?: now) else campaign.startsAtMillis)
        if(status==PromoteStatus.ACTIVE) {
            require(next.validationError()==null) { next.validationError().orEmpty() }
            if(next.endsAtMillis<=now) return@transaction false
        }
        val changed=db.update("campaigns",ContentValues().apply {
            put("status",next.status.name);put("payload",encode(next).toString());put("updated_at",now)
        },"id=? AND status=?",arrayOf(id,campaign.status.name))==1
        if(changed) {
            if(status==PromoteStatus.CANCELLED) fillUnclaimed(db,next,SlotOutcome.HELD,now,"Stopped by the owner before dispatch")
            observe(db,next,now)
        }
        changed
    }

    @Synchronized fun claim(slot: PromoteSlot, nowMillis: Long = System.currentTimeMillis()): Boolean = transaction { db ->
        val current=campaign(slot.campaignId) ?: return@transaction false
        if(current.status!=PromoteStatus.ACTIVE || slot !in PromoteSchedule.dueSlots(current,nowMillis,claimedIndexes(current.id))) return@transaction false
        val inserted=db.insertWithOnConflict("campaign_slots",null,ContentValues().apply {
            put("campaign_id",slot.campaignId);put("slot_index",slot.index)
            put("target_key","${slot.target.destination.name}:${slot.target.targetId}:${slot.target.deviceId}")
            put("claimed_at",nowMillis);put("outcome","CLAIMED")
        },SQLiteDatabase.CONFLICT_IGNORE)!=-1L
        if(inserted) observe(db,current,nowMillis)
        inserted
    }
    @Synchronized fun claimedIndexes(campaignId: String): Set<Int> = readableDatabase.rawQuery(
        "SELECT slot_index FROM campaign_slots WHERE campaign_id=?",arrayOf(campaignId),
    ).use { c -> buildSet { while(c.moveToNext()) add(c.getInt(0)) } }

    @Synchronized fun recordOutcome(campaignId: String, slotIndex: Int, outcome: SlotOutcome, detail: String = ""): Boolean {
        require(detail.length<=500) { "Slot detail is too long." }
        return transaction { db ->
            val changed=db.update("campaign_slots",ContentValues().apply { put("outcome",outcome.name);put("detail",detail) },
                "campaign_id=? AND slot_index=? AND (outcome != 'VERIFIED' OR ? = 'VERIFIED') AND (outcome != 'UNCERTAIN' OR ? IN ('VERIFIED','UNCERTAIN'))",
                arrayOf(campaignId,slotIndex.toString(),outcome.name,outcome.name))==1
            if(changed) campaign(campaignId)?.let { observe(db,it) }
            changed
        }
    }
    fun slots(campaignId: String): List<PromoteSlotReceipt> = readableDatabase.rawQuery(
        "SELECT slot_index,target_key,claimed_at,outcome,detail FROM campaign_slots WHERE campaign_id=? ORDER BY slot_index",arrayOf(campaignId),
    ).use { c -> buildList { while(c.moveToNext()) add(PromoteSlotReceipt(c.getInt(0),c.getString(1),c.getLong(2),SlotOutcome.valueOf(c.getString(3)),c.getString(4))) } }

    private fun fillUnclaimed(db: SQLiteDatabase, campaign: PromoteCampaign, outcome: SlotOutcome, now: Long, detail: String) {
        for(index in 0 until campaign.targetAdCount) {
            val target=campaign.targets.getOrNull(index % campaign.targets.size.coerceAtLeast(1))
            db.insertWithOnConflict("campaign_slots",null,ContentValues().apply {
                put("campaign_id",campaign.id);put("slot_index",index)
                put("target_key",if(target==null) "UNASSIGNED" else "${target.destination.name}:${target.targetId}:${target.deviceId}")
                put("claimed_at",now);put("outcome",outcome.name);put("detail",detail)
            },SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    /** Expiry adds only missing slots; original claimed/uncertain/verified receipts survive. */
    @Synchronized fun settleExpired(nowMillis: Long = System.currentTimeMillis()): Int = transaction { db ->
        val expired=campaigns().filter { it.status in setOf(PromoteStatus.ACTIVE,PromoteStatus.PAUSED) && it.endsAtMillis<=nowMillis }
        expired.forEach { campaign ->
            fillUnclaimed(db,campaign,SlotOutcome.MISSED,nowMillis,"Posting window passed before dispatch")
            val completed=campaign.copy(status=PromoteStatus.COMPLETED)
            db.update("campaigns",ContentValues().apply { put("status",completed.status.name);put("payload",encode(completed).toString());put("updated_at",nowMillis) },"id=? AND status=?",arrayOf(campaign.id,campaign.status.name))
            observe(db,completed,nowMillis)
        }
        expired.size
    }

    private fun encode(campaign: PromoteCampaign) = JSONObject()
        .put("id", campaign.id).put("name", campaign.name).put("primaryListingId", campaign.primaryListingId)
        .put("supportingListingIds", JSONArray(campaign.supportingListingIds))
        .put("startsAtMillis", campaign.startsAtMillis).put("durationMillis", campaign.durationMillis)
        .put("targetAdCount", campaign.targetAdCount).put("targets", JSONArray().also { rows -> campaign.targets.forEach { rows.put(
            JSONObject().put("destination", it.destination.name).put("targetId", it.targetId).put("deviceId", it.deviceId).put("minIntervalMillis", it.minIntervalMillis),
        ) } })
        .put("widgets", JSONArray().also { rows -> campaign.widgets.forEach { rows.put(JSONObject().put("type", it.type.name).put("value", it.value)) } })
        .put("status", campaign.status.name).put("createdAtMillis", campaign.createdAtMillis)
        .put("shopScope", campaign.shopScope).put("startOnActivation", campaign.startOnActivation)
        .put("primaryTitle", campaign.primaryTitle).put("primaryImageUrl", campaign.primaryImageUrl)
        .also { root -> campaign.uploadedOffer?.let { offer ->
            root.put("uploadedOffer", JSONObject().put("id",offer.id).put("original",offer.originalDigest)
                .put("portrait",offer.portraitDigest).put("mime",offer.mime).put("caption",offer.caption)
                .put("shortDigest",offer.shortDigest).put("statusDigest",offer.statusDigest).put("studioRevision",offer.studioRevision))
        } }
        .also { root -> campaign.discount?.let { root.put("discount", JSONObject().put("label", it.label).put("amount", it.amount)
            .put("startsAtMillis", it.startsAtMillis ?: JSONObject.NULL).put("endsAtMillis", it.endsAtMillis ?: JSONObject.NULL)) } }

    private fun decode(root: JSONObject): PromoteCampaign = PromoteCampaign(
        id = root.getString("id"), name = root.getString("name"), primaryListingId = root.getString("primaryListingId"),
        supportingListingIds = root.optJSONArray("supportingListingIds").strings(),
        startsAtMillis = root.getLong("startsAtMillis"), durationMillis = root.getLong("durationMillis"),
        targetAdCount = root.getInt("targetAdCount"), targets = root.optJSONArray("targets").objects().map { row -> PromoteTarget(
            PromoteDestination.valueOf(row.getString("destination")), row.getString("targetId"), row.getString("deviceId"), row.optLong("minIntervalMillis", 60 * 60 * 1000L),
        ) },
        discount = root.optJSONObject("discount")?.let { PromoteDiscount(it.getString("label"), it.getString("amount"), it.optNullableLong("startsAtMillis"), it.optNullableLong("endsAtMillis")) },
        widgets = root.optJSONArray("widgets").objects().map { PromoteWidget(PromoteWidget.Type.valueOf(it.getString("type")), it.getString("value")) },
        status = PromoteStatus.valueOf(root.getString("status")), createdAtMillis = root.optLong("createdAtMillis"),
        shopScope = root.optString("shopScope"), startOnActivation = root.optBoolean("startOnActivation"),
        uploadedOffer = root.optJSONObject("uploadedOffer")?.let { UploadedOffer(it.getString("id"),it.getString("original"),
            it.getString("portrait"),it.getString("mime"),it.getString("caption"),it.getLong("studioRevision"),it.optString("shortDigest"),it.optString("statusDigest",it.getString("original"))) },
        primaryTitle = root.optString("primaryTitle"), primaryImageUrl = root.optString("primaryImageUrl"),
    )

    private fun JSONArray?.strings(): List<String> = this?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) } }.orEmpty()
    private fun JSONArray?.objects(): List<JSONObject> = this?.let { array -> (0 until array.length()).mapNotNull(array::optJSONObject) }.orEmpty()
    private fun JSONObject.optNullableLong(key: String): Long? = if (!has(key) || isNull(key)) null else optLong(key).takeIf { it > 0 }
}

enum class SlotOutcome { CLAIMED, QUEUED, VERIFIED, FAILED, UNCERTAIN, MISSED, HELD }

data class PromoteSlotReceipt(
    val index: Int,
    val targetKey: String,
    val claimedAtMillis: Long,
    val outcome: SlotOutcome,
    val detail: String,
)
