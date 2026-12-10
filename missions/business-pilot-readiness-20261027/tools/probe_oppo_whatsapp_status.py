#!/usr/bin/env python3
"""One actual Amara Chat read-only query; never retry a send or touch WhatsApp."""
import argparse
import datetime
import json
from pathlib import Path
import re
import subprocess
import time

HERE = Path(__file__).resolve().parent


def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=90)


def capture(label):
    output = subprocess.check_output(['python3', str(HERE / 'capture_oppo_native.py'),
                                      '--label', label], timeout=240)
    metadata = json.loads(output)
    rows = [json.loads(line) for line in Path(metadata['private_capture'] + '.jsonl').read_text().splitlines()
            if line.strip()]
    surface = next(r for r in reversed(rows) if r.get('event') == 'native_surface_read')
    if surface['fields']['package'] != 'co.sanaa.agent':
        raise RuntimeError('Amara is not foreground; no UI input allowed')
    if abs(time.time() * 1000 - surface['at']) > 60_000:
        raise RuntimeError('Stale surface; no UI input allowed')
    queue = next(r['fields'] for r in reversed(rows) if r.get('event') == 'queue_inspection')
    queue['_settings'] = next(r['fields']['settings'] for r in reversed(rows)
                              if r.get('event') == 'module_readiness')
    return metadata, surface['fields']['nodes'], queue


def tap(node):
    focus = adb('shell', 'dumpsys', 'window', 'windows').decode(errors='replace')
    if not re.search(r'mCurrentFocus[^\n]*co\.sanaa\.agent/', focus):
        raise RuntimeError('Foreground changed before input; no tap allowed')
    adb('shell', 'input', 'tap', str((node['left'] + node['right']) // 2),
        str((node['top'] + node['bottom']) // 2))


def single(nodes, predicate):
    matches = [n for n in nodes if predicate(n)]
    if len(matches) != 1:
        raise RuntimeError('Expected one unambiguous UI control; no input allowed')
    return matches[0]


def label(node):
    return '\n'.join(str(node.get(k) or '') for k in ('text', 'description')).strip()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--case', choices=['held', 'off', 'released', 'restored', 'repeat'], required=True)
    p.add_argument('--build', type=int, required=True)
    args = p.parse_args()
    actual = adb('shell', 'dumpsys', 'package', 'co.sanaa.agent').decode()
    if not re.search(r'versionCode=' + str(args.build) + r'\b', actual):
        raise RuntimeError('Installed build mismatch')
    queries = {'held': f'Amara status {args.build}',
               'off': f'Please check WhatsApp status {args.build}',
               'released': f'Show WhatsApp status please {args.build}',
               'restored': f'Tell me the WhatsApp status {args.build}',
               'repeat': f'WhatsApp status {args.build}'}
    query = queries[args.case]
    prefix = f'b{args.build}-status-{args.case}'
    meta, nodes, before = capture(prefix + '-before')
    desired = {'held': (True, True), 'off': (False, True), 'released': (True, False),
               'restored': (True, True), 'repeat': (True, True)}[args.case]
    if (before['loop'].get('ownerOn'), before['loop'].get('inspectionHeld')) != desired:
        raise RuntimeError('Requested scenario is not established; no input allowed')
    if before['loop'].get('state') == 'EXECUTING':
        raise RuntimeError('Real work is executing; no UI input allowed')
    tap(single(nodes, lambda n: n.get('description') == 'Chat' and n.get('clickable')))
    _, nodes, _ = capture(prefix + '-composer')
    entry = single(nodes, lambda n: n.get('editable') is True)
    if label(entry):
        raise RuntimeError('Existing owner draft is not empty; not overwritten')
    tap(entry)
    adb('shell', 'input', 'text', query.replace(' ', '%s'))
    adb('shell', 'input', 'keyevent', '4')
    _, nodes, _ = capture(prefix + '-draft')
    entry = single(nodes, lambda n: n.get('editable') is True)
    if label(entry) != query:
        raise RuntimeError('Exact diagnostic draft not confirmed; not sent')
    trigger = single(nodes, lambda n: n.get('description') == 'Send' and n.get('clickable'))
    submitted = time.monotonic()
    tap(trigger)  # exactly once, only Amara's strict read-only owner Chat command
    final, nodes, after = capture(prefix + '-answer')
    texts = [label(n) for n in nodes]
    query_nodes = [i for i, t in enumerate(texts) if query in t]
    if not query_nodes:
        raise RuntimeError('Submitted query not visible; outcome unknown; do not resend')
    answers = [t for i, t in enumerate(texts)
               if i > max(query_nodes) and 'WhatsApp settings now:' in t]
    if not answers:
        raise RuntimeError('No answer after the exact query; do not resend')
    answer = answers[-1]
    owner = after['loop'].get('ownerOn')
    held = after['loop'].get('inspectionHeld')
    if (owner, held) != desired:
        raise RuntimeError('State changed during the probe; requested scenario not verified')
    expected = ('Amara owner switch off' if not owner else
                'temporary inspection hold is active' if held else
                'eligible work may run subject to safety gates')
    if expected not in answer or 'did not send or publish anything' not in answer:
        raise RuntimeError('Answer disagrees with current effective work state')
    for key, wording in [('whatsAppEnabled', 'automation'), ('whatsAppInboundEnabled', 'customer replies'),
                         ('whatsAppFollowUpsEnabled', 'follow-ups'), ('whatsAppGroupsEnabled', 'groups'),
                         ('whatsAppStatusEnabled', 'Status posting'), ('whatsAppAlwaysOn', 'Always-on cover')]:
        if wording + (' on' if after['_settings'][key] else ' off') not in answer:
            raise RuntimeError('Answer disagrees with native WhatsApp settings')
    first = {r['key']: r for r in before['queue']}
    last = {r['key']: r for r in after['queue']}
    result = {'build': args.build, 'case': args.case, 'result': 'PASS_SCOPED',
              'query': query, 'owner_on': owner, 'inspection_held': held,
              'private_final_capture': final['private_capture'],
              'response_observed_within_seconds': round(time.monotonic() - submitted, 2),
              'removed_queue_keys': len(first.keys() - last.keys()),
              'new_queue_keys': len(last.keys() - first.keys()),
              'prior_queue_state_changes': sum(first[k]['queue_status'] != last[k]['queue_status']
                                               for k in first.keys() & last.keys()),
              'external_test_message_sent': False,
              'recorded_at_utc': datetime.datetime.now(datetime.timezone.utc).isoformat()}
    Path(final['private_capture'] + '-result.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(result))


if __name__ == '__main__':
    main()
