package co.sanaa.agent.actions

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import co.sanaa.agent.core.*
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Source must be the exact original creative of a verified feed publication. */
internal data class GroupStatusVideo(val source: String, val payload: JSONObject, val file: File, val digest: String) {
    companion object {
        fun matches(receipt:SideEffectTransaction, payload:JSONObject, scope:String, account:String, digest:String):Boolean {
            val caption=payload.optString("caption")
            return scope.isNotBlank() && account.isNotBlank() && caption.isNotBlank() &&
                receipt.state==SideEffectState.VERIFIED && receipt.capability==CapabilityIds.POST_TIKTOK &&
                receipt.target==account && payload.optString("posting_account")==account &&
                payload.optString("shop_scope")==scope && payload.optString("listing_id").isNotBlank() &&
                payload.optJSONObject("ad")?.optString("format")=="video" && caption.length<=700 &&
                payload.optJSONObject("ad")?.optString("version")==co.sanaa.agent.modules.AmaraAdSpec.VERSION &&
                digest.matches(Regex("[a-f0-9]{64}")) &&
                ContentHashing.hash("$caption\nmedia-sha256:$digest")==receipt.contentHash
        }

        fun read(runtime:AgentRuntime, receipt:SideEffectTransaction, scope:String, account:String):GroupStatusVideo? {
            val payload=runtime.workQueue.boundPayload(receipt.idempotencyKey)
                ?: co.sanaa.agent.core.shorts.ShortsQueue(runtime.applicationContext).use { it.sourcePayload(receipt.idempotencyKey) }
                ?: return null
            val folder=File(runtime.applicationContext.filesDir,"tiktok-bound-video")
            val key=BoundTikTokMedia.sha256(receipt.idempotencyKey.toByteArray())
            val manifest=File(folder,"$key.binding")
            if (!manifest.isFile || manifest.length()!=64L || File(folder,"$key.reclaimed").exists()) return null
            val digest=manifest.readText()
            if(!matches(receipt,payload,scope,account,digest) ||
                AdStudioSettings(runtime.applicationContext).staleReason(payload)!=null) return null
            val file=File(folder,"$digest.mp4")
            if(!file.isFile || file.length() !in 1L..40L*1024*1024)return null
            return GroupStatusVideo(receipt.idempotencyKey,payload,file,digest)
        }
    }
}

/** WhatsApp exposes no file name in Recents. Require a unique MediaStore match
 * across the entire gallery and a byte-for-byte match before selecting a tile. */
