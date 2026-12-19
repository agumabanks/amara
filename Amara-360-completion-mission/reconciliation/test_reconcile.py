"""Only synthetic fixtures. One character repeated 64 times stands for an opaque hash."""
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from reconcile import CAPABILITY, reconcile

PHONE = "TPS450M"
SEGMENT = "amara-release-observation:1000"
WORK, OTHER, REF, TX, MISSING = (char * 64 for char in "abcde")
CHANNEL = "WA_GROUP_STATUS"
CAP = CAPABILITY[CHANNEL]
GOOD = ("CLAIMED", "ACTING", "VERIFICATION_PENDING", "VERIFIED")


def lines(*records):
    return b"".join(json.dumps(row).encode() + b"\n" for row in records)


def event(name, at, key=WORK, **fields):
    return dict(event=name, at=at, key=key, fields=fields, build_segment=SEGMENT)


def publication(ref=REF, channel=CHANNEL):
    return dict(channel=channel, opportunity_ref=ref, scope_bound=True, destination_bound=True)


def offer(key=WORK, ref=REF, at=1200):
    return event("offered", at, key, kind="WA_BROADCAST", publication=publication(ref))


def hold():
    return event("publication_held_before_queue", 1100, **publication(), reason="NO_ELIGIBLE_ORIGINAL")


def link(key=WORK, cap=CAP):
    return event("effect_work_link", 1700, TX, capability=cap, work_ref=key)


def effect(key=WORK, states=GOOD, cap=CAP):
    return [event("external_effect", 1500 + n, key, capability=cap, status=state)
            for n, state in enumerate(states)]


def planned(ref=REF, eligibility="eligible"):
    return dict(phone=PHONE, build_segment=SEGMENT, due_at=1100, channel=CHANNEL,
                opportunity_ref=ref, eligibility=eligibility)


def report(*streams, plan=None):
    return reconcile([io.BytesIO(s) for s in streams], PHONE, 1000, 1100, 2000,
                     None if plan is None else io.BytesIO(plan))


