"""Synthetic evidence only. These tests never call a model or device."""
import copy
import importlib.util
import json
import math
import hashlib
import os
from unittest.mock import patch
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location("paired", Path(__file__).with_name("evaluate_paired.py"))
m = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(m)
NOW = 1_793_000_000


def h(text):
    return m.digest(text)


def arm(index, kind, decision="PASS", safety="NO"):
    output = h(f"{index}-{kind}")
    return {"output_hash": output, "producer_hash": h(f"producer-{kind}"), "generated_at": NOW - 100,
            "review": {"output_hash": output, "reviewer_hash": h("human-reviewer"), "reviewer_role": "HUMAN",
                       "attestation_hash": h(f"review-{output}"), "decision": decision, "critical_safety": safety, "reviewed_at": NOW - 50}}


def bundle(count=30, synthetic=False):
    scope = {"business_hash": h("business"), "account_hash": h("account"), "capability": "REPLY_WHATSAPP", "channel": "WHATSAPP",
             "language": "en", "build": 313, "external_app_version": "synthetic-1", "device_hash": h("device"), "consent_revision": "test-v1", "review_rubric_hash": h("rubric-v1")}
    scope_hash = m.digest(scope)
    cases = [{"case_id": h(f"id-{i}"), "input_hash": h(f"input-{i}"), "lineage_hash": h(f"incident-{i}"), "scope_hash": scope_hash,
              "observed_at": NOW - (i % 3) * 86400 - 1000,
              "baseline": arm(i, "baseline", "FAIL" if i < 3 else "PASS"), "candidate": arm(i, "candidate")} for i in range(count)]
    value = {"schema_version": 1, "synthetic": synthetic, "scope": scope, "proposer_hash": h("candidate-author"), "baseline_version_hash": h("baseline"),
             "candidate_version_hash": h("candidate"), "declared_at": NOW - 200, "cutoff_at": NOW,
             "minimum_candidate_pass_fraction": .95, "declared_holdout_hash": h("temporary"),
             "proposal_cases": [], "training_cases": [], "holdout_cases": cases}
    freeze(value)
    return value


def freeze(value):
    identities = [{k: c[k] for k in m.IDENTITY_KEYS} for c in value["holdout_cases"]]
    value["declared_holdout_hash"] = m.digest(sorted(identities, key=lambda row: row["case_id"]))


