#!/usr/bin/env python3
"""Export an allow-listed review bundle; exclude raw device/customer evidence."""
import argparse
import hashlib
import json
import shutil
import zipfile
from pathlib import Path
from render_review import VERSION

def export(root, destination):
    out = root/'final'
    destination.mkdir(parents=True, exist_ok=True)
    names = [f'{c}-{surface}' for c in 'ABC' for surface in
             ['square.png','cover.png','video.mp4','opening.png','middle.png','closing.png',
              'normal-speed-review.png','overlay-simulation.png']]
    names += ['Sanaa-Doctor-Creative-Review.html','squares-phone-review.png',
              'covers-phone-review.png','mixed-profile-grid.png','opening-middle-closing.png',
              'resolution-limits.png','sticker-family.png','sticker-family.svg',
              'sticker-family-motion.mp4','expanded-caption-clearance.png',
              'oppo-local-playback.png','oppo-playback-verification.json','render-manifest.json']
    for name in names:
        shutil.copy2(out/name, destination/name)
    shutil.copy2(root/'media-validation.json', destination/'media-validation.json')
    shutil.copy2(root/'asset-selection-matrix.json', destination/'asset-selection-matrix.json')
    shutil.copy2(root/'review-document-validation.json', destination/'review-document-validation.json')
    shutil.copy2(root/'private/device-layout-observations.json', destination/'device-layout-observations.json')
    source = Path(__file__).parent
    shutil.copy2(source/'README.md', destination/'REVIEW-NOTES.md')
    code = destination/'render-source';code.mkdir(exist_ok=True)
    for path in source.glob('*.py'):
        shutil.copy2(path,code/path.name)
    shutil.copytree(source/'fonts',code/'fonts',dirs_exist_ok=True)
    evidence=destination/'source-evidence';evidence.mkdir(exist_ok=True)
    brief=json.loads((root/'private/brief.json').read_text())
    for i, asset in enumerate(brief['assets']):
        name=f'doctor-source-{i}.jpg'
        shutil.copy2(asset['file'],evidence/name)
        asset['file']=f'source-evidence/{name}'
    (destination/'verified-offer.json').write_text(json.dumps(brief,indent=2))
    shutil.copy2(root/'private/doctor-december-original.mp4',evidence/'doctor-december-original.mp4')
    (code/'REPRODUCE.md').write_text('''# Review renderer only

From the bundle root, with Python/Pillow and FFmpeg installed:

```bash
python3 render-source/render_review.py verified-offer.json regenerated --video
```

This reproduces the six stills, three videos, nine storyboard frames and render manifest. The packaging scripts also refer to the private on-device inspection evidence retained on the VPS; the raw inspection files are deliberately excluded from this bundle. This is not an Android release or a production renderer integration.
''')
    manifest={'version':VERSION,'stage':'first creative review; owner selection pending',
              'production_renderer_changed':False,'installations':0,'publications':0,'files':[]}
    for path in sorted(destination.rglob('*')):
        if path.is_file() and path.name!='ARTIFACTS.json':
            manifest['files'].append({'file':str(path.relative_to(destination)),
                'bytes':path.stat().st_size,'sha256':hashlib.sha256(path.read_bytes()).hexdigest()})
    (destination/'ARTIFACTS.json').write_text(json.dumps(manifest,indent=2))
    archive=destination.with_suffix('.zip')
    with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for path in sorted(destination.rglob('*')):
            if path.is_file():z.write(path,Path(destination.name)/path.relative_to(destination))
    print(json.dumps({'bundle':str(destination),'zip':str(archive),
          'files':len(manifest['files'])+1,'zip_bytes':archive.stat().st_size},indent=2))

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('root',type=Path);p.add_argument('destination',type=Path)
    a=p.parse_args();export(a.root,a.destination)
