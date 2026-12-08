<?php

use App\Services\PromoteStudioComposition;
use PHPUnit\Framework\TestCase;
use Symfony\Component\Process\Process;

require_once __DIR__.'/../app/Services/PromoteFrame.php';
require_once __DIR__.'/../app/Services/PromoteStudioComposition.php';

final class PromoteStudioCompositionTest extends TestCase
{
    private function media(array $command): string
    {
        $p = new Process($command);
        $p->setTimeout(90);
        $p->mustRun();

        return $p->getOutput();
    }

    public function test_two_trimmed_clips_keep_foreground_sticker_and_selected_transition(): void
    {
        $dir = sys_get_temp_dir().'/amara-studio-test-'.bin2hex(random_bytes(6));
        mkdir($dir, 0700);
        try {
            [$width, $height] = \App\Services\PromoteFrame::layout('square', 0);
            $poster = "$dir/poster.jpg";
            $graphics = "$dir/graphics.png";
            $image = imagecreatetruecolor($width, $height);
            imagejpeg($image, $poster);
            imagealphablending($image, false);
            imagesavealpha($image, true);
            imagefill($image, 0, 0, imagecolorallocatealpha($image, 0, 0, 0, 127));
            imagefilledrectangle($image, 60, 60, 140, 140, imagecolorallocate($image, 255, 255, 0));
            imagepng($image, $graphics);

            foreach (['blue', 'red'] as $color) {
                $this->media(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', "color=$color:s=96x96:r=24", '-f', 'lavfi', '-i', 'sine=frequency=440', '-t', '1.75', '-threads', '1', '-c:v', 'libx264', '-c:a', 'aac', "$dir/$color.mp4"]);
            }
            $clips = ["$dir/blue.mp4", "$dir/red.mp4"];
            $edits = array_fill(0, 2, ['fit' => 'cover', 'trimStart' => .25, 'trimEnd' => 1.25]);
            foreach (['pip' => 'slide', 'collage' => 'wipe'] as $layout => $transition) {
                $options = ['aspect' => 'square', 'family' => 0, 'matte' => 'ffffff', 'edits' => $edits, 'arrangement' => $layout, 'transition' => $transition];
                $out = "$dir/render.mp4";
                file_put_contents($out, (new PromoteStudioComposition)->render([$poster, $poster], [$graphics, $graphics], $clips, [0, 1], $options));
                $meta = json_decode($this->media(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_type,width,height:format=duration', '-of', 'json', $out]), true);
                self::assertEqualsWithDelta(2, (float) $meta['format']['duration'], .08);
                self::assertSame(['video', 'audio'], array_column($meta['streams'], 'codec_type'));
                self::assertSame([$width, $height], [$meta['streams'][0]['width'], $meta['streams'][0]['height']]);
                $pixel = function ($x, $y, $at) use ($out) {
                    $rgb = $this->media(['ffmpeg', '-v', 'error', '-ss', (string) $at, '-i', $out, '-vf', "crop=2:2:$x:$y", '-frames:v', '1', '-pix_fmt', 'rgb24', '-threads', '1', '-f', 'rawvideo', '-']);

                    return array_values(unpack('C3', $rgb));
                };
                [$r,$g,$b] = $pixel(100, 100, .5);
                self::assertTrue($r > 220 && $g > 220 && $b < 50, 'Sticker must remain above the clip.');
                $second = PromoteStudioComposition::boxes('square', 0, $layout, 2)[1];
                $x = $second[0] + intdiv($second[2], 2);
                $y = $second[1] + intdiv($second[3], 2);
                self::assertGreaterThan(220, $pixel($x, $y, .5)[0], 'Second clip in the inset or second tile.');
                self::assertGreaterThan(220, $pixel($x, $y, 1.6)[2], 'Next scene reverses the two sources.');
            }
        } finally {
            foreach (glob("$dir/*") as $file) {
                unlink($file);
            }
            rmdir($dir);
        }
    }
}
