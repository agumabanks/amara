package co.sanaa.agent.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.sanaa.agent.core.*
import co.sanaa.agent.modules.*
import org.json.JSONObject
import kotlinx.coroutines.*

/** Serialized read/preparation checks with enough time for real device navigation.
 * No final publication or messaging primitive is reachable from this worker. */
class ReliabilityReadWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result {
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        val mode=inputData.getString("mode").orEmpty()
        val result=JSONObject().put("mode",mode).put("started_at",System.currentTimeMillis()).put("publication_attempted",false)
        // Purely local samples. No queue lease, UI interaction or change to the inspection hold.
        if(mode=="kinetic") {
            if(!co.sanaa.agent.BuildConfig.DEBUG)return Result.failure()
            val file=java.io.File(applicationContext.cacheDir,"kinetic-review.json")
            try {
                co.sanaa.agent.actions.SanaaFonts.initialize(applicationContext)
                result.put("checks",co.sanaa.agent.actions.KineticReview.render())
                result.put("buyer_stories",co.sanaa.agent.actions.BuyerStoryReview.render())
            } catch(e:Exception) {
                result.put("failure_kind",e.javaClass.simpleName)
            }
            file.writeText(result.toString())
            return Result.success()
        }
        runtime.workLoop.pauseForInspection(300_000)
        try {
            withTimeout(240_000) {
                runtime.queue.withExclusiveDeviceAction {
                    when(mode) {
                        "social"->{
                            val s=co.sanaa.agent.actions.TikTokSocialSurface(runtime.actions)
                            val profile=s.profile();val home=profile!=null && s.home()
                            val discovered=home && s.discover("branding")
                            val post=if(discovered)s.readPost() else null
                            result.put("profile_readable",profile!=null).put("home_readable",home)
                                .put("discovered",discovered).put("post_readable",post!=null)
                        }
                        "catalogue"->{
                            val recovered=TerminalSessionScreenRecovery.reopen(applicationContext,runtime.actions)
                            require(recovered)
                            val shop=TerminalShopIdentity.readFresh(applicationContext)
                            val listings=runtime.soko.promotableOfferings().filter{it.raw.optString("shop_scope")==shop.scope}
                            val checks=org.json.JSONArray()
                            val prepared=AdOfferingPreparation.choose(listings,
                                select={it.firstOrNull()},headline={AdHeadlinePlanner.choose(it,runtime.groq,"reliability-preparation")},
                                rejected={checks.put(JSONObject().put("listing_id",it.id).put("copy_ready",false))},
                                mediaReady={listing->
                                    val content=TikTokProductContent.from(listing,runtime.config.publicAdWhatsApp,shop.name,
                                        AdHeadline.fallback(listing.title),creativeVariant=0,motionVersion=AmaraMotionPlan.CONVERSION_VERSION)
                                    val ready=content!=null && runtime.actions.catalogueAdPhotosReady(content.imageUrl,content.ad)
                                    checks.put(JSONObject().put("listing_id",listing.id).put("media_ready",ready))
                                    ready
                                })
                            result.put("catalogue_count",listings.size).put("checks",checks).put("prepared",prepared!=null)
                            if(prepared!=null) {
                                val content=TikTokProductContent.from(prepared.listing,runtime.config.publicAdWhatsApp,shop.name,
                                    prepared.headline,creativeVariant=0,motionVersion=AmaraMotionPlan.CONVERSION_VERSION)
                                require(content!=null)
                                val file=runtime.actions.prepareBoundTikTokAd(content.imageUrl,"reliability-preparation:${shop.scope}",content.ad)
                                result.put("rendered",file.isFile && file.length()>0).put("same_shop",TerminalShopIdentity.readFresh(applicationContext).scope==shop.scope)
                            }
                        }
                        "youtube_public"->{
                            val channel=co.sanaa.agent.core.shorts.ShortsSettings(applicationContext).channel
                            val reader=co.sanaa.agent.core.shorts.PublicYouTubeReader()
                            val inventory=reader.inventory(channel)
                            result.put("inventory_readable",inventory!=null).put("video_count",inventory?.videoIds?.size ?: 0)
                            val latest=inventory?.videoIds?.firstOrNull()?.let{reader.video(it)}
                            result.put("metadata_readable",latest!=null).put("same_channel",latest!=null && latest.channelId==inventory?.channelId)
                        }
                        "coordination"->{
                            val shop=TerminalShopIdentity.readFresh(applicationContext)
                            val claim=co.sanaa.agent.core.shorts.SharedPublicationClaim(runtime.backend,
                                co.sanaa.agent.core.shorts.ShortsSettings(applicationContext).channel,shop.scope,
                                "read-only-coordination:${System.currentTimeMillis()}",ContentHashing.hash("read-only-coordination:${System.currentTimeMillis()}"))
                            val acquired=claim.acquire();result.put("authenticated_claim",acquired)
                            if(acquired)result.put("released_without_dispatch",claim.finish(false,true,"Read-only connection probe; external trigger never entered"))
                        }
                        else->error("Unknown read-only probe")
                    }
                }
            }
        }catch(e:CancellationException) { result.put("failure_kind",e.javaClass.simpleName) }
        catch(e:Exception){result.put("failure_kind",e.javaClass.simpleName)}
        result.put("finished_at",System.currentTimeMillis())
        java.io.File(applicationContext.filesDir,"reliability-$mode.json").writeText(result.toString())
        runtime.evaluation.record("reliability_read_probe",fields=result)
        runtime.workLoop.pauseForInspection(0)
        return Result.success()
    }
}
