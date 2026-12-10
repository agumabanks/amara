#!/usr/bin/env python3
"""Crop only the local review artwork from timed, private OPPO screenshots."""
import argparse
import json
from pathlib import Path
from PIL import Image
import render_review as art

def build(root):
    report = json.loads((root/'private/oppo-local-playback.json').read_text())
    sheet = Image.new('RGB', (1040, 1530), '#e9e9e3')
    art.text(sheet, 'OPPO / LOCAL VIDEO PLAYBACK CAPTURES', (16, 16), 28, art.INK)
    art.text(sheet, 'Existing Google Photos viewer. Content crops; these are not TikTok posts.',
             (16, 58), 22, art.INK, 'Medium')
    safe = {'viewer':'Google Photos', 'native_production_renderer':False,
            'owner_off_preserved':report['owner_off_preserved'], 'clips':{}}
    for row, c in enumerate('ABC'):
        samples = report[c]['samples']
        safe['clips'][c] = {'observed_samples':len(samples), 'file_has_audio':False,
                           'capture_wall_intervals':[[s['wall_start'],s['wall_end']] for s in samples]}
        for col, sample in enumerate(samples):
            im = Image.open(root/'private'/sample['file']).convert('RGB')
            # Discard notifications, app header and navigation. The product and offer remain.
            im = im.crop((0,208,720,1440)).resize((240,411),Image.Resampling.LANCZOS)
            x=16+col*256;y=123+row*466
            sheet.paste(im,(x,y))
            art.text(sheet,f"{c} / capture {col+1}",(x,y-28),21,art.INK)
            art.text(sheet,f"wall {sample['wall_start']:.1f}–{sample['wall_end']:.1f}s",(x,y+417),18,art.INK,'Medium')
    art.text(sheet,'Wall intervals describe screenshot acquisition, not frame-accurate playback timestamps.',
             (16,1510),19,art.INK,'Medium')
    sheet.save(root/'final/oppo-local-playback.png')
    (root/'final/oppo-playback-verification.json').write_text(json.dumps(safe,indent=2))

if __name__ == '__main__':
    parser=argparse.ArgumentParser();parser.add_argument('root',type=Path)
    build(parser.parse_args().root)
