<?php
namespace Tests\Feature;
use Tests\TestCase;
use App\Models\AgentDevice;
use App\Http\Controllers\Api\AgentPublicationController;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Str;
class AmaraPublicationCoordinationTest extends TestCase {
 use \IsolatedPublicationApplication;
 protected function setUp():void {
  parent::setUp();config(['database.default'=>'sqlite','database.connections.sqlite.database'=>':memory:','cache.default'=>'array']);DB::purge('sqlite');
  (require __DIR__.'/../fixtures/2026_08_20_053000_create_agent_tables.php')->up();
  (require database_path('migrations/2026_10_19_000001_add_amara_publication_coordination.php'))->up();
  (require database_path('migrations/2026_10_20_000001_add_youtube_uncertainty_identity.php'))->up();
  Route::post('/_test/publication',[AgentPublicationController::class,'coordinate']);
  $channel=DB::table('amara_publication_channels')->insertGetId(['handle'=>'@catalogue']);
  foreach(['a','b','unapproved'] as $id) {
   $d=AgentDevice::create(['device_id'=>$id,'business_name'=>'Test','agent_token_hash'=>hash('sha256','token-'.$id)]);
   if($id!=='unapproved')DB::table('amara_publication_grants')->insert(['channel_id'=>$channel,'agent_device_id'=>$d->id,'shop_scope'=>$id.':1']);
  }
 }
 private function payload($device='a',$media='a'):array {return ['device_id'=>$device,'operation'=>'acquire','channel'=>'@catalogue','shop_scope'=>$device.':1','claim_id'=>(string)Str::uuid(),'lease_token'=>Str::random(48),'work_hash'=>str_repeat($device==='a'?'a':'b',64),'media_sha256'=>str_repeat($media,64)];}
 private function callApi(array $p,$token=null) {return $this->postJson('/_test/publication',$p,['Authorization'=>'Bearer '.($token??'token-'.$p['device_id'])]);}
 public function test_auth_scope_and_explicit_channel_grant_are_required():void {
  $p=$this->payload();$this->callApi($p,'wrong')->assertUnauthorized();
  $q=$p;$q['shop_scope']='other:1';$this->callApi($q)->assertForbidden();
  $this->callApi($this->payload('unapproved'))->assertForbidden();
  $q=$p;$q['channel']='@unregistered';$this->callApi($q)->assertForbidden();
  $this->assertSame(0,DB::table('amara_publication_claims')->count());
 }
 public function test_two_devices_cannot_hold_the_same_destination_and_stale_tokens_cannot_arm():void {
  $a=$this->payload();$b=$this->payload('b','b');
  $this->callApi($a)->assertOk()->assertJsonPath('allowed',true);
  $this->callApi($a)->assertOk()->assertJsonPath('allowed',true);
  $this->callApi($b)->assertOk()->assertJsonPath('allowed',false);
  $bad=$a;$bad['lease_token']=str_repeat('x',48);$bad['operation']='arm';$this->callApi($bad)->assertConflict();
  $bad=$a;$bad['media_sha256']=str_repeat('b',64);$this->callApi($bad)->assertConflict();
  $a['operation']='arm';$this->callApi($a)->assertOk()->assertJsonPath('state','ACTING');
  $this->travel(11)->minutes();$this->callApi($b)->assertOk()->assertJsonPath('allowed',false);
 }
 public function test_only_undispatched_preparation_lease_expires():void {
  $a=$this->payload();$b=$this->payload('b','b');$this->callApi($a)->assertOk();$this->travel(11)->minutes();
  $this->callApi($b)->assertOk()->assertJsonPath('allowed',true);
  $a['operation']='arm';$this->callApi($a)->assertOk()->assertJsonPath('allowed',false);
  $this->assertSame('EXPIRED',DB::table('amara_publication_claims')->where('id',$a['claim_id'])->value('state'));
 }
 public function test_uncertain_effect_holds_channel_and_verified_effect_blocks_same_media_on_other_phone():void {
  $a=$this->payload();$this->callApi($a)->assertOk();$a['operation']='arm';$this->callApi($a)->assertOk();
  $a['operation']='finish';$a['outcome']='uncertain';$this->callApi($a)->assertOk()->assertJsonPath('state','UNCERTAIN');
  $b=$this->payload('b','b');$this->travel(1)->days();$this->callApi($b)->assertOk()->assertJsonPath('allowed',false);
  $a['outcome']='not_dispatched';$a['external_trigger_dispatched']=false;$this->callApi($a)->assertUnprocessable();
  $a['outcome']='verified';$this->callApi($a)->assertUnprocessable();$a['evidence_hash']=str_repeat('f',64);
  $this->callApi($a)->assertOk()->assertJsonPath('state','VERIFIED');
  $same=$this->payload('b');$this->callApi($same)->assertOk()->assertJsonPath('state','MEDIA_ALREADY_DISPATCHED');
  $this->callApi($b)->assertOk()->assertJsonPath('allowed',true);
  $this->assertSame(2,DB::table('amara_publication_claims')->count());
 }
 public function test_proven_no_dispatch_releases_only_its_own_lock_and_keeps_claim_history():void {
  $a=$this->payload();$this->callApi($a)->assertOk();$a['operation']='arm';$this->callApi($a)->assertOk();
  $a['operation']='finish';$a['outcome']='not_dispatched';$this->callApi($a)->assertUnprocessable();
  $a['external_trigger_dispatched']=true;$this->callApi($a)->assertUnprocessable();
  $a['external_trigger_dispatched']=false;$this->callApi($a)->assertOk()->assertJsonPath('state','NOT_DISPATCHED');
  $b=$this->payload('b','b');$this->callApi($b)->assertOk()->assertJsonPath('allowed',true);
  $this->callApi($a)->assertOk()->assertJsonPath('state','NOT_DISPATCHED');
  $this->assertSame($b['claim_id'],DB::table('amara_publication_channels')->value('busy_claim_id'));
  $a['outcome']='verified';$a['evidence_hash']=str_repeat('f',64);$this->callApi($a)->assertOk()->assertJsonPath('allowed',false);
 }

