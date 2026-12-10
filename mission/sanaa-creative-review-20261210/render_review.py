#!/usr/bin/env python3
"""Review renderer, not the installed Android renderer. Never posts or writes app state.

Real merchant facts, photographs and any manually traced clip path are supplied in
an external brief. The same offer is used for every concept and placement.
"""
import argparse
import functools
import hashlib
import json
import math
import subprocess
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter

VERSION = 'sanaa-doctor-creative-review-v5'
ROOT = Path(__file__).parent
INK = '#092d54'
BLUE = '#164ed2'
PAPER = '#f2f1e9'
CREAM = '#f7f2df'
GREEN = '#b7eb36'
WHITE = '#ffffff'
FPS = 24
CONCEPTS = {
    'A': {'name':'The doctor is in', 'duration':8.5, 'close':4.5},
    'B': {'name':'Listen up, little doctor', 'duration':8.0, 'close':4.2},
    'C': {'name':'House calls. Small scale.', 'duration':7.5, 'close':3.5},
}

@functools.lru_cache(maxsize=256)
def font(size, weight='SemiBold', condensed=False):
    family = 'BarlowCondensed' if condensed else 'Barlow'
    return ImageFont.truetype(str(ROOT/'fonts'/f'{family}-{weight}.ttf'), round(size))

def text(im, value, xy, size, fill=INK, weight='SemiBold', condensed=False, max_width=None):
    f = font(size, weight, condensed)
    if max_width is not None:
        assert f.getlength(value) <= max_width, (value, f.getlength(value), max_width)
    ImageDraw.Draw(im).text(xy, value, font=f, fill=fill, anchor='lt')

def lines(im, values, xy, size, leading, fill=INK, weight='Bold', condensed=False, max_width=None):
    for i, value in enumerate(values):
        text(im, value, (xy[0], xy[1]+leading*i), size, fill, weight, condensed, max_width)

def ease(t):
    return 1-(1-max(0,min(1,t)))**3

def partial_line(draw, points, progress, fill, width=6):
    if progress <= 0:
        return
    distances = [math.dist(a,b) for a,b in zip(points,points[1:])]
    remaining = sum(distances)*min(1,progress)
    selected = [points[0]]
    for a,b,length in zip(points,points[1:],distances):
        if remaining >= length:
            selected.append(b); remaining -= length
        else:
            t = remaining/length if length else 0
            selected.append((a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t));break
    draw.line(selected, fill=fill, width=width, joint='curve')
    for p in (selected[0],selected[-1]):
        r=width/2; draw.ellipse((p[0]-r,p[1]-r,p[0]+r,p[1]+r),fill=fill)

def mark(im, center, radii, progress=1, label=None, label_xy=None, color=GREEN):
    # Original asymmetric loop: a deliberate mark around a verified detail.
    points=[]
    for i in range(121):
        a=-1.05+2*math.pi*i/120
        wobble=1+.025*math.sin(3*a)+.014*math.cos(5*a)
        points.append((center[0]+math.cos(a)*radii[0]*wobble,
                       center[1]+math.sin(a)*radii[1]*wobble))
    d=ImageDraw.Draw(im)
    partial_line(d,points,progress,color,6)
    if label and progress >= .8:
        x,y=label_xy;f=font(36,'Medium');w=math.ceil(f.getlength(label))+36
        d.polygon([(x-7,y+4),(x+w,y-4),(x+w+5,y+58),(x,y+65)], fill=CREAM)
        text(im,label,(x+12,y+9),36,INK,'Medium')
        d.line([(x+15,y+63),(x-28,y+82),(center[0]+radii[0]*.86,center[1]-radii[1]*.32)],fill=color,width=6,joint='curve')

