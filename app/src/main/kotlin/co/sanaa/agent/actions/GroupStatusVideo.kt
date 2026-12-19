package co.sanaa.agent.actions

import android.content.ContentUris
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

/** Only private Amara masters with a matching creative and immutable binding. */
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

        internal fun original(runtime:AgentRuntime,row:JSONObject,scope:String):GroupStatusVideo? {
            val source=row.getString("key")
            val payload=runtime.workQueue.boundPayload(source) ?: return null
            val caption=payload.optString("caption").ifBlank { payload.optString("message") }
            val ad=payload.optJSONObject("ad") ?: return null
            if(scope.isBlank() || payload.optString("shop_scope")!=scope || payload.optString("listing_id").isBlank() ||
                caption.isBlank() || caption.length>700 || caption!=row.optString("caption") ||
                ad.optString("format")!="video" || ad.optString("version")!=co.sanaa.agent.modules.AmaraAdSpec.VERSION ||
                AdStudioSettings(runtime.applicationContext).staleReason(payload)!=null)return null
            val file=AdStudioLibrary(runtime.applicationContext).file(scope,row.getString("id"))
            if(file.parentFile?.name !in setOf("whatsapp-bound-media","tiktok-bound-video") ||
                file.extension!="mp4" || file.length() !in 1L..40L*1024*1024)return null
            val key=BoundTikTokMedia.sha256(source.toByteArray())
            val manifest=File(file.parentFile,"$key.binding")
            if (!manifest.isFile || manifest.length()!=64L || manifest.readText()!=file.nameWithoutExtension ||
                listOf(".reclaimed",".reclaimed.bak",".reclaimed.new").any { File(file.parentFile,key+it).exists() })return null
            return GroupStatusVideo(source,JSONObject(payload.toString()).put("caption",caption),file,file.nameWithoutExtension)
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
        fun accessBlocker(sdk:Int,granted:Boolean):String? = when {
            sdk<29 -> "GALLERY_API_UNSUPPORTED"
            !granted -> "GALLERY_VIDEO_PERMISSION_MISSING"
            else -> null
        }
        fun description(durationMs:Long, takenAt:Long):String {
            val seconds=durationMs/1000
            val date=SimpleDateFormat("d MMMM yyyy HH:mm",Locale.ENGLISH).format(Date(takenAt))
            return "Video, "+String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60)+", date "+date
        }
        /** Both observed English WhatsApp orders. No fuzzy dates, missing durations or prefix matches. */
        fun labelMatches(expected:String,observed:String):Boolean {
            if(expected.isBlank())return false
            if(observed==expected)return true
            val parts=Regex("""(Video, [0-9]+:[0-9]{2}, date )([0-9]{1,2}) ([A-Za-z]+) ([0-9]{4} [0-9]{2}:[0-9]{2})""")
                .matchEntire(expected)?.groupValues ?: return false
            return observed==parts[1]+parts[3]+" "+parts[2]+", "+parts[4]
        }
        data class GalleryRow(val sokoDigest:String?,val seconds:Long,val minute:Long)
        fun collisions(rows:List<GalleryRow>):Set<String> {
            val counts=rows.groupingBy { it.seconds to it.minute }.eachCount()
            return rows.mapNotNull { row ->
                row.sokoDigest?.takeIf { counts[row.seconds to row.minute]!=1 }
            }.toSet()
        }
        fun onlyMatch(labels:List<String>, expected:String):Boolean = expected.isNotBlank() && labels.count { it==expected }==1
    }

    fun accessBlocker():String? = accessBlocker(Build.VERSION.SDK_INT,context.checkSelfPermission(
        if(Build.VERSION.SDK_INT>=33) "android.permission.READ_MEDIA_VIDEO" else "android.permission.READ_EXTERNAL_STORAGE"
    )==android.content.pm.PackageManager.PERMISSION_GRANTED)

    private fun readable() = accessBlocker()==null

    /** WhatsApp Recents uses duration and minute. A TikTok camera save may
     * collide with the studio master even when both files have different bytes. */
    fun collisions():Set<String> {
        if(!readable())return emptySet()
        val name=Regex("amara-([0-9a-f]{64})[.]mp4")
        return resolver.query(videos,arrayOf("duration","datetaken","date_modified","date_added",
            "_display_name","relative_path"),"is_pending=0",null,null)?.use { c ->
            val rows=buildList {
                while(c.moveToNext()) {
                    val at=c.getLong(1).takeIf { it>0 } ?: c.getLong(2).takeIf { it>0 }?.times(1000L) ?: c.getLong(3)*1000L
                    val digest=if(c.getString(5)=="Soko/")name.matchEntire(c.getString(4).orEmpty())?.groupValues?.get(1) else null
                    add(GalleryRow(digest,c.getLong(0)/1000,at/60000))
                }
            }
            collisions(rows)
        }.orEmpty()
    }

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

    suspend fun stage(video:GroupStatusVideo):Clip? {
        if(!readable() || !SokoSharedFolder(context).exportOriginal(video.file,video.digest))return null
        // SAF publishes asynchronously through the media scanner. Match the precise path,
        // checksum and gallery time, never an adjacent tile or a similarly named duplicate.
        repeat(12) {
            val found=resolver.query(videos,arrayOf("_id","width","height"),"_display_name=? AND relative_path=? AND is_pending=0",
                arrayOf("amara-${video.digest}.mp4","Soko/"),null)?.use { c -> buildList<Uri> {
                while(c.moveToNext()) {
                    if(c.getInt(1)>=720 && c.getInt(2)>=1280)add(ContentUris.withAppendedId(videos,c.getLong(0)))
                }
            } } ?: return null
            if(found.isNotEmpty())return found.singleOrNull()?.let { index(it,video.digest) }
            kotlinx.coroutines.delay(500)
        }
        return null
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