 private function v2($device='a',$media='a',$content='c'):array {
  return array_merge($this->payload($device,$media),['isolation_version'=>2,'content_identity'=>str_repeat($content,64),'work_hash'=>hash('sha256',(string)Str::uuid())]);
 }
 private function uncertain(array $p):array {
  $this->callApi($p)->assertOk()->assertJsonPath('allowed',true)->assertJsonPath('isolation_version',2);
  $p['operation']='arm';$this->callApi($p)->assertOk()->assertJsonPath('allowed',true);
  $p['operation']='finish';$p['outcome']='uncertain';$this->callApi($p)->assertOk()->assertJsonPath('state','UNCERTAIN');return $p;
 }
 public function test_v2_uncertainty_keeps_original_record_and_allows_distinct_content():void {
  $a=$this->uncertain($this->v2());$b=$this->v2('b','b','d');
  $this->callApi($b)->assertOk()->assertJsonPath('allowed',true);
  $this->assertSame('UNCERTAIN',DB::table('amara_publication_claims')->where('id',$a['claim_id'])->value('state'));
  $this->assertSame($b['claim_id'],DB::table('amara_publication_channels')->value('busy_claim_id'));
  $this->assertSame(2,DB::table('amara_publication_claims')->count());
 }
 public function test_v2_does_not_replay_work_when_media_and_content_change():void {
  $a=$this->uncertain($this->v2());$b=$this->v2('b','b','d');$b['work_hash']=$a['work_hash'];
  $this->callApi($b)->assertOk()->assertJsonPath('state','WORK_ALREADY_DISPATCHED');
 }
 public function test_v2_does_not_replay_same_semantic_content_with_new_work_and_media():void {
  $this->uncertain($this->v2());$this->callApi($this->v2('b','b'))->assertOk()->assertJsonPath('state','CONTENT_ALREADY_DISPATCHED');
 }
 public function test_v2_does_not_replay_media_when_work_and_content_change():void {
  $this->uncertain($this->v2());$this->callApi($this->v2('b','a','d'))->assertOk()->assertJsonPath('state','MEDIA_ALREADY_DISPATCHED');
 }
 public function test_v2_still_serializes_active_upload_and_never_expires_it():void {
  $a=$this->v2();$this->callApi($a)->assertOk();$a['operation']='arm';$this->callApi($a)->assertOk();
  $this->travel(2)->days();$this->callApi($this->v2('b','b','d'))->assertOk()->assertJsonPath('allowed',false);
 }
 public function test_legacy_uncertainty_cannot_be_bypassed_by_v2_or_time():void {
  $a=$this->payload();$this->callApi($a)->assertOk();$a['operation']='arm';$this->callApi($a)->assertOk();
  $a['operation']='finish';$a['outcome']='uncertain';$this->callApi($a)->assertOk();$this->travel(2)->days();
  $this->callApi($this->v2('b','b','d'))->assertOk()->assertJsonPath('state','LEGACY_UNCERTAINTY_REVIEW');
  $this->assertSame($a['claim_id'],DB::table('amara_publication_channels')->value('busy_claim_id'));
 }
 public function test_v1_cannot_bypass_v2_uncertainty_and_claim_version_cannot_change():void {
  $a=$this->uncertain($this->v2());$this->callApi($this->payload('b','b'))->assertOk()->assertJsonPath('allowed',false);
  unset($a['isolation_version'],$a['content_identity']);$this->callApi($a)->assertConflict();
 }
 public function test_lost_uncertain_ack_and_late_verified_proof_do_not_release_another_upload():void {
  $a=$this->uncertain($this->v2());$b=$this->v2('b','b','d');$this->callApi($b)->assertOk()->assertJsonPath('allowed',true);
  $this->callApi($a)->assertOk()->assertJsonPath('allowed',true);
  $a['outcome']='verified';$a['evidence_hash']=str_repeat('f',64);$this->callApi($a)->assertOk()->assertJsonPath('allowed',true);
  $this->assertSame($b['claim_id'],DB::table('amara_publication_channels')->value('busy_claim_id'));
 }
 public function test_v2_requires_content_identity_and_original_grants():void {
  $p=$this->v2();unset($p['content_identity']);$this->callApi($p)->assertUnprocessable();
  $p=$this->v2();$p['shop_scope']='b:1';$this->callApi($p)->assertForbidden();
  $p=$this->v2();$p['isolation_version']=3;$this->callApi($p)->assertUnprocessable();
 }

