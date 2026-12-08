<?php

namespace App\Services;

use Symfony\Component\Process\Process;

/** Version 3: bounded edit decisions. Uploaded graphics always remain above motion. */
final class PromoteStudioComposition
{
    public static function boxes(string $aspect, int $family, string $arrangement, int $count): array
    {
        if ($count < 1 || $count > 5 || ! in_array($arrangement, ['single', 'collage', 'pip'], true)) {
            throw new \UnexpectedValueException('Choose a valid arrangement.');
        }
        [,,$b] = PromoteFrame::layout($aspect, $family);
        [$x,$y,$w,$h] = array_map(fn ($v) => (int) ($v / 1.5), $b);
        $boxes = [[$x, $y, $w, $h]];
        if ($count > 1 && $arrangement === 'pip') {
            $pw = max(32, intdiv((int) ($w * .38), 4) * 4);
            $ph = max(32, intdiv((int) ($h * .38), 4) * 4);
            $boxes[] = [$x + $w - $pw - 12, $y + $h - $ph - 12, $pw, $ph];
        } elseif ($count > 1 && $arrangement === 'collage') {
            $l = intdiv(intdiv($w - 8, 2), 4) * 4;
            $r = $w - 8 - $l;
            $t = intdiv(intdiv($h - 8, 2), 4) * 4;
            $d = $h - 8 - $t;
            $boxes = match (min($count, 4)) {
                2 => [[$x, $y, $l, $h], [$x + $l + 8, $y, $r, $h]],
                3 => [[$x, $y, $l, $h], [$x + $l + 8, $y, $r, $t], [$x + $l + 8, $y + $t + 8, $r, $d]],
                default => [[$x, $y, $l, $t], [$x + $l + 8, $y, $r, $t], [$x, $y + $t + 8, $l, $d], [$x + $l + 8, $y + $t + 8, $r, $d]],
            };
        }

        return array_map(fn ($b) => array_map(fn ($v) => (int) ($v * 1.5), $b), $boxes);
    }

    private function run(array $args, int $timeout = 120): string
    {
        $p = new Process($args);
        $p->setTimeout($timeout);
        $p->mustRun();

        return $p->getOutput();
    }