class Review:
    def __init__(self, brief):
        self.b=brief
        self.photos=[]
        for a in brief['assets']:
            p=Path(a['file']); data=p.read_bytes()
            assert hashlib.sha256(data).hexdigest()==a['sha256'], 'Photo provenance mismatch'
            self.photos.append(Image.open(p).convert('RGB'))
        self.points=brief['verified_clip']['points']
        assert brief['verified_clip']['source_sha256']==brief['assets'][0]['sha256']
        self.cutout=self.make_cutout()
        self.cache={}

    def make_cutout(self):
        # A manually traced clip on the original pixels, not a generated product image.
        photo=self.photos[0].convert('RGBA')
        mask=Image.new('L',photo.size,0)
        ImageDraw.Draw(mask).polygon([tuple(p) for p in self.points],fill=255)
        mask=mask.filter(ImageFilter.GaussianBlur(.45))
        photo.putalpha(mask)
        return photo.crop(mask.getbbox())

    def photo(self, im, xy, width, angle=0, contextual=False, reveal=1, aperture=None):
        key=(round(width),angle,contextual)
        if key not in self.cache:
            source=self.photos[1].convert('RGBA') if contextual else self.cutout
            if contextual and self.b.get('contextual_crop'):
                source=source.crop(tuple(self.b['contextual_crop']))
            image=source.resize((round(width),round(width*source.height/source.width)),Image.Resampling.LANCZOS)
            if angle: image=image.rotate(angle,Image.Resampling.BICUBIC,expand=True)
            self.cache[key]=image
        image=self.cache[key]
        x,y=map(round,xy)
        layer=Image.new('RGBA',im.size,(0,0,0,0));layer.alpha_composite(image,(x,y))
        if aperture:
            mask=Image.new('L',im.size,0);ImageDraw.Draw(mask).rounded_rectangle(aperture,radius=16,fill=255)
            import PIL.ImageChops
            layer.putalpha(PIL.ImageChops.multiply(layer.getchannel('A'),mask))
        elif reveal<1:
            mask=Image.new('L',im.size,0)
            ImageDraw.Draw(mask).rectangle((x,y,x+image.width*reveal,y+image.height),fill=255)
            import PIL.ImageChops
            layer.putalpha(PIL.ImageChops.multiply(layer.getchannel('A'),mask))
        im.alpha_composite(layer)

    def publisher(self,im,xy,fill=INK):
        x,y=xy;d=ImageDraw.Draw(im)
        d.line([(x,y+2),(x+18,y+2),(x+18,y+17)],fill=GREEN,width=5)
        text(im,'soko24 / sanaa',(x+29,y-1),24,fill,'Medium')

    def square_footer(self,im,y=886,fill=INK):
        text(im,self.b['price'],(56,y),100,fill,'SemiBold',max_width=570)
        text(im,'per piece',(626,y+51),32,fill,'Medium')
        d=ImageDraw.Draw(im)
        d.line([(56,997),(1024,997)],fill=GREEN,width=5)
        text(im,'WhatsApp',(56,1023),33,fill,'Medium')
        text(im,self.b['phone_display'],(279,1017),46,fill,'SemiBold',max_width=745)

    def square(self,concept):
        bg={'A':PAPER,'B':CREAM,'C':INK}[concept]
        im=Image.new('RGBA',(1080,1080),bg)
        fg=WHITE if concept=='C' else INK
        text(im,self.b['merchant'].upper(),(56,44),32,fg,'SemiBold')
        self.publisher(im,(762,49),fg)
        if concept=='A':
            text(im,'THE DOCTOR IS IN.',(56,119),125,INK,'Bold',True,max_width=970)
            text(im,'BLUE DOCTOR’S PLAY KIT',(59,258),35,INK,'Medium')
            self.photo(im,(34,317),1012)
        elif concept=='B':
            lines(im,['Listen up,','little doctor.'],(55,112),111,104,INK,'ExtraBold',max_width=970)
            self.photo(im,(40,337),968)
            # Source stethoscope is in the left half, including its white tube.
            mark(im,(455,570),(148,190),1,'STETHOSCOPE',(697,414))
        else:
            lines(im,['House','calls.','Small','scale.'],(56,143),101,100,WHITE,'Medium',max_width=327)
            lines(im,['BLUE DOCTOR’S','PLAY KIT'],(59,604),29,36,WHITE,'Medium',max_width=326)
            self.photo(im,(391,247),689,contextual=True)
        self.square_footer(im,886,fg)
        return im.convert('RGB')

    def cover(self,concept):
        bg={'A':PAPER,'B':CREAM,'C':INK}[concept]
        fg=WHITE if concept=='C' else INK
        im=Image.new('RGBA',(1080,1920),bg)
        text(im,self.b['merchant'].upper(),(72,290),44,fg,'SemiBold')
        if concept=='A':
            lines(im,['THE DOCTOR','IS IN.'],(70,387),154,140,INK,'Bold',True,max_width=940)
            text(im,'BLUE DOCTOR’S PLAY KIT',(75,699),38,INK,'Medium')
            self.photo(im,(65,744),950)
        elif concept=='B':
            lines(im,['Listen up,','little doctor.'],(72,384),125,123,INK,'ExtraBold',max_width=940)
            text(im,'BLUE DOCTOR’S PLAY KIT',(75,672),35,INK,'Medium')
            self.photo(im,(60,740),960)
            mark(im,(459,976),(147,180),1,'STETHOSCOPE',(701,819))
        else:
            lines(im,['House calls.','Small scale.'],(72,390),121,121,WHITE,'Medium',max_width=940)
            text(im,'BLUE DOCTOR’S PLAY KIT',(75,675),35,WHITE,'Medium')
            self.photo(im,(350,735),730,contextual=True)
        text(im,self.b['price'],(72,1290),126,fg,'SemiBold',max_width=710)
        text(im,'per piece',(751,1350),32,fg,'Medium')
        text(im,'WhatsApp '+self.b['phone_display'],(75,1420),43,fg,'SemiBold',max_width=936)
        self.publisher(im,(72,1784),fg)
        return im.convert('RGB')

    def video_frame(self,concept,t):
        final=t>=CONCEPTS[concept]['close']
        lower={'A':INK,'B':'#123a3a','C':INK}[concept]
        bg={'A':PAPER,'B':CREAM,'C':INK}[concept]
        fg=WHITE if concept=='C' else INK
        im=Image.new('RGBA',(1080,1920),lower)
        d=ImageDraw.Draw(im)
        if concept!='C': d.rectangle((0,0,1080,848),fill=bg)
        # The offer and whole product fit above the observed expanded-caption boundary.
        text(im,self.b['merchant'].upper(),(72,190),30,fg,'SemiBold')
        contextual=False
        if concept=='A':
            if t<1.6:
                e=ease((t-.45)/1.15)
                a=[316,255,577,596];b=[56,232,868,640]
                aperture=tuple(a[i]+(b[i]-a[i])*e for i in range(4))
                self.photo(im,(72,232),770,aperture=aperture)
            elif 3<=t<4.5:
                self.photo(im,(142,225),580,contextual=True);contextual=True
            else:self.photo(im,(72,232),770)
            headline=['THE DOCTOR','IS IN.'] if t>=1.6 else ['START WITH THE','STETHOSCOPE.']
            lines(im,headline,(72,981),148,140,WHITE,'Bold',True,max_width=880)
        elif concept=='B':
            if 2.6<=t<4.2:
                self.photo(im,(142,225),580,contextual=True);contextual=True
            else:
                self.photo(im,(72,232),770)
                mark(im,(403,416),(118,147),1 if final else ease((t-.6)/1.2),'STETHOSCOPE',(635,289))
            lines(im,['Listen up,','little doctor.'],(72,992),119,121,WHITE,'ExtraBold',max_width=880)
        else:
            if 1.8<=t<3.5:
                self.photo(im,(82,236),752)
            else:
                self.photo(im,(142,225),580,contextual=True,reveal=1 if final else .42+.58*ease(t/1.65))
                contextual=True
            lines(im,['House calls.','Small scale.'],(72,1003),116,122,WHITE,'Medium',max_width=880)
        text(im,'BLUE DOCTOR’S PLAY KIT',(72,653),47,fg,'SemiBold',max_width=823)
        if final:
            text(im,self.b['price'],(72,723),72,fg,'SemiBold',max_width=420)
            text(im,'per piece',(444,760),27,fg,'Medium')
            text(im,'WhatsApp',(593,713),28,fg,'Medium')
            text(im,self.b['phone_display'],(593,759),33,fg,'SemiBold',max_width=313)
        else:
            note='A second view. Same kit.' if contextual else 'A real kit. Ready for make-believe.'
            text(im,note,(74,749),32,fg,'Medium',max_width=830)
        self.publisher(im,(72,1452),WHITE)
        return im.convert('RGB')

    def render_video(self,concept,out):
        frames=round(CONCEPTS[concept]['duration']*FPS)
        command=['ffmpeg','-v','error','-nostdin','-y','-f','rawvideo','-pix_fmt','rgb24',
                 '-s','1080x1920','-r',str(FPS),'-i','-','-an','-c:v','libx264','-preset','veryfast',
                 '-crf','19','-pix_fmt','yuv420p','-threads','2','-movflags','+faststart',str(out)]
        p=subprocess.Popen(command,stdin=subprocess.PIPE)
        try:
            for i in range(frames):p.stdin.write(self.video_frame(concept,i/FPS).tobytes())
            p.stdin.close();assert p.wait()==0
        except:
            p.kill();p.wait();raise

