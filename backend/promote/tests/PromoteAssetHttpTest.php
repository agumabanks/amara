<?php

use App\Models\AgentDevice;
use App\Services\VerifiedTerminalIdentity;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Str;
use Tests\TestCase;

require_once __DIR__.'/../app/Services/PromoteAssetLibrary.php';
require_once __DIR__.'/../app/Services/PromoteCreativePreparation.php';
require_once __DIR__.'/../app/Http/Controllers/Api/PromoteAssetController.php';

final class PromoteAssetHttpTest extends TestCase
{
    private string $dir;

    private $key;

    protected function setUp(): void
    {
        parent::setUp();
        $this->dir = sys_get_temp_dir().'/amara-http-'.bin2hex(random_bytes(6));
        mkdir($this->dir, 0700);
        config(['database.default' => 'sqlite', 'database.connections.sqlite.database' => ':memory:',
            'amara.promote_storage_root' => $this->dir]);
        DB::purge('sqlite');
        foreach (['2026_08_20_053000_create_agent_tables.php', '2026_09_13_120000_add_agent_device_management.php',
            '2026_09_13_140000_add_observed_terminal_shop.php', '2026_09_24_000002_add_agent_shop_bindings.php'] as $migration) {
            (require database_path('migrations/'.$migration))->up();
        }
        $device = AgentDevice::create(['device_id' => 'fixture', 'agent_token_hash' => hash('sha256', 'test-token')]);
        $device->shopBindings()->create(['revision' => 1, 'seller_id' => 72, 'shop_id' => 18, 'shop_name' => 'Fixture',
            'started_at' => now(), 'last_verified_at' => now()]);
        $device->forceFill(['binding_revision' => 1])->save();
        $this->key = openssl_pkey_new(['private_key_bits' => 2048]);
        $this->app->instance(VerifiedTerminalIdentity::class, new VerifiedTerminalIdentity(openssl_pkey_get_details($this->key)['key']));
        Route::prefix('fixture')->group(__DIR__.'/../asset-routes.php');
    }

    protected function tearDown(): void
    {
        foreach (glob($this->dir.'/*') as $path) {
            unlink($path);
        }
        rmdir($this->dir);
        parent::tearDown();
    }

    private function headers(int $shop): array
    {
        $base = fn ($bytes) => rtrim(strtr(base64_encode($bytes), '+/', '-_'), '=');
        $claims = $base(json_encode(['seller_id' => 72, 'shop_id' => $shop, 'shop_name' => 'Fixture', 'aud' => 'amara-shop-read',
            'iat' => time(), 'exp' => time() + 120]));
        openssl_sign($claims, $signature, $this->key, OPENSSL_ALGO_SHA256);

        return ['Authorization' => 'Bearer test-token', 'X-Terminal-Identity' => $claims.'.'.$base($signature), 'Accept' => 'application/json'];
    }

    public function test_authenticated_shop_uploads_and_retrieves_all_five_outputs(): void
    {
        $uri = '/fixture/promote-assets';
        $id = (string) Str::uuid();
        $this->getJson($uri.'?device_id=fixture')->assertUnauthorized();
        $this->getJson($uri.'?device_id=fixture', $this->headers(19))->assertForbidden();
        $data = ['device_id' => 'fixture', 'brief_id' => $id, 'title' => 'Salon booking', 'price' => 'UGX 45,000', 'hours' => 6,
            'asset' => UploadedFile::fake()->image('poster.jpg', 80, 120)];
        $result = $this->post($uri, $data, $this->headers(18))->assertOk()->assertJsonPath('brief_id', $id)
            ->assertJsonPath('limit_bytes', 2000000000);
        $this->getJson($uri.'?device_id=fixture', $this->headers(18))->assertOk()->assertJsonPath('offers.0.id', $id);
        foreach (['youtube_shorts' => 'short_digest', 'instagram_reels' => 'portrait_digest', 'tiktok' => 'portrait_digest',
            'whatsapp_groups' => 'original_digest', 'whatsapp_status' => 'original_digest'] as $channel => $key) {
            $response = $this->get("$uri/$id/$channel?device_id=fixture", $this->headers(18))->assertOk();
            self::assertSame($result->json($key), hash('sha256', $response->getContent()));
        }
        self::assertNotSame($result->json('portrait_digest'), $result->json('short_digest'));
        $this->get("$uri/$id/youtube_shorts?device_id=fixture", $this->headers(19))->assertForbidden();
    }
}
