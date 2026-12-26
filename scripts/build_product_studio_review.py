"""Build the standalone review from ProductCampaignReviewTest outputs.

Only publish named, finished exports. Do not copy the catalogue, audio intermediates or logs.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("art", type=Path)
parser.add_argument("out", type=Path)
parser.add_argument("--films", action="store_true", help="Require all eight 15-second films")
args = parser.parse_args()
args.out.mkdir(exist_ok=True, parents=True)
designs = Path(__file__).resolve().parents[1] / "designs"
titles = ["Bright Catalogue", "Frosted Gallery", "Sport Poster", "Midnight Glass",
          "Prism Glass", "Orbit Glass", "Depth 3D", "Kinetic Focus"]
items = ["Blue doctors kit", "Smiggle Pugs + Hugs backpack", "Black green swimming goggles",
         "Grey M&Y gym bag"]
products = [0, 1, 2, 3, 1, 2, 3, 0]


def asset(path, key):
    data = path.read_bytes()
    if path.suffix == ".mp4":
        info = subprocess.check_output(["ffprobe", "-v", "error", "-show_streams", "-of", "json", str(path)])
        streams = {s["codec_type"]: s for s in json.loads(info)["streams"]}
        v, a = streams["video"], streams["audio"]
        assert (v["width"], v["height"], v["nb_frames"], v["codec_name"]) == (720, 1280, "360", "h264")
        assert a["codec_name"] == "aac" and all(abs(float(s["duration"]) - 15) < .05 for s in [v, a])
    else:
        assert data.startswith(b"\xff\xd8") and data.endswith(b"\xff\xd9")
    name = key + "-" + hashlib.sha256(data).hexdigest()[:10] + path.suffix
    dst = args.out / name
    if not dst.exists():
        dst.write_bytes(data)
        dst.chmod(0o644)
    return name


cards = []
for i, title in enumerate(titles):
    slug = title.lower().replace(" ", "-")
    options = {label: asset(args.art / (slug + suffix + ".jpg"), slug + suffix)
               for label, suffix in [("Poster", ""), ("Square", "-square"), ("Shorts", "-shorts")]}
    if args.films:
        options = {"Film": asset(args.art / (slug + ".mp4"), slug), **options}
    if i < 6:
        old = designs / "product-motion-v2" / (slug + "-current.status.jpg") if i < 4 else (
            designs / "liquid-glass-482" / (slug + ("-backpack" if i == 4 else "-goggles") + "-status.jpg"))
        options["Earlier"] = asset(old, slug + "-earlier")
    cards.append(dict(name=title, item=items[products[i]], files=options))

page = Path(__file__).with_name("product_studio_review.html").read_text()
temp = args.out / ".index.tmp"
temp.write_text(page.replace("__CATALOGUE__", json.dumps(cards)))
temp.chmod(0o644)
temp.replace(args.out / "index.html")
