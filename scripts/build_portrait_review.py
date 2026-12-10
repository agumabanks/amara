"""Package native Android renderer fixtures for local owner review. Never publishes."""
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/build/reports/reference-portrait-v13"
OUT = ROOT / "artifacts/ad-polish-20261008"
OUT.mkdir(parents=True, exist_ok=True)

def copy(source, name):
    target = OUT / name
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)

copy(ROOT / "artifacts/ad-preview-20260909/creative-v5-photo.jpg", "reference-september.jpg")
copy(ROOT / "missions/amara-readiness/creative-20261008/previews/portrait-offer.jpg", "previous-stamp.jpg")
copy(ROOT / "app/build/reports/representative-artwork/portrait-long.jpg", "revised-stamp.jpg")
for path in SOURCE.glob("*.jpg"):
    copy(path, path.name)
for design in ("orbit", "spotlight", "gallery", "split", "typography"):
    for path in (SOURCE / design).iterdir():
        copy(path, f"{design}/{path.name}")
for style in ("showcase", "editorial", "poster"):
    frames = SOURCE / f"video-{style}"
    assert len(list(frames.glob("*.png"))) == 288, f"Incomplete {style} video"
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", "-framerate", "24", "-i", str(frames / "%03d.png"),
        "-c:v", "libx264", "-threads", "2", "-crf", "18", "-pix_fmt", "yuv420p",
        "-movflags", "+faststart", str(OUT / f"{style}.mp4")
    ], check=True)

def img(path, label):
    return f'<figure><a href="{path}"><img loading="lazy" src="{path}" alt="{label}"></a><figcaption>{label}</figcaption></figure>'

comparison = img("reference-september.jpg", "September reference") + img("showcase-dark.jpg", "Revised showcase — same photo and saved offer")
stamp_comparison = img("previous-stamp.jpg", "Previous draft supplied for review") + img("revised-stamp.jpg", "Revised editorial — offering and variant have separate type hierarchy")
portraits = "".join(img(f"{style}-{theme}.jpg", f"{style.title()} · {theme}")
    for style in ("editorial", "showcase", "poster") for theme in ("light", "dark"))
videos = "".join(f'<figure><video controls playsinline preload="metadata" poster="{style}-{theme}.jpg" src="{style}.mp4"></video><figcaption>{style.title()} · 12 seconds · 24 fps</figcaption></figure>'
    for style, theme in (("showcase", "dark"), ("editorial", "light"), ("poster", "light")))
designs = "".join(f'<h3>{design.title()}</h3><div class="grid three">' + "".join(
    img(f"{design}/{beat}.png", beat.title()) for beat in ("opening", "middle", "closing")) + "</div>"
    for design in ("orbit", "spotlight", "gallery", "split", "typography"))

(OUT / "index.html").write_text('''<!doctype html><html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Amara portrait review</title>
<style>*{box-sizing:border-box}body{margin:0;background:#eeeae2;color:#0c1c1f;font:16px/1.6 system-ui}main{max-width:1160px;margin:auto;padding:36px 24px 80px}h1{font-size:38px;line-height:1.15}h2{margin-top:64px}p{max-width:780px}a{color:inherit}.tag{font-size:12px;letter-spacing:.12em;text-transform:uppercase}.grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:24px;align-items:start}.three{grid-template-columns:repeat(3,minmax(0,1fr))}figure{margin:0}img,video{display:block;width:100%;height:auto;border-radius:8px}figcaption{font-size:14px;padding:12px 0 24px}h3{margin-top:40px}@media(max-width:700px){.grid,.three{grid-template-columns:1fr}main{padding:24px 18px}h1{font-size:30px}}</style>
<main><p class="tag">Amara / Soko24 · Owner review · Publishing paused</p>
<h1>Restore the September art direction.</h1>
<p>Full product photography, restrained supporting type, bold headlines and prices, and a deliberate contact panel. These previews use the retained catalogue photo and saved September offer for a fair visual comparison; they are not a fresh stock or price verification.</p>
<h2>Same photograph. Same offer.</h2><div class="grid">''' + comparison + '''</div>
<h2>Your current stamp creative, refined</h2><div class="grid">''' + stamp_comparison + '''</div>
<h2>Three portrait treatments</h2><p><b>Editorial:</b> a lightly tilted photograph with a generous mat. <b>Showcase:</b> a straight, larger photo stage and layered background. <b>Poster:</b> an offset composition with a stronger circular backdrop. Each retains the same sales hierarchy.</p><div class="grid three">''' + portraits + '''</div>
<h2>Watch the closing</h2><p>The final three seconds bring forward the price and enquiry panel, retain the title and photograph, and resolve into the Soko24 signature. The opening photo scales and settles into position; the body adds a gentle float and zoom; the closing signature rises and rotates into place while a single highlight crosses the WhatsApp panel. These are silent visual previews made from the production renderer, not phone hardware exports or published posts.</p><div class="grid three">''' + videos + '''</div>
<h2>Motion design review</h2><p>Orbit adds a restrained contour; Spotlight uses the showcase stage; Gallery uses the editorial frame and crossfades when several verified photos exist; Split uses the poster composition and offset backing. Typography is the explicit fallback when a photo cannot be used. This comparison supplies one photo, so it does not demonstrate a multi-photo gallery change.</p>''' + designs + '''
<p>The WhatsApp square layout remains as previously implemented. These portrait frames have not yet been checked under live platform overlays. Publishing remains paused. The new creative renderer was installed on the OPPO in build 192 and is retained in the production follow-up; <a href="../amara192/oppo-animated-preview192.mp4">watch its native phone export</a>. This uses the same saved reference offer for review.</p></main></html>''')
print(OUT / "index.html")
