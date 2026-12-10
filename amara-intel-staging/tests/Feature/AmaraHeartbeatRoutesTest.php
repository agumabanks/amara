<?php

namespace Tests\Feature;

use App\Models\AgentDevice;
use App\Models\AgentHeartbeat;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Log;
use Tests\TestCase;

class AmaraHeartbeatRoutesTest extends TestCase
{
    public function test_catalogue_budget_is_separate_only_for_verified_devices(): void
    {
        foreach (['a', 'b'] as $id) {
            AgentDevice::create(['device_id' => 'device-'.$id, 'business_name' => 'Shop '.$id,
                'agent_token_hash' => hash('sha256', 'token-'.$id)]);
        }
        $limiter = \Illuminate\Support\Facades\RateLimiter::limiter('api');
        $request = function ($id, $token, $path = '/api/agent/soko/listings') {
            $r = \Illuminate\Http\Request::create($path, 'GET', ['device_id' => 'device-'.$id], [], [], ['REMOTE_ADDR' => '192.0.2.1']);
            $r->headers->set('Authorization', 'Bearer '.$token);
            return $r;
        };
        $a = $limiter($request('a', 'token-a'));
        $b = $limiter($request('b', 'token-b'));
        $invalid = $limiter($request('a', 'token-b'));
        $control = $limiter($request('a', 'token-a', '/api/agent/config/device-a'));
        $this->assertSame(120, $a->maxAttempts);
        $this->assertNotSame($a->key, $b->key);
        $this->assertNotSame($a->key, $control->key);
        $this->assertSame(60, $invalid->maxAttempts);
        $this->assertSame($control->key, $invalid->key);
    }
    protected function setUp(): void
    {
        parent::setUp();
        config(['database.default' => 'sqlite', 'database.connections.sqlite.database' => ':memory:', 'cache.default' => 'array', 'cache.limiter' => 'array']);
        $this->withServerVariables(['REMOTE_ADDR' => '2001:db8::'.bin2hex(random_bytes(8))]);
        DB::purge('sqlite');
        foreach (['2026_08_20_053000_create_agent_tables.php', '2026_08_30_000000_create_agent_heartbeats.php', '2026_09_24_000001_add_observed_fields_to_agent_heartbeats.php', '2026_09_25_000001_add_amara_remote_intelligence.php', '2026_09_25_000002_add_remote_lockout_reason.php', '2026_09_25_000003_add_heartbeat_system_lockout.php', '2026_09_29_000001_add_heartbeat_sample_identity.php', '2026_09_30_000001_add_operational_alerts_to_agent_heartbeats.php'] as $file) {
            (require database_path('migrations/'.$file))->up();
        }
    }

    public function test_recurring_alerts_are_authenticated_private_durable_and_degrade_status(): void
    {
        AgentDevice::create(['device_id' => 'alerts-a', 'business_name' => 'Test', 'agent_token_hash' => hash('sha256', 'alerts-token')]);
        $alert = ['issue_id' => (string) \Illuminate\Support\Str::uuid(), 'kind' => 'TIKTOK_POST_PUBLISH',
            'reason_code' => 'UI_MISMATCH', 'status' => 'open', 'count' => 3, 'last_seen' => now()->toIso8601String()];
        $payload = ['device_id' => 'alerts-a', 'sample_id' => (string) \Illuminate\Support\Str::uuid(),
            'observed_at' => now()->toIso8601String(), 'accessibility_bound' => true, 'operational_alerts' => [$alert]];
        $this->postJson('/api/agent/heartbeat', $payload)->assertUnauthorized();
        $headers = ['Authorization' => 'Bearer alerts-token'];
        $this->postJson('/api/agent/heartbeat', $payload, $headers)->assertCreated();
        $this->postJson('/api/agent/heartbeat', $payload, $headers)->assertCreated();
        $this->assertSame(1, AgentHeartbeat::count());
        $this->getJson('/api/agent/heartbeat/alerts-a', $headers)->assertOk()
            ->assertJsonPath('status', 'degraded')->assertJsonPath('latest_heartbeat.operational_alerts.0.reason_code', 'UI_MISMATCH');
        $payload['operational_alerts'][0]['chat'] = 'private conversation';
        $this->postJson('/api/agent/heartbeat', $payload, $headers)->assertUnprocessable();
        unset($payload['operational_alerts'][0]['chat']);
        $payload['sample_id'] = (string) \Illuminate\Support\Str::uuid();
        $payload['operational_alerts'][0]['status'] = 'resolved';
        $payload['operational_alerts'][0]['count'] = 0;
        $this->postJson('/api/agent/heartbeat', $payload, $headers)->assertCreated();
        $this->getJson('/api/agent/heartbeat/alerts-a', $headers)->assertOk()->assertJsonPath('status', 'healthy');
    }

