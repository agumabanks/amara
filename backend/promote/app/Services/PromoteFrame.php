<?php
namespace App\Services;

/** Versioned, fixed compositor geometry. No caller-supplied FFmpeg expressions. */
final class PromoteFrame
{
    private const PLANS = ["portrait" => [[720, 1280, [48, 180, 328, 640]], [720, 1280, [32, 32, 656, 520]], [720, 1280, [384, 40, 336, 1200]], [720, 1280, [32, 48, 656, 504]], [720, 1280, [32, 540, 656, 708]]], "feed" => [[720, 900, [0, 0, 720, 500]], [720, 900, [32, 32, 656, 448]], [720, 900, [0, 352, 720, 488]], [720, 900, [32, 48, 656, 460]], [720, 900, [32, 270, 656, 400]]], "square" => [[720, 720, [0, 0, 720, 388]], [720, 720, [32, 32, 656, 360]], [720, 720, [360, 0, 360, 720]], [720, 720, [32, 32, 656, 380]], [720, 720, [32, 240, 656, 320]]], "landscape" => [[960, 540, [0, 0, 528, 540]], [960, 540, [24, 24, 504, 492]], [960, 540, [504, 0, 456, 540]], [960, 540, [24, 24, 480, 440]], [960, 540, [32, 32, 480, 476]]]];
    public static function layout(string $aspect, int $family): array
    {
        if (!isset(self::PLANS[$aspect][$family])) throw new \UnexpectedValueException('Choose a supported canvas and design.');
        [$w,$h,$box]=self::PLANS[$aspect][$family];
        return [(int)($w*3/2),(int)($h*3/2),array_map(fn($v)=>(int)($v*3/2),$box)];
    }
    public static function edit(array $edit): array
    {
        $fit = $edit['fit'] ?? 'contain'; $rotate = $edit['rotate'] ?? 0;
        if (!in_array($fit, ['contain','cover'], true) || !in_array($rotate, [0,90,180,270], true))
            throw new \UnexpectedValueException('Choose valid image framing.');
        $out = ['fit'=>$fit,'rotate'=>$rotate];
        foreach (['focalX'=>[0,1,.5], 'focalY'=>[0,1,.5], 'zoom'=>[1,2,1],
            'trimStart'=>[0,3600,0], 'trimEnd'=>[0,3600,null]] as $key=>$bounds) {
            $value = $edit[$key] ?? $bounds[2];
            if ($value !== null && (!is_numeric($value) || !is_finite((float)$value) || $value < $bounds[0] || $value > $bounds[1]))
                throw new \UnexpectedValueException('Choose valid media edits.');
            $out[$key] = $value === null ? null : (float)$value;
        }
        return $out;
    }
}
