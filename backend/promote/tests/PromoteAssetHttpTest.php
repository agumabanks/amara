<?php

use App\Models\AgentDevice;
use App\Services\VerifiedTerminalIdentity;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Str;
use Tests\TestCase;

require_once __DIR__.'/../app/Services/PromoteAssetLibrary.php';
require_once __DIR__.'/../app/Services/PromoteFrame.php';
require_once __DIR__.'/../app/Services/PromoteStudioComposition.php';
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

    public function test_movie_design_preserves_audio_and_places_motion_inside_the_selected_poster(): void
    {
        $movie = $this->dir.'/source.mp4';
        $poster = $this->dir.'/design.jpg';
        $run = function (array $command) {
            $process = new \Symfony\Component\Process\Process($command);
            $process->mustRun();
            return $process->getOutput();
        };
        $run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=blue:s=96x64:r=12',
            '-f', 'lavfi', '-i', 'sine=frequency=440', '-t', '1', '-threads', '1', '-c:v', 'libx264', '-c:a', 'aac', $movie]);
        $run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=red:s=720x1280', '-frames:v', '1', '-threads', '1', $poster]);
        $preview = $this->post('/fixture/promote-assets', ['device_id' => 'fixture', 'render_preview' => '1',
            'movie_y' => 288, 'clip_index' => 1, 'clip' => new UploadedFile($movie, 'clip.mp4', null, null, true),
            'slides' => [new UploadedFile($poster, 'first.jpg', null, null, true), new UploadedFile($poster, 'second.jpg', null, null, true)]],
            $this->headers(18))->assertOk()->assertHeader('Content-Type', 'video/mp4');
        $this->getJson('/fixture/promote-assets?device_id=fixture', $this->headers(18))->assertJsonCount(0, 'offers');
        $review = $this->dir.'/review.mp4';
        file_put_contents($review, $preview->getContent());
        $preview->assertHeader('X-Content-SHA256', hash_file('sha256', $review));
        $meta = json_decode($run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_type:format=duration', '-of', 'json', $review]), true);
        self::assertEqualsWithDelta(3.5, (float) $meta['format']['duration'], 0.1);
        self::assertContains('audio', array_column($meta['streams'], 'codec_type'));
        foreach (['1' => 0, '3' => 2] as $at => $dominant) {
            $pixel = $run(['ffmpeg', '-v', 'error', '-ss', (string) $at, '-i', $review, '-vf', 'crop=2:2:360:400',
                '-frames:v', '1', '-pix_fmt', 'rgb24', '-threads', '1', '-f', 'rawvideo', '-']);
            self::assertGreaterThan(220, ord($pixel[$dominant]));
        }
        $paced = $this->post('/fixture/promote-assets', ['device_id' => 'fixture', 'render_preview' => '1',
            'movie_y' => 288, 'photo_seconds' => 4, 'clip_index' => 1,
            'clip' => new UploadedFile($movie, 'clip.mp4', null, null, true),
            'slides' => [new UploadedFile($poster, 'first.jpg', null, null, true), new UploadedFile($poster, 'second.jpg', null, null, true)]],
            $this->headers(18))->assertOk();
        file_put_contents($review, $paced->getContent());
        $meta = json_decode($run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'json', $review]), true);
        self::assertEqualsWithDelta(5.0, (float) $meta['format']['duration'], 0.1);
        $this->post('/fixture/promote-assets', ['device_id' => 'fixture', 'render_preview' => '1',
            'movie_y' => 288, 'photo_seconds' => 99,
            'slides' => [new UploadedFile($poster, 'first.jpg', null, null, true)]],
            $this->headers(18))->assertUnprocessable();
        $id = (string) Str::uuid();
        $uri = '/fixture/promote-assets';
        $this->post($uri, ['device_id' => 'fixture', 'brief_id' => $id, 'title' => 'Demo', 'hours' => 1,
            'movie_y' => 288, 'asset' => new UploadedFile($movie, 'clip.mp4', null, null, true),
            'poster' => new UploadedFile($poster, 'layout.jpg', null, null, true)], $this->headers(18))->assertOk()->assertJsonPath('design_applied', true);
        $bytes = $this->get("$uri/$id/whatsapp_groups?device_id=fixture", $this->headers(18))->assertOk()->getContent();
        $out = $this->dir.'/result.mp4';
        file_put_contents($out, $bytes);
        self::assertStringContainsString('audio', $run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_type', $out]));
        $pixels = $run(['ffmpeg', '-v', 'error', '-i', $out, '-frames:v', '1', '-pix_fmt', 'rgb24', '-threads', '1', '-f', 'rawvideo', '-']);
        self::assertSame(720*1280*3, strlen($pixels));
        foreach ([100 => 0, 400 => 2, 1000 => 0] as $y => $channel) {
            self::assertGreaterThan(220, ord($pixels[($y*720+360)*3+$channel]));
        }
    }

    public function test_responsive_exports_retain_exact_approved_bytes_for_each_bound_channel(): void
    {
        $wide=$this->dir.'/wide.mp4';$portrait=$this->dir.'/portrait.mp4';
        foreach([[$wide,'1440x810','blue'],[$portrait,'1080x1920','red']] as [$path,$size,$colour]) {
            (new \Symfony\Component\Process\Process(['ffmpeg','-v','error','-f','lavfi','-i',"color=$colour:s=$size:r=24",'-t','0.5',
                '-c:v','libx264','-threads','1','-pix_fmt','yuv420p',$path]))->mustRun();
        }
        $id=(string)Str::uuid();$uri='/fixture/promote-assets';
        $data=['device_id'=>'fixture','brief_id'=>$id,'title'=>'Sample offer','hours'=>1,
            'asset'=>new UploadedFile($wide,'wide.mp4',null,null,true),'portrait_asset'=>new UploadedFile($portrait,'portrait.mp4',null,null,true)];
        $saved=$this->post($uri,$data,$this->headers(18))->assertOk()->assertJsonPath('portrait_approved',true);
        $saved->assertJsonPath('original_digest',hash_file('sha256',$wide))->assertJsonPath('portrait_digest',hash_file('sha256',$portrait))
            ->assertJsonPath('status_digest',hash_file('sha256',$portrait));
        foreach(['whatsapp_groups'=>$wide,'whatsapp_status'=>$portrait,'tiktok'=>$portrait,'instagram_reels'=>$portrait] as $channel=>$file) {
            $bytes=$this->get("$uri/$id/$channel?device_id=fixture",$this->headers(18))->assertOk()->getContent();
            self::assertSame(file_get_contents($file),$bytes);
        }
        $this->post($uri,$data,$this->headers(18))->assertOk();
        $data['brief_id']=(string)Str::uuid();$data['portrait_asset']=new UploadedFile($wide,'wrong-aspect.mp4',null,null,true);
        $this->post($uri,$data,$this->headers(18))->assertUnprocessable();
    }

    public function test_studio_review_accepts_layered_photos_and_rejects_malformed_edits(): void
    {
        $base = "$this->dir/canvas.jpg";
        $overlay = "$this->dir/copy.png";
        $image = imagecreatetruecolor(1080, 1080);
        imagejpeg($image, $base);
        imagesavealpha($image, true);
        imagealphablending($image, false);
        imagefill($image, 0, 0, imagecolorallocatealpha($image, 0, 0, 0, 127));
        imagepng($image, $overlay);
        $fields = [
            'device_id'=>'fixture', 'render_preview'=>'1', 'layout_version'=>'3', 'aspect'=>'square',
            'family'=>0, 'matte'=>'ffffff', 'photo_seconds'=>1.5, 'movie_y'=>0, 'arrangement'=>'single',
            'transition'=>'cut', 'treatment'=>'clean', 'motion'=>'gentle', 'scene_edits'=>'[{}]', 'clip_indexes'=>'[]',
            'slides'=>[new UploadedFile($base,'canvas.jpg','image/jpeg',null,true)],
            'overlays'=>[new UploadedFile($overlay,'copy.png','image/png',null,true)],
        ];
        $headers = $this->headers(18);
        $this->post('/fixture/promote-assets', array_replace($fields, ['clip_indexes'=>'42']), $headers)->assertStatus(422);
        $result = $this->post('/fixture/promote-assets', $fields, $headers)->assertOk()->assertHeader('Content-Type','video/mp4');
        $result->assertHeader('X-Content-SHA256', hash('sha256', $result->getContent()));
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