    public function test_fleet_watch_dry_run_detects_silence_only_for_recent_opted_in_builds(): void
    {
        foreach (['new', 'legacy', 'fresh'] as $id) {
            $d = AgentDevice::create(['device_id' => 'silent-'.$id, 'business_name' => 'Test', 'agent_token_hash' => hash('sha256', 'test-'.$id)]);
            AgentHeartbeat::create(['agent_device_id' => $d->id, 'device_id' => $d->device_id,
                'agent_version' => $id === 'legacy' ? '0.10.88' : '0.10.89',
                'observed_fields' => ['operational_alerts'], 'operational_alerts' => [],
                'reported_at' => $id === 'fresh' ? now() : now()->subMinutes(31)]);
        }
        $this->artisan('amara:watch-fleet --dry-run')->expectsOutput('Amara fleet checked; stale=1; dry-run')->assertSuccessful();
        $this->assertSame(3, AgentHeartbeat::count());
    }

    public function test_latest_and_history_require_the_matching_device_token(): void
    {
        $device = AgentDevice::create([
            'device_id' => 'device-a', 'business_name' => 'Test shop',
            'agent_token_hash' => hash('sha256', 'token-a'),
        ]);
        AgentDevice::create([
            'device_id' => 'device-b', 'business_name' => 'Other shop',
            'agent_token_hash' => hash('sha256', 'token-b'),
        ]);
        AgentHeartbeat::create([
            'agent_device_id' => $device->id, 'device_id' => 'device-a',
            'agent_version' => '0.10.43', 'accessibility_bound' => true,
            'reported_at' => now(),
        ]);

        foreach (['', 'token-b'] as $token) {
            $headers = $token === '' ? [] : ['Authorization' => 'Bearer '.$token];
            $this->getJson('/api/agent/heartbeat/device-a', $headers)->assertUnauthorized();
            $this->getJson('/api/agent/heartbeat/device-a/history', $headers)->assertUnauthorized();
        }

        $headers = ['Authorization' => 'Bearer token-a'];
        $this->getJson('/api/agent/heartbeat/device-a', $headers)
            ->assertOk()->assertJsonPath('latest_heartbeat.agent_version', '0.10.43');
        $this->getJson('/api/agent/heartbeat/device-a/history?hours=24', $headers)
            ->assertOk()->assertJsonCount(1, 'data');
        $this->getJson('/api/agent/heartbeat/device-a/history?hours=100000', $headers)
            ->assertUnprocessable();
    }

    public function test_heartbeat_write_rejects_cross_device_token_and_accepts_matching_device(): void
    {
        $device = AgentDevice::create([
            'device_id' => 'device-a', 'business_name' => 'Test shop',
            'agent_token_hash' => hash('sha256', 'token-a'),
        ]);
        AgentDevice::create([
            'device_id' => 'device-b', 'business_name' => 'Other shop',
            'agent_token_hash' => hash('sha256', 'token-b'),
        ]);
        $payload = [
            'device_id' => 'device-a', 'agent_version' => '0.10.44',
            'accessibility_bound' => true, 'pending_tasks' => 7,
            'battery_level' => 64, 'is_charging' => false,
        ];
        $this->postJson('/api/agent/heartbeat', $payload,
            ['Authorization' => 'Bearer token-b'])->assertUnauthorized();
        $this->assertSame(0, AgentHeartbeat::count());

        $this->postJson('/api/agent/heartbeat', $payload,
            ['Authorization' => 'Bearer token-a'])->assertCreated()->assertJsonPath('received', true);
        $heartbeat = AgentHeartbeat::sole();
        $this->assertSame($device->id, $heartbeat->agent_device_id);
        $this->assertSame(7, $heartbeat->pending_tasks);
        $this->assertSame(64, $heartbeat->battery_level);
        $this->assertContains('accessibility_bound', $heartbeat->observed_fields);
        $this->assertNotContains('groq_healthy', $heartbeat->observed_fields);
        $this->getJson('/api/agent/heartbeat/device-a', ['Authorization' => 'Bearer token-a'])
            ->assertOk()->assertJsonPath('latest_heartbeat.groq_healthy', null);
    }

