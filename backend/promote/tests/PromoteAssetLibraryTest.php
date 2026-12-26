<?php

use App\Services\PromoteAssetLibrary;
use App\Services\PromoteCreativePreparation;
use PHPUnit\Framework\TestCase;
use Symfony\Component\Process\Process;

require_once __DIR__.'/../app/Services/PromoteAssetLibrary.php';
require_once __DIR__.'/../app/Services/PromoteFrame.php';
require_once __DIR__.'/../app/Services/PromoteCreativePreparation.php';

final class PromoteAssetLibraryTest extends TestCase
{
    private string $dir;

    protected function setUp(): void
    {
        $this->dir = sys_get_temp_dir().'/amara-test-'.bin2hex(random_bytes(8));
        mkdir($this->dir, 0700);
    }

    protected function tearDown(): void
    {
        foreach (glob($this->dir.'/*') as $file) {
            unlink($file);
        }
        rmdir($this->dir);
    }

    public function test_retry_quota_and_isolation(): void
    {
        $path = $this->dir.'/photo';
        $portrait = $this->dir.'/portrait';
        file_put_contents($path, '123');
        file_put_contents($portrait, '5678');
        $offer = ['title' => 'Illustration', 'hours' => 6];
        $db = new PromoteAssetLibrary($this->dir, 1, 7);
        $save = fn ($shop, $id) => $db->save($shop, $id, $offer, $path, 'image/png', $portrait, $portrait);
        self::assertSame(7, $save(2, 'a')['used_bytes']);
        self::assertSame(7, $save(2, 'a')['used_bytes']);
        self::assertSame(7, $save(2, 'b')['used_bytes']);
        foreach (['youtube_shorts', 'instagram_reels', 'tiktok'] as $channel) {
            self::assertSame('5678', $db->rendition(2, 'a', $channel)['content']);
        }
        foreach (['whatsapp_groups', 'whatsapp_status'] as $channel) {
            self::assertSame('123', $db->rendition(2, 'a', $channel)['content']);
        }
        self::assertNull($db->rendition(3, 'a', 'youtube_shorts'));
        self::assertCount(2, $db->overview(2)['offers']);
        self::assertSame([], $db->overview(3)['offers']);
        try {
            $save(3, 'a');
            self::fail('Expected quota refusal');
        } catch (OverflowException) {
        }
        self::assertSame(7, $db->overview(3)['used_bytes']);
        self::assertSame(0, (new PromoteAssetLibrary($this->dir, 2, 7))->overview(2)['used_bytes']);
        file_put_contents($path, '456');
        $this->expectException(DomainException::class);
        $save(2, 'a');
    }

    public function test_concurrent_devices_share_one_allowance(): void
    {
        $service = realpath(__DIR__.'/../app/Services/PromoteAssetLibrary.php');
        $worker = <<<'WORKER'
            require $argv[1];
            $lib = new App\Services\PromoteAssetLibrary($argv[2], 7, 100);
            try {
                $lib->save(1, $argv[3], ['title'=>'Fixture','hours'=>1], $argv[3], 'image/png', $argv[3]);
            } catch (OverflowException) { exit(7); }
            WORKER;
        $jobs = [];
        foreach (['a', 'b'] as $name) {
            $file = $this->dir.'/'.$name;
            file_put_contents($file, str_repeat($name, 70));
            $job = new Process([PHP_BINARY, '-r', $worker, $service, $this->dir, $file]);
            $job->start();
            $jobs[] = $job;
        }
        $codes = array_map(fn (Process $job) => $job->wait(), $jobs);
        sort($codes);
        self::assertSame([0, 7], $codes);
        $overview = (new PromoteAssetLibrary($this->dir, 7, 100))->overview(1);
        self::assertSame(70, $overview['used_bytes']);
        self::assertCount(1, $overview['offers']);
    }

    public function test_quota_rollback_includes_new_renditions(): void
    {
        $path = $this->dir.'/photo';
        $portrait = $this->dir.'/portrait';
        file_put_contents($path, '123');
        file_put_contents($portrait, '5678');
        $db = new PromoteAssetLibrary($this->dir, 1, 6);
        try {
            $db->save(2, 'a', ['title' => 'A', 'hours' => 1], $path, 'image/png', $portrait);
            self::fail();
        } catch (OverflowException) {
        }
        self::assertSame(0, $db->overview(2)['used_bytes']);
        self::assertSame([], $db->overview(2)['offers']);
    }

    public function test_generates_portrait_from_an_extensionless_poster_and_video(): void
    {
        $poster = $this->dir.'/upload';
        (new Process(['ffmpeg', '-loglevel', 'error', '-f', 'lavfi', '-i', 'color=blue:s=320x240', '-frames:v', '1', '-threads', '1', '-f', 'image2', '-c:v', 'png', $poster]))->mustRun();
        $prepare = new PromoteCreativePreparation;
        $check = function (string $file) {
            $probe = new Process(['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height', '-of', 'csv=p=0', $file]);
            self::assertSame('720,1280', trim($probe->mustRun()->getOutput()));
        };
        $video = $this->dir.'/source-video';
        $prepare->prepare($poster, 'image/png', function ($out) use ($video, $check) {
            $check($out);
            copy($out, $video);
        });
        $prepare->prepare($video, 'video/mp4', $check);
    }
}
