#!/usr/bin/env python3
"""Record the exact clean source and APK; does not deploy or install."""
import hashlib,json,subprocess,sys,zipfile,datetime
from pathlib import Path
root=Path(__file__).resolve().parents[2];apk=Path(sys.argv[1]).resolve()
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def git(*args):return subprocess.check_output(['git','-C',str(root),*args],text=True).strip()
if git('status','--porcelain'):raise SystemExit('Source is dirty; no artifact certification')
files=git('ls-files','-z').split('\0');source={f:sha(root/f) for f in files if f and (root/f).is_file()}
with zipfile.ZipFile(apk) as z:dex={n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.endswith('.dex')};abis=sorted({n.split('/')[1] for n in z.namelist() if n.startswith('lib/')})
r={'recorded_at_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'commit':git('rev-parse','HEAD'),'tree':git('rev-parse','HEAD^{tree}'),'apk':str(apk),'apk_sha256':sha(apk),'dex_sha256':dex,'abis':abis,'source_sha256':source,'flutter_lock_sha256':sha(root/'flutter_ui/pubspec.lock'),'installed':False}
print(json.dumps(r,indent=2))
