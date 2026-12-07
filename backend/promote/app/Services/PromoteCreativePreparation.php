<?php

namespace App\Services;

use Symfony\Component\Process\Process;

/** Fit the entire supplied artwork inside portrait video. Keep the original for groups. */
final class PromoteCreativePreparation
{
    /** A separate Shorts treatment has known pixels and no third-party soundtrack. */
    public function offerCard(string $title, string $price, callable $consume): mixed
    {
        $text = tempnam(sys_get_temp_dir(), 'amara-copy-');
        $video = tempnam(sys_get_temp_dir(), 'amara-card-');
        try {
            $lines = [];
            $plainTitle = trim(preg_replace('/[^\pL\pM\pN ]+/u', ' ',
                preg_replace('~\S*(?:[./:@]|www)\S*~iu', '', $title)));
            if ($plainTitle === '') {
                return $consume(null);
            }
            $lines[] = $plainTitle;
            if ($price !== '' && preg_match('/^[\pL\pN ,.$£€%+-]{1,80}$/u', $price) &&
                ! preg_match('/\.\pL/u', $price)) {
                $lines[] = $price;
            }
            $wrapped = [];
            foreach ($lines as $line) {
                $row = '';
                foreach (preg_split('/ +/u', $line) as $word) {
                    if (mb_strlen($word) > 20) {
                        return $consume(null);
                    }
                    if (mb_strlen($row.' '.$word) > 20) {
                        $wrapped[] = $row;
                        $row = '';
                    }
                    $row = trim($row.' '.$word);
                }
                $wrapped[] = $row;
            }
            if (count($wrapped) > 12) {
                return $consume(null);
            }
            file_put_contents($text, implode("\n", $wrapped));
            $render = new Process(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'lavfi', '-i', 'color=c=0x172b33:s=720x1280:r=24',
                '-t', '6', '-filter_threads', '1', '-vf', "drawbox=x=60:y=265:w=90:h=6:color=0x84e1bd:t=fill,drawtext=fontfile=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf:textfile=$text:expansion=none:fontsize=42:fontcolor=white:x=60:y=340:line_spacing=12",
                '-threads', '2', '-an', '-c:v', 'libx264', '-preset', 'veryfast', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', '-f', 'mp4', $video]);
            $render->setTimeout(20);
            $render->mustRun();

            return $consume($video);
        } finally {
            unlink($text);
            unlink($video);
        }
    }

    public function prepare(string $path, string $mime, callable $consume): mixed
    {
        $video = $mime === 'video/mp4';
        $probe = new Process(['ffprobe', '-v', 'error', '-protocol_whitelist', 'file', '-f',
            $video ? 'mov' : 'image2pipe', '-select_streams', 'v:0', '-show_entries', 'stream=width,height:format=duration',
            '-of', 'json', $path]);
        $probe->setTimeout(8);
        $probe->run();
        $info = json_decode($probe->getOutput(), true);
        $stream = $info['streams'][0] ?? [];
        $pixels = ($stream['width'] ?? 0) * ($stream['height'] ?? 0);
        if (! $probe->isSuccessful() || $pixels < 1 || $pixels > 24_000_000) {
            throw new \UnexpectedValueException('Choose a readable photo or MP4 up to 24 megapixels.');
        }
        $duration = (float) ($info['format']['duration'] ?? 0);
        if ($video && ($duration <= 0 || $duration > 60)) {
            throw new \UnexpectedValueException('Choose a video up to 60 seconds.');
        }
        $out = tempnam(sys_get_temp_dir(), 'amara-fit-');
        if ($out === false) {
            throw new \RuntimeException('Temporary media storage unavailable');
        }
        try {
            $input = $video ? ['-f', 'mov'] : ['-f', 'image2', '-pattern_type', 'none', '-loop', '1', '-framerate', '24'];
            $encode = new Process(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-protocol_whitelist', 'file',
                '-threads', '2', ...$input, '-i', $path, '-map', '0:v:0', '-map', '0:a:0?',
                '-map_metadata', '-1', '-map_chapters', '-1', '-t', $video ? (string) $duration : '6',
                '-filter_threads', '1', '-vf', 'fps=24,scale=720:1280:force_original_aspect_ratio=decrease,pad=720:1280:(ow-iw)/2:(oh-ih)/2,setsar=1,format=yuv420p',
                '-threads', '2', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '23', '-maxrate', '2400k', '-bufsize', '4800k',
                '-c:a', 'aac', '-b:a', '96k', '-movflags', '+faststart', '-f', 'mp4', $out]);
            $encode->setTimeout(90);
            $encode->run();
            if (! $encode->isSuccessful() || ! filesize($out)) {
                throw new \UnexpectedValueException('Amara could not prepare this file. Choose another photo or video.');
            }

            return $consume($out);
        } finally {
            unlink($out);
        }
    }
}
