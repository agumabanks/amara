"""Offline cross-check of the frozen audit and the first ledger recheck."""
from collections import Counter
import unittest
from check_plan import check_receipts, check_tasks, check_media, home, read, require


def check_review():
    tasks = read("tickets.csv")
    check_tasks(tasks)
    require(tasks == read("Amara-mission-tickets.csv"), "Ticket copies differ")
    for ticket in tasks:
        if ticket["Evidence link"]:
            require((home / ticket["Evidence link"]).is_file(), "Missing evidence for " + ticket["ID"])
    check_media(read("baseline/amara-2026-12-19-media.csv"))
    original = read("baseline/amara-2026-12-19-receipts.csv")
    held = check_receipts(original)
    expected = [dict(row, Instruction="Read-only evidence review. Never replay.") for row in held]
    require(read("review-only.csv") == expected, "Review-only list changed")
    compared = read("ledger-review-2026-12-20.csv")
    require(len(compared) == len(original), "Comparison lost or added actions")
    changes = []
    uncertain = Counter()
    for before, after in zip(original, compared):
        require(all(after[k] == v for k, v in before.items()), "Historical data changed")
        require(after["Instruction"] == "Review only. Never replay.", "Disposition changed")
        same = before["State at cutoff"] == after["Ledger state at review"]
        require(after["Comparison"] == ("matching_ledger_state" if same else "state_changed"),
                "Evidence classification changed")
        if not same:
            changes.append((before["Phone"], before["Work ID prefix"], after["Ledger state at review"]))
        if after["Ledger state at review"] == "UNCERTAIN":
            uncertain[after["Phone"]] += 1
    require(changes == [("TPS", "25644f387cc8", "UNCERTAIN")], "Unexpected state delta")
    require(uncertain == {"TPS": 59, "OPPO": 27}, "Historical holds changed")
    print("219 comparisons checked. All 86 unresolved records remain in the review list.")


if __name__ == "__main__":
    check_review()
    suite = unittest.defaultTestLoader.discover(str(home / "reconciliation"))
    result = unittest.TextTestRunner().run(suite)
    if not result.wasSuccessful() or result.testsRun < 14:
        raise SystemExit(1)
