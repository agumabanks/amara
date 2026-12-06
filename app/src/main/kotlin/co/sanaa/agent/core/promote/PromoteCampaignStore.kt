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

    @Synchronized
    fun save(campaign: PromoteCampaign): Boolean {
        require(campaign.status == PromoteStatus.DRAFT) { "Create campaigns as drafts, then activate them through the guarded status action." }
        require(campaign.draftValidationError() == null) { campaign.draftValidationError().orEmpty() }
        return writableDatabase.insertWithOnConflict(
            "campaigns",
            null,
            ContentValues().apply {
                put("id", campaign.id)
                put("payload", encode(campaign).toString())
                put("status", campaign.status.name)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_IGNORE,
        ) != -1L
    }

    @Synchronized
    fun campaign(id: String): PromoteCampaign? = readableDatabase.rawQuery(
        "SELECT payload FROM campaigns WHERE id=?", arrayOf(id),
    ).use { cursor -> if (cursor.moveToFirst()) decode(JSONObject(cursor.getString(0))) else null }

    @Synchronized
    fun campaigns(): List<PromoteCampaign> = readableDatabase.rawQuery(
        "SELECT payload FROM campaigns ORDER BY updated_at DESC", null,
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(decode(JSONObject(cursor.getString(0)))) } }

    @Synchronized
    fun setStatus(id: String, status: PromoteStatus): Boolean {
        val campaign = campaign(id) ?: return false
        val transitionAllowed = when (campaign.status) {
            PromoteStatus.DRAFT -> status in setOf(PromoteStatus.ACTIVE, PromoteStatus.CANCELLED)
            PromoteStatus.ACTIVE -> status in setOf(PromoteStatus.PAUSED, PromoteStatus.COMPLETED, PromoteStatus.CANCELLED)
            PromoteStatus.PAUSED -> status in setOf(PromoteStatus.ACTIVE, PromoteStatus.CANCELLED)
            PromoteStatus.COMPLETED, PromoteStatus.CANCELLED -> false
        }
        if (!transitionAllowed) return false
        if (status == PromoteStatus.ACTIVE) require(campaign.copy(status = status).validationError() == null) {
            campaign.copy(status = status).validationError().orEmpty()
        }
        if (status == PromoteStatus.ACTIVE && campaign.endsAtMillis <= System.currentTimeMillis()) return false
        return writableDatabase.update(
            "campaigns",
            ContentValues().apply { put("status", status.name); put("payload", encode(campaign.copy(status = status)).toString()); put("updated_at", System.currentTimeMillis()) },
            "id=?", arrayOf(id),
        ) == 1
    }

    /** First caller claims a slot. Replays from the same or another loop are rejected. */
    @Synchronized
    fun claim(slot: PromoteSlot, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val current = campaign(slot.campaignId) ?: return false
        if (current.status != PromoteStatus.ACTIVE) return false
        if (slot !in PromoteSchedule.dueSlots(current, nowMillis, claimedIndexes(current.id))) return false
        val values = ContentValues().apply {
            put("campaign_id", slot.campaignId)
            put("slot_index", slot.index)
            put("target_key", "${slot.target.destination.name}:${slot.target.targetId}:${slot.target.deviceId}")
            put("claimed_at", nowMillis)
            put("outcome", "CLAIMED")
        }
        return writableDatabase.insertWithOnConflict("campaign_slots", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    @Synchronized
    fun claimedIndexes(campaignId: String): Set<Int> = readableDatabase.rawQuery(
        "SELECT slot_index FROM campaign_slots WHERE campaign_id=?", arrayOf(campaignId),
    ).use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getInt(0)) } }

    @Synchronized
    fun recordOutcome(campaignId: String, slotIndex: Int, outcome: SlotOutcome, detail: String = ""): Boolean {
        require(detail.length <= 500) { "Slot detail is too long." }
        return writableDatabase.update(
            "campaign_slots",
            ContentValues().apply { put("outcome", outcome.name); put("detail", detail) },
            // A late worker cannot downgrade an acknowledged delivery or erase unresolved dispatch.
            "campaign_id=? AND slot_index=? AND (outcome != 'VERIFIED' OR ? = 'VERIFIED') " +
                "AND (outcome != 'UNCERTAIN' OR ? IN ('VERIFIED','UNCERTAIN'))",
            arrayOf(campaignId, slotIndex.toString(), outcome.name, outcome.name),
        ) == 1
    }

    fun slots(campaignId: String): List<PromoteSlotReceipt> = readableDatabase.rawQuery(
        "SELECT slot_index,target_key,claimed_at,outcome,detail FROM campaign_slots WHERE campaign_id=? ORDER BY slot_index", arrayOf(campaignId),
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(PromoteSlotReceipt(
            cursor.getInt(0), cursor.getString(1), cursor.getLong(2), SlotOutcome.valueOf(cursor.getString(3)), cursor.getString(4),
        ))
    } }

    /** Close expired campaigns and retain explicit evidence for every missed slot. */
    @Synchronized
    fun settleExpired(nowMillis: Long = System.currentTimeMillis()): Int {
        val expired = campaigns().filter { it.status == PromoteStatus.ACTIVE && it.endsAtMillis <= nowMillis }
        expired.forEach { campaign ->
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (index in 0 until campaign.targetAdCount) {
                    db.insertWithOnConflict("campaign_slots", null, ContentValues().apply {
                        put("campaign_id", campaign.id)
                        put("slot_index", index)
                        val target = campaign.targets[index % campaign.targets.size]
                        put("target_key", "${target.destination.name}:${target.targetId}:${target.deviceId}")
                        put("claimed_at", nowMillis)
                        put("outcome", SlotOutcome.MISSED.name)
                        put("detail", "Campaign window ended before this slot was posted")
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                }
                val completed = campaign.copy(status = PromoteStatus.COMPLETED)
                db.update("campaigns", ContentValues().apply {
                    put("status", completed.status.name)
                    put("payload", encode(completed).toString())
                    put("updated_at", nowMillis)
                }, "id=? AND status=?", arrayOf(campaign.id, PromoteStatus.ACTIVE.name))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return expired.size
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
