"""Offline checks for the handoff. This does not evaluate app behavior or authorize release."""
import csv
from collections import Counter
from datetime import datetime
from pathlib import Path
import sys

home = Path(__file__).resolve().parent

def require(test, message):
    if not test:
        raise ValueError(message)

def read(name):
    with (home / name).open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))

def check_tasks(tasks):
    expected = {role + str(i) for role, n in {"A":5, "B":6, "C":6, "L":4}.items() for i in range(1, n+1)}
    by_id = {row["ID"]: row for row in tasks}
    require(len(by_id) == len(tasks) and set(by_id) == expected, "Missing or duplicate ticket")
    active, done = set(), set()
    def visit(key):
        require(key in by_id, f"Unknown dependency {key}")
        require(key not in active, f"Circular dependency {key}")
        if key in done:
            return
        row = by_id[key]
        active.add(key)
        for col in ("Owner", "Task", "Code entry points", "Reproduction and fix check",
                    "Must refuse or prevent", "Operational proof", "Dependency owner", "Status"):
            require(row[col].strip(), f"Missing {col} in {key}")
        if row["Depends on"] != "None":
            for dep in row["Depends on"].split():
                visit(dep)
                require(int(by_id[dep]["Wave"]) <= int(row["Wave"]), f"{key} depends on later wave")
        active.remove(key)
        done.add(key)
    visit("L4")
    require(done == expected, "A ticket is disconnected from the release review")

def check_receipts(rows):
    expected = {
      "TPS": {"post_tiktok":(25,2,1,0),"post_instagram":(18,7,0,0),
              "broadcast_group_whatsapp":(9,7,1,1),"post_whatsapp_group_status":(0,30,25,0),
              "post_whatsapp_media_status":(0,0,5,0),"post_tiktok_story":(0,11,1,0),
              "tiktok_public_comment":(0,1,8,0)},
      "OPPO":{"post_tiktok":(16,1,3,0),"broadcast_group_whatsapp":(4,0,2,0),
              "post_whatsapp_group_status":(1,12,3,0),"notify_owner_whatsapp":(0,2,0,0),
              "post_tiktok_story":(0,12,1,0),"tiktok_public_comment":(0,0,10,0)}}
    states = ["VERIFIED","UNCERTAIN","FAILED","VERIFICATION_PENDING"]
    actual = Counter((r["Phone"],r["Action"],r["State at cutoff"]) for r in rows)
    wanted = Counter({(p,a,s): n for p,v in expected.items() for a,c in v.items()
                      for s,n in zip(states,c) if n})
    require(actual == wanted, "Device or channel baseline changed")
    require(len({(r["Phone"],r["Work ID prefix"]) for r in rows}) == len(rows) == 219, "Invalid work references")
    start = datetime.fromisoformat("2026-12-17T23:15:00+03:00")
    end = datetime.fromisoformat("2026-12-19T23:15:00+03:00")
    require(all(start <= datetime.fromisoformat(r["Last event EAT"]) < end for r in rows), "Out of window")
    unresolved = [r for r in rows if r["State at cutoff"] in ("UNCERTAIN","VERIFICATION_PENDING")]
    require(len(unresolved) == 86, "Hold count changed")
    return unresolved

def check_media(rows):
    require(len({(r["Phone"],r["Service listing"]) for r in rows}) == len(rows) == 16, "Service baseline changed")
    failures = Counter()
    for r in rows:
        failures[r["Phone"]] += int(r["TikTok HTTP 404 work results"])
        dates = [datetime.fromisoformat(r[k]) for k in ("First 404 EAT","Last 404 EAT","Last verified TikTok receipt for listing EAT")]
        require(dates[0] <= dates[1] < dates[2], "Invalid recovery timeline")
    require(failures == {"TPS":18, "OPPO":32}, "Media errors changed")

if __name__ == "__main__":
    check_tasks(read("tickets.csv"))
    holds = check_receipts(read("baseline/amara-2026-12-19-receipts.csv"))
    check_media(read("baseline/amara-2026-12-19-media.csv"))
    if "--export-review" in sys.argv:
        with (home / "review-only.csv").open("w",encoding="utf-8",newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=[*holds[0], "Instruction"])
            writer.writeheader()
            for row in holds:
                writer.writerow(dict(row, Instruction="Read-only evidence review. Never replay."))
    print("Handoff checked. 21 linked tickets, 219 actions, 86 held, 50 image errors across 16 listings.")
    print("No implementation, release or production outcome was tested.")
