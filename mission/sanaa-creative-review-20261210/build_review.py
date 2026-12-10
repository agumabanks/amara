#!/usr/bin/env python3
"""Package the finished review art, phone crops, original and playable videos."""
import argparse
import base64
import html
import json
import math
import subprocess
from pathlib import Path
from PIL import Image,ImageDraw
import render_review as art

def small_text(im,value,xy,size=22,fill=art.INK,weight='Medium'):
    art.text(im,value,xy,size,fill,weight)

def grid_tile(image, overlay=False):
    tile=image.crop((0,240,1080,1680)).resize((240,320),Image.Resampling.LANCZOS)
    if overlay:
        d=ImageDraw.Draw(tile)
        d.polygon([(16,282),(16,309),(37,295)],outline='white',width=3)
        art.text(tile,'—',(45,283),24,'white','Medium')
    return tile

def stickers(progress=1):
    im=Image.new('RGBA',(1080,600),art.INK);d=ImageDraw.Draw(im)
    for i,title in enumerate(['SPOT','FRAME','LAND']):
        art.text(im,title,(i*360+38,40),30,art.WHITE,'SemiBold')
    art.mark(im,(180,235),(102,100),progress)
    art.text(im,'A visible detail',(70,408),28,art.WHITE,'Medium')
    art.partial_line(d,[(430,304),(430,143),(595,143)],progress,art.GREEN,6)
    art.partial_line(d,[(648,167),(648,327),(484,327)],progress,art.GREEN,6)
    art.text(im,'Skoolies',(456,223),42,art.WHITE,'SemiBold')
    art.text(im,'A useful boundary',(416,408),28,art.WHITE,'Medium')
    art.text(im,'80,000/=',(777,198),60,art.WHITE,'SemiBold')
    art.partial_line(d,[(785,275),(837,270),(908,277),(996,269),(1030,272)],progress,art.GREEN,6)
    art.text(im,'An offer that lands',(767,408),28,art.WHITE,'Medium')
    art.text(im,'6 px stroke / Barlow lettering / draw, point, settle',(38,532),27,art.WHITE,'Medium')
    return im.convert('RGB')

def encode_stickers(out):
    n=78
    cmd=['ffmpeg','-v','error','-nostdin','-y','-f','rawvideo','-pix_fmt','rgb24','-s','1080x600',
         '-r','24','-i','-','-an','-c:v','libx264','-preset','veryfast','-crf','19','-threads','2',
         '-pix_fmt','yuv420p','-movflags','+faststart',str(out)]
    p=subprocess.Popen(cmd,stdin=subprocess.PIPE)
    for i in range(n):p.stdin.write(stickers(art.ease((i/24-.2)/1.25)).tobytes())
    p.stdin.close();assert p.wait()==0

def uri(path):
    mime={'.mp4':'video/mp4','.jpg':'image/jpeg','.png':'image/png'}[path.suffix]
    return f'data:{mime};base64,'+base64.b64encode(path.read_bytes()).decode()

