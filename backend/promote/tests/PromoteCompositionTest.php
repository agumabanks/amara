<?php
use PHPUnit\Framework\TestCase;
use App\Services\PromoteCreativePreparation;
use App\Services\PromoteFrame;
use Symfony\Component\Process\Process;
require_once __DIR__.'/../app/Services/PromoteFrame.php';
require_once __DIR__.'/../app/Services/PromoteCreativePreparation.php';

final class PromoteCompositionTest extends TestCase
{
    private function runMedia(array $args): string {$p=new Process($args);$p->setTimeout(60);$p->mustRun();return $p->getOutput();}
    public function test_geometry_matches_native_and_all_canvases_trim_rotate_and_preserve_audio(): void
    {
        $contract=json_decode(file_get_contents(__DIR__.'/../../../app/src/test/resources/promote-layouts.json'),true);
        $dir=sys_get_temp_dir().'/amara-composition-'.bin2hex(random_bytes(6));mkdir($dir,0700);
        try {
            $clip="$dir/clip.mp4";
            $this->runMedia(['ffmpeg','-v','error','-f','lavfi','-i','color=blue:s=96x64:r=24','-f','lavfi','-i','sine=frequency=440',
                '-vf',"drawbox=x=0:y=0:w=iw:h=ih:color=0x00ff00:t=fill:enable='between(t,1,1.99)'",'-t','3','-threads','1','-c:v','libx264','-c:a','aac',$clip]);
            foreach ($contract as $aspect=>$families) {
                foreach ($families as $family=>$expected) self::assertSame([(int)($expected[0]*1.5),(int)($expected[1]*1.5),array_map(fn($v)=>(int)($v*1.5),$expected[2])],PromoteFrame::layout($aspect,$family));
                [$w,$h,$hero]=PromoteFrame::layout($aspect,0);[$x,$y,$hw,$hh]=$hero;
                $poster="$dir/$aspect.jpg";
                $this->runMedia(['ffmpeg','-v','error','-f','lavfi','-i',"color=red:s={$w}x{$h}",'-frames:v','1','-threads','1',$poster]);
                $bytes=(new PromoteCreativePreparation)->motionPreview([$poster,$poster],0,$clip,1,1.5,
                    ['aspect'=>$aspect,'family'=>0,'matte'=>'ffffff','edits'=>[[],['rotate'=>90,'trimStart'=>1,'trimEnd'=>2,'fit'=>'contain']]]);
                $out="$dir/$aspect.mp4";file_put_contents($out,$bytes);
                $meta=json_decode($this->runMedia(['ffprobe','-v','error','-show_entries','stream=codec_type,width,height:format=duration','-of','json',$out]),true);
                self::assertEqualsWithDelta(2.5,(float)$meta['format']['duration'],.1);
                self::assertContains('audio',array_column($meta['streams'],'codec_type'));
                $video=array_values(array_filter($meta['streams'],fn($s)=>$s['codec_type']==='video'))[0];
                self::assertSame([$w,$h],[$video['width'],$video['height']]);
                $pixel=function($px,$py)use($out){return $this->runMedia(['ffmpeg','-v','error','-ss','2','-i',$out,'-vf',"crop=2:2:$px:$py",'-frames:v','1','-pix_fmt','rgb24','-threads','1','-f','rawvideo','-']);};
                $centre=$pixel($x+intdiv($hw,2),$y+intdiv($hh,2));
                self::assertGreaterThan(220,ord($centre[1]),'Trim must select the green second, not the original blue opening');
                self::assertLessThan(40,ord($centre[2]));
                $corner=$pixel($x+4,$y+4);self::assertGreaterThan(225,min(ord($corner[0]),ord($corner[1]),ord($corner[2])),'Fit must retain a clean matte without the poster frame showing through');
                $one=(new PromoteCreativePreparation)->motionPreview([$poster],0,null,-1,1.5,['aspect'=>$aspect,'family'=>0,'edits'=>[[]]]);
                file_put_contents($out,$one);
                $meta=json_decode($this->runMedia(['ffprobe','-v','error','-show_entries','format=duration','-of','json',$out]),true);
                self::assertEqualsWithDelta(1.5,(float)$meta['format']['duration'],.1);
            }
            try {
                (new PromoteCreativePreparation)->motionPreview(["$dir/portrait.jpg"],0,$clip,0,1.5,
                    ['aspect'=>'portrait','family'=>0,'edits'=>[['trimStart'=>1,'trimEnd'=>1.2]]]);
                self::fail('Sub-transition clip length accepted');
            } catch (UnexpectedValueException $error) {
                self::assertStringContainsString('half a second',$error->getMessage());
            }
        } finally {foreach(glob("$dir/*") as $p)unlink($p);rmdir($dir);}
    }
    public function test_invalid_framing_is_rejected_before_it_can_become_a_filter_expression(): void
    {
        foreach([['rotate'=>45],['zoom'=>0],['focalX'=>2],['trimStart'=>-1],['zoom'=>'1;movie=http://invalid']] as $edit) {
            try {PromoteFrame::edit($edit);self::fail('Invalid framing accepted');}
            catch(UnexpectedValueException $e){self::assertStringContainsString('valid',$e->getMessage());}
        }
    }
}
