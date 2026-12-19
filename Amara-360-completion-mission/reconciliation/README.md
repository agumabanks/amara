# L2 offline publication reconciliation

This tool traces a publication from a planner hold or queue offer to observed transaction states for one phone and one installation. It reads local, redacted JSONL and writes a diagnostic report to standard output. It has no device, backend, dispatch, retry or database operations. Keep inputs and reports in an approved private directory outside the repository. Opaque identifiers can still link records across exports.

## Run

Use Python 3.9 or later and the standard library. Run the synthetic tests from this directory.

```sh
python3 -B -m unittest -v
```

For an approved redacted extract, supply the installation timestamp from the journal’s `build_segment` suffix, the start timestamp and the exclusive cutoff. All times are Unix milliseconds. Include all applicable journal segments in chronological order. This example uses illustrative timestamps and file names.

```sh
umask 077
python3 -B reconcile.py --phone TPS450M \
  --installed-ms 1797700000000 --start-ms 1797700000000 --end-ms 1797786400000 \
  /private/tps/evaluation-1.jsonl /private/tps/evaluation-2.jsonl \
  > /private/tps/publication-review.json
```

Use a separate run and input directory for `CPH1933`. Native journal rows lack a phone ID. The operator must verify provenance and map each installation timestamp to its validated version. Tagged rows with a conflicting `phone` are rejected. An installation timestamp alone cannot authenticate a device.

The reader expects UTF-8 JSON objects, one per line with a final newline. The journal shape follows `EvaluationJournal`, `PublicationObservation`, `WorkQueue` and `AgentRuntime` at canonical commit `68e5f84`. Keep `at`, `build_segment`, `event`, `fields` and the complete hashed `key` where present. Do not copy captions, credentials, raw links, contact information, screenshots or free-text failure descriptions into shared reports. The reader projects only approved identifiers, timestamps, state codes and counts.

## Optional schedule comparison

Add `--plan /private/tps/frozen-slots.jsonl` only when an independently preserved due-time schedule is available. The file is a separate input prepared by the reviewer. The phone journal does not produce this file. Use one unique, complete opaque opportunity reference per original slot, derived with the same scope, destination and channel rules as the application. This synthetic row illustrates the format.

```json
{"phone":"TPS450M","build_segment":"amara-release-observation:1797700000000","channel":"WA_GROUP_STATUS","opportunity_ref":"cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc","due_at":1797706000000,"eligibility":"eligible"}
```

Use `eligible`, `unknown` or `excluded`. Each exclusion also needs `policy_evidence_ref`, a 64-character lowercase hexadecimal reference to contemporaneous evidence. Verify it independently. Do not derive eligibility from a later work result. A duplicate reference, wrong scope, invalid line or out-of-window time invalidates the plan as a whole. A supplied slot without an observation remains visible as `planned_without_observation`. A missing event cannot distinguish missed work from lost telemetry.

## Read the report

- `by_channel` separates observed references, supplied plan counts, holds, offers, queue events, work results and transaction sequences. These counts can overlap. Conflicting channel assignments are listed under `references` and withheld from channel totals.
- `references` groups renewed preparations under the same opaque opportunity ID. Per-key `started` counts show observed runs. Queue `accepted` records admission only. A `DONE` outcome or `completed` event cannot establish delivery.
- A transaction joins through an exact matching work key or an unambiguous `effect_work_link` with a matching capability and preceding offer. A pre-queue hold cannot establish that join. Unlinked, disputed and out-of-window fragments need review. The report never joins by a historical CSV prefix, timing proximity or content similarity.
- `verified_sequence_observed` means the diagnostic journal contains the sequence CLAIMED → ACTING → VERIFICATION_PENDING → VERIFIED. Check the durable ledger, target, account, content, timestamps and independent evidence before accepting a receipt. A failure after ACTING does not identify whether a tap occurred. Open signals retain their age at cutoff from the first observed possible dispatch. It may understate the true age when history is missing.
- Duplicate projected events with identical timestamps collapse across segments. Distinct actions with identical projected fields in the same millisecond can be indistinguishable. Inspect repeated projections, missing bindings, multiple transactions for one reference, excluded slots with transactions and all unresolved signals. No observation authorizes replay.
- Exit code 0 means the reader completed. Invalid records or decreasing timestamps within a segment produce a partial report and exit code 2. Obtain a fresh consistent copy and investigate clock drift before relying on any counts. Review diagnostics even on exit 0. Empty input, missing segments, cross-file clock skew, silent event loss and an inaccurate device clock cannot be ruled out by the parser.

**The decision always stays insufficient evidence.** Due, eligible, accepted sends and verified eligible rate remain unknown. The journal cannot establish complete approved assignments, outages, account binding, accepted taps or historical receipts. Reconcile with the signed schedule, local ledger, queue, approved server acknowledgements and field review before completing the mission scorecard. Build 544 lacks publication references. Keep its 219 historical actions and 86 held outcomes separate under the existing handoff checks.
