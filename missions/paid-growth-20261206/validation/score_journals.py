"""Summarize one Amara release segment from private evaluation JSONL or JSONL.gz."""
import argparse
from collections import Counter, defaultdict
from datetime import datetime
import gzip
import hashlib
import json
from pathlib import Path


def summarize(paths, segment, cutoff):
    jobs, effects = {}, {}
    decisions = defaultdict(Counter)
    event_counts = Counter()
    seen = set()
    input_digests = []
    first = last = None
    for path in paths:
        data = gzip.open(path, "rb").read() if path.suffix == ".gz" else path.read_bytes()
        input_digests.append(hashlib.sha256(data).hexdigest())
        for line in data.splitlines():
            row = json.loads(line)
            at = row["at"]
            if row.get("build_segment") != segment or at > cutoff:
                continue
            # Exported segments can overlap. Exact records provide no evidence
            # that two events were distinct when the timestamp and payload match.
            fingerprint = hashlib.sha256(json.dumps(row, sort_keys=True).encode()).digest()
            if fingerprint in seen:
                continue
            seen.add(fingerprint)
            first = at if first is None else min(first, at)
            last = at if last is None else max(last, at)
            event = row["event"]
            event_counts[event] += 1
            if event not in {"outcome", "external_effect"}:
                continue
            fields = row["fields"]
            is_work = event == "outcome"
            kind = fields["kind" if is_work else "capability"]
            status = fields["status"]
            if not row.get("key"):
                raise ValueError(f"{event} lacks identity; cannot score this window")
            identity = (kind, row["key"])
            ledger = jobs if is_work else effects
            previous = ledger.get(identity)
            if previous is None or at > previous[0]:
                ledger[identity] = (at, {status})
            elif at == previous[0]:
                previous[1].add(status)
            if is_work:
                decisions[kind][status] += 1
    if not seen:
        raise ValueError("No matching events for this segment and cutoff")

    def count_latest(ledger):
        counts = defaultdict(Counter)
        for (kind, _), (_, states) in ledger.items():
            value = next(iter(states)) if len(states) == 1 else "AMBIGUOUS_AT_CUTOFF"
            counts[kind][value] += 1
        return counts

    return {"segment": segment, "first_ms": first, "last_ms": last, "cutoff_ms": cutoff,
            "input_sha256_uncompressed": input_digests, "distinct_records": len(seen),
            "jobs_by_latest_outcome": count_latest(jobs), "effects_by_latest_state": count_latest(effects),
            "raw_work_outcomes": decisions, "event_counts": event_counts}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--segment", required=True)
    parser.add_argument("--through", required=True, help="ISO timestamp with timezone")
    parser.add_argument("files", nargs="+", type=Path)
    args = parser.parse_args()
    through = datetime.fromisoformat(args.through)
    if through.tzinfo is None:
        parser.error("--through requires an explicit timezone")
    print(json.dumps(summarize(args.files, args.segment, round(through.timestamp() * 1000)), indent=2, sort_keys=True))