 public function test_expired_preparation_followed_by_duplicate_rejection_does_not_poison_destination():void {
  $a=$this->v2();$this->callApi($a)->assertOk();$a['operation']='arm';$this->callApi($a)->assertOk();
  $a['operation']='finish';$a['outcome']='verified';$a['evidence_hash']=str_repeat('f',64);$this->callApi($a)->assertOk();
  $b=$this->v2('b','b','d');$this->callApi($b)->assertOk();$this->travel(11)->minutes();
  $this->callApi($this->v2('a','a','c'))->assertOk()->assertJsonPath('state','MEDIA_ALREADY_DISPATCHED');
  $this->assertNull(DB::table('amara_publication_channels')->value('busy_claim_id'));
  $this->callApi($this->v2('a','e','e'))->assertOk()->assertJsonPath('allowed',true);
 }

 private function legacyRecoveryFixture():array {
  $p=$this->payload();$this->callApi($p)->assertOk();$p['operation']='arm';$this->callApi($p)->assertOk();
  $p['operation']='finish';$p['outcome']='uncertain';$this->callApi($p)->assertOk();
  $e=['effect_key_hash'=>$p['work_hash'],'capability_hash'=>hash('sha256','post_youtube_short'),
   'target_hash'=>hash('sha256','@catalogue'),'content_hash_hash'=>hash('sha256','content'),
   'created_at_hash'=>hash('sha256','1000'),'updated_at_hash'=>hash('sha256','2000'),
   'original_evidence_hash'=>hash('sha256','original'),'proof_hash'=>hash('sha256','approved proof'),
   'shop_scope_hash'=>hash('sha256','a:1'),'media_sha256'=>$p['media_sha256']];
  $fields=['effect_key_hash','capability_hash','target_hash','content_hash_hash','created_at_hash','updated_at_hash','original_evidence_hash'];
  $manifest=[hash('sha256',implode('|',array_map(fn($k)=>$e[$k],$fields)))=>$e['proof_hash']];
  return [$p,$e,$manifest];
 }
 public function test_approved_legacy_proof_dry_run_never_changes_the_hold():void {
  [$p,$e,$manifest]=$this->legacyRecoveryFixture();
  $result=(new \App\Services\ApprovedYouTubeClaimRecovery(DB::connection(),$manifest))->reconcile($e);
  $this->assertFalse($result['committed']);$this->assertTrue($result['would_release_own_busy_pointer']);
  $this->assertSame('UNCERTAIN',DB::table('amara_publication_claims')->where('id',$p['claim_id'])->value('state'));
  $this->assertSame($p['claim_id'],DB::table('amara_publication_channels')->value('busy_claim_id'));
 }
 public function test_approved_legacy_proof_requires_exact_manifest_and_claim_binding():void {
  [$p,$e,$manifest]=$this->legacyRecoveryFixture();$recovery=new \App\Services\ApprovedYouTubeClaimRecovery(DB::connection(),$manifest);
  foreach(['effect_key_hash','capability_hash','target_hash','content_hash_hash','created_at_hash','updated_at_hash','original_evidence_hash','proof_hash','shop_scope_hash','media_sha256'] as $field) {
   $bad=$e;$bad[$field]=str_repeat('f',64);
   try{$recovery->reconcile($bad,true,hash('sha256',$p['claim_id']));$this->fail('Altered envelope accepted: '.$field);}catch(\RuntimeException $exception){$this->assertNotEmpty($exception->getMessage());}
  }
  $this->assertSame('UNCERTAIN',DB::table('amara_publication_claims')->where('id',$p['claim_id'])->value('state'));
 }
 public function test_reviewed_legacy_reconciliation_preserves_history_and_cannot_clear_another_claim():void {
  [$p,$e,$manifest]=$this->legacyRecoveryFixture();$recovery=new \App\Services\ApprovedYouTubeClaimRecovery(DB::connection(),$manifest);
  try{$recovery->reconcile($e,true);$this->fail('Missing reviewed claim hash');}catch(\RuntimeException $exception){}
  $result=$recovery->reconcile($e,true,hash('sha256',$p['claim_id']));$this->assertTrue($result['committed']);
  $this->assertSame('VERIFIED',DB::table('amara_publication_claims')->where('id',$p['claim_id'])->value('state'));
  $this->assertSame(1,DB::table('amara_publication_claims')->count());
  $b=$this->payload('b','b');$this->callApi($b)->assertOk()->assertJsonPath('allowed',true);
  $recovery->reconcile($e,true,hash('sha256',$p['claim_id']));
  $this->assertSame($b['claim_id'],DB::table('amara_publication_channels')->value('busy_claim_id'));
 }