    public function render(array $posters, array $graphics, array $clips, array $clipIndexes, array $options): string
    {
        $n = count($posters);
        if ($n < 1 || $n > 5 || count($graphics) !== $n || count($clips) > 2 || count($clips) !== count($clipIndexes) || count(array_unique($clipIndexes)) !== count($clips)) {
            throw new \UnexpectedValueException('Choose up to five assets and two clips.');
        }
        $aspect = $options['aspect'];
        $family = $options['family'];
        [$w,$h] = PromoteFrame::layout($aspect, $family);
        $arrangement = $options['arrangement'] ?? 'single';
        $boxes = self::boxes($aspect, $family, $arrangement, $n);
        $transition = $options['transition'] ?? 'dissolve';
        $treatment = $options['treatment'] ?? 'clean';
        $motion = $options['motion'] ?? 'still';
        if (! in_array($transition, ['dissolve', 'slide', 'wipe', 'cut'], true) || ! in_array($treatment, ['clean', 'warm', 'vivid', 'mono'], true) || ! in_array($motion, ['still', 'gentle'], true)) {
            throw new \UnexpectedValueException('Choose a supported effect.');
        }
        $pace = (float) ($options['photo_seconds'] ?? 2.5);
        if (! in_array($pace, [1.5, 2.5, 4.0, 6.0], true) || ! preg_match('/^[a-f0-9]{6}$/i', $options['matte'] ?? '')) {
            throw new \UnexpectedValueException('Choose valid pacing and colour.');
        }
        $matte = $options['matte'];
        $edits = $options['edits'] ?? [];
        if (! array_is_list($edits) || count($edits) !== $n || count(array_filter($edits, 'is_array')) !== $n) {
            throw new \UnexpectedValueException('Review the media edits again.');
        }
        $edits = array_map([PromoteFrame::class, 'edit'], $edits);
        $clipMeta = [];
        $durations = array_fill(0, $n, $pace);
        foreach (array_merge($posters, $graphics) as $i => $file) {
            $meta = getimagesize($file);
            if (! $meta || array_slice($meta, 0, 2) !== [$w, $h] || ($i >= $n && ($meta['mime'] ?? '') !== 'image/png')) {
                throw new \UnexpectedValueException('Regenerate this canvas.');
            }
        }
        foreach ($clips as $k => $file) {
            $index = $clipIndexes[$k];
            if (! is_int($index) || $index < 0 || $index >= $n) {
                throw new \UnexpectedValueException('Choose a valid clip slot.');
            }
            $meta = json_decode($this->run(['ffprobe', '-v', 'error', '-protocol_whitelist', 'file', '-f', 'mov', '-show_entries', 'stream=codec_type,width,height:format=duration', '-of', 'json', $file], 8), true);
            $v = array_values(array_filter($meta['streams'] ?? [], fn ($s) => $s['codec_type'] === 'video'))[0] ?? [];
            $start = $edits[$index]['trimStart'];
            $end = min((float) ($meta['format']['duration'] ?? 0), $edits[$index]['trimEnd'] ?? INF);
            $duration = $end - $start;
            if (($v['width'] ?? 0) * ($v['height'] ?? 0) < 1 || $v['width'] * $v['height'] > 24000000 || $duration < .5 || $duration > 60) {
                throw new \UnexpectedValueException('Keep each selected clip between half a second and 60 seconds.');
            }
            $durations[$index] = $duration;
            $clipMeta[$index] = ['file' => $file, 'start' => $start, 'end' => $end, 'audio' => in_array('audio', array_column($meta['streams'], 'codec_type'), true)];
        }
        $total = array_sum($durations);
        if ($total > 60) {
            throw new \UnexpectedValueException('Keep the finished ad under 60 seconds.');
        }
        $colour = match ($treatment) {
            'mono' => 'hue=s=0,','vivid' => 'eq=saturation=1.18,','warm' => "lutrgb=r='clip(val*1.06+4,0,255)':g='clip(val+2,0,255)':b='clip(val*0.94,0,255)',",default => ''
        };
        // A shared split graph can queue full-resolution frames for every future scene.
        // Render each scene independently, then blend only the completed scene streams.
        $deadline = hrtime(true) + 120_000_000_000;
        $stages = [];
        $output = tempnam(sys_get_temp_dir(), 'amara-studio-');
        try {
            $fade = $transition !== 'cut' && $n > 1;
            for ($i = 0; $i < $n; $i++) {
                $order = [$i, ...array_values(array_diff(range(0, $n - 1), [$i]))];
                $order = array_slice($order, 0, count($boxes));
                $seconds = $durations[$i] + ($fade && $i + 1 < $n ? .25 : 0);
                $part = $output;
                if ($n > 1) {
                    $part = tempnam(sys_get_temp_dir(), 'amara-studio-scene-');
                    $stages[] = $part;
                }
                $this->renderScene($part, $posters[$i], $graphics[$i], $order, $boxes, $edits, $clipMeta,
                    $seconds, $matte, $motion, $arrangement, $colour, $n > 1, $deadline);
            }
            if ($n > 1) {
                $this->joinScenes($stages, $durations, $transition, $output, $deadline);
            }
            return file_get_contents($output);
        } finally {
            foreach ([...$stages, $output] as $file) {
                unlink($file);
            }
        }
    }

