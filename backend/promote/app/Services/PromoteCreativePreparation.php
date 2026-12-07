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

    /** Each slide is the selected template redrawn with that item in its hero window. */
    public function motionPreview(array $slides, int $y, ?string $clip, int $clipIndex, float $photoSeconds = 2.5, array $composition = []): string
    {
        if (count($slides) < 1 || count($slides) > 5 || !in_array($y, [0, 288, 560, 112, 432], true)) {
            throw new \UnexpectedValueException('Choose up to five slides and a portrait design.');
        }
        if (!in_array($photoSeconds, [1.5, 2.5, 4.0, 6.0], true)) {
            throw new \UnexpectedValueException('Choose a supported photo pace.');
        }
        $modern = $composition !== [];
        [$width, $height, $hero] = $modern ? PromoteFrame::layout($composition['aspect'], $composition['family']) : [720,1280,[0,$y,720,560]];
        [$hx,$hy,$hw,$hh] = $hero;
        $edits = $composition['edits'] ?? [];
        if ($modern && (!is_array($edits) || !array_is_list($edits) || count($edits) !== count($slides) || count(array_filter($edits, 'is_array')) !== count($slides))) throw new \UnexpectedValueException('Review the media edits again.');
        $edits = array_map(fn ($e) => PromoteFrame::edit($e), $edits);
        $matte = $composition['matte'] ?? '000000';
        if (!preg_match('/^[a-f0-9]{6}$/i', $matte)) throw new \UnexpectedValueException('Choose a valid design colour.');
        $trimStart = 0; $trimEnd = null;
        $inputs = [];
        $filters = [];
        $clipDuration = 0;
        $audio = false;
        if ($clip !== null) {
            $probe = new Process(['ffprobe', '-v', 'error', '-protocol_whitelist', 'file', '-f', 'mov',
                '-show_entries', 'stream=codec_type,width,height:format=duration', '-of', 'json', $clip]);
            $probe->setTimeout(8);
            $probe->run();
            $meta = json_decode($probe->getOutput(), true);
            $clipDuration = (float) ($meta['format']['duration'] ?? 0);
            $streams = $meta['streams'] ?? [];
            $edit = $edits[$clipIndex] ?? [];
            $trimStart = $edit['trimStart'] ?? 0;
            $trimEnd = min($clipDuration, $edit['trimEnd'] ?? $clipDuration);
            $clipDuration = $trimEnd - $trimStart;
            if ($modern && $clipDuration < .5) {
                throw new \UnexpectedValueException('Keep at least half a second of video when trimming.');
            }
            $video = array_values(array_filter($streams, fn ($s) => $s['codec_type'] === 'video'))[0] ?? [];
            $pixels = ($video['width'] ?? 0) * ($video['height'] ?? 0);
            if (!isset($slides[$clipIndex]) || !$probe->isSuccessful() || $pixels < 1 || $pixels > 24000000 ||
                $clipDuration <= 0 || $clipDuration + (count($slides)-1)*$photoSeconds > 60) {
                throw new \UnexpectedValueException('Keep the finished video under 60 seconds, including the selected photo pacing.');
            }
            $audio = in_array('audio', array_column($streams, 'codec_type'), true);
        }
        foreach ($slides as $slide) {
            if (array_slice(getimagesize($slide) ?: [], 0, 2) !== [$width, $height]) {
                throw new \UnexpectedValueException('Render the selected portrait template again.');
            }
            array_push($inputs, '-protocol_whitelist', 'file', '-f', 'image2', '-pattern_type', 'none',
                '-threads', '1', '-loop', '1', '-framerate', '24', '-i', $slide);
        }
        $n = count($slides);
        if ($clip !== null) array_push($inputs, '-protocol_whitelist', 'file', '-threads', '2', '-f', 'mov', '-i', $clip);
        $sequence = '';
        $durations = [];
        foreach (array_keys($slides) as $i) {
            $isClip = $clip !== null && $i === $clipIndex;
            $duration = $isClip ? $clipDuration : $photoSeconds;
            if ($isClip && $modern) {
                $edit = $edits[$i]; $zoom = $edit['zoom']; $fx = $edit['focalX']; $fy = $edit['focalY'];
                $rotation = match ($edit['rotate']) { 90 => 'transpose=clock,', 180 => 'hflip,vflip,', 270 => 'transpose=cclock,', default => '' };
                $mode = $edit['fit'] === 'contain' ? 'min' : 'max';
                $scale = "$mode($hw/iw,$hh/ih)*$zoom";
                $filters[] = "[{$n}:v:0]trim=start=$trimStart:end=$trimEnd,setpts=PTS-STARTPTS,{$rotation}fps=24,scale=w='max(2,trunc(iw*($scale)/2)*2)':h='max(2,trunc(ih*($scale)/2)*2)',setsar=1[clip$i]";
                $filters[] = "color=c=0x$matte:s={$hw}x{$hh}:r=24[matte$i]";
                $filters[] = "[matte$i][clip$i]overlay=x='(W-w)*$fx':y='(H-h)*$fy':shortest=1[hero$i]";
                $filters[] = "[$i:v][hero$i]overlay=$hx:$hy:shortest=1";
            } elseif ($isClip) {
                $filters[] = "[{$n}:v:0]fps=24,scale=720:560:force_original_aspect_ratio=increase,crop=720:560,setsar=1[hero$i]";
                $filters[] = "[$i:v][hero$i]overlay=0:$y:shortest=1";
            } elseif ($modern) {
                $filters[] = "[$i:v]null";
            } else {
                $filters[] = "[$i:v]split[bg$i][still$i]";
                $filters[] = "[still$i]crop=720:560:0:$y,zoompan=z='1+0.0014*on':x='iw/2-iw/zoom/2':y='ih/2-ih/zoom/2':d=1:s=720x560:fps=24[hero$i]";
                $filters[] = "[bg$i][hero$i]overlay=0:$y";
            }
            $durations[] = $duration;
            $renderDuration = $modern && $i+1<$n ? $duration+.25 : $duration;
            $last = array_key_last($filters);
            if ($modern && $isClip && $i+1<$n) $filters[$last] .= ',tpad=stop_mode=clone:stop_duration=0.25';
            $filters[$last] .= ",trim=duration=$renderDuration,setpts=PTS-STARTPTS,setsar=1,format=yuv420p";
            if ($n > 1 && !$modern) {
                if ($i > 0) $filters[$last] .= ',fade=in:st=0:d=0.16';
                if ($i+1 < $n) $filters[$last] .= ',fade=out:st='.max(0, $duration-0.16).':d=0.16';
            }
            $filters[$last] .= "[v$i]";
            $sound = $isClip && $audio ? "[{$n}:a:0]atrim=start=$trimStart:end=$trimEnd,asetpts=PTS-STARTPTS,aresample=48000,aformat=channel_layouts=stereo,apad" : 'anullsrc=r=48000:cl=stereo';
            $filters[] = "$sound,atrim=duration=$renderDuration,asetpts=PTS-STARTPTS[a$i]";
            $sequence .= "[v$i][a$i]";
        }
        if ($modern && $n>1) {
            $video = 'v0';$sound = 'a0';$offset = 0;
            for ($i=1;$i<$n;$i++) {
                $offset += $durations[$i-1];
                $filters[] = "[$video][v$i]xfade=transition=fade:duration=0.25:offset={$offset}[x$i]";
                $filters[] = "[$sound][a$i]acrossfade=d=0.25[s$i]";
                $video = "x$i";$sound = "s$i";
            }
            $filters[] = "[$video]format=yuv420p[out]";
            $filters[] = "[$sound]anull[sound]";
        } else {
            $filters[] = $sequence."concat=n=$n:v=1:a=1[out][sound]";
        }
        $out = tempnam(sys_get_temp_dir(), 'amara-preview-');
        try {
            $render = new Process(['ffmpeg', '-v', 'error', '-nostdin', '-y', ...$inputs,
                '-filter_complex_threads', '1', '-filter_complex', implode(';', $filters),
                '-map', '[out]', '-map', '[sound]', '-t', (string) array_sum($durations), '-c:v', 'libx264', '-threads', '2', '-preset', 'veryfast',
                '-maxrate', '2400k', '-bufsize', '4800k', '-c:a', 'aac', '-b:a', '96k', '-movflags', '+faststart', '-f', 'mp4', $out]);
            $render->setTimeout(120);
            $render->mustRun();
            return file_get_contents($out);
        } finally {
            unlink($out);
        }
    }

    /** Decode bounded, already approved exports without changing their reviewed pixels. */
    public function checkExport(string $path, bool $portrait = false): void
    {
        $probe = new Process(['ffprobe','-v','error','-protocol_whitelist','file','-f','mov',
            '-select_streams','v:0','-show_entries','stream=width,height,codec_name,pix_fmt:format=duration','-of','json',$path]);
        $probe->setTimeout(8);$probe->run();$meta=json_decode($probe->getOutput(),true);
        $video=$meta['streams'][0] ?? [];$duration=(float)($meta['format']['duration'] ?? 0);
        $sizes=$portrait ? [[1080,1920],[720,1280]] : [[1080,1920],[1080,1350],[1080,1080],[1440,810]];
        if (!$probe->isSuccessful() || !in_array([$video['width'] ?? 0,$video['height'] ?? 0],$sizes,true) ||
            ($video['codec_name'] ?? '')!=='h264' || ($video['pix_fmt'] ?? '')!=='yuv420p' ||
            $duration<=0 || $duration>60 || filesize($path)>41943040)
            throw new \UnexpectedValueException('Review the exported video again.');
        $decode=new Process(['ffmpeg','-nostdin','-v','error','-protocol_whitelist','file','-threads','2','-f','mov','-i',$path,
            '-map','0:v:0','-an','-t','60','-f','null','-']);
        $decode->setTimeout(90);$decode->run();
        if(!$decode->isSuccessful()) throw new \UnexpectedValueException('Choose a readable video.');
    }

    public function prepare(string $path, string $mime, callable $consume, ?string $poster = null, int $movieY = 0): mixed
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
            $visual = ['-map', '0:v:0', '-filter_threads', '1', '-vf', 'fps=24,scale=720:1280:force_original_aspect_ratio=decrease,pad=720:1280:(ow-iw)/2:(oh-ih)/2,setsar=1,format=yuv420p'];
            if ($poster !== null) {
                if (! $video || ! in_array($movieY, [0, 288, 560, 112, 432], true) ||
                    array_slice(getimagesize($poster) ?: [], 0, 2) !== [720, 1280]) {
                    throw new \UnexpectedValueException('Choose a valid portrait design for this clip.');
                }
                $visual = ['-f', 'image2', '-pattern_type', 'none', '-loop', '1', '-framerate', '24', '-i', $poster,
                    '-filter_complex_threads', '1', '-filter_complex',
                    "[0:v]fps=24,scale=720:560:force_original_aspect_ratio=increase,crop=720:560,setsar=1[clip];[1:v][clip]overlay=0:$movieY:shortest=1,format=yuv420p[out]",
                    '-map', '[out]'];
            }
            $encode = new Process(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-protocol_whitelist', 'file',
                '-threads', '2', ...$input, '-i', $path, ...$visual, '-map', '0:a:0?',
                '-map_metadata', '-1', '-map_chapters', '-1', '-t', $video ? (string) $duration : '6',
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
