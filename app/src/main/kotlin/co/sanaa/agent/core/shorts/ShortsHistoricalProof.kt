package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.*

/** Independent public-channel evidence for an original effect, never permission to replay it. */
object ShortsHistoricalProof {
    data class Source(val key:String,val scope:String,val title:String,val caption:String,val mediaSha256:String="")
    data class PublicVideo(val id:String,val channelId:String,val channelHandle:String,val channelInventoryId:String,
        val channelInventoryHandle:String,val title:String,val description:String,val publishedAt:Long,
        val public:Boolean,val matchingCandidates:Int)
    private fun normalize(value:String)=value.replace(Regex("\\s+")," ").trim()
    fun accepts(tx:SideEffectTransaction,expectedContentHash:String,source:Source,video:PublicVideo):Boolean {
        if(tx.capability!=CapabilityIds.POST_YOUTUBE_SHORT || tx.state!=SideEffectState.UNCERTAIN ||
            tx.contentHash!=expectedContentHash || !expectedContentHash.matches(Regex("[a-f0-9]{64}")))return false
        val originalSource=if(tx.idempotencyKey.startsWith("youtube:"))
            tx.idempotencyKey.removePrefix("youtube:").substringBefore(":@") else tx.idempotencyKey
        if(source.key!=originalSource || source.scope.isBlank() || source.title.isBlank() || source.caption.isBlank())return false
        if(!video.id.matches(Regex("[a-zA-Z0-9_-]{11}")) || !video.channelId.matches(Regex("UC[a-zA-Z0-9_-]{22}")) ||
            video.channelId!=video.channelInventoryId || !video.channelHandle.equals(tx.target,true) ||
            !video.channelInventoryHandle.equals(tx.target,true) || !video.public || video.matchingCandidates!=1)return false
        if(video.title!=source.title.take(100) || normalize(video.description)!=normalize(source.caption))return false
        // A different old video with the same title/caption cannot satisfy this receipt.
        return video.publishedAt>=tx.createdAt-1000 && video.publishedAt<=tx.updatedAt+120_000
    }
}