    private function renderScene(string $output, string $poster, string $graphic, array $order, array $boxes,
        array $edits, array $clips, float $d, string $matte, string $motion, string $arrangement,
        string $colour, bool $intermediate, int $deadline): void
    {
        $inputs = $filters = [];
        foreach ([$poster, $graphic] as $path) {
            array_push($inputs, '-protocol_whitelist', 'file', '-f', 'image2', '-pattern_type', 'none',
                '-framerate', '24', '-i', $path);
        }
        // Repeat decoded pixels. Reopening and decoding a PNG for every frame adds work without changing it.
        $repeat = "loop=loop=-1:size=1:start=0,setpts=N/(24*TB),trim=duration=$d";
        $filters[] = "[0:v]format=yuv420p,{$repeat}[base]";
        $base = 'base';
        $nextInput = 2;
        $audio = 'anullsrc=r=48000:cl=stereo';
        foreach ($order as $slot => $source) {
            [$x,$y,$bw,$bh] = $boxes[$slot];
            $next = "tile$slot";
            if (isset($clips[$source])) {
                $m = $clips[$source];
                $input = $nextInput++;
                array_push($inputs, '-protocol_whitelist', 'file', '-threads', '2', '-f', 'mov', '-i', $m['file']);
                $rotation = match ($edits[$source]['rotate']) {
                    90 => 'transpose=clock,',180 => 'hflip,vflip,',270 => 'transpose=cclock,',default => ''
                };
                $trim = "start={$m['start']}:end={$m['end']}";
                $filters[] = "[{$input}:v:0]trim=$trim,setpts=PTS-STARTPTS,{$rotation}fps=24,{$colour}null[clip$slot]";
                if ($slot === 0 && $m['audio']) {
                    $audio = "[{$input}:a:0]atrim=$trim,asetpts=PTS-STARTPTS,aresample=48000,aformat=channel_layouts=stereo,apad";
                }
                $e = $edits[$source];
                $z = $e['zoom'];
                $fx = $e['focalX'];
                $fy = $e['focalY'];
                $mode = $e['fit'] === 'contain' ? 'min' : 'max';
                $scale = "$mode($bw/iw,$bh/ih)*$z";
                $filters[] = "[clip$slot]scale=w='max(2,trunc(iw*($scale)/2)*2)':h='max(2,trunc(ih*($scale)/2)*2)',setsar=1,tpad=stop_mode=clone:stop_duration=$d,trim=duration={$d}[cv$slot]";
                $filters[] = "color=c=0x$matte:s={$bw}x{$bh}:r=24,trim=duration={$d}[cm$slot]";
                $filters[] = "[cm$slot][cv$slot]overlay=x='(W-w)*$fx':y='(H-h)*$fy':shortest=1[ch$slot]";
                $filters[] = "[$base][ch$slot]overlay=$x:$y:shortest=1[$next]";
                $base = $next;
            } elseif ($motion === 'gentle' && ! ($arrangement === 'pip' && $slot > 0)) {
                $filters[] = "[$base]split[carry$slot][src$slot]";
                $filters[] = "[src$slot]crop=$bw:$bh:$x:$y,zoompan=z='min(1.06,1+0.0004*on)':x='iw/2-iw/zoom/2':y='ih/2-ih/zoom/2':d=1:s={$bw}x{$bh}:fps=24,trim=duration={$d}[z$slot]";
                $filters[] = "[carry$slot][z$slot]overlay=$x:$y:shortest=1[$next]";
                $base = $next;
            }
        }
        $filters[] = "[1:v]format=yuva420p,{$repeat},fade=t=in:st=0:d=0.2:alpha=1[graphics]";
        $filters[] = "[$base][graphics]overlay=0:0:shortest=1,setsar=1,format=yuv420p[out]";
        $filters[] = "$audio,atrim=duration=$d,asetpts=PTS-STARTPTS[sound]";
        $this->encode($inputs, $filters, $d, $output, $intermediate, $deadline);
    }

    private function joinScenes(array $files, array $durations, string $transition, string $output, int $deadline): void
    {
        $filters = $inputs = [];
        $seq = '';
        foreach ($files as $i => $file) {
            array_push($inputs, '-protocol_whitelist', 'file', '-threads', '1', '-f', 'matroska', '-i', $file);
            $filters[] = "[$i:v]fps=24,settb=AVTB,setpts=PTS-STARTPTS[v$i]";
            $filters[] = "[$i:a]asetpts=PTS-STARTPTS[a$i]";
            $seq .= "[v$i][a$i]";
        }
        $n = count($files);
        if ($transition !== 'cut') {
            $v = 'v0';
            $a = 'a0';
            $offset = 0;
            $effect = match ($transition) {
                'slide' => 'slideleft','wipe' => 'wipeleft',default => 'fade'
            };
            for ($i = 1; $i < $n; $i++) {
                $offset += $durations[$i - 1];
                $filters[] = "[$v][v$i]xfade=transition=$effect:duration=0.25:offset={$offset}[x$i]";
                $filters[] = "[$a][a$i]acrossfade=d=0.25[s$i]";
                $v = "x$i";
                $a = "s$i";
            }
            $filters[] = "[$v]format=yuv420p[out]";
            $filters[] = "[$a]anull[sound]";
        } else {
            $filters[] = $seq."concat=n=$n:v=1:a=1[out][sound]";
        }
        $this->encode($inputs, $filters, array_sum($durations), $output, false, $deadline);
    }

    private function encode(array $inputs, array $filters, float $seconds, string $output, bool $intermediate, int $deadline): void
    {
        $remaining = (int) ceil(($deadline - hrtime(true)) / 1_000_000_000);
        if ($remaining <= 0) {
            throw new \RuntimeException('Preview rendering timed out. Try again.');
        }
        $codec = $intermediate
            ? ['-preset', 'ultrafast', '-qp', '0', '-c:a', 'pcm_s16le', '-f', 'matroska']
            : ['-preset', 'veryfast', '-maxrate', '2400k', '-bufsize', '4800k', '-c:a', 'aac', '-b:a', '96k', '-movflags', '+faststart', '-f', 'mp4'];
        $this->run(['ffmpeg', '-v', 'error', '-nostdin', '-y', ...$inputs, '-filter_complex_threads', '2',
            '-filter_complex', implode(';', $filters), '-map', '[out]', '-map', '[sound]', '-t', (string) $seconds,
            '-map_metadata', '-1', '-c:v', 'libx264', '-threads', '2', '-pix_fmt', 'yuv420p', ...$codec, $output], $remaining);
    }
}
