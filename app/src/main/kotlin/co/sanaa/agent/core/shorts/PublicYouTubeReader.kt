package co.sanaa.agent.core.shorts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Bounded public reads only. No cookies, credentials, scripts or remote code execute. */
class PublicYouTubeReader {
    private val client=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS)
        .callTimeout(20,TimeUnit.SECONDS).build()
    private fun html(path:String):String = client.newCall(Request.Builder().url("https://www.youtube.com$path")
        .header("User-Agent","Mozilla/5.0").header("Accept-Language","en-US,en;q=0.8").build()).execute().use { response ->
        check(response.isSuccessful);val body=checkNotNull(response.body)
        check(body.contentLength()<=8_000_000)
        check(!body.source().request(8_000_001))
        body.string()
    }
    suspend fun inventory(channel:String):PublicYouTubeProof.Inventory? = withContext(Dispatchers.IO) {
        if(!channel.matches(Regex("@[A-Za-z0-9._-]{3,100}")))return@withContext null
        val at=System.currentTimeMillis()
        val data=PublicYouTubeProof.json(html("/$channel/shorts"),"ytInitialData") ?: return@withContext null
        PublicYouTubeProof.inventory(data,channel,at)
    }
    suspend fun video(id:String):PublicYouTubeProof.Video? = withContext(Dispatchers.IO) {
        if(!id.matches(Regex("[A-Za-z0-9_-]{11}")))return@withContext null
        val data=PublicYouTubeProof.json(html("/watch?v=$id"),"ytInitialPlayerResponse") ?: return@withContext null
        PublicYouTubeProof.video(data)
    }
    suspend fun verify(before:PublicYouTubeProof.Inventory,title:String,caption:String):PublicYouTubeProof.Video? {
        val after=inventory(before.handle) ?: return null
        for(id in (after.videoIds-before.videoIds).take(5)) {
            val video=video(id) ?: continue
            if(PublicYouTubeProof.newPublication(before,after,video,title,caption,System.currentTimeMillis()))return video
        }
        return null
    }
}
