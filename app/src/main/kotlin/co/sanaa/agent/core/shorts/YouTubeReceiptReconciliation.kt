package co.sanaa.agent.core.shorts

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.core.*
import org.json.JSONObject

/** Additive proof journal. Original UNCERTAIN transactions and duplicate keys are immutable. */
class YouTubeReceiptReconciliation(private val context:Context):SQLiteOpenHelper(context,"youtube_reconciliation.db",null,1),java.io.Closeable {
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE proofs(effect_key TEXT PRIMARY KEY,content_hash TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,target TEXT NOT NULL,video_id TEXT NOT NULL UNIQUE,evidence TEXT NOT NULL,verified_at INTEGER NOT NULL)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int)=Unit
    fun contains(tx:SideEffectTransaction):Boolean {
        if(tx.capability!=CapabilityIds.POST_YOUTUBE_SHORT || tx.state!=SideEffectState.UNCERTAIN)return false
        return readableDatabase.rawQuery("SELECT 1 FROM proofs WHERE effect_key=? AND content_hash=? AND created_at=? AND updated_at=? AND target=?",
            arrayOf(tx.idempotencyKey,tx.contentHash,tx.createdAt.toString(),tx.updatedAt.toString(),tx.target)).use { it.moveToFirst() }
    }
    @Synchronized fun record(tx:SideEffectTransaction,expectedContentHash:String,source:ShortsHistoricalProof.Source,
        video:ShortsHistoricalProof.PublicVideo):Boolean {
        if(!ShortsHistoricalProof.accepts(tx,expectedContentHash,source,video))return false
        if(contains(tx))return true
        val proof=JSONObject().put("method","exact_public_channel_content_and_original_upload_window")
            .put("video_id",video.id).put("channel_id",video.channelId).put("published_at",video.publishedAt)
            .put("source_key",source.key).put("shop_scope",source.scope)
            .put("caption_hash",ContentHashing.hash(source.caption)).put("original_evidence",tx.evidence)
        return writableDatabase.insertWithOnConflict("proofs",null,ContentValues().apply {
            put("effect_key",tx.idempotencyKey);put("content_hash",tx.contentHash);put("created_at",tx.createdAt)
            put("updated_at",tx.updatedAt);put("target",tx.target);put("video_id",video.id)
            put("evidence",proof.toString());put("verified_at",System.currentTimeMillis())
        },SQLiteDatabase.CONFLICT_IGNORE)!=-1L
    }
    /** Explicit DUMP-protected reviewed operation only; never called at startup. */
    @Synchronized internal fun recordReviewedNative(tx:SideEffectTransaction,row:JSONObject,reviewId:String,approvalHash:String):Boolean {
        if(!approvalHash.matches(Regex("[a-f0-9]{64}")))return false
        val review=ReviewedNativeYouTubeReceipts.load(context,reviewId) ?: return false
        if(!NativeReceiptReviewPolicy.matches(tx,row,review,System.currentTimeMillis()))return false
        val existing=readableDatabase.rawQuery("SELECT evidence FROM proofs WHERE effect_key=?",arrayOf(tx.idempotencyKey)).use { c ->if(c.moveToFirst())c.getString(0) else null }
        if(existing!=null)return contains(tx) && existing==review.proof
        return writableDatabase.insertWithOnConflict("proofs",null,ContentValues().apply {
            put("effect_key",tx.idempotencyKey);put("content_hash",tx.contentHash);put("created_at",tx.createdAt)
            put("updated_at",tx.updatedAt);put("target",tx.target)
            put("video_id",JSONObject(review.proof).getString("video_id"));put("evidence",review.proof)
            put("verified_at",System.currentTimeMillis())
        },SQLiteDatabase.CONFLICT_IGNORE)!=-1L
    }

    fun reportingProofs(transactions:List<SideEffectTransaction>):Map<String,String> = buildMap {
        for(tx in transactions) {
            if(!this@YouTubeReceiptReconciliation.contains(tx))continue
            readableDatabase.rawQuery("SELECT evidence FROM proofs WHERE effect_key=?",arrayOf(tx.idempotencyKey)).use { c ->
                check(c.moveToFirst()) { "Proof changed during reporting read" }
                put(PublicationEvidenceView.fingerprint(tx),c.getString(0))
            }
        }
    }
    /** Fresh before/after public IDs also work when the upload finished after the native verifier timed out. */
    @Synchronized fun recordPublicTransition(tx:SideEffectTransaction,source:ShortsHistoricalProof.Source,
        before:PublicYouTubeProof.Inventory,after:PublicYouTubeProof.Inventory,video:PublicYouTubeProof.Video,now:Long):Boolean {
        if(!source.mediaSha256.matches(Regex("[a-f0-9]{64}")) ||
            ContentHashing.hash("${source.title}\n${source.caption}\n${source.mediaSha256}")!=tx.contentHash ||
            tx.state!=SideEffectState.UNCERTAIN || tx.capability!=CapabilityIds.POST_YOUTUBE_SHORT ||
            !before.handle.equals(tx.target,true) || source.key!=tx.idempotencyKey || source.scope.isBlank() ||
            before.at>tx.createdAt || !PublicYouTubeProof.newPublication(before,after,video,source.title,source.caption,now))return false
        if(contains(tx))return true
        val proof=JSONObject().put("method","new_public_id_after_retained_pre_dispatch_inventory")
            .put("video_id",video.id).put("channel_id",video.channelId).put("published_at",video.publishedAt)
            .put("source_key",source.key).put("shop_scope",source.scope).put("caption_hash",ContentHashing.hash(source.caption))
            .put("original_evidence",tx.evidence)
        return writableDatabase.insertWithOnConflict("proofs",null,ContentValues().apply {
            put("effect_key",tx.idempotencyKey);put("content_hash",tx.contentHash);put("created_at",tx.createdAt)
            put("updated_at",tx.updatedAt);put("target",tx.target);put("video_id",video.id)
            put("evidence",proof.toString());put("verified_at",now)
        },SQLiteDatabase.CONFLICT_IGNORE)!=-1L
    }

}