def render_key(brief,concept,placement):
    return hashlib.sha256(json.dumps({'version':VERSION,'brief':brief,'concept':concept,'placement':placement},sort_keys=True).encode()).hexdigest()

def main():
    parser=argparse.ArgumentParser();parser.add_argument('brief',type=Path);parser.add_argument('output',type=Path)
    parser.add_argument('--video',action='store_true');args=parser.parse_args()
    brief=json.loads(args.brief.read_text());review=Review(brief);args.output.mkdir(parents=True,exist_ok=True)
    manifest={'label':'REVIEW PROTOTYPES — not installed production renders','version':VERSION,'offer':brief['offer_provenance'],'renders':[]}
    for concept in CONCEPTS:
        for placement,render in [('square',review.square),('cover',review.cover)]:
            file=args.output/f'{concept}-{placement}.png';render(concept).save(file)
            manifest['renders'].append({'concept':concept,'placement':placement,'file':file.name,'render_key':render_key(brief,concept,placement),'sha256':hashlib.sha256(file.read_bytes()).hexdigest()})
        for name,t in [('opening',0),('middle',2.2),('closing',CONCEPTS[concept]['close']+.5)]:
            review.video_frame(concept,t).save(args.output/f'{concept}-{name}.png')
        if args.video:
            file=args.output/f'{concept}-video.mp4';review.render_video(concept,file)
            manifest['renders'].append({'concept':concept,'placement':'video','file':file.name,'render_key':render_key(brief,concept,'video'),'sha256':hashlib.sha256(file.read_bytes()).hexdigest()})
        print(concept,'rendered',flush=True)
    (args.output/'render-manifest.json').write_text(json.dumps(manifest,indent=2))

if __name__=='__main__':main()
