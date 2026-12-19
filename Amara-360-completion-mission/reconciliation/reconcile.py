"""Offline publication diagnostics for one installation. No receipt or retry authority."""
import argparse
from collections import Counter, defaultdict
from contextlib import nullcontext
import json
from pathlib import Path
import re
import sys
from typing import NamedTuple

CAPABILITY = {
    "WA_GROUP_CHAT": "broadcast_group_whatsapp",
    "WA_GROUP_STATUS": "post_whatsapp_group_status",
    "WA_MY_STATUS": "post_whatsapp_media_status",
    "TIKTOK_POST_PUBLISH": "post_tiktok",
    "TIKTOK_STORY_PUBLISH": "post_tiktok_story",
    "INSTAGRAM_PUBLISH": "post_instagram",
    "YOUTUBE_SHORT_PUBLISH": "post_youtube_short",
}
KIND = {c: ("WA_BROADCAST" if c.startswith("WA_") else c) for c in CAPABILITY}
HOLDS = {"SHOP_UNAVAILABLE", "SHOP_CHANGED", "ORIGIN_UNBOUND", "NO_ELIGIBLE_ORIGINAL", "WHATSAPP_SESSION_REQUIRED",
         "GALLERY_API_UNSUPPORTED", "GALLERY_VIDEO_PERMISSION_MISSING"}
OUTCOMES = {"DONE", "FAILED", "SKIPPED", "PARTIAL", "ESCALATED"}
QUEUE = {"accepted", "rejected_capacity", "started", "deferred", "completed",
         "needs_review", "policy_parked", "outcome"}
HELD = "publication_held_before_queue"
RELEVANT = QUEUE | {HELD, "offered", "external_effect", "effect_work_link"}
POSSIBLE = {"ACTING", "VERIFICATION_PENDING", "UNCERTAIN"}
STATES = POSSIBLE | {"CLAIMED", "VERIFIED", "CANCELLED", "FAILED"}


def require(ok):
    if not ok:
        raise ValueError("Invalid input")


def unique_fields(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs))
    return result


def opaque(value):
    require(isinstance(value, str) and re.fullmatch("[0-9a-f]{64}", value))
    return value


class Event(NamedTuple):
    at: int
    name: str
    key: str
    data: tuple


def extract(row):
    """Project before retaining or counting. Never copy free text into reports."""
    at, name, fields = row["at"], row["event"], row["fields"]
    require(isinstance(fields, dict))
    if name not in RELEVANT:
        return None
    key = opaque(row["key"])
    if name in {HELD, "offered"}:
        if name == "offered" and "publication" not in fields:
            return None  # Older build or a different type of work.
        p = fields if name == HELD else fields["publication"]
        channel = p["channel"]
        require(channel in CAPABILITY)
        reason = p["reason"] if name == HELD else ""
        require(reason in HOLDS if name == HELD else fields["kind"] == KIND[channel])
        require(type(p["scope_bound"]) is bool and type(p["destination_bound"]) is bool)
        due = p.get("scheduled_at")
        require(due is None or (type(due) is int and 10**12 <= due < 10**13))
        data = (channel, opaque(p["opportunity_ref"]), p["scope_bound"], p["destination_bound"], reason, due)
    elif name in {"external_effect", "effect_work_link"}:
        capability = fields["capability"]
        if capability not in CAPABILITY.values():
            return None
        if name == "effect_work_link":
            data = (capability, opaque(fields["work_ref"]))
        else:
            require(fields["status"] in STATES)
            data = (capability, fields["status"])
    elif name == "outcome":
        if fields["kind"] not in KIND.values():
            return None
        require(fields["status"] in OUTCOMES)
        data = (fields["kind"], fields["status"])
    else:
        data = ()
    return Event(at, name, key, data)


def read_events(streams, phone, segment, start, end, issues):
    events = {}  # Preserve source order for multiple transitions within one millisecond.
    for stream in streams:
        previous = 0
        for line in stream:
            try:
                require(line.endswith(b"\n"))
                row = json.loads(line.decode("utf-8"), object_pairs_hook=unique_fields)
                require(isinstance(row, dict) and isinstance(row["event"], str))
                require("phone" not in row or row["phone"] == phone)
                at = row["at"]
                require(type(at) is int and at > 0)
                require(re.fullmatch(r"amara-release-observation:[0-9]+", row["build_segment"]))
                if row["build_segment"] != segment:
                    issues["other_installation_rows_ignored"] += 1
                    continue
                if at < previous:
                    issues["clock_or_order_regressions"] += 1
                previous = at
                if not start <= at < end:
                    continue
                event = extract(row)
                if event is not None:
                    if event in events:
                        issues["repeated_projections_ignored"] += 1
                    events[event] = None
            except (ValueError, KeyError, TypeError, RecursionError):
                issues["invalid_journal_lines"] += 1
    return sorted(events, key=lambda e: e.at)