    public function test_status_distinguishes_unknown_recent_degraded_and_stale_heartbeats(): void
    {
        $device = AgentDevice::create([
            'device_id' => 'device-a', 'business_name' => 'Test shop',
            'agent_token_hash' => hash('sha256', 'token-a'),
        ]);
        $headers = ['Authorization' => 'Bearer token-a'];

        $this->getJson('/api/agent/status/device-a')->assertUnauthorized();

        $this->getJson('/api/agent/status/device-a', $headers)
            ->assertOk()->assertHeader('Cache-Control', 'no-store, private')->assertJsonPath('active', null)
            ->assertJsonPath('availability.state', 'unknown');

        $heartbeat = AgentHeartbeat::create([
            'agent_device_id' => $device->id, 'device_id' => 'device-a',
            'accessibility_bound' => false, 'observed_fields' => ['accessibility_bound'],
            'reported_at' => now()->subMinutes(3),
        ]);
        $this->getJson('/api/agent/status/device-a', $headers)
            ->assertOk()->assertJsonPath('active', true)
            ->assertJsonPath('availability.state', 'degraded');

        $heartbeat->update(['reported_at' => now()->subMinutes(16)]);
        $this->getJson('/api/agent/status/device-a', $headers)
            ->assertOk()->assertJsonPath('active', false)
            ->assertJsonPath('availability.state', 'stale');
        $this->getJson('/api/agent/heartbeat/device-a', $headers)
            ->assertOk()->assertJsonPath('status', 'stale');
    }

    public function test_legacy_heartbeat_does_not_present_defaulted_false_as_observed_health(): void
    {
        $device = AgentDevice::create([
            'device_id' => 'device-a', 'business_name' => 'Test shop',
            'agent_token_hash' => hash('sha256', 'token-a'),
        ]);
        AgentHeartbeat::create([
            'agent_device_id' => $device->id, 'device_id' => 'device-a',
            'reported_at' => now(),
        ]);
        $headers = ['Authorization' => 'Bearer token-a'];
        $this->getJson('/api/agent/status/device-a', $headers)
            ->assertOk()->assertJsonPath('availability.state', 'online');
        $this->getJson('/api/agent/heartbeat/device-a', $headers)
            ->assertOk()->assertJsonPath('latest_heartbeat.accessibility_bound', null)
            ->assertJsonPath('latest_heartbeat.pending_tasks', null);
    }

    public function test_config_failure_logs_the_client_reference_without_secrets(): void
    {
        AgentDevice::create([
            'device_id' => 'device-a', 'business_name' => 'Test shop',
            'agent_token_hash' => hash('sha256', 'private-token'),
        ]);
        // Force a failure after device authentication, inside the config handler.
        DB::statement('DROP TABLE agent_configs');
        Log::spy();
        $requestId = '54e71040-4a4a-4cd4-925c-78b650e08f18';

        $this->getJson('/api/agent/config/device-a', [
            'Authorization' => 'Bearer private-token',
            'X-Amara-Request-ID' => $requestId,
        ])->assertInternalServerError()->assertHeader('X-Amara-Request-ID', $requestId);

        Log::shouldHaveReceived('error')->withArgs(function ($message, $context) use ($requestId) {
            return $message === 'Amara config request failed'
                && ($context['request_id'] ?? null) === $requestId
                && isset($context['exception_class'])
                && ! str_contains(json_encode($context), 'private-token');
        })->once();
    }

    public function test_config_reference_survives_database_rate_limiter_failure(): void
    {
        config(['cache.default' => 'database', 'cache.limiter' => 'database', 'cache.stores.database.connection' => 'sqlite']);
        app()->forgetInstance(\Illuminate\Cache\RateLimiter::class);
        $requestId = 'acb30fb4-ae8a-43af-bd49-f367900e723a';
        Log::spy();

        $this->getJson('/api/agent/config/device-a', [
            'X-Amara-Request-ID' => $requestId,
        ])->assertInternalServerError()->assertHeader('X-Amara-Request-ID', $requestId);

        Log::shouldHaveReceived('error')->withArgs(fn ($message, $context) =>
            $message === 'Amara config request failed'
                && ($context['request_id'] ?? null) === $requestId
                && ($context['status'] ?? null) === 500
        )->once();
    }
}
