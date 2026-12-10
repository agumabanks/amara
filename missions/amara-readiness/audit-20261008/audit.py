#!/usr/bin/env python3
"""Aggregate a local Oppo snapshot without publishing message bodies or identities."""
import argparse
import collections
import datetime as dt
import hashlib
import json
from pathlib import Path
import sqlite3
from zoneinfo import ZoneInfo

parser = argparse.ArgumentParser()
parser.add_argument("snapshot", type=Path)
parser.add_argument("output", type=Path)
args = parser.parse_args()
zone = ZoneInfo("Africa/Kampala")
cutoff = 1791235260000  # 2026-10-06 00:21 Kampala: journal expiration

def connect(name):
    return sqlite3.connect((args.snapshot / "db/databases" / name).resolve().as_uri() + "?mode=ro", uri=True)

def rows(db, sql, params=()):
    return [dict(zip([d[0] for d in cursor.description], row))
            for cursor in [db.execute(sql, params)] for row in cursor.fetchall()]

result = {"timezone": str(zone), "window_start": dt.datetime.fromtimestamp(cutoff/1000, zone).isoformat(),
          "note": "Non-atomic live snapshot; each copied database passes integrity_check. Receipt counts use creation time and state at capture, not a production SLA.",
          "inputs": []}
for path in sorted((args.snapshot / "db/databases").glob("*.db")):
    db = connect(path.name)
    result["inputs"].append({"file": path.name, "bytes": path.stat().st_size,
                             "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                             "integrity": db.execute("PRAGMA integrity_check").fetchone()[0]})
    db.close()
with connect("amara_memory.db") as db:
    result["transactions"] = rows(db, "SELECT capability,state,COUNT(*) AS count FROM side_effect_transactions WHERE created_at>=? GROUP BY capability,state", (cutoff,))
    result["daily_transactions"] = rows(db, "SELECT date(created_at/1000,'unixepoch','+3 hours') AS day,capability,state,COUNT(*) AS count FROM side_effect_transactions WHERE created_at>=? GROUP BY 1,2,3", (cutoff,))
    result["all_uncertain"] = rows(db, "SELECT capability,COUNT(*) AS count FROM side_effect_transactions WHERE state='UNCERTAIN' GROUP BY capability")
    result["sales"] = rows(db, "SELECT COUNT(*) AS count,COALESCE(SUM(amount_ugx),0) AS amount_ugx FROM revenue_sales WHERE occurred_at>=?", (cutoff,))
    result["brain_failures"] = rows(db, "SELECT stage,disposition,terminal_outcome,COUNT(*) AS count FROM brain_failures WHERE created_at>=? GROUP BY 1,2,3", (cutoff,))
with connect("module_activity.db") as db:
    result["attempts"] = rows(db, "SELECT capability,outcome,failure_category,COUNT(*) AS count FROM receipts WHERE created_at>=? GROUP BY 1,2,3", (cutoff,))
    result["top_failure_reasons"] = rows(db, "SELECT capability,outcome,evidence AS reason,COUNT(*) AS count FROM receipts WHERE created_at>=? AND capability IN ('TIKTOK_POST_PUBLISH','TIKTOK_COMMENT_REPLY','WA_REPLY_INBOUND') AND outcome IN ('failed_before_dispatch','held') GROUP BY 1,2,3 ORDER BY count DESC LIMIT 15", (cutoff,))
with connect("amara_work_queue.db") as db:
    result["queue"] = rows(db, "SELECT kind,status,COUNT(*) AS count FROM work_items GROUP BY 1,2")
    result["posting_slots"] = rows(db, "SELECT p.day,p.platform,s.state,s.outcome,COUNT(*) AS count FROM posting_slots s JOIN posting_plans p USING(plan_key) WHERE s.at>=? GROUP BY 1,2,3,4", (cutoff,))
with connect("shorts_queue.db") as db:
    revisions = collections.Counter()
    for payload, state, kind in db.execute("SELECT payload,state,source_kind FROM shorts"):
        p = json.loads(payload)
        revisions[(state, p.get("ad", {}).get("version", "missing"), kind)] += 1
    result["shorts_queue"] = [{"state": k[0], "ad_version": k[1], "source_kind": k[2], "count": v} for k, v in sorted(revisions.items())]
with connect("amara_chats.db") as db:
    result["chat_events"] = rows(db, "SELECT direction,delivery_state,COUNT(*) AS count FROM chat_events WHERE observed_at>=? GROUP BY 1,2", (cutoff,))
# Parse each exported segment; the fresh current copy supersedes the older export.
result["journal_segments"] = []
for path in sorted((args.snapshot / "evaluation").glob("*.jsonl")):
    actual = args.snapshot / "latest.jsonl" if path.name == "evaluation-1791148881667.jsonl" else path
    first = last = None
    events = collections.Counter()
    bad = 0
    for line in actual.open():
        try:
            r = json.loads(line)
            stamp = int(r["at"])
            first = stamp if first is None else min(first, stamp)
            last = stamp if last is None else max(last, stamp)
            events[r["event"]] += 1
        except (ValueError, KeyError):
            bad += 1
    result["journal_segments"].append({"file": path.name, "bytes": actual.stat().st_size,
        "sha256": hashlib.sha256(actual.read_bytes()).hexdigest(), "first_at": first, "last_at": last,
        "events": dict(events), "malformed_lines": bad})
args.output.write_text(json.dumps(result, indent=2) + "\n")
print(json.dumps({"output": str(args.output), "database_integrity": [i["integrity"] for i in result["inputs"]],
                  "transactions": result["transactions"]}))