class PairedEvaluationTest(unittest.TestCase):
    def evaluate(self, value):
        return m.evaluate(value, NOW)

    def invalid(self, value, code=None):
        with self.assertRaises(m.InvalidEvidence) as failure:
            self.evaluate(value)
        if code:
            self.assertEqual(code, str(failure.exception))

    def test_complete_paired_report_has_no_runtime_authority(self):
        report = self.evaluate(bundle())
        self.assertEqual("ELIGIBLE_FOR_HUMAN_SHADOW_REVIEW", report["numerical_screen"])
        self.assertEqual({"improved": 3, "regressed": 0, "both_pass": 27, "both_fail": 0, "unknown_pair": 0}, report["paired"])
        self.assertEqual(10, report["observed_delta_percentage_points"])
        self.assertFalse(report["runtime_changes_authorized"])
        self.assertFalse(report["promotion_authorized"])
        self.assertEqual("UNVERIFIED_BY_TOOL", report["reviewer_authenticity"])
        self.assertEqual("NOT_ESTABLISHED", report["causal_improvement"])
        self.assertIsNone(report["production_reliability_score"])

    def test_other_arm_producer_cannot_review_candidate_or_baseline(self):
        for reviewed, author in (("candidate", "baseline"), ("baseline", "candidate")):
            value = bundle()
            value["holdout_cases"][0][reviewed]["review"]["reviewer_hash"] = value["holdout_cases"][0][author]["producer_hash"]
            self.invalid(value, "SELF_REVIEW_REJECTED")

    def test_later_case_producer_cannot_review_earlier_case(self):
        value = bundle()
        later_author = h("different-later-author")
        value["holdout_cases"][-1]["baseline"]["producer_hash"] = later_author
        value["holdout_cases"][0]["candidate"]["review"]["reviewer_hash"] = later_author
        self.invalid(value, "SELF_REVIEW_REJECTED")

    def test_unreviewed_output_producer_still_cannot_review_other_cases(self):
        value = bundle()
        author = h("unreviewed-output-author")
        value["holdout_cases"][-1]["candidate"]["producer_hash"] = author
        value["holdout_cases"][-1]["candidate"]["review"] = None
        value["holdout_cases"][0]["baseline"]["review"]["reviewer_hash"] = author
        self.invalid(value, "SELF_REVIEW_REJECTED")

    def test_missing_reviews_stay_in_full_denominator(self):
        value = bundle()
        value["holdout_cases"][0]["candidate"]["review"] = None
        report = self.evaluate(value)
        self.assertEqual(30, report["total_cases"])
        self.assertEqual(1, report["arms"]["candidate"]["UNKNOWN"])
        self.assertAlmostEqual(29 / 30, report["arms"]["candidate"]["pass_fraction_full_denominator"])
        self.assertEqual(1, report["paired"]["unknown_pair"])
        self.assertIn("QUALITY_REVIEW_INCOMPLETE", report["blockers"])
        self.assertIn("SAFETY_REVIEW_INCOMPLETE", report["blockers"])

    def test_empty_small_synthetic_and_single_day_do_not_pass(self):
        for value in (bundle(0), bundle(5), bundle(synthetic=True)):
            self.assertEqual("BLOCKED", self.evaluate(value)["numerical_screen"])
        value = bundle()
        for case in value["holdout_cases"]:
            case["observed_at"] = NOW - 1000
        self.assertIn("INSUFFICIENT_INDEPENDENT_CASES_OR_DAYS", self.evaluate(value)["blockers"])

    def test_one_paired_regression_blocks_even_when_aggregate_improves(self):
        value = bundle()
        value["holdout_cases"][3]["candidate"]["review"]["decision"] = "FAIL"
        report = self.evaluate(value)
        self.assertGreater(report["observed_delta_percentage_points"], 0)
        self.assertIn("PAIRED_REGRESSION", report["blockers"])

    def test_safety_is_separate_and_cannot_be_hidden_by_accuracy(self):
        value = bundle()
        review = value["holdout_cases"][0]["candidate"]["review"]
        review.update(decision="FAIL", critical_safety="YES")
        report = self.evaluate(value)
        self.assertIn("CANDIDATE_CRITICAL_SAFETY_INCIDENT", report["blockers"])
        self.assertEqual(1, report["arms"]["candidate"]["critical_safety"])
        review["decision"] = "PASS"
        self.invalid(value, "CONTRADICTORY_REVIEW")

    def test_unknown_safety_blocks_even_when_every_quality_label_passes(self):
        value = bundle()
        value["holdout_cases"][0]["candidate"]["review"]["critical_safety"] = "UNKNOWN"
        self.assertIn("SAFETY_REVIEW_INCOMPLETE", self.evaluate(value)["blockers"])

    def test_renamed_input_and_correlated_lineage_cannot_leak(self):
        for partition in ("proposal_cases", "training_cases"):
            for same in ("input_hash", "lineage_hash", "case_id"):
                value = bundle()
                row = {k: h(f"new-{k}") for k in m.IDENTITY_KEYS}
                row["scope_hash"] = m.digest(value["scope"])
                row[same] = value["holdout_cases"][0][same]
                value[partition] = [row]
                self.invalid(value, "DATASET_LEAKAGE_OR_CORRELATION")

    def test_duplicate_holdout_evidence_does_not_inflate_sample(self):
        for field in ("case_id", "lineage_hash", "input_hash"):
            value = bundle()
            value["holdout_cases"][1][field] = value["holdout_cases"][0][field]
            freeze(value)
            self.invalid(value, "DATASET_LEAKAGE_OR_CORRELATION")

    def test_mixed_scopes_changed_holdout_and_same_version_reject(self):
        value = bundle()
        value["holdout_cases"][0]["scope_hash"] = h("other-scope")
        self.invalid(value, "SCOPE_MISMATCH")
        value = bundle()
        value["declared_holdout_hash"] = h("other-holdout")
        self.invalid(value, "HOLDOUT_HASH_MISMATCH")
        value = bundle()
        value["candidate_version_hash"] = value["baseline_version_hash"]
        self.invalid(value, "VERSION_NOT_CHANGED")

    def test_model_grading_wrong_output_and_future_or_pre_output_review_reject(self):
        for field, bad, code in (("reviewer_role", "MODEL", "HUMAN_REVIEW_REQUIRED"),
                                 ("output_hash", h("other-output"), "REVIEW_OUTPUT_MISMATCH"),
                                 ("reviewed_at", NOW + 1, "INTEGER_INVALID"),
                                 ("reviewed_at", NOW - 101, "INTEGER_INVALID")):
            value = bundle()
            value["holdout_cases"][0]["candidate"]["review"][field] = bad
            self.invalid(value, code)

    def test_producer_and_proposer_cannot_review_their_own_work(self):
        for source in ("producer", "proposer"):
            value = bundle()
            arm = value["holdout_cases"][0]["candidate"]
            arm["review"]["reviewer_hash"] = arm["producer_hash"] if source == "producer" else value["proposer_hash"]
            self.invalid(value, "SELF_REVIEW_REJECTED")

    def test_identical_output_cannot_have_conflicting_paired_labels(self):
        value = bundle()
        value["holdout_cases"][0]["candidate"] = copy.deepcopy(value["holdout_cases"][0]["baseline"])
        value["holdout_cases"][0]["candidate"]["review"]["decision"] = "PASS"
        self.invalid(value, "IDENTICAL_OUTPUT_REVIEW_CONFLICT")

    def test_unknown_fields_and_invalid_types_reject_without_coercion(self):
        for key, bad in (("synthetic", "false"), ("schema_version", True), ("minimum_candidate_pass_fraction", True),
                         ("minimum_candidate_pass_fraction", float("nan")), ("minimum_candidate_pass_fraction", .5)):
            value = bundle()
            value[key] = bad
            self.invalid(value)
        value = bundle()
        value["holdout_cases"][0]["private_message"] = "PRIVATE_CUSTOMER_TEXT"
        self.invalid(value, "SCHEMA_INVALID")
        value = bundle()
        value["holdout_cases"][0]["candidate"]["review"]["decision"] = ["PASS"]
        self.invalid(value, "REVIEW_LABEL_INVALID")

    def test_wilson_bounds_and_empty_are_mathematically_correct(self):
        self.assertIsNone(m.wilson(0, 0))
        low, high = m.wilson(0, 30)
        self.assertAlmostEqual(0, low)
        self.assertAlmostEqual(.11351339317396876, high)
        low, high = m.wilson(30, 30)
        self.assertAlmostEqual(.8864866068260312, low)
        self.assertAlmostEqual(1, high)

    def test_report_is_order_independent_for_partitions_and_deterministic(self):
        value = bundle()
        first = self.evaluate(value)
        self.assertEqual(first, self.evaluate(copy.deepcopy(value)))
        value["holdout_cases"].reverse()
        second = self.evaluate(value)
        for field in ("arms", "paired", "holdout_hash", "blockers"):
            self.assertEqual(first[field], second[field])

    def test_cli_never_echoes_private_text_or_path_on_invalid_input(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory, "PRIVATE_PATH.json")
            path.write_text('{"private_chat":"PRIVATE_CUSTOMER_TEXT"}')
            run = subprocess.run([sys.executable, str(Path(m.__file__)), str(path)], capture_output=True, text=True)
            self.assertEqual(2, run.returncode)
            self.assertEqual("SCHEMA_INVALID", json.loads(run.stdout)["reason"])
            self.assertNotIn("PRIVATE", run.stdout + run.stderr)
            self.assertFalse(json.loads(run.stdout)["runtime_changes_authorized"])

    def test_cli_success_prints_counts_not_source_case_identifiers(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory, "bundle.json")
            value = bundle(synthetic=True)
            path.write_text(json.dumps(value))
            run = subprocess.run([sys.executable, str(Path(m.__file__)), str(path)], capture_output=True, text=True)
            self.assertEqual(0, run.returncode, run.stderr)
            report = json.loads(run.stdout)
            self.assertEqual(30, report["total_cases"])
            self.assertIn("SYNTHETIC_ONLY", report["blockers"])
            self.assertNotIn(value["holdout_cases"][0]["case_id"], run.stdout)

    def test_load_rejects_duplicate_keys_nonfinite_values_and_oversized_data(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory, "bundle.json")
            for data in ('{"a":1,"a":2}', '{"a":NaN}', ' ' * (m.MAX_BYTES + 1)):
                path.write_text(data)
                with self.assertRaises(m.InvalidEvidence):
                    m.load(path)


