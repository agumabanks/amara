#!/usr/bin/env python3
"""Validate media and actually play the exports muted at 1x in Chromium."""
import argparse,asyncio,base64,hashlib,io,json,subprocess,time
from pathlib import Path
from PIL import Image,ImageDraw
from playwright.async_api import async_playwright
from render_review import Review,CONCEPTS,FPS,VERSION,text
from asset_policy import Evidence,select

def validate(root):
    out=root/'final';b=json.loads((root/'private/brief.json').read_text());renderer=Review(b)
    manifest=json.loads((out/'render-manifest.json').read_text())
    assert manifest['version']==VERSION and len(manifest['renders'])==9
    result={'version':VERSION,'offer_shared':True,'exports':{},'asset_policy_checks':{}}
    for row in manifest['renders']:
        path=out/row['file'];assert hashlib.sha256(path.read_bytes()).hexdigest()==row['sha256']
        if path.suffix=='.png':
            with Image.open(path) as im:
                im.load();assert im.size==(1080,1080 if row['placement']=='square' else 1920)
    for c,plan in CONCEPTS.items():
        path=out/f'{c}-video.mp4'
        meta=json.loads(subprocess.check_output(['ffprobe','-v','error','-count_frames','-show_entries',
            'stream=codec_type,codec_name,width,height,nb_read_frames,r_frame_rate:format=duration','-of','json',str(path)]))
        v=meta['streams'][0]
        assert len(meta['streams'])==1 and v['codec_name']=='h264' and v['codec_type']=='video'
        assert (v['width'],v['height'])==(1080,1920) and v['r_frame_rate']=='24/1'
        assert int(v['nb_read_frames'])==round(plan['duration']*FPS)
        assert abs(float(meta['format']['duration'])-plan['duration'])<.01
        subprocess.run(['ffmpeg','-v','error','-nostdin','-threads','2','-i',str(path),'-f','null','-'],check=True)
        first=renderer.video_frame(c,plan['close']+.1)
        last=renderer.video_frame(c,plan['duration']-.01)
        assert first.tobytes()==last.tobytes(), 'The offer must be absolutely steady during the close'
        result['exports'][c]={'duration':plan['duration'],'decoded_frames':int(v['nb_read_frames']),
            'silent':True,'steady_close_seconds':round(plan['duration']-plan['close'],2),'full_decode':True}
    assert select(Evidence('PRODUCT',True))['state']=='REVIEW_REQUIRED'
    assert select(Evidence('PRODUCT',True,1,source_conflict=True))['state']=='REVIEW_REQUIRED'
    assert select(Evidence('SERVICE',True,service_facts_verified=True))['composition']=='service-typography'
    result['asset_policy_checks']={'missing_product_photo_held':True,'conflicting_photo_held':True,'service_without_photo_uses_verified_type':True}
    (root/'media-validation.json').write_text(json.dumps(result,indent=2))
    return result

async def playback(root,result):
    out=root/'final';captured=root/'browser-playback';captured.mkdir(exist_ok=True)
    async with async_playwright() as p:
        browser=await p.chromium.launch(executable_path='/usr/bin/google-chrome',headless=True,
            args=['--no-sandbox','--disable-dev-shm-usage','--allow-file-access-from-files','--autoplay-policy=no-user-gesture-required'])
        page=await browser.new_page(viewport={'width':1200,'height':1000})
        await page.goto((out/'Sanaa-Doctor-Creative-Review.html').as_uri())
        for i,c in enumerate('ABC'):
            video=page.locator('article video').nth(i);await video.scroll_into_view_if_needed()
            rec=await video.evaluate('''async video => {
              video.muted=true;video.volume=0;video.playbackRate=1;video.currentTime=0;
              const samples=[], canvas=document.createElement('canvas');canvas.width=216;canvas.height=384;
              const ctx=canvas.getContext('2d');let next=.2, callbacks=0, finished=false;
              function frame(now,m){callbacks++;if(m.mediaTime>=next){ctx.drawImage(video,0,0,216,384);samples.push({at:m.mediaTime,png:canvas.toDataURL('image/png')});next+=.5;}if(!finished)video.requestVideoFrameCallback(frame);}
              video.requestVideoFrameCallback(frame);const began=performance.now();
              await video.play();await new Promise((ok,no)=>{video.onended=ok;video.onerror=()=>no('video error');setTimeout(()=>no('playback timeout'),(video.duration+8)*1000);});finished=true;
              const q=video.getVideoPlaybackQuality();return {muted:video.muted,rate:video.playbackRate,duration:video.duration,wallSeconds:(performance.now()-began)/1000,totalFrames:q.totalVideoFrames,droppedFrames:q.droppedVideoFrames,callbacks,samples};
            }''')
            samples=rec.pop('samples')
            assert rec['muted'] and rec['rate']==1 and abs(rec['duration']-CONCEPTS[c]['duration'])<.05
            assert abs(rec['wallSeconds']-rec['duration'])<2,rec
            assert len(samples)>=int(CONCEPTS[c]['duration']*1.6)
            columns=5;rows=(len(samples)+columns-1)//columns
            sheet=Image.new('RGB',(columns*228,rows*426),'#e9e9e3')
            for n,sample in enumerate(samples):
                im=Image.open(io.BytesIO(base64.b64decode(sample['png'].split(',',1)[1]))).convert('RGB')
                im.save(captured/f'{c}-{n:02}.png')
                x=n%columns*228+6;y=n//columns*426+32;sheet.paste(im,(x,y))
                text(sheet,f'{c} / {sample["at"]:.2f}s',(x,y-27),20,weight='Medium')
            sheet.save(out/f'{c}-normal-speed-review.png')
            result['exports'][c]['browser_playback']=rec|{'timed_samples':len(samples)}
            print(c,'1x muted playback complete',rec['wallSeconds'],flush=True)
        await browser.close()
    (root/'media-validation.json').write_text(json.dumps(result,indent=2))

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('root',type=Path);args=p.parse_args()
    data=validate(args.root);asyncio.run(playback(args.root,data))
    print('All nine exports, steady closes, asset guards and 1x muted playback validated.',flush=True)
