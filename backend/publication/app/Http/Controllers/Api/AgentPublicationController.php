<?php
namespace App\Http\Controllers\Api;
use App\Http\Controllers\Controller;
use App\Models\AgentDevice;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

/** Active uploads serialize per channel. V2 finished uncertainty permanently
 * quarantines its work/media/content; legacy uncertainty stays channel-wide.
 * Neither protocol expires a possible dispatch into permission to replay. */
class AgentPublicationController extends Controller {
 public function coordinate(Request $request) {
  $p=$request->validate(['device_id'=>'required|string|max:100','operation'=>'required|in:acquire,arm,finish',
   'channel'=>'required|string|max:101','shop_scope'=>'required|string|max:80','claim_id'=>'required|uuid',
   'lease_token'=>'required|string|min:32|max:128','work_hash'=>'required|regex:/^[a-f0-9]{64}$/',
   'media_sha256'=>'required|regex:/^[a-f0-9]{64}$/','outcome'=>'sometimes|in:verified,not_dispatched,uncertain',
   'isolation_version'=>'sometimes|integer|in:2','content_identity'=>'required_with:isolation_version|regex:/^[a-f0-9]{64}$/',
   'external_trigger_dispatched'=>'sometimes|boolean','evidence_hash'=>'sometimes|regex:/^[a-f0-9]{64}$/']);
  $device=AgentDevice::where('device_id',$p['device_id'])->first();$token=$request->bearerToken();
  abort_unless($device && $token && hash_equals($device->agent_token_hash,hash('sha256',$token)),401);
  return DB::transaction(function()use($p,$device){
   $channel=DB::table('amara_publication_channels')->where('handle',strtolower(trim($p['channel'])))->lockForUpdate()->first();
   abort_unless($channel && DB::table('amara_publication_grants')->where('channel_id',$channel->id)->where('agent_device_id',$device->id)->where('shop_scope',$p['shop_scope'])->exists(),403);
   $claim=DB::table('amara_publication_claims')->where('id',$p['claim_id'])->first();
   if($claim) {
    abort_unless($claim->channel_id==$channel->id && $claim->agent_device_id==$device->id &&
     $claim->shop_scope===$p['shop_scope'] && $claim->work_hash===$p['work_hash'] &&
     $claim->media_sha256===$p['media_sha256'] && hash_equals($claim->lease_hash,hash('sha256',$p['lease_token'])),409);
   }
   $version=(int)($p['isolation_version']??1);
   if($claim)abort_unless((int)$claim->isolation_version===$version && ($version===1 || $claim->content_identity===$p['content_identity']),409);
   $reply=fn($allowed,$state)=>response()->json(['allowed'=>$allowed,'state'=>$state,'claim_id'=>$p['claim_id'],'isolation_version'=>$version,'youtube_quota_version'=>1,'youtube_24h_cap'=>2]);
   if($p['operation']==='acquire') {
    if($claim)return $reply($claim->state==='PREPARING' && $channel->busy_claim_id===$claim->id && $claim->expires_at>now()->toDateTimeString(),$claim->state);
    // V1 clients retain the original channel-wide uncertainty protection. V2
    // isolates only fully identified finished uncertainty, never active effects.
    $uncertain=DB::table('amara_publication_claims')->where('channel_id',$channel->id)->where('state','UNCERTAIN')->get();
    foreach($uncertain as $old) {
     if($version===1 || (int)$old->isolation_version!==2 || !$old->content_identity)return $reply(false,'LEGACY_UNCERTAINTY_REVIEW');
    }
    if($channel->busy_claim_id) {
     $busy=DB::table('amara_publication_claims')->where('id',$channel->busy_claim_id)->first();
     if(!$busy)return $reply(false,'COORDINATION_REVIEW');
     if($busy->state==='PREPARING' && $busy->expires_at<=now()->toDateTimeString()) {
      DB::table('amara_publication_claims')->where('id',$busy->id)->update(['state'=>'EXPIRED','updated_at'=>now()]);
      // If subsequent admission rejects duplicate content, an expired preparation
      // must not remain a permanent busy pointer for unrelated work.
      DB::table('amara_publication_channels')->where('id',$channel->id)->where('busy_claim_id',$busy->id)->update(['busy_claim_id'=>null]);
     } else return $reply(false,'CHANNEL_BUSY_OR_UNRESOLVED');
    }
    $prior=DB::table('amara_publication_claims')->where('channel_id',$channel->id)->whereIn('state',['ACTING','UNCERTAIN','VERIFIED']);
    $media=clone $prior;
    if($media->where('media_sha256',$p['media_sha256'])->exists())return $reply(false,'MEDIA_ALREADY_DISPATCHED');
    $work=clone $prior;
    if($work->where('work_hash',$p['work_hash'])->exists())return $reply(false,'WORK_ALREADY_DISPATCHED');
    if($version===2) {
     $content=clone $prior;
     if($content->where('content_identity',$p['content_identity'])->exists())return $reply(false,'CONTENT_ALREADY_DISPATCHED');
    }
    DB::table('amara_publication_claims')->insert(['id'=>$p['claim_id'],'channel_id'=>$channel->id,'agent_device_id'=>$device->id,
     'shop_scope'=>$p['shop_scope'],'work_hash'=>$p['work_hash'],'media_sha256'=>$p['media_sha256'],
     'lease_hash'=>hash('sha256',$p['lease_token']),'isolation_version'=>$version,'content_identity'=>$p['content_identity']??null,'state'=>'PREPARING','expires_at'=>now()->addMinutes(10),'created_at'=>now(),'updated_at'=>now()]);
    DB::table('amara_publication_channels')->where('id',$channel->id)->update(['busy_claim_id'=>$p['claim_id']]);
    return $reply(true,'PREPARING');
   }
   abort_unless($claim,409);
   if($p['operation']==='arm') {
    if($claim->state!=='PREPARING' || $channel->busy_claim_id!==$claim->id || $claim->expires_at<=now()->toDateTimeString())return $reply(false,$claim->state);
    // Existing channel lock serializes this reservation across all granted phones.
    // Late verification conservatively extends the window; no possible dispatch expires
    // into a fresh allowance merely because preparation began on an earlier day.
    $consumed=DB::table('amara_publication_claims')->where('channel_id',$channel->id)
     ->whereIn('state',['ACTING','UNCERTAIN','VERIFIED'])->where('updated_at','>=',now()->subHours(24))->count();
    if($consumed>=2)return $reply(false,'RATE_CAP');
    DB::table('amara_publication_claims')->where('id',$claim->id)->update(['state'=>'ACTING','expires_at'=>null,'updated_at'=>now()]);
    return $reply(true,'ACTING');
   }
   abort_unless(isset($p['outcome']),422);
   $next=['verified'=>'VERIFIED','not_dispatched'=>'NOT_DISPATCHED','uncertain'=>'UNCERTAIN'][$p['outcome']];
   if(in_array($claim->state,['VERIFIED','NOT_DISPATCHED','EXPIRED'],true))return $reply($claim->state===$next,$claim->state);
   abort_unless($channel->busy_claim_id===$claim->id || ($version===2 && $claim->state==='UNCERTAIN' && in_array($next,['VERIFIED','UNCERTAIN'],true)),409);
   if($next==='VERIFIED')abort_unless(in_array($claim->state,['ACTING','UNCERTAIN'],true) && isset($p['evidence_hash']),422);
   if($next==='NOT_DISPATCHED')abort_unless(array_key_exists('external_trigger_dispatched',$p) && $p['external_trigger_dispatched']===false && in_array($claim->state,['PREPARING','ACTING'],true),422);
   if($next==='UNCERTAIN')abort_unless(in_array($claim->state,['ACTING','UNCERTAIN'],true),422);
   DB::table('amara_publication_claims')->where('id',$claim->id)->update(['state'=>$next,'evidence_hash'=>$p['evidence_hash']??null,'expires_at'=>null,'updated_at'=>now()]);
   if($next!=='UNCERTAIN' || $version===2)DB::table('amara_publication_channels')->where('id',$channel->id)->where('busy_claim_id',$claim->id)->update(['busy_claim_id'=>null]);
   return $reply(true,$next);
  },3);
 }
}
