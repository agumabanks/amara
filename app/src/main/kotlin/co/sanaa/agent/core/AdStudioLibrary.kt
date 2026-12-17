package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.modules.AmaraAdSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A bounded local gallery. A saved file is never evidence of publication. */
class AdStudioLibrary(private val context:Context) {
    private val prefs=context.getSharedPreferences("ad_studio_library",Context.MODE_PRIVATE)
    fun record(scope:String,key:String,file:File,ad:AmaraAdSpec,caption:String,at:Long=System.currentTimeMillis())=synchronized(lock) {
        if(!scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) || !file.isFile)return@synchronized
        val id=ContentHashing.hash("$scope:$key");val rows=rows(scope).filter {it.optString("id")!=id}.toMutableList()
        rows.add(0,JSONObject().put("id",id).put("key",key).put("file",file.canonicalPath).put("at",at)
            .put("listing",ad.studio?.optString("product_listing_id").orEmpty())
            .put("title",ad.headline).put("brand",ad.brand).put("format",ad.format).put("template",ad.template)
            .put("channel",ad.studio?.optString("channel").orEmpty()).put("caption",caption))
        check(prefs.edit().putString(scope,JSONArray(rows.take(80)).toString()).commit())
    }
    /** Most recent verified TikToks in this shop, even across Studio preference changes.
     * The gallery supplies the design, but only the delivery receipt proves publication. */
    internal fun recentTikTok(scope:String):List<String> {
        val designs=synchronized(lock) {
            rows(scope).filter { it.optString("channel")=="tiktok" }
                .associate { it.getString("key") to it.getString("template") }
        }
        if(designs.isEmpty()) return emptyList()
        val sql="""SELECT idempotency_key FROM side_effect_transactions
            WHERE capability=? AND state='VERIFIED' AND idempotency_key IN (${designs.keys.joinToString(",") { "?" }})
            ORDER BY updated_at DESC, idempotency_key DESC LIMIT ${TikTokRotation.WINDOW}"""
        return AmaraMemory(context).use { memory ->
            memory.readableDatabase.rawQuery(sql,(listOf(CapabilityIds.POST_TIKTOK)+designs.keys).toTypedArray()).use { c ->
                buildList { while(c.moveToNext()) add(designs.getValue(c.getString(0))) }
            }
        }
    }

    /** Prefer directly attributed, active sales tied to an exact creative key.
     * With no such evidence only reduce repeat exposure. Never assign account-wide results. */
    internal fun performance(scope: String, channel: String, listing: String): Map<String,Double> {
        val history = synchronized(lock) {
            rows(scope).filter { it.optString("channel")==channel && it.optString("listing")==listing }
        }
        if(history.isEmpty()) return emptyMap()
        return AmaraMemory(context).use { memory ->
            val verified = history.filter { memory.findSideEffectTransaction(it.getString("key"))?.state?.name == "VERIFIED" }
            if (verified.isEmpty()) return@use emptyMap()
            val keys = verified.map { it.getString("key") }
            val sql = """SELECT DISTINCT a.campaign_ref FROM revenue_attributions a
                JOIN revenue_sales s ON a.sale_unique_key=s.unique_key
                WHERE s.product_ref=? AND s.state='ACTIVE' AND a.label='DIRECT'
                AND a.campaign_ref IN (${keys.joinToString(",") { "?" }})"""
            val converted = memory.readableDatabase.rawQuery(sql,(listOf(listing)+keys).toTypedArray()).use { c ->
                buildSet { while(c.moveToNext()) add(c.getString(0)) }
            }
            verified.groupBy { it.getString("template") }.mapValues { (_,ads) ->
                val wins = ads.count { it.getString("key") in converted }
                if(wins==0) -minOf(3,ads.size).toDouble() else 4.0*wins/(ads.size+1)
            }
        }
    }

    private fun rows(scope:String):List<JSONObject> = JSONArray(prefs.getString(scope,"[]")).let {a -> (0 until a.length()).map(a::getJSONObject)}
    fun importExisting(scope:String,memory:AmaraMemory,queue:co.sanaa.agent.core.work.WorkQueue)=synchronized(lock) {
        val existing=rows(scope).map {it.getString("id")}.toSet()
        memory.allSideEffectTransactions().asReversed().asSequence().filter {it.capability in setOf(
            CapabilityIds.POST_TIKTOK,CapabilityIds.BROADCAST_GROUP_WHATSAPP,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)}
            .take(120).forEach {effect ->
                if(ContentHashing.hash("$scope:${effect.idempotencyKey}") in existing)return@forEach
                val payload=queue.boundPayload(effect.idempotencyKey) ?: return@forEach
                if(payload.optString("shop_scope")!=scope)return@forEach
                val ad=payload.optJSONObject("ad")?.let {runCatching {AmaraAdSpec.fromJson(it)}.getOrNull()} ?: return@forEach
                val binding=ContentHashing.hash(effect.idempotencyKey)
                val store=if(effect.capability==CapabilityIds.POST_TIKTOK)"tiktok-bound-video" else "whatsapp-bound-media"
                val stores=if(effect.capability==CapabilityIds.POST_TIKTOK)listOf(store,"tiktok-bound-media") else listOf(store)
                val file=stores.firstNotNullOfOrNull {name ->
                    val directory=File(context.filesDir,name);val manifest=File(directory,"$binding.binding")
                    if(!manifest.isFile || manifest.length()>128)return@firstNotNullOfOrNull null
                    val digest=manifest.readText().trim();if(!digest.matches(Regex("[a-f0-9]{64}")))return@firstNotNullOfOrNull null
                    listOf("jpg","mp4").map {File(directory,"$digest.$it")}.firstOrNull(File::isFile)
                } ?: return@forEach
                record(scope,effect.idempotencyKey,file,ad,payload.optString("caption").ifBlank {payload.optString("message")},effect.updatedAt)
            }
    }
    fun list(scope:String,memory:AmaraMemory):JSONArray=synchronized(lock) {
        JSONArray(rows(scope).sortedByDescending {it.getLong("at")}.map {row ->
            val effect=memory.findSideEffectTransaction(row.getString("key"))
            run { /* Do not expose keys or file paths to the UI. */
                JSONObject().put("id",row.getString("id")).put("title",row.getString("title"))
                    .put("brand",row.getString("brand")).put("format",row.getString("format"))
                    .put("template",row.getString("template")).put("channel",row.getString("channel"))
                    .put("at",row.getLong("at")).put("caption",row.getString("caption"))
                    .put("delivery",effect?.state?.name ?: "PREPARED").put("mediaAvailable",safeFile(row)!=null)
            }
        })
    }
    private fun safeFile(row:JSONObject):File? {
        val file=File(row.getString("file"));val allowed=setOf("tiktok-bound-media","tiktok-bound-video","whatsapp-bound-media","amara-creative-library")
        return file.takeIf {it.isFile && it.extension in setOf("jpg","mp4") && it.parentFile?.name in allowed &&
            it.parentFile?.parentFile?.canonicalFile==context.filesDir.canonicalFile && it.name.matches(Regex("[a-f0-9]{64}\\.(jpg|mp4)"))}
    }
    /** Newest retained Amara renders, before any social platform import or export. */
    internal fun originals(scope:String,since:Long):List<JSONObject> = synchronized(lock) {
        rows(scope).filter { row -> row.optString("format")=="video" && row.optLong("at")>=since &&
            row.optString("id")==ContentHashing.hash("$scope:"+row.optString("key")) &&
            safeFile(row)?.extension=="mp4" }.sortedByDescending { it.optLong("at") }
    }

    fun file(scope:String,id:String):File=synchronized(lock) {
        require(id.matches(Regex("[a-f0-9]{64}")))
        safeFile(rows(scope).single {it.getString("id")==id}) ?: error("Artwork is no longer stored; its receipt is retained")
    }
    companion object {private val lock=Any()}
}