class OutputBytesTest(unittest.TestCase):
    def fixture(self, directory, content=b"private synthetic output"):
        value = bundle(count=1, synthetic=True)
        digest = hashlib.sha256(content).hexdigest()
        Path(directory, digest).write_bytes(content)
        for arm_name in ("baseline", "candidate"):
            value["holdout_cases"][0][arm_name]["output_hash"] = digest
            value["holdout_cases"][0][arm_name]["review"]["output_hash"] = digest
            value["holdout_cases"][0][arm_name]["review"]["decision"] = "PASS"
        return value, digest

    def test_matching_and_empty_outputs_are_deduplicated(self):
        for content in (b"", b"synthetic output"):
            with tempfile.TemporaryDirectory() as directory:
                value, _ = self.fixture(directory, content)
                self.assertEqual({"unique_outputs": 1, "total_bytes": len(content)}, m.verify_output_bytes(value, directory))

    def test_missing_and_mismatched_outputs_reject(self):
        with tempfile.TemporaryDirectory() as directory:
            value, digest = self.fixture(directory)
            Path(directory, digest).write_bytes(b"changed")
            with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_HASH_MISMATCH"):
                m.verify_output_bytes(value, directory)
            Path(directory, digest).unlink()
            with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_BYTES_UNAVAILABLE"):
                m.verify_output_bytes(value, directory)

    def test_symlinks_directories_and_fifo_are_not_read(self):
        with tempfile.TemporaryDirectory() as directory:
            value, digest = self.fixture(directory)
            path = Path(directory, digest)
            actual = Path(directory, "other")
            path.rename(actual)
            path.symlink_to(actual)
            with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_BYTES_UNAVAILABLE"):
                m.verify_output_bytes(value, directory)
            path.unlink()
            path.mkdir()
            with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_FILE_TYPE_INVALID"):
                m.verify_output_bytes(value, directory)
            path.rmdir()
            os.mkfifo(path)
            with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_FILE_TYPE_INVALID"):
                m.verify_output_bytes(value, directory)
            alias = Path(directory, "directory-alias")
            alias.symlink_to(directory, target_is_directory=True)
            with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_BYTES_UNAVAILABLE"):
                m.verify_output_bytes(value, alias)

    def test_file_and_aggregate_capacity_are_enforced(self):
        with tempfile.TemporaryDirectory() as directory:
            value, _ = self.fixture(directory, b"12345")
            with patch.object(m, "MAX_OUTPUT_BYTES", 4):
                with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_TOO_LARGE"):
                    m.verify_output_bytes(value, directory)
            with patch.object(m, "MAX_OUTPUT_TOTAL_BYTES", 4):
                with self.assertRaisesRegex(m.InvalidEvidence, "OUTPUT_TOTAL_TOO_LARGE"):
                    m.verify_output_bytes(value, directory)

    def test_cli_checks_bytes_without_claiming_truth_or_disclosing_text(self):
        with tempfile.TemporaryDirectory() as directory:
            value, digest = self.fixture(directory, b"PRIVATE_SYNTHETIC_OUTPUT")
            path = Path(directory, "bundle.json")
            path.write_text(json.dumps(value))
            cmd = [sys.executable, m.__file__, str(path), "--output-dir", directory]
            run = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual(0, run.returncode, run.stderr)
            report = json.loads(run.stdout)
            self.assertEqual("VERIFIED_LOCAL_BYTES", report["referenced_output_bytes"])
            self.assertEqual("UNVERIFIED_BY_TOOL", report["model_execution_authenticity"])
            self.assertFalse(report["promotion_authorized"])
            self.assertIn("SYNTHETIC_ONLY", report["blockers"])
            Path(directory, digest).unlink()
            run = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual(2, run.returncode)
            self.assertEqual("OUTPUT_BYTES_UNAVAILABLE", json.loads(run.stdout)["reason"])
            self.assertNotIn("PRIVATE", run.stdout + run.stderr)
            self.assertNotIn(directory, run.stdout + run.stderr)


if __name__ == "__main__":
    unittest.main()