 private function quotaDispatch($device,$media,$content,$outcome='verified'):array {
  $p=$this->v2($device,$media,$content);$this->callApi($p)->assertOk()->assertJsonPath('allowed',true)->assertJsonPath('youtube_quota_version',1)->assertJsonPath('youtube_24h_cap',2);
  $p['operation']='arm';$this->callApi($p)->assertOk()->assertJsonPath('allowed',true);
  $p['operation']='finish';$p['outcome']=$outcome;
  if($outcome==='verified')$p['evidence_hash']=str_repeat('f',64);
  if($outcome==='not_dispatched')$p['external_trigger_dispatched']=false;
  $this->callApi($p)->assertOk()->assertJsonPath('allowed',true);return $p;
 }
 public function test_shared_quota_counts_two_devices_and_does_not_reset_at_midnight():void {
  $this->travelTo(\Illuminate\Support\Carbon::parse('2026-10-28 23:55:00'));
  $this->quotaDispatch('a','a','c');$this->quotaDispatch('b','b','d','uncertain');$this->travel(10)->minutes();
  $p=$this->v2('a','e','f');$this->callApi($p)->assertOk()->assertJsonPath('allowed',true);
  $p['operation']='arm';$this->callApi($p)->assertOk()->assertJsonPath('allowed',false)->assertJsonPath('state','RATE_CAP');
  $this->assertSame('PREPARING',DB::table('amara_publication_claims')->where('id',$p['claim_id'])->value('state'));
  $this->callApi($p)->assertOk()->assertJsonPath('state','RATE_CAP');
 }
 public function test_quota_window_expires_only_after_24_hours_and_preparation_is_not_consumed():void {
  $this->travelTo(now()->startOfSecond());
  $this->quotaDispatch('a','a','c');$this->quotaDispatch('b','b','d');
  $p=$this->v2('a','e','f');$this->callApi($p)->assertOk();$p['operation']='arm';$this->callApi($p)->assertJsonPath('state','RATE_CAP');
  $this->travel(24)->hours();$fresh=$this->v2('b','8','9');$this->callApi($fresh)->assertJsonPath('allowed',true);
  $fresh['operation']='arm';$this->callApi($fresh)->assertJsonPath('state','RATE_CAP');
  $this->travel(1)->seconds();$this->callApi($fresh)->assertJsonPath('allowed',true)->assertJsonPath('state','ACTING');
 }
 public function test_proven_not_dispatched_does_not_spend_shared_quota():void {
  $this->quotaDispatch('a','a','c','not_dispatched');$this->quotaDispatch('b','b','d','not_dispatched');
  $this->quotaDispatch('a','e','f');$this->quotaDispatch('b','8','9');
  $p=$this->payload('a','7');$p['work_hash']=str_repeat('6',64);$this->callApi($p)->assertJsonPath('allowed',true);
  $p['operation']='arm';$this->callApi($p)->assertJsonPath('state','RATE_CAP'); // legacy client also bounded
 }
 public function test_late_verification_conservatively_extends_the_shared_reservation():void {
  $a=$this->quotaDispatch('a','a','c','uncertain');$this->quotaDispatch('b','b','d');$this->travel(2)->days();
  $a['operation']='finish';$a['outcome']='verified';$a['evidence_hash']=str_repeat('f',64);$this->callApi($a)->assertJsonPath('state','VERIFIED');
  $this->quotaDispatch('a','e','f');$p=$this->v2('b','8','9');$this->callApi($p)->assertJsonPath('allowed',true);
  $p['operation']='arm';$this->callApi($p)->assertJsonPath('state','RATE_CAP');
 }
 public function test_future_timestamps_still_reserve_capacity_and_other_channels_are_independent():void {
  $a=$this->quotaDispatch('a','a','c');$this->travel(2)->days();
  DB::table('amara_publication_claims')->where('id',$a['claim_id'])->update(['updated_at'=>now()->addDays(2)]);
  $this->quotaDispatch('b','b','d');$p=$this->v2('a','e','f');$this->callApi($p)->assertJsonPath('allowed',true);
  $p['operation']='arm';$this->callApi($p)->assertJsonPath('state','RATE_CAP');
  $channel=DB::table('amara_publication_channels')->insertGetId(['handle'=>'@other']);
  DB::table('amara_publication_grants')->insert(['channel_id'=>$channel,'agent_device_id'=>AgentDevice::where('device_id','a')->value('id'),'shop_scope'=>'a:1']);
  $other=$this->v2('a','a','c');$other['channel']='@other';$this->callApi($other)->assertJsonPath('allowed',true);
  $other['operation']='arm';$this->callApi($other)->assertJsonPath('allowed',true);
 }
}