def build(root):
    out=root/'final';private=root/'private'
    original=Image.open(private/'original-middle.jpg').convert('RGB')
    profile=Image.open(private/'oppo-initial.png').convert('RGB')
    # First board: retain the original's aspect; do not invent a published square.
    sheet=Image.new('RGB',(1168,478),'#e9e9e3')
    art.text(sheet,'DOCTOR’S KIT / FIRST CREATIVE REVIEW',(24,20),30,art.INK,'SemiBold')
    art.text(sheet,'Same Skoolies offer · 80,000/= per piece · real catalogue photographs',(24,62),22,art.INK,'Medium')
    for i,c in enumerate(['original','A','B','C']):
        x=16+i*288
        if c=='original':
            im=original.copy();im.thumbnail((264,280));sheet.paste(im,(x+(272-im.width)//2,117))
            label='DECEMBER ORIGINAL'
            sub='Retained published-video frame'
        else:
            im=Image.open(out/f'{c}-square.png').convert('RGB').resize((272,272),Image.Resampling.LANCZOS)
            sheet.paste(im,(x,117));label=c+' / '+{'A':'DISCOVERY','B':'ANNOTATION','C':'EDITORIAL'}[c]
            sub='New square review render'
        art.text(sheet,label,(x,410),20,art.INK,'SemiBold')
        art.text(sheet,sub,(x,439),17,art.INK,'Medium')
    sheet.save(out/'squares-phone-review.png')
    # The measured profile grid uses a 3:4 centre crop of the 9:16 master.
    covers=Image.new('RGB',(1024,432),'#e9e9e3')
    for i,c in enumerate(['original','A','B','C']):
        im=profile.crop((0,412,240,732)) if c=='original' else grid_tile(Image.open(out/f'{c}-cover.png').convert('RGB'),True)
        covers.paste(im,(i*256+8,40))
        art.text(covers,'PUBLISHED ORIGINAL' if c=='original' else c+' / REVIEW CROP',(i*256+8,11),19,art.INK,'SemiBold')
    art.text(covers,'New crops use a placeholder play/count overlay. They are not new posts or engagement results.',(12,382),19,art.INK,'Medium')
    covers.save(out/'covers-phone-review.png')
    mixed=Image.new('RGB',(752,758),'#e9e9e3')
    art.text(mixed,'NEW REVIEW COVERS / EXISTING DECEMBER NEIGHBOURS',(12,12),22,art.INK,'SemiBold')
    for i,c in enumerate('ABC'):
        mixed.paste(grid_tile(Image.open(out/f'{c}-cover.png').convert('RGB'),True),(i*248+4,52))
    for i,box in enumerate([(240,412,480,732),(480,733,720,1053),(240,733,480,1053)]):
        mixed.paste(profile.crop(box).resize((240,320)),(i*248+4,394))
    art.text(mixed,'Lower row: published Gym Bag, Pugs Backpack, Swimming Goggles. No rollout implied.',(10,730),17,art.INK,'Medium')
    mixed.save(out/'mixed-profile-grid.png')
    frames=Image.new('RGB',(3*276,3*536),'#e9e9e3')
    for row,c in enumerate('ABC'):
        for col,name in enumerate(['opening','middle','closing']):
            im=Image.open(out/f'{c}-{name}.png').convert('RGB').resize((260,462),Image.Resampling.LANCZOS)
            frames.paste(im,(col*276+8,row*536+42))
            art.text(frames,c+' / '+name,(col*276+8,row*536+11),22,art.INK,'SemiBold')
    frames.save(out/'opening-middle-closing.png')
    # A factual resolution study, rather than a generated reconstruction.
    photo=Image.open(private/'doctor-source-0.jpg').convert('RGB')
    resolution=Image.new('RGB',(1100,570),'#e9e9e3')
    wide=photo.copy();wide.thumbnail((528,352));resolution.paste(wide,(22,75))
    roi=photo.crop((200,90,375,330));roi=roi.resize((318,436),Image.Resampling.LANCZOS);resolution.paste(roi,(657,75))
    art.text(resolution,'REAL SOURCE / 720 × 480',(22,20),27,art.INK,'SemiBold')
    art.text(resolution,'Extreme detail / 175 × 240 source pixels',(610,20),26,art.INK,'SemiBold')
    art.text(resolution,'The whole kit reads well at phone size.',(22,466),26,art.INK,'Medium')
    art.text(resolution,'The extreme crop is visibly softer.',(610,520),23,art.INK,'Medium')
    resolution.save(out/'resolution-limits.png')
    stickers().save(out/'sticker-family.png');encode_stickers(out/'sticker-family-motion.mp4')
    svg='''<svg xmlns="http://www.w3.org/2000/svg" width="1080" height="600" viewBox="0 0 1080 600"><rect width="1080" height="600" fill="#092d54"/><g fill="none" stroke="#b7eb36" stroke-width="6" stroke-linecap="round" stroke-linejoin="round"><path d="M231 147 C316 170 306 294 220 330 C121 355 65 260 96 186 C122 122 198 127 239 156"/><path d="M430 304 V143 H595 M648 167 V327 H484"/><path d="M785 275 Q827 267 867 274 T945 272 T1030 272"/></g><g fill="white" font-family="Barlow, sans-serif" font-size="30"><text x="38" y="60">SPOT</text><text x="398" y="60">FRAME</text><text x="758" y="60">LAND</text><text x="455" y="260" font-size="42">Skoolies</text><text x="777" y="242" font-size="60">80,000/=</text></g></svg>'''
    (out/'sticker-family.svg').write_text(svg)
    # One offline review document with embedded art and native playable media.
    cards=[]
    descriptions={
      'A':('The doctor is in.','Recognise the stethoscope, then discover the open kit.','A small photographic window reveals the complete case; a clean cut supplies the second genuine angle.'),
      'B':('Listen up, little doctor.','Notice the toy stethoscope inside the blue case.','An original hand-drawn loop follows a verified detail, labels it and settles. The same final mark is frozen in the poster.'),
      'C':('House calls. Small scale.','Remember the small blue case as a complete play-kit portrait.','An asymmetric editorial poster uses the real Skoolies-context photograph, the case blue and deliberate negative space.'),
    }
    for c in 'ABC':
        title,intent,move=descriptions[c]
        cards.append(f'''<article><p class="eyebrow">{c} / {html.escape(title)}</p><img class="square" src="{uri(out/f'{c}-square.png')}" alt="{c} finished square"><img class="portrait" src="{uri(out/f'{c}-cover.png')}" alt="{c} separate portrait cover"><video muted controls playsinline preload="metadata" poster="{uri(out/f'{c}-opening.png')}" src="{uri(out/f'{c}-video.mp4')}"></video><h3>{html.escape(intent)}</h3><p>{html.escape(move)}</p></article>''')
    doc=f'''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Sanaa / Doctor’s Kit creative review</title><style>*{{box-sizing:border-box}}body{{margin:0;background:#e9e9e3;color:#092d54;font:16px/1.45 system-ui,sans-serif}}main{{max-width:1180px;margin:auto;padding:24px}}header{{margin-bottom:20px}}h1{{font-size:25px;margin:0}}.note{{font-size:13px}}.grid{{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:22px}}article img,video{{display:block;width:100%;margin-bottom:22px}}.eyebrow{{font-size:14px;font-weight:700}}.portrait{{aspect-ratio:9/16;object-fit:contain}}video{{aspect-ratio:9/16;background:#092d54}}section{{margin-top:42px}}section>img{{width:100%;display:block}}h2{{font-size:21px}}h3{{font-size:17px}}.original{{display:grid;grid-template-columns:1fr 1fr;gap:24px}}.original video{{max-width:360px}}@media(max-width:720px){{.grid{{grid-template-columns:1fr}}article{{max-width:380px;margin:auto}}.original{{grid-template-columns:1fr}}}}</style><main><header><h1>Doctor’s Kit / first creative review</h1><p>Skoolies · 80,000/= per piece · WhatsApp +256 709 771 810</p><p class="note">Review prototypes rendered from verified catalogue photographs. Not installed Android output. No installation, campaign or publication authorized by this document.</p></header><section><img src="{uri(out/'squares-phone-review.png')}" alt="Original beside three finished square ads at chat size"></section><div class="grid">{''.join(cards)}</div><section><h2>The measured profile crop</h2><img src="{uri(out/'covers-phone-review.png')}" alt="Published original and three 3:4 cover crops"><img src="{uri(out/'mixed-profile-grid.png')}" alt="Mixed grid with existing December neighbours"></section><section><h2>Opening / middle / closing</h2><img src="{uri(out/'opening-middle-closing.png')}" alt="Actual frame samples"></section><section><h2>Shared marks, different jobs</h2><img src="{uri(out/'sticker-family.png')}" alt="Original Sanaa mark family"><video muted controls playsinline style="aspect-ratio:9/5" src="{uri(out/'sticker-family-motion.mp4')}"></video><p>The loop points out proof. The corner defines a useful boundary. The underline lands an offer. C stays quiet and uses no product annotation.</p></section><section><h2>Resolution and the next shot</h2><img src="{uri(out/'resolution-limits.png')}" alt="Real source and resolution limit"><p>For a true macro, request a sharp 1200-pixel-or-wider view of the entire toy stethoscope, evenly lit, in the same blue kit. For an opening action, request one locked 8-second shot of hands opening this actual case and lifting that tool. The current videos reveal photographs; they do not fabricate that action.</p></section><section><h2>Recommendation: B</h2><p>B gives the buyer a specific detail to notice, adds a recognisable original mark and still shows the whole offer. Its weakest point is the source resolution around the tube. A is the clearest pure product poster; C is the quietest but has the smallest product in the grid.</p><p>After the first render I replaced C’s frontal cutout with a genuinely different contextual photograph and asymmetric square layout, enlarged B’s detail label, and raised the cover offer above the measured view-count overlay.</p></section><section><h2>December baseline</h2><div class="original"><video muted controls playsinline poster="{uri(private/'original-middle.jpg')}" src="{uri(private/'doctor-december-original.mp4')}"></video><p>The retained 15-second December export matched the Doctor’s Kit post checked on the OPPO. New exports end on the product and offer, not the universal Soko24 end card. The original source file and publication receipts were not changed.</p></div></section><footer><p class="note">Barlow and Barlow Condensed are supplied under SIL OFL 1.1; license files accompany the review source. The green marks are original vector/canvas artwork. These silent review versions introduce no soundtrack rights.</p></footer></main></html>'''
    (out/'Sanaa-Doctor-Creative-Review.html').write_text(doc)
    overlay = out/'expanded-caption-clearance.png'
    if overlay.exists():
        measured = f'<section><h2>Measured OPPO overlay simulation</h2><img src="{uri(overlay)}" alt="Actual closing artwork beneath measured UI masks"><p>UI geometry was measured on the published original. The new artwork has not been posted to TikTok. The complete offer sits above the expanded caption; the action rail clears the contact.</p></section>'
        doc = doc.replace('<section><h2>Opening / middle / closing</h2>', measured+'<section><h2>Opening / middle / closing</h2>')
        (out/'Sanaa-Doctor-Creative-Review.html').write_text(doc)
    phone = out/'oppo-local-playback.png'
    if phone.exists():
        observed = f'<section><h2>Actual OPPO local playback</h2><img src="{uri(phone)}" alt="Timed artwork-only captures from all three MP4s on the OPPO"><p>The existing Google Photos viewer played the three silent files. Captures include the complete offers. OwnerPower stayed Off; installation, drafts and publication were untouched. These are local review files, not new TikTok posts.</p></section>'
        doc = doc.replace('<section><h2>December baseline</h2>', observed+'<section><h2>December baseline</h2>')
        (out/'Sanaa-Doctor-Creative-Review.html').write_text(doc)
    print('Review boards, sticker assets and self-contained playable document created.',flush=True)

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('root',type=Path);build(p.parse_args().root)