def read_plan(stream, phone, segment, start, end, issues):
    """Accept only a separate, contemporaneous, scoped planning extract."""
    plan = {}
    if stream is None:
        return plan
    for line in stream:
        try:
            require(line.endswith(b"\n"))
            row = json.loads(line.decode("utf-8"), object_pairs_hook=unique_fields)
            require(row["phone"] == phone and row["build_segment"] == segment)
            channel, ref = row["channel"], opaque(row["opportunity_ref"])
            require(channel in CAPABILITY and ref not in plan)
            require(type(row["due_at"]) is int and start <= row["due_at"] < end)
            require(row["eligibility"] in {"eligible", "excluded", "unknown"})
            if row["eligibility"] == "excluded":
                opaque(row["policy_evidence_ref"])
            plan[ref] = (channel, row["due_at"], row["eligibility"])
        except (ValueError, KeyError, TypeError, RecursionError):
            issues["invalid_plan_lines"] += 1
    if issues["invalid_plan_lines"]:
        return {}  # Discard partial schedules, including conflicting duplicates.
    return plan


def describe_effect(key, rows, end):
    signals = [e.data[1] for e in rows]
    if signals == ["CLAIMED", "ACTING", "VERIFICATION_PENDING", "VERIFIED"]:
        state = "verified_sequence_observed"
    elif signals in (["CLAIMED", "ACTING", "FAILED"],
                     ["CLAIMED", "ACTING", "VERIFICATION_PENDING", "FAILED"]):
        state = "failure_observed"
    elif signals == ["CLAIMED", "CANCELLED"]:
        state = "cancellation_observed"
    elif signals in (["CLAIMED"], ["CLAIMED", "ACTING"],
                     ["CLAIMED", "ACTING", "VERIFICATION_PENDING"]) or signals[-1] == "UNCERTAIN":
        state = "unresolved_observation"
    else:
        state = "incomplete_or_conflicting_sequence"
    open_times = [e.at for e in rows if e.data[1] in POSSIBLE]
    result = {
        "transaction_ref": key, "signals": signals, "observation": state,
        "capabilities": sorted({e.data[0] for e in rows}),
        "first_signal_ms": rows[0].at, "last_signal_ms": rows[-1].at,
    }
    if open_times and state in {"unresolved_observation", "incomplete_or_conflicting_sequence"}:
        result["age_since_first_possible_dispatch_signal_ms"] = end - min(open_times)
    return result


