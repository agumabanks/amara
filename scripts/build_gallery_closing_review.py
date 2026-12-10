"""Package production-renderer frames for local review; no publication."""
from pathlib import Path
import json
import shutil
import subprocess

root = Path(__file__).resolve().parents[1]
source = root / 'app/build/reports/gallery-closing-v15'
out = root / 'artifacts/amara-gallery-v15'
out.mkdir(parents=True, exist_ok=True)
assert len(list(source.glob('*.png'))) == 360, 'The complete 15-second renderer preview is required'
for index, name in [(24, 'photo-1'), (96, 'photo-2'), (168, 'photo-3'), (264, 'offer-closing'), (336, 'brand-ending')]:
    shutil.copyfile(source / f'{index:03d}.png', out / f'{name}.png')
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-framerate', '24', '-i', str(source / '%03d.png'),
    '-c:v', 'libx264', '-threads', '2', '-crf', '18', '-pix_fmt', 'yuv420p', '-movflags', '+faststart',
    str(out / 'three-photos-and-closing.mp4')], check=True)
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(out / 'three-photos-and-closing.mp4'),
    '-filter_complex', 'fps=10,scale=360:-1:flags=lanczos,split[a][b];[a]palettegen[p];[b][p]paletteuse',
    '-threads', '2', str(out / 'three-photos-and-closing.gif')], check=True)
(out / 'REVIEW.md').write_text('''# Three-photo gallery and sequential closing

Production Android renderer, 720 × 1280, 24 fps, 15 seconds. Silent local preview.

- 0–9 seconds: three retained catalogue photos of the Date Stamp, crossfading within the current design.
- 9–12 seconds: existing product, price and WhatsApp closing from amara192.
- 12–15 seconds: restored full-screen Soko24 signature animation.

The retained September price/contact/photos demonstrate composition only, not a fresh stock or price confirmation. No new photos or listing facts were invented. New motion v12 uses the extra ending; historical v11 retains its 12-second timeline.

Gallery loading now requires three usable images when at least three distinct catalogue URLs are supplied, two when only two exist, and one when only one exists. It tries up to twelve bound catalogue URLs to find up to four usable photographs. A failed gallery cannot silently produce a one-photo video. Creative v15 invalidates the previous reusable artwork cache for fresh preparations. Existing publication receipts are retained.
''')
print(out / 'three-photos-and-closing.mp4')
