package co.sanaa.agent.core.shorts

import org.json.JSONObject
import org.json.JSONArray
import java.net.URI
import java.time.OffsetDateTime

/** Only the configured channel's public inventory and exact complete video metadata qualify. */
object PublicYouTubeProof {
    data class Inventory(val handle:String,val channelId:String,val videoIds:Set<String>,val at:Long)
    data class Video(val id:String,val channelId:String,val handle:String,val title:String,val description:String,val publishedAt:Long,val public:Boolean)
    fun json(html:String,name:String):JSONObject? {
        if(name !in setOf("ytInitialData","ytInitialPlayerResponse") || html.length>8_000_000)return null
        for(match in Regex("(?:var\\s+)?"+name+"\\s*=\\s*\\{").findAll(html)) {
            val start=html.indexOf('{',match.range.first);var depth=0;var quoted=false;var escaped=false
            for(i in start until html.length) {
                val c=html[i]
                if(quoted) { if(escaped)escaped=false else if(c=='\\')escaped=true else if(c=='"')quoted=false }
                else when(c) { '"'->quoted=true;'{'->depth++;'}'->{depth--;if(depth==0) {
                    val result=runCatching { JSONObject(html.substring(start,i+1)) }.getOrNull()
                    if(result!=null)return result
                    break
                }} }
            }
        }
        return null
    }
    private fun handle(url:String):String? = runCatching {
        val uri=URI(url)
        if(uri.scheme !in setOf("https","http") || uri.host !in setOf("www.youtube.com","youtube.com"))null
        else uri.path?.takeIf{it.matches(Regex("/@[A-Za-z0-9._-]{3,100}"))}?.removePrefix("/")
    }.getOrNull()
    fun inventory(data:JSONObject,expectedHandle:String,at:Long):Inventory? {
        val meta=data.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer") ?: return null
        val channel=meta.optString("externalId").takeIf{it.matches(Regex("UC[A-Za-z0-9_-]{22}"))} ?: return null
        val observed=handle(meta.optString("vanityChannelUrl")) ?: return null
        if(!observed.equals(expectedHandle,true))return null
        val canonical=data.optJSONObject("microformat")?.optJSONObject("microformatDataRenderer")?.optString("urlCanonical")
        if(canonical!="https://www.youtube.com/channel/$channel")return null
        val ids=linkedSetOf<String>()
        fun walk(value:Any?,depth:Int=0) {
            if(depth>70 || ids.size>300)return
            when(value) {
                is JSONObject->{
                    val reel=value.optJSONObject("shortsLockupViewModel")?.optJSONObject("onTap")
                        ?.optJSONObject("innertubeCommand")?.optJSONObject("reelWatchEndpoint")?.optString("videoId")
                    if(reel?.matches(Regex("[A-Za-z0-9_-]{11}"))==true)ids.add(reel)
                    val legacy=value.optJSONObject("reelItemRenderer")?.optString("videoId")
                    if(legacy?.matches(Regex("[A-Za-z0-9_-]{11}"))==true)ids.add(legacy)
                    for(k in value.keys())walk(value.opt(k),depth+1)
                }
                is JSONArray->for(i in 0 until value.length())walk(value.opt(i),depth+1)
            }
        }
        walk(data.optJSONObject("contents"))
        if(ids.isEmpty() || ids.size>300)return null
        return Inventory(observed,channel,ids,at)
    }
    fun video(data:JSONObject):Video? {
        val details=data.optJSONObject("videoDetails") ?: return null
        val micro=data.optJSONObject("microformat")?.optJSONObject("playerMicroformatRenderer") ?: return null
        val id=details.optString("videoId");val channel=details.optString("channelId")
        if(!id.matches(Regex("[A-Za-z0-9_-]{11}")) || !channel.matches(Regex("UC[A-Za-z0-9_-]{22}")) ||
            micro.optString("externalVideoId")!=id || micro.optString("externalChannelId")!=channel)return null
        val published=runCatching { OffsetDateTime.parse(micro.optString("publishDate")).toInstant().toEpochMilli() }.getOrNull() ?: return null
        val owner=handle(micro.optString("ownerProfileUrl")) ?: return null
        val public=data.optJSONObject("playabilityStatus")?.optString("status")=="OK" &&
            details.optBoolean("isCrawlable") && !details.optBoolean("isPrivate",true) &&
            micro.has("isUnlisted") && !micro.optBoolean("isUnlisted",true)
        return Video(id,channel,owner,details.optString("title"),details.optString("shortDescription"),published,public)
    }
    private fun normalize(s:String)=s.replace(Regex("\\s+")," ").trim()
    fun windowOpen(at: Long, now: Long): Boolean =
        at > 0 && now >= at && now - at <= 86_400_000L

    fun newPublication(before:Inventory,after:Inventory,video:Video,title:String,caption:String,now:Long):Boolean =
        windowOpen(before.at, now) &&
        before.handle.equals(after.handle,true) && before.channelId==after.channelId &&
        video.channelId==before.channelId && video.handle.equals(before.handle,true) && video.public &&
        video.id !in before.videoIds && video.id in after.videoIds &&
        video.publishedAt>=before.at-1000 && video.publishedAt<=now+60_000 &&
        title.isNotBlank() && caption.isNotBlank() && video.title==title.take(100) && normalize(video.description)==normalize(caption)
}