def reconcile(streams, phone, installed, start, end, plan_stream=None):
    require(phone in {"TPS450M", "CPH1933"} and 0 < installed <= start < end)
    segment = f"amara-release-observation:{installed}"
    issues = Counter()
    plan = read_plan(plan_stream, phone, segment, start, end, issues)
    events = read_events(streams, phone, segment, start, end, issues)
    slots, effects = defaultdict(list), defaultdict(list)
    work, links = defaultdict(set), defaultdict(set)
    first_offer = {}
    queues, by_key = defaultdict(Counter), defaultdict(Counter)
    attached, unmatched = defaultdict(list), []
    for event in events:
        at, name, key, data = event
        if name in {HELD, "offered"}:
            channel, ref, *_ = data
            slots[ref].append(event)
            if name == "offered":
                work[key].add((channel, ref))
                first_offer.setdefault(key, at)
        elif name == "effect_work_link":
            links[key].add(data)
        elif name == "external_effect":
            effects[key].append(event)

    # A hold can precede a fresh binding. Only an offer can establish a queue join.
    owners = {key: next(iter(pairs)) for key, pairs in work.items() if len(pairs) == 1}
    issues["ambiguous_work_keys"] = len(work) - len(owners)
    for event in events:
        at, name, key, data = event
        if name not in QUEUE:
            continue
        if key not in owners or at < first_offer[key]:
            if name == "outcome":
                issues["unmatched_publication_kind_outcomes"] += 1
            continue
        channel, ref = owners[key]
        if name == "outcome" and data[0] != KIND[channel]:
            issues["conflicting_outcome_kind"] += 1
            continue
        signal = data[1] if name == "outcome" else name
        queues[ref][signal] += 1
        by_key[key][signal] += 1

    for key in sorted(links.keys() | effects.keys()):
        if key not in effects:
            issues["links_without_effects"] += 1
            continue
        rows = effects[key]
        detail = describe_effect(key, rows, end)
        caps = {e.data[0] for e in rows}
        candidates = set(links.get(key, ()))
        if key in work or not candidates:
            candidates.update((cap, key) for cap in caps)
        if len(candidates) == 1:
            cap, candidate = next(iter(candidates))
            if candidate in owners and first_offer[candidate] <= rows[0].at:
                channel, ref = owners[candidate]
                if caps == {cap} == {CAPABILITY[channel]}:
                    detail["work_ref"] = candidate
                    attached[ref].append(detail)
                    continue
        issues["unmatched_or_conflicting_transactions"] += 1
        unmatched.append(detail)

    observations = []
    summaries = defaultdict(Counter)
    for ref in sorted(slots.keys() | plan.keys()):
        rows = slots.get(ref, [])
        offered = sorted({row.key for row in rows if row.name == "offered"})
        channels = {row.data[0] for row in rows}
        summary = {
            "opportunity_ref": ref,
            "offers": sum(row.name == "offered" for row in rows),
            "hold_reasons": Counter(row.data[4] for row in rows if row.name == HELD),
            "work": [{"work_ref": key, "queue_events_and_outcomes": by_key[key],
                      "ambiguous": key not in owners} for key in offered],
            "queue_events_and_outcomes": queues[ref],
            "transactions": attached[ref],
        }
        scheduled = sorted({row.data[5] for row in rows if row.data[5] is not None})
        if scheduled:
            summary["observed_scheduled_at"] = scheduled
            if len(scheduled) > 1 or (ref in plan and plan[ref][1] not in scheduled):
                issues["conflicting_schedule_times"] += 1
        if ref in plan:
            channel, due, eligibility = plan[ref]
            channels.add(channel)
            summary.update(due_at=due, planned_eligibility=eligibility)
            if not rows:
                issues["planned_without_observation"] += 1
            if eligibility == "excluded" and attached[ref]:
                issues["excluded_with_transaction"] += 1
        if len(channels) != 1:
            issues["conflicting_channels"] += 1
        else:
            counts = summaries[next(iter(channels))]
            if rows:
                counts["observed_references"] += 1
            if ref in plan:
                counts["plan_" + plan[ref][2]] += 1
                if not rows:
                    counts["unobserved_plan_" + plan[ref][2]] += 1
            if offered:
                counts["references_offered"] += 1
            if summary["hold_reasons"]:
                counts["references_held_at_least_once"] += 1
            if attached[ref]:
                counts["references_with_transactions"] += 1
            counts.update("transaction_" + item["observation"] for item in attached[ref])
            counts.update({"queue_" + kind: n for kind, n in queues[ref].items()})
        if any(not (e.data[2] and e.data[3]) for e in rows):
            issues["incomplete_bindings"] += 1
            summary["incomplete_binding"] = True
        if len(attached[ref]) > 1:
            issues["multiple_transactions_for_reference"] += 1
        summary["channels"] = sorted(channels)
        observations.append(summary)
    return {
        "phone": phone, "build_segment": segment, "start_ms": start, "end_exclusive_ms": end,
        "decision": "insufficient_evidence", "due": None, "eligible": None,
        "accepted_sends": None, "verified_eligible_rate": None,
        "observed_references": len(slots), "supplied_plan_references": len(plan),
        "by_channel": summaries, "diagnostics": +issues, "references": observations, "unmatched_transactions": unmatched,
    }


def open_journals(paths):
    for path in paths:
        with path.open("rb") as stream:
            yield stream


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--phone", required=True, choices=["TPS450M", "CPH1933"])
    for name in ("installed", "start", "end"):
        parser.add_argument("--" + name + "-ms", required=True, type=int)
    parser.add_argument("--plan", type=Path)
    parser.add_argument("journals", type=Path, nargs="+")
    args = parser.parse_args()
    try:
        with (args.plan.open("rb") if args.plan else nullcontext()) as plan:
            result = reconcile(open_journals(args.journals), args.phone, args.installed_ms,
                               args.start_ms, args.end_ms, plan)
    except (ValueError, OSError):
        sys.exit("Check the installation and window timestamps and input file access.")
    print(json.dumps(result, indent=2, sort_keys=True))
    if any(key in result["diagnostics"] for key in (
            "invalid_journal_lines", "invalid_plan_lines", "clock_or_order_regressions")):
        sys.exit(2)


if __name__ == "__main__":
    main()
