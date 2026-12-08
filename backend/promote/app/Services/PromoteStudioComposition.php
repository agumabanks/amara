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
        $inputs = [];
        $filters = [];
        $clipMeta = [];
        $durations = array_fill(0, $n, $pace);
        $uses = [];
        foreach (array_merge($posters, $graphics) as $i => $file) {
            $meta = getimagesize($file);
            if (! $meta || array_slice($meta, 0, 2) !== [$w, $h] || ($i >= $n && ($meta['mime'] ?? '') !== 'image/png')) {
                throw new \UnexpectedValueException('Regenerate this canvas.');
            }
            array_push($inputs, '-protocol_whitelist', 'file', '-f', 'image2', '-pattern_type', 'none', '-loop', '1', '-framerate', '24', '-i', $file);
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
            $clipMeta[$index] = ['input' => 2 * $n + $k, 'start' => $start, 'end' => $end, 'audio' => in_array('audio', array_column($meta['streams'], 'codec_type'), true)];
            array_push($inputs, '-protocol_whitelist', 'file', '-threads', '2', '-f', 'mov', '-i', $file);
        }
        $total = array_sum($durations);
        if ($total > 60) {
            throw new \UnexpectedValueException('Keep the finished ad under 60 seconds.');
        }
        $orders = [];
        for ($i = 0; $i < $n; $i++) {
            $order = [$i, ...array_values(array_diff(range(0, $n - 1), [$i]))];
            $orders[$i] = array_slice($order, 0, count($boxes));
            foreach ($orders[$i] as $slot => $source) {
                if (isset($clipMeta[$source])) {
                    $uses[$source][] = [$i, $slot];
                }
            }
        }
        $colour = match ($treatment) {
            'mono' => 'hue=s=0,','vivid' => 'eq=saturation=1.18,','warm' => "lutrgb=r='clip(val*1.06+4,0,255)':g='clip(val+2,0,255)':b='clip(val*0.94,0,255)',",default => ''
        };
        foreach ($uses as $source => $destinations) {
            $m = $clipMeta[$source];
            $rotation = match ($edits[$source]['rotate']) {
                90 => 'transpose=clock,',180 => 'hflip,vflip,',270 => 'transpose=cclock,',default => ''
            };
            $labels = implode('', array_map(fn ($d) => "[c{$d[0]}_{$d[1]}]", $destinations));
            $tail = count($destinations) > 1 ? 'split='.count($destinations) : 'null';
            $filters[] = "[{$m['input']}:v:0]trim=start={$m['start']}:end={$m['end']},setpts=PTS-STARTPTS,{$rotation}fps=24,{$colour}$tail$labels";
        }
        $seq = '';
        $extended = [];
        $fade = $transition !== 'cut' && $n > 1;
        for ($i = 0; $i < $n; $i++) {
            $d = $durations[$i] + ($fade && $i + 1 < $n ? .25 : 0);
            $extended[] = $d;
            $filters[] = "[$i:v]format=yuv420p,trim=duration=$d,setpts=PTS-STARTPTS[b{$i}_0]";
            $base = "b{$i}_0";
            foreach ($orders[$i] as $slot => $source) {
                [$x,$y,$bw,$bh] = $boxes[$slot];
                $next = "b{$i}_".($slot + 1);
                if (isset($clipMeta[$source])) {
                    $e = $edits[$source];
                    $z = $e['zoom'];
                    $fx = $e['focalX'];
                    $fy = $e['focalY'];
                    $mode = $e['fit'] === 'contain' ? 'min' : 'max';
                    $scale = "$mode($bw/iw,$bh/ih)*$z";
                    $filters[] = "[c{$i}_{$slot}]scale=w='max(2,trunc(iw*($scale)/2)*2)':h='max(2,trunc(ih*($scale)/2)*2)',setsar=1,tpad=stop_mode=clone:stop_duration=$d,trim=duration={$d}[cv{$i}_$slot]";
                    $filters[] = "color=c=0x$matte:s={$bw}x{$bh}:r=24,trim=duration={$d}[cm{$i}_$slot]";
                    $filters[] = "[cm{$i}_$slot][cv{$i}_$slot]overlay=x='(W-w)*$fx':y='(H-h)*$fy':shortest=1[ch{$i}_$slot]";
                    $filters[] = "[$base][ch{$i}_$slot]overlay=$x:$y:shortest=1[$next]";
                    $base = $next;
                } elseif ($motion === 'gentle' && ! ($arrangement === 'pip' && $slot > 0)) {
                    $filters[] = "[$base]split[carry{$i}_$slot][tile{$i}_$slot]";
                    $filters[] = "[tile{$i}_$slot]crop=$bw:$bh:$x:$y,zoompan=z='min(1.06,1+0.0004*on)':x='iw/2-iw/zoom/2':y='ih/2-ih/zoom/2':d=1:s={$bw}x{$bh}:fps=24,trim=duration={$d}[z{$i}_$slot]";
                    $filters[] = "[carry{$i}_$slot][z{$i}_$slot]overlay=$x:$y:shortest=1[$next]";
                    $base = $next;
                }
            }
            $g = $n + $i;
            $filters[] = "[$g:v]format=rgba,fade=t=in:st=0:d=0.2:alpha=1,trim=duration=$d,setpts=PTS-STARTPTS[g$i]";
            $filters[] = "[$base][g$i]overlay=0:0:shortest=1,setsar=1,format=yuv420p[v$i]";
            $m = $clipMeta[$i] ?? null;
            $audio = $m && $m['audio'] ? "[{$m['input']}:a:0]atrim=start={$m['start']}:end={$m['end']},asetpts=PTS-STARTPTS,aresample=48000,aformat=channel_layouts=stereo,apad" : 'anullsrc=r=48000:cl=stereo';
            $filters[] = "$audio,atrim=duration=$d,asetpts=PTS-STARTPTS[a$i]";
            $seq .= "[v$i][a$i]";
        }
        if ($fade) {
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
        $out = tempnam(sys_get_temp_dir(), 'amara-studio-');
        try {
            $this->run(['ffmpeg', '-v', 'error', '-nostdin', '-y', ...$inputs, '-filter_complex_threads', '1', '-filter_complex', implode(';', $filters), '-map', '[out]', '-map', '[sound]', '-t', (string) $total,
                '-map_metadata', '-1', '-c:v', 'libx264', '-threads', '2', '-preset', 'veryfast', '-maxrate', '2400k', '-bufsize', '4800k', '-c:a', 'aac', '-b:a', '96k', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', '-f', 'mp4', $out]);

            return file_get_contents($out);
        } finally {
            unlink($out);
        }
    }
}
