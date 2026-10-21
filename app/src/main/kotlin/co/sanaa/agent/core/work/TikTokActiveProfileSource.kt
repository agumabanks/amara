package co.sanaa.agent.core.work
import org.json.JSONObject

/** Cheap local proposal only. Native identity is read under the normal screen lock,
 * including when the former account's daily plan is paused. Never posts or replays. */
internal class TikTokActiveProfileSource(
 private val enabled:()->Boolean,
 private val alwaysOn:()->Boolean,
 private val account:()->PostingAccount?,
 private val clock:()->Long=System::currentTimeMillis
):WorkSource {
 override val domain=Domain.TIKTOK
 override suspend fun propose(snapshot:WorldSnapshot):List<WorkItem> {
  if(!enabled() || snapshot.ownerActive || !snapshot.networkAvailable ||
      snapshot.quietHours && !alwaysOn())return emptyList()
  val binding=account() ?: return emptyList()
  val now=clock()
  return listOf(WorkItem(
   dedupeKey="tiktok-profile-observe:"+co.sanaa.agent.core.ContentHashing.hash(binding.handle+":"+binding.shop)+":"+now/(15*60_000L),
   domain=Domain.TIKTOK,kind=WorkKind.INTERNAL_HEALTH_CHECK,
   payload=JSONObject().put("tiktok_profile_observe",true).put("posting_account",binding.handle)
    .put("posting_shop",binding.shop).put("owner_always_on",alwaysOn()),
   baseValueKes=30.0,deadline=now+15*60_000L,urgencyHalfLifeHours=0.25,
   estimatedScreenSeconds=45,requires=setOf(Capability.SCREEN,Capability.NETWORK),riskTier=RiskTier.LOW))
 }
}
