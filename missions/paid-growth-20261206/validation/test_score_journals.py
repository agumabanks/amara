import gzip
import json
from pathlib import Path
import tempfile
import unittest

from score_journals import summarize


class JournalCohortTest(unittest.TestCase):
    def test_overlap_retries_cutoff_and_conflicting_timestamps(self):
        def row(at, status, event="outcome", key="one", segment="candidate"):
            field = "kind" if event == "outcome" else "capability"
            return {"at": at, "build_segment": segment, "event": event, "key": key,
                    "fields": {field: "sample", "status": status}}

        facts = [row(1, "FAILED"), row(2, "DONE"), row(3, "FAILED"), row(1, "FAILED", segment="old"),
                 row(2, "VERIFIED", "external_effect"), row(2, "SKIPPED", key="two"), row(2, "DONE", key="two")]
        with tempfile.TemporaryDirectory() as directory:
            first, second = Path(directory) / "first.jsonl", Path(directory) / "active.gz"
            first.write_text("\n".join(map(json.dumps, facts)))
            second.write_bytes(gzip.compress(first.read_bytes()))
            score = summarize([second, first], "candidate", 2)
            self.assertEqual(score["distinct_records"], 5)
            self.assertEqual(score["jobs_by_latest_outcome"]["sample"], {"DONE": 1, "AMBIGUOUS_AT_CUTOFF": 1})
            self.assertEqual(score["raw_work_outcomes"]["sample"], {"FAILED": 1, "DONE": 2, "SKIPPED": 1})
            self.assertEqual(score["effects_by_latest_state"]["sample"], {"VERIFIED": 1})
            first.write_text(json.dumps(row(1, "DONE", key=None)))
            with self.assertRaisesRegex(ValueError, "lacks identity"):
                summarize([first], "candidate", 2)
