<?php

namespace Tests\Feature;

use App\Models\AgentDevice;
use App\Services\AmaraDistributionEvidence;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

require_once __DIR__.'/../app/Services/AmaraDistributionEvidence.php';

final class DistributionEvidenceTest extends TestCase
{
    private AgentDevice $device;
    private string $installation;
    private int $sequence=0;

    protected function setUp(): void
    {
        parent::setUp();
        config(['database.default'=>'sqlite','database.connections.sqlite.database'=>':memory:','cache.default'=>'array']);
        DB::purge('sqlite');
        (require __DIR__.'/../../publication/tests/fixtures/2026_08_20_053000_create_agent_tables.php')->up();
        foreach (glob(__DIR__.'/../../learning/tests/fixtures/*.php') as $migration) (require $migration)->up();
        $this->device=AgentDevice::create(['device_id'=>'synthetic','agent_token_hash'=>hash('sha256','test')]);
        $this->device->shopBindings()->create(['revision'=>2,'seller_id'=>3,'shop_id'=>4,'shop_name'=>'Synthetic',
            'started_at'=>now()->subDay(),'last_verified_at'=>now()]);
        $this->installation=(string)Str::uuid();
    }

    private function record(string $effect,string $stage,array $extra=[]): void
    {
        $this->device->events()->create(array_replace([
            'installation_id'=>$this->installation,'event_id'=>(string)Str::uuid(),'effect_id'=>$effect,
            'sequence'=>++$this->sequence,'binding_revision'=>2,'seller_id'=>3,'shop_id'=>4,
            'event_type'=>'effect.'.$stage,'status'=>$stage,'platform'=>'local','operation'=>'post_instagram',
            'app_build'=>516,'occurred_at'=>now()->subMinutes(2),'received_at'=>now(),
            'facts'=>['verification_method'=>'device_verifier'],'canonical_digest'=>str_repeat('e',64),
        ],$extra));
    }

    public function test_scoped_device_effects_dedupe_and_conflicts_stay_uncertain(): void
    {
        $a=(string)Str::uuid();
        $b=(string)Str::uuid();
        foreach ([$a,$b] as $effect) {
            $this->record($effect,'dispatched');
            $this->record($effect,'verified');
            $this->record($effect,'verified');
        }
        $this->record($b,'uncertain');
        foreach ([['binding_revision'=>1],['shop_id'=>99],['seller_id'=>42],
            ['occurred_at'=>now()->subDays(2)],['occurred_at'=>now()->addHour()]] as $change)
            $this->record((string)Str::uuid(),'dispatched',$change);
        $this->record($a,'dispatched',['installation_id'=>(string)Str::uuid()]);
        $this->record((string)Str::uuid(),'verified');
        $this->record((string)Str::uuid(),'claimed');
        $summary=(new AmaraDistributionEvidence)->forDevice($this->device);
        $this->assertSame(['verified'=>1,'uncertain'=>1,'pending'=>1,'dispatches'=>3,'claimsOnly'=>1,
            'unpaired'=>1,'setup'=>null],$summary['Instagram']);
        $this->assertSame(0,$summary['TikTok feed']['dispatches']);
        $this->device->shopBindings()->update(['ended_at'=>now()]);
        $this->assertSame([],(new AmaraDistributionEvidence)->forDevice($this->device));
    }

    public function test_setup_is_time_limited_and_distinct_from_publication(): void
    {
        foreach ([['youtube','review_required',3],['instagram','private_label',1],['whatsapp','group_status_disabled',7]] as [$platform,$code,$hours]) {
            $this->record((string)Str::uuid(),'deferred',['event_type'=>'brain.trace','operation'=>'distribution_setup',
                'platform'=>$platform,'recipe_version'=>'distribution_setup_1','effect_id'=>null,
                'occurred_at'=>now()->subHours($hours),'facts'=>['outcome'=>$code]]);
        }
        $summary=(new AmaraDistributionEvidence)->forDevice($this->device);
        $this->assertSame('Owner review needed',$summary['YouTube Shorts']['setup']);
        $this->assertNull($summary['Instagram']['setup']);
        $this->assertNull($summary['WhatsApp Group Status']['setup']);
        $this->assertSame(0,array_sum(array_column($summary,'dispatches')));
    }
}