internal class GroupStatusGallery(private val context:Context) {
    data class Clip(val uri:Uri,val digest:String,val duration:String,val description:String)
    private val resolver=context.contentResolver
    private val videos=MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    companion object {
        fun description(durationMs:Long, takenAt:Long):String {
            val seconds=durationMs/1000
            val date=SimpleDateFormat("d MMMM yyyy HH:mm",Locale.ENGLISH).format(Date(takenAt))
            return "Video, "+String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60)+", date "+date
        }
        fun onlyMatch(labels:List<String>, expected:String):Boolean = expected.isNotBlank() && labels.count { it==expected }==1
    }

    private fun readable():Boolean = Build.VERSION.SDK_INT>=29 && context.checkSelfPermission(
        if(Build.VERSION.SDK_INT>=33) "android.permission.READ_MEDIA_VIDEO" else "android.permission.READ_EXTERNAL_STORAGE"
    )==android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun index(uri:Uri,digest:String):Clip? {
        if(!readable())return null
        val id=ContentUris.parseId(uri)
        val projection=arrayOf("_id","duration","datetaken","date_modified","date_added","is_pending")
        var label:String?=null
        val labels=mutableListOf<String>()
        resolver.query(videos,projection,null,null,null)?.use { c ->
            while(c.moveToNext()) {
                if(c.getInt(5)!=0)continue
                val duration=c.getLong(1)
                val at=c.getLong(2).takeIf { it>0 } ?: c.getLong(3).takeIf { it>0 }?.times(1000L) ?: c.getLong(4)*1000L
                val minute="${duration/1000}:${at/60000}"
                labels.add(minute)
                if(c.getLong(0)==id && duration in 1000L..60000L)label=minute
            }
        }
        val selected=label ?: return null
        if(!onlyMatch(labels,selected))return null
        val expected=description(selected.substringBefore(':').toLong()*1000L,selected.substringAfter(':').toLong()*60000L)
        val hash=java.security.MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.use { stream ->
            val buffer=ByteArray(65536)
            while(true) {
                val n=stream.read(buffer)
                if(n<0)break
                hash.update(buffer,0,n)
            }
        } ?: return null
        if(hash.digest().joinToString("") { "%02x".format(it) }!=digest)return null
        return Clip(uri,digest,expected.split(", ")[1],expected)
    }

    fun current(clip:Clip):Boolean = index(clip.uri,clip.digest)==clip

    fun stage(video:GroupStatusVideo):Clip? {
        if(!readable() || BoundTikTokMedia.sha256(video.file)!=video.digest)return null
        val name="Amara-${video.digest}.mp4"
        val existing=resolver.query(videos,arrayOf("_id"),"_display_name=? AND owner_package_name=?",
            arrayOf(name,context.packageName),null)?.use { c -> buildList<Uri> {
            while(c.moveToNext())add(ContentUris.withAppendedId(videos,c.getLong(0)))
        } } ?: return null
        if(existing.isNotEmpty())return existing.singleOrNull()?.let { index(it,video.digest) }
        val uri=resolver.insert(videos,ContentValues().apply {
            put("_display_name",name);put("mime_type","video/mp4")
            put("relative_path","Movies/Amara");put("is_pending",1)
        }) ?: return null
        var ready=false
        try {
            resolver.openOutputStream(uri)?.use { out -> video.file.inputStream().use { it.copyTo(out) } } ?: return null
            if(resolver.update(uri,ContentValues().apply { put("is_pending",0) },null,null)!=1)return null
            ready=true
            return index(uri,video.digest)
        } finally {
            if(!ready)resolver.delete(uri,null,null)
        }
    }
}

internal object GroupStatusComposer {
    private const val P="com.whatsapp"
    fun send(frame:TikTokSoundSelection.Frame, target:String, duration:String, caption:String=""):TikTokSoundSelection.Node? {
        if(frame.packageName!=P || frame.windowId<0 || !frame.bounds.valid)return null
        val nodes=frame.nodes.filter { it.visible }
        fun one(id:String)=nodes.singleOrNull { it.id=="$P:id/$id" }?.takeIf(frame::usable)
        if(nodes.any { it.id in setOf("$P:id/recipient_chips","$P:id/recipients_scroller","$P:id/conversation_contact_name",
                "$P:id/conversation_contact","$P:id/status_composer_layout") || it.text.trim() in
                setOf("My status","Facebook","Instagram","Add recipient","Send to…") })return null
        val layout=one("media_composer_layout") ?: return null
        val recipients=one("media_recipients") ?: return null
        val title=one("recipients_title") ?: return null
        val field=one("caption") ?: return null
        if(!frame.inside(title,recipients) || !frame.inside(recipients,layout) ||
            !WhatsAppGroupInfoAwait.exactStatusAudience(target,listOf(title.text)) ||
            one("duration")?.text!=duration || one("video_player")==null || one("timeline_view")==null ||
            nodes.any { it.editable && it!=field } ||
            (if(caption.isBlank()) field.text.isNotBlank() && field.text!="Add a caption…" else field.text!=caption) ||
            nodes.count { it.clickable && it.description=="Send" }!=1)return null
        return one("send")?.takeIf { it.clickable && it.description=="Send" && frame.inside(it,layout) &&
            it.className=="android.widget.ImageButton" }
    }
}
