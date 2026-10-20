<?php
namespace Tests\Feature;
use Tests\TestCase;
use App\Models\AgentDevice;
use App\Http\Controllers\Api\AgentPublicationController;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Str;
class AmaraPublicationCoordinationTest extends TestCase {
 protected function setUp():void {
  parent::setUp();config(['database.default'=>'sqlite','database.connections.sqlite.database'=>':memory:','cache.default'=>'array']);DB::purge('sqlite');
  (require database_path('migrations/2026_08_20_053000_create_agent_tables.php'))->up();
  (require database_path('migrations/2026_10_19_000001_add_amara_publication_coordination.php'))->up();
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
}
