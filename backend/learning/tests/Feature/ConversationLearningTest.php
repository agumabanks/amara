<?php
namespace Tests\Feature;

use App\Models\AgentDevice;
use App\Http\Controllers\Api\AgentLearningController;
use App\Http\Controllers\Api\AgentEventController;
use App\Services\AmaraConversationLearning;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Str;
use Tests\TestCase;

class ConversationLearningTest extends TestCase
{
    use \IsolatedPublicationApplication;
    protected function setUp(): void
    {
        parent::setUp();
        config(['database.default'=>'sqlite','database.connections.sqlite.database'=>':memory:','cache.default'=>'array']);
        DB::purge('sqlite');
        (require __DIR__.'/../../../publication/tests/fixtures/2026_08_20_053000_create_agent_tables.php')->up();
        foreach (glob(__DIR__.'/../fixtures/*.php') as $migration) (require $migration)->up();
        Route::get('/_test/insights',[AgentLearningController::class,'insights']);
        Route::post('/_test/events',[AgentEventController::class,'ingest']);
        foreach (['a','b','c'] as $index=>$id) {
            $device=AgentDevice::create(['device_id'=>$id,'agent_token_hash'=>hash('sha256','token-'.$id)]);
            DB::table('agent_shop_bindings')->insert(['agent_device_id'=>$device->id,'revision'=>1,
                'seller_id'=>$index+1,'shop_id'=>$index+2,'shop_name'=>'Synthetic shop',
                'started_at'=>now()->subDay(),'last_verified_at'=>now()]);
        }
    }
    private function event(string $signal='explicit_correction'): array
    {
        return ['schema_version'=>1,'event_id'=>(string)Str::uuid(),'installation_id'=>(string)Str::uuid(),
            'sequence'=>1,'occurred_at'=>now()->subMinute()->toISOString(),'event_type'=>'learning.candidate',
            'binding_revision'=>1,'platform'=>'whatsapp','operation'=>'conversation_context','status'=>'prepared',
            'reason_code'=>$signal,'recipe_version'=>'conversation_learning_1','app_build'=>385,'facts'=>[]];
    }
    private function submit(string $device,array $events) {
        return $this->postJson('/_test/events',['device_id'=>$device,'events'=>$events],['Authorization'=>'Bearer token-'.$device]);
    }
    public function test_search_recovery_hints_require_repeated_recent_verified_readback_for_same_seller(): void
    {
        $event = fn () => array_merge($this->event(), [
            'event_type'=>'brain.trace', 'operation'=>'search_typing', 'recipe_version'=>'search_typing_1',
            'status'=>'verified', 'facts'=>['trace_kind'=>'device_ui','trace_step'=>'search_typing',
                'package_version'=>'2.1','outcome'=>'refocused']]);
        $this->submit('a', [$event(), $event(), $event()])->assertJsonCount(3, 'accepted');
        $learning = new AmaraConversationLearning;
        $this->assertSame(['whatsapp:2.1'], $learning->searchRefocus(1));
        $this->assertSame([], $learning->searchRefocus(2));
        DB::table('agent_events')->update(['occurred_at'=>now()->subDays(2)]);
        $this->assertSame([], $learning->searchRefocus(1));
    }

    public function test_distribution_history_requires_distinct_recent_shop_failures(): void
    {
        $event = fn () => array_merge($this->event('search_navigation_unavailable'), [
            'platform'=>'tiktok','operation'=>'tiktok_comment_reply','status'=>'escalated',
            'recipe_version'=>'distribution_history_1','facts'=>['trace_step'=>'shop_history',
                'outcome'=>'unresolved','elapsed_ms'=>12000,'retry_count'=>4]]);
        $one=$event();
        $old=$event();
        $old['facts']['elapsed_ms']=86400001;
        $unbound=$event();
        $unbound['facts']['trace_step']='device_history';
        $this->submit('a',[$one,$event(),$old,$unbound])->assertJsonCount(4,'accepted');
        $this->submit('a',[$one])->assertJsonCount(1,'duplicates');
        $learning=new AmaraConversationLearning;
        $this->assertFalse($learning->slowCommunitySearch(1,2));
        $this->submit('a',[$event()])->assertJsonCount(1,'accepted');
        $this->assertTrue($learning->slowCommunitySearch(1,2));
        $this->assertFalse($learning->slowCommunitySearch(1,3));
        $this->assertFalse($learning->slowCommunitySearch(2,2));
        $this->getJson('/_test/insights?device_id=a&shop_scope=1:2',['Authorization'=>'Bearer token-a'])
            ->assertJsonPath('slow_community_search',true);
    }

    public function test_authentication_and_current_shop_binding_are_required(): void
    {
        $this->getJson('/_test/insights?device_id=a&shop_scope=1:2')->assertUnauthorized();
        $this->getJson('/_test/insights?device_id=a&shop_scope=2:3',['Authorization'=>'Bearer token-a'])->assertForbidden();
        $this->getJson('/_test/insights?device_id=a&shop_scope=1:2',['Authorization'=>'Bearer token-a'])
            ->assertOk()->assertJsonPath('signals',[])->assertHeader('Cache-Control','no-store, private');
        DB::table('agent_shop_bindings')->where('seller_id',1)->update(['ended_at'=>now()]);
        $this->getJson('/_test/insights?device_id=a&shop_scope=1:2',['Authorization'=>'Bearer token-a'])->assertForbidden();
    }
    public function test_ingestion_is_idempotent_and_private_payloads_are_rejected(): void
    {
        $event=$this->event();
        $this->submit('a',[$event])->assertJsonCount(1,'accepted');
        $this->submit('a',[$event])->assertJsonCount(1,'duplicates');
        $event['event_id']=(string)Str::uuid();$event['facts']['message_text']='private chat';
        $this->submit('a',[$event])->assertJsonPath('rejected.0.code','invalid_facts');
        $this->assertSame(1,DB::table('agent_events')->count());
        $this->assertSame([], (new AmaraConversationLearning)->signals(1,2));
    }
    public function test_shop_patterns_do_not_leak_below_fleet_threshold(): void
    {
        $this->submit('a',[$this->event(),$this->event(),$this->event()])->assertJsonCount(3,'accepted');
        $learning=new AmaraConversationLearning;
        $this->assertSame(['explicit_correction'],$learning->signals(1,2));
        $this->assertSame([],$learning->signals(2,3));
        // One phone cannot create a fleet result by repeating observations.
        $this->submit('a',array_map(fn()=> $this->event(),range(1,12)))->assertJsonCount(12,'accepted');
        $this->assertSame([],$learning->signals(2,3));
    }
    public function test_fleet_requires_distinct_devices_and_excludes_expired_or_wrong_recipe_rows(): void
    {
        foreach (['a','b'] as $device) $this->submit($device,array_map(fn()=> $this->event('identity_question'),range(1,4)))->assertOk();
        $this->assertSame([],(new AmaraConversationLearning)->signals(9,9));
        $this->submit('c',[$this->event('identity_question'),$this->event('identity_question')])->assertOk();
        $this->assertSame(['identity_question'],(new AmaraConversationLearning)->signals(9,9));
        DB::table('agent_events')->where('reason_code','identity_question')->update(['occurred_at'=>now()->subDays(8)]);
        $this->assertSame([],(new AmaraConversationLearning)->signals(9,9));
        DB::table('agent_events')->update(['occurred_at'=>now(),'recipe_version'=>'unreviewed_rule']);
        $this->assertSame([],(new AmaraConversationLearning)->signals(9,9));
    }
}