class JournalTests(unittest.TestCase):
    def test_account_hold_does_not_count_as_queue_admission(self):
        for code in ("WHATSAPP_SESSION_REQUIRED", "GALLERY_VIDEO_PERMISSION_MISSING", "GALLERY_API_UNSUPPORTED"):
            held = event("publication_held_before_queue", 1100, **publication(), reason=code)
            entry, = report(lines(held))["references"]
            self.assertEqual({code: 1}, entry["hold_reasons"])
            self.assertEqual(0, entry["offers"])
            self.assertEqual({}, entry["queue_events_and_outcomes"])

    def test_gallery_and_held_proposals_join_exactly_one_reference(self):
        journal = lines(hold(), offer(), event("rejected_capacity", 1205), offer(OTHER, at=1300),
                        event("accepted", 1301, OTHER), event("started", 1302, OTHER),
                        *effect(TX), link(OTHER),
                        event("outcome", 1900, OTHER, kind="WA_BROADCAST", status="DONE"))
        result = report(journal, journal)
        self.assertEqual(1, result["observed_references"])
        entry, = result["references"]
        counts = result["by_channel"][CHANNEL]
        self.assertEqual(1, counts["observed_references"])
        self.assertEqual(1, counts["transaction_verified_sequence_observed"])
        self.assertEqual(1, counts["queue_accepted"])
        self.assertEqual(2, entry["offers"])
        self.assertEqual({"NO_ELIGIBLE_ORIGINAL": 1}, entry["hold_reasons"])
        self.assertEqual(dict(rejected_capacity=1, accepted=1, started=1, DONE=1),
                         entry["queue_events_and_outcomes"])
        self.assertEqual("verified_sequence_observed", entry["transactions"][0]["observation"])
        self.assertEqual(OTHER, entry["transactions"][0]["work_ref"])
        self.assertEqual(12, result["diagnostics"]["repeated_projections_ignored"])
        self.assertEqual("insufficient_evidence", result["decision"])
        for name in ("due", "eligible", "accepted_sends", "verified_eligible_rate"):
            self.assertIsNone(result[name])

    def test_start_retries_and_queue_success_are_not_delivery(self):
        entry, = report(lines(offer(), event("accepted", 1201), event("started", 1202),
                              event("deferred", 1300), event("started", 1310),
                              event("outcome", 1320, kind="WA_BROADCAST", status="DONE"),
                              event("completed", 1321)))["references"]
        self.assertEqual(2, entry["work"][0]["queue_events_and_outcomes"]["started"])
        self.assertEqual([], entry["transactions"])

    def test_partial_and_disputed_evidence_stays_visible(self):
        for statuses in [GOOD[:2], GOOD[:3], GOOD[:3] + ("UNCERTAIN",), GOOD + ("UNCERTAIN",)]:
            entry, = report(lines(offer(), *effect(states=statuses)))["references"]
            tx, = entry["transactions"]
            self.assertEqual("unresolved_observation", tx["observation"])
            self.assertEqual(499, tx["age_since_first_possible_dispatch_signal_ms"])
        for statuses in [("VERIFIED",), ("UNCERTAIN", "VERIFIED"), GOOD + ("FAILED",)]:
            entry, = report(lines(offer(), *effect(states=statuses)))["references"]
            self.assertEqual("incomplete_or_conflicting_sequence", entry["transactions"][0]["observation"])

    def test_same_millisecond_transitions_preserve_journal_order(self):
        rows = [dict(e, at=1500) for e in effect()]
        entry, = report(lines(offer(), *rows))["references"]
        self.assertEqual("verified_sequence_observed", entry["transactions"][0]["observation"])

    def test_unmatched_and_ambiguous_evidence_is_never_assigned(self):
        scenarios = [
            [hold(), *effect()],
            [offer(), offer(ref=MISSING), *effect()],
            [offer(), *effect(TX)],
            [offer(), *effect(TX), link(), link(OTHER)],
            [offer(), *effect(TX), link(cap="post_tiktok")],
            [offer(), *effect(cap="post_tiktok")],
            [offer(), offer(TX), *effect(TX), link()],
            [*effect(), offer(at=1600)],
        ]
        for rows in scenarios:
            result = report(lines(*rows))
            self.assertTrue(all(not r["transactions"] for r in result["references"]))
            self.assertEqual(1, len(result["unmatched_transactions"]))

    def test_no_context_bleed_across_builds_devices_and_window(self):
        result = report(lines(offer(), dict(effect()[0], phone="CPH1933"),
                              dict(effect()[1], build_segment="amara-release-observation:900"),
                              event("accepted", 2000), event("completed", 2500)))
        self.assertEqual(1, result["diagnostics"]["invalid_journal_lines"])
        self.assertEqual(1, result["diagnostics"]["other_installation_rows_ignored"])
        entry, = result["references"]
        self.assertFalse(entry["transactions"])
        self.assertFalse(entry["queue_events_and_outcomes"])

    def test_untrusted_fields_clock_regression_and_truncation(self):
        result = report(lines(offer(), event("outcome", 1310, kind="WA_BROADCAST", status="FAILED",
                                            failure_reason="private-text"),
                              event("accepted", 1300), offer(key="private-text"),
                              event("external_effect", 1400, capability=CAP, status="private-text"),
                              event("offered", 1700, kind="WA_BROADCAST")) + b'{"missing":"private-text"')
        self.assertNotIn("private-text", json.dumps(result))
        self.assertEqual(3, result["diagnostics"]["invalid_journal_lines"])
        self.assertGreaterEqual(result["diagnostics"]["clock_or_order_regressions"], 1)
        self.assertIsNone(result["verified_eligible_rate"])

    def test_missing_eligible_slot_remains_unobserved(self):
        result = report(lines(offer(), *effect()), plan=lines(planned(), planned(MISSING)))
        self.assertEqual(2, result["supplied_plan_references"])
        self.assertEqual(1, result["observed_references"])
        self.assertEqual(1, result["diagnostics"]["planned_without_observation"])
        self.assertEqual(1, result["by_channel"][CHANNEL]["unobserved_plan_eligible"])
        missing = next(r for r in result["references"] if r["opportunity_ref"] == MISSING)
        self.assertEqual("eligible", missing["planned_eligibility"])
        self.assertFalse(missing["work"])
        self.assertIsNone(result["verified_eligible_rate"])

    def test_one_invalid_plan_line_invalidates_the_whole_plan(self):
        for invalid in [planned(), planned(MISSING, "excluded"), dict(planned(MISSING), phone="CPH1933")]:
            result = report(lines(hold()), plan=lines(planned(), invalid))
            self.assertEqual(0, result["supplied_plan_references"])
            self.assertEqual(1, result["diagnostics"]["invalid_plan_lines"])
            self.assertEqual(1, result["observed_references"])

    def test_differing_channel_cannot_claim_a_scheduled_reference(self):
        plan = dict(planned(), channel="TIKTOK_POST_PUBLISH")
        result = report(lines(offer(), *effect()), plan=lines(plan))
        self.assertEqual(1, result["diagnostics"]["conflicting_channels"])
        self.assertFalse(result["by_channel"])

    def test_failure_after_acting_is_separate_from_work_failure(self):
        result = report(lines(offer(), *effect(states=("CLAIMED", "ACTING", "FAILED")),
                              event("outcome", 1900, kind="WA_BROADCAST", status="FAILED")))
        counts = result["by_channel"][CHANNEL]
        self.assertEqual(1, counts["queue_FAILED"])
        self.assertEqual(1, counts["transaction_failure_observed"])
        self.assertIsNone(result["accepted_sends"])

    def test_cli_writes_json_before_flagging_a_truncated_input(self):
        with tempfile.TemporaryDirectory() as directory:
            journal = Path(directory) / "synthetic.jsonl"
            cmd = [sys.executable, "-B", str(Path(__file__).with_name("reconcile.py")),
                   "--phone", PHONE, "--installed-ms", "1000", "--start-ms", "1100",
                   "--end-ms", "2000", str(journal)]
            journal.write_bytes(lines(offer()))
            result = subprocess.run(cmd, capture_output=True, check=True)
            self.assertEqual(1, json.loads(result.stdout)["observed_references"])
            journal.write_bytes(lines(offer()).rstrip())
            result = subprocess.run(cmd, capture_output=True)
            self.assertEqual(2, result.returncode)
            self.assertEqual(1, json.loads(result.stdout)["diagnostics"]["invalid_journal_lines"])

    def test_multiple_transactions_per_ref_and_excluded_work_are_flagged(self):
        result = report(lines(offer(), offer(OTHER), *effect(), *effect(OTHER)),
                        plan=lines(dict(planned(REF, "excluded"), policy_evidence_ref=MISSING)))
        self.assertEqual(1, result["diagnostics"]["multiple_transactions_for_reference"])
        self.assertEqual(1, result["diagnostics"]["excluded_with_transaction"])
        self.assertIsNone(result["eligible"])


if __name__ == "__main__":
    unittest.main()
