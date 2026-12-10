#!/usr/bin/env python3
"""Verify the pulled journals and emit aggregate diagnostic evidence only."""
import argparse
from collections import Counter
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path


def utc(ms):
    return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat()


def analyze(directory, manifest):
    start = int(datetime.fromisoformat(manifest["start_utc"]).replace(tzinfo=timezone.utc).timestamp() * 1000)
    end = int(datetime.fromisoformat(manifest["end_utc"]).replace(tzinfo=timezone.utc).timestamp() * 1000)
    files = []
    records = []
    for line in (directory / "device-sha256.txt").read_text().splitlines():
        expected, remote = line.split()
        path = directory / Path(remote).name
        raw = path.read_bytes()
        digest = hashlib.sha256(raw).hexdigest()
        if expected != digest:
            raise ValueError(f"Device hash mismatch: {path.name}")
        rows = [json.loads(line) for line in raw.splitlines()]
        records.extend(rows)
        files.append({"name": path.name, "bytes": len(raw), "sha256": digest, "records": len(rows)})
    records.sort(key=lambda row: row["at"])
    window = [row for row in records if start <= row["at"] <= end]
    outcomes = [row["fields"] for row in window if row["event"] == "outcome"]

    def rows(event):
        return [row["fields"] for row in window if row["event"] == event]

    def count(event, key):
        return dict(Counter(str(row.get(key)) for row in rows(event)))

    def exact_failure(kind, reason):
        return sum(row.get("kind") == kind and row.get("failure_reason") == reason for row in outcomes)

    latest = {row["event"]: row for row in records}
    inspection = latest["queue_inspection"]["fields"]
    readiness = latest["module_readiness"]["fields"]
    loop = inspection["loop"]
    health = readiness["health"]
    origin = rows("whatsapp_origin_navigation_failed")
    return {
        "start_utc": manifest["start_utc"], "end_utc": manifest["end_utc"],
        "files": files, "window_records": len(window), "window_outcome_events": len(outcomes),
        "window_first_event_utc": utc(window[0]["at"]), "window_last_event_utc": utc(window[-1]["at"]),
        "capture_last_event_utc": utc(records[-1]["at"]),
        "failure_events": {
            "whatsapp_waiting_signed_terminal": exact_failure("WA_REPLY_INBOUND", "Waiting for verified Terminal shop before replying"),
            "whatsapp_terminal_refresh_failed": exact_failure("WA_REPLY_INBOUND", "Terminal shop verification could not refresh; open Terminal to restore its session."),
            "tiktok_post_profile_unreadable": exact_failure("TIKTOK_POST_PUBLISH", "TikTok own-profile identity remained unreadable after bounded recovery; no post dispatched"),
            "tiktok_post_no_usable_offering": exact_failure("TIKTOK_POST_PUBLISH", "No checked offering has both usable required photos and an acceptable headline; nothing dispatched. Review catalogue media or the copy service."),
            "tiktok_comment_profile_unavailable": exact_failure("TIKTOK_COMMENT_REPLY", "Own TikTok profile identity unavailable"),
            "tiktok_comment_navigation_unreadable": exact_failure("TIKTOK_COMMENT_REPLY", "TikTok search or post navigation did not produce a readable result; no comment dispatched"),
            "group_exact_result_unavailable": exact_failure("WA_BROADCAST", "Exact group conversation could not be verified: search_result: no single exact contact result; no send attempted; next check per backoff schedule"),
            "group_prior_effect_held": exact_failure("WA_BROADCAST", "Prior group effect may have been dispatched; review or reconcile its receipt before retry; no send attempted; next check per backoff schedule"),
        },
        "search_return_checks": count("tiktok_search_return_check", "hold_reason"),
        "origin_navigation": {"events": len(origin), "exact_header": sum(row.get("exact_header") is True for row in origin),
                              "route_opened": sum(row.get("route_opened") is True for row in origin),
                              "matching_rows": count("whatsapp_origin_navigation_failed", "matching_message_rows")},
        "policy_deferrals": count("policy_deferred", "reason"),
        "session_budget_deferrals": count("session_budget_deferred", "reason"),
        "world_thermal": count("world", "thermal"),
        "terminal_recovery_screens": count("terminal_home_recovery_observation", "screen_class"),
        "followup_snapshot": {
            "at_utc": utc(latest["queue_inspection"]["at"]),
            "queue_statuses": dict(Counter(row["queue_status"] for row in inspection["queue"])),
            "owner_on": loop["ownerOn"], "running": loop["running"], "loop_state": loop["state"],
            "last_summary": loop["lastSummary"], "blocker_rows": len(loop["blockers"]),
            "ad_hold": inspection["ad_publishing_hold"],
            "youtube_enabled": readiness["settings"]["youtubeEnabled"],
            "instagram_enabled": readiness["settings"]["instagramEnabled"],
            "groq_rate_limit": health["groqRateLimit"],
            "last_terminal_identity_observed_utc": utc(latest["terminal_identity_observed"]["at"]),
            "last_terminal_identity_refreshed_utc": utc(latest["terminal_identity_refreshed"]["at"]),
        },
        "limitations": ["Event counters include retries and are not unique customers or deliveries.",
                        "Queue and blocker snapshots include older history outside the 48-hour window.",
                        "Follow-up snapshot is later than the fixed comparison window."],
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = analyze(args.directory, json.loads(args.manifest.read_text()))
    args.output.write_text(json.dumps(result, indent=2) + "\n")
    print(f"Device hashes and JSON verified: {result['window_records']} journal events in the comparison window.")
