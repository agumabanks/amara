#!/usr/bin/env python3
"""Read-only native observation; private surfaces stay outside the mission/Git."""
import argparse
import collections
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time


def adb(*args):
    return subprocess.run(
        ['adb', *args], check=True, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, timeout=90,
    ).stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--match', help='Exact UI text/description; output bounds only')
    parser.add_argument('--label', default='native', help='Private artifact filename label')
    args = parser.parse_args()
    if not re.fullmatch(r'[a-zA-Z0-9_-]{1,60}', args.label):
        parser.error('Use an alphanumeric artifact label')
    os.umask(0o077)
    root = Path('/var/www/cards.sanaa.ug/amara-pilot-private/native-verification')
    root.mkdir(mode=0o700, parents=True, exist_ok=True)
    started_ms = int(datetime.datetime.now(datetime.timezone.utc).timestamp() * 1000)
    broadcast_started = time.monotonic()
    adb('shell', 'am', 'broadcast', '-n',
        'co.sanaa.agent/.receivers.ProofOfConceptReceiver', '-a',
        'co.sanaa.agent.action.EXPORT_OBSERVATION', '--ez', 'include_surface', 'true')
    broadcast_finished = time.monotonic()
    # The receiver only queues work. Poll completion; never rebroadcast/restart
    # merely because cold runtime preparation has not finished yet.
    deadline = time.monotonic() + 120
    while True:
        logs = adb('logcat', '-d', '-v', 'epoch', '-t', '1000', '-s',
                   'SanaaAgentPOC:I').decode(errors='replace')
        paths = []
        for line in logs.splitlines():
            try:
                at = float(line.split()[0]) * 1000
            except (ValueError, IndexError):
                continue
            if at >= started_ms:
                paths.extend(re.findall(r'Observation export=(/storage/emulated/0/Android/data/co\.sanaa\.agent/files/evaluation/evaluation-[0-9]+\.jsonl)', line))
        # exportObservation can roll the journal between queue and readiness
        # records. Its status file identifies a fresh export without relying on
        # a log marker remaining in the Android ring buffer.
        directory = '/storage/emulated/0/Android/data/co.sanaa.agent/files/evaluation'
        try:
            status = json.loads(adb('exec-out', 'cat', directory + '/observation-status.json'))
            active = status.get('active_file', '')
            if status.get('exported_at', 0) >= started_ms and re.fullmatch(r'evaluation-[0-9]+\.jsonl', active):
                names = adb('shell', 'ls', directory).decode().split()
                names = sorted((n for n in names if re.fullmatch(r'evaluation-[0-9]+\.jsonl', n)),
                               key=lambda n: int(n[11:-6]))
                # Read only active and its predecessor; never dump all history.
                index = names.index(active)
                paths = [directory + '/' + n for n in names[max(0, index-1):index+1]]
        except (subprocess.SubprocessError, ValueError, TypeError):
            pass
        if paths:
            raw = b'\n'.join(adb('exec-out', 'tail', '-n', '32', path).rstrip(b'\n') for path in paths) + b'\n'
            try:
                rows = [json.loads(line) for line in raw.splitlines() if line.strip()]
                rows = [r for r in rows if r.get('at', 0) >= started_ms]
            except json.JSONDecodeError:
                rows = []
            if any(r.get('event') == 'queue_inspection' for r in rows) and any(
                    r.get('event') == 'module_readiness' for r in rows):
                break
        if time.monotonic() >= deadline:
            raise RuntimeError('No fresh completed export in time; no surface claimed')
        time.sleep(2)
    queue = next((r for r in reversed(rows) if r.get('event') == 'queue_inspection'), None)
    surface = next((r for r in reversed(rows) if r.get('event') == 'native_surface_read'), None)
    now = datetime.datetime.now(datetime.timezone.utc)
    # An old marker or prior surface must not authorize a UI input.
    latest = max((r.get('at', 0) for r in rows), default=0)
    if abs(now.timestamp() * 1000 - latest) > 60_000:
        raise RuntimeError('Export is stale; no current UI bounds claimed')
    stem = root / (now.strftime('%Y%m%dT%H%M%SZ') + '-' + args.label)
    stem.with_suffix('.jsonl').write_bytes(raw)
    stem.with_suffix('.png').write_bytes(adb('exec-out', 'screencap', '-p'))
    result = {'private_capture': str(stem), 'journal_sha256': hashlib.sha256(raw).hexdigest(),
              'surface_available': surface is not None,
              'broadcast_roundtrip_seconds': round(broadcast_finished - broadcast_started, 2),
              'completed_export_wait_seconds': round(time.monotonic() - broadcast_finished, 2)}
    if queue:
        f = queue['fields']
        result.update(owner_on=f['loop'].get('ownerOn'), running=f['loop'].get('running'),
                      queue_states=dict(collections.Counter(x['queue_status'] for x in f['queue'])))
    if surface:
        f = surface['fields']
        result.update(package=f.get('package'), surface_at=surface.get('at'))
        if abs(now.timestamp() * 1000 - surface.get('at', 0)) > 60_000:
            raise RuntimeError('Native surface is stale; no UI bounds claimed')
        if args.match:
            matches = [n for n in f.get('nodes', [])
                       if args.match in (n.get('text'), n.get('description'))]
            result['exact_match_count'] = len(matches)
            result['bounds'] = [{k: n.get(k) for k in ('left', 'top', 'right', 'bottom')}
                                for n in matches]
    print(json.dumps(result))


if __name__ == '__main__':
    main()
