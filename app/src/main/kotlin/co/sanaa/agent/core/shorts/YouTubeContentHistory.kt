package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.core.AndroidKeystoreCodec
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SecretCodec
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Reservations are possible attempts, never publication proof. History is not automatically pruned. */
internal class YouTubeContentHistory(context:Context,private val codec:SecretCodec=AndroidKeystoreCodec()) {
    private val prefs=context.getSharedPreferences("youtube_content_history",Context.MODE_PRIVATE)
    fun reserve(account:String,key:String,title:String,description:String):Boolean=synchronized(lock) {
        require(ShortsMediaPolicy.validHandle(account) && key.isNotBlank())
        require(title.isNotBlank() && description.isNotBlank() && title.length<=100 && description.length<=5000)
        val accountHash=ContentHashing.hash(account.trim().lowercase(Locale.ROOT))
        val workHash=ContentHashing.hash(key)
        val alias="amara_youtube_history_$accountHash"
        val stored=prefs.getString(accountHash,null)
        val rows=if(stored==null) JSONArray() else {
            val envelope=JSONObject(stored)
            val chars=codec.decrypt(alias,envelope.getString("cipher"),envelope.getString("iv"))
            try { JSONArray(String(chars)) } finally { chars.fill('\u0000') }
        }
        val records=(0 until rows.length()).map { rows.getJSONObject(it) }
        records.firstOrNull { it.getString("key")==workHash }?.let {
            return it.getString("title")==title && it.getString("description")==description
        }
        check(records.size<10000) { "CONTENT_HISTORY_FULL" }
        if(records.takeLast(20).any { nearDuplicate(title,it.getString("title")) ||
                nearDuplicate(description,it.getString("description")) })return false
        rows.put(JSONObject().put("key",workHash).put("title",title).put("description",description))
        val serialized=rows.toString()
        check(serialized.toByteArray(Charsets.UTF_8).size<=2_000_000) { "CONTENT_HISTORY_FULL" }
        val chars=serialized.toCharArray()
        val encrypted=try { codec.encrypt(alias,chars) } finally { chars.fill('\u0000') }
        check(prefs.edit().putString(accountHash,JSONObject().put("cipher",encrypted.first).put("iv",encrypted.second).toString()).commit()) {
            "CONTENT_HISTORY_SAVE_FAILED"
        }
        true
    }
    companion object {
        private val lock=Any()
        private fun normalized(value:String)=Normalizer.normalize(value,Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
        fun nearDuplicate(a:String,b:String):Boolean {
            val left=normalized(a);val right=normalized(b)
            if(left==right)return true
            if(left.length<3 || right.length<3)return false
            val x=left.windowed(3).toSet();val y=right.windowed(3).toSet()
            return 2.0*x.intersect(y).size/(x.size+y.size)>=0.86
        }
    }
}
