#!/usr/bin/env python3
"""Summarize a private backend export without copying private rows into Git."""
import argparse
from collections import Counter
from datetime import datetime
import hashlib
import json
from pathlib import Path


def analyze(directory):
    manifest = json.loads((directory / "manifest.json").read_text())
    tables = {}
    for table, meta in manifest["tables"].items():
        raw = (directory / f"{table}.jsonl").read_bytes()
        if hashlib.sha256(raw).hexdigest() != meta["sha256"]:
            raise ValueError(f"Export digest mismatch: {table}")
        rows = [json.loads(line) for line in raw.splitlines()]
        if len(rows) != meta["count"]:
            raise ValueError(f"Export row count mismatch: {table}")
        tables[table] = rows
    events = tables["agent_events"]
    heartbeats = tables["agent_heartbeats"]
    outcomes = [row for row in events if row["event_type"] == "work.outcome"]
    latest_jobs = {row["job_id"]: row for row in outcomes}
    effects = [row for row in events if row["event_type"].startswith("effect.")]
    latest_effects = {row["effect_id"]: row for row in effects}

    def category(row):
        facts = json.loads(row.get("facts") or "{}")
        return facts.get("failure_category", "none") if isinstance(facts, dict) else "none"

    operations = {}
    for operation in sorted({row["operation"] for row in outcomes}):
        rows = [row for row in outcomes if row["operation"] == operation]
        jobs = [row for row in latest_jobs.values() if row["operation"] == operation]
        operations[operation] = {
            "outcome_events": len(rows),
            "distinct_jobs": len(jobs),
            "outcome_statuses": dict(Counter(row["status"] for row in rows)),
            "latest_job_statuses": dict(Counter(row["status"] for row in jobs)),
            "failure_categories": dict(Counter(category(row) for row in rows)),
        }
    effect_summary = {}
    for operation in sorted({row["operation"] for row in effects}):
        rows = [row for row in effects if row["operation"] == operation]
        verified = [row for row in rows if row["event_type"] == "effect.verified"]
        effect_summary[operation] = {
            "transitions": dict(Counter(row["event_type"] for row in rows)),
            "latest_effect_states": dict(Counter(row["event_type"] for row in latest_effects.values()
                                                 if row["operation"] == operation)),
            "last_verified_utc": verified[-1]["occurred_at"] if verified else None,
        }
    gaps = []
    resets = []
    for before, after in zip(heartbeats, heartbeats[1:]):
        gap = (datetime.fromisoformat(after["reported_at"]) - datetime.fromisoformat(before["reported_at"])).total_seconds()
        if gap > 900:
            gaps.append({"from_utc": before["reported_at"], "to_utc": after["reported_at"], "seconds": gap})
        if after["uptime_ms"] < before["uptime_ms"]:
            resets.append({"before_utc": before["reported_at"], "after_utc": after["reported_at"],
                           "before_uptime_ms": before["uptime_ms"], "after_uptime_ms": after["uptime_ms"]})
    sequence_gaps = sum(after["sequence"] != before["sequence"] + 1
                        for before, after in zip(events, events[1:])
                        if before["installation_id"] == after["installation_id"])
    return {
        "source": manifest["source"], "start_utc": manifest["start_utc"], "end_utc": manifest["end_utc"],
        "device_model": manifest["device"]["label"], "export_tables": manifest["tables"],
        "event_builds": dict(Counter(row["app_build"] for row in events)),
        "event_first_utc": events[0]["occurred_at"], "event_last_utc": events[-1]["occurred_at"],
        "event_sequence_gaps": sequence_gaps, "operations": operations, "effects": effect_summary,
        "heartbeat_samples": len(heartbeats),
        "accessibility_bound_samples": sum(row["accessibility_bound"] is True for row in heartbeats),
        "network_samples": dict(Counter(row["network_state"] for row in heartbeats)),
        "observed_field_samples": {field: sum(field in json.loads(row.get("observed_fields") or "[]") for row in heartbeats)
                                   for field in ("groq_healthy", "completed_tasks_24h", "failed_tasks_24h", "accessibility_bound")},
        "heartbeat_gaps_over_15_minutes": sorted(gaps, key=lambda row: row["seconds"], reverse=True),
        "uptime_resets": resets,
        "outcomes_without_detailed_reason_code": sum(row["reason_code"] is None for row in outcomes),
        "limitations": ["Backend mirrors do not contain full device journals or UI evidence.",
                        "Completed jobs do not necessarily represent external deliveries.",
                        "Unreported heartbeat fields are unknown, regardless of database defaults.",
                        "Alert counts are cumulative and repeated in snapshots, not independent failures.",
                        "No telemetry across a gap does not establish a crash or continuous availability."],
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("export", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = analyze(args.export)
    args.output.write_text(json.dumps(result, indent=2) + "\n")
    print(f"Verified export hashes and summarized {sum(m['count'] for m in result['export_tables'].values())} records.")
