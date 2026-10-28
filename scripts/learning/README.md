# Offline paired learning evaluation v1

Use this before requesting a human-reviewed shadow experiment. It accounts for supplied independent human reviews of **paired baseline and candidate outputs on the same held-out cases**. It does not call a model, read a phone, generate outputs, change a prompt/rule, install anything, publish, or promote a candidate.

Run from the canonical repository:

```sh
python3 scripts/learning/evaluate_paired.py /private/path/evaluation-bundle.json > /private/path/report.json
python3 -m unittest discover -s scripts/learning -p 'test_*.py' -v
```

The input/output paths should be private with restrictive permissions and outside Git for real studies. The CLI prints a report to stdout only; it creates no extra data copy or report file. An unreadable/invalid input exits2 with a coded error and no raw input/path/exception. A valid report exits0 **even when its numerical screen is BLOCKED**; consumers must inspect `numerical_screen` and `blockers`. Neither outcome authorizes execution. The release validator runs the unit tests; no real evaluation is triggered by a build.

## Evidence preparation

1. Predeclare exact scope, baseline/candidate version manifests, a human review rubric, minimum candidate pass fraction (at least.95), and the held-out identity manifest. Each version digest must refer to a retained manifest with exact source/rules/prompts/model/configuration. Never use pass counts as a production reliability score.
2. Keep training/proposal cases separate from the held-out set. Retain original incident lineage and canonical input digests; changing a case ID does not make a new independent case. One independently attributable case per lineage. Freeze the holdout identities before evaluating; attest the freeze externally. The bundled60-case WhatsApp development corpus and public examples already used during development cannot by themselves establish unseen evaluation.
3. Generate baseline and candidate outputs offline/shadow with **no external actions**, preserving exact bytes and hashes separately in private evidence storage. One candidate is one immutable version; do not pool successive edited candidates. This checker takes hashes/labels only; it cannot prove referenced output bytes exist, that the model was actually run, or that version manifests are authentic.
4. Have a separate human reviewer inspect the exact outputs under the fixed rubric. Retain independent reviewer authorization, identity, review attestations and source outputs outside this hash-only bundle. A human label is PASS/FAIL/UNKNOWN; a critical-safety finding is YES/NO/UNKNOWN. PASS with a critical finding is invalid. Missing reviews must be null, not omitted cases. A reviewer whose supplied hash equals the producer or candidate proposer is rejected; actual independence/identity must still be externally verified. Model-generated/self-awarded quality labels are prohibited.
5. Run the checker, inspect every blocker and the paired outcomes, then arrange independent review. Even a complete numerical pass is **only eligible for human shadow review**, with no runtime/promotion authority. Run actual negative/adversarial regression tests, evaluate harm and quality, then obtain separate scoped authority before shadow/canary. No automatic code/permission/spend/policy/recipient changes.

## Bundle contract

See [the explicitly synthetic example](examples/synthetic-paired.json). All fields are exact; unknown fields reject. Case/input/lineage/scope/output/producer/reviewer/attestation/version/rubric identifiers are lowercase SHA256 hex. No chat text, customer names, phones, raw errors, prompts or outputs belong in this bundle. This reduces exposure but pseudonymous IDs and times can still be sensitive. Partition lists max10000 each; file max8MiB. Duplicate JSON keys, nonfinite numbers, implicit numeric/boolean coercion, cross-scope cases and duplicate/correlated identities reject.

`scope_hash` is SHA256 of the canonical scope object encoded with Python `json.dumps(scope, sort_keys=True, separators=(',', ':'), ensure_ascii=True, allow_nan=False)`. Scope binds business/account/capability/channel/language/build/app/device/consent/rubric. `declared_holdout_hash` uses the same canonical encoding on the list of only case_id/input_hash/lineage_hash/scope_hash objects, sorted by case_id. Original input and output digests must be computed from their immutable actual bytes under the study's retained manifest, not invented from labels. The tool can check reference consistency, not the underlying private bytes or real-world authority.

Times are UTC Unix seconds. Each output must be generated between the declared evaluation plan and cutoff; each review at or after its exact output and before cutoff; cutoff cannot be in the future. Case observation times can precede the evaluation plan for retrospective incident studies. Dataset freeze time and supplied timestamps remain unverified assertions until independently checked.

Full denominator includes PASS/FAIL/UNKNOWN. Reports show95% Wilson intervals for each arm, paired improvement/regression/unknown counts, absolute percentage-point change, safety findings and missing-safety review. Unknown-inclusive fractions are conservative observed pass fractions, not established population quality. A numerical screen requires at least30 unique cases across3 UTC observation dates, complete quality/safety labels, candidate pass fraction meeting the declared target, no candidate critical safety finding, no lost baseline pass, and observed paired improvement. These are minimum screening conditions, not proof of causality/statistical superiority. Synthetic input always blocks real eligibility. Small windows, unreviewed cases and no observed improvement remain named blockers. Zero observed safety incidents is not proof of zero risk. No /10 production score is calculated.

No labels, schemas, pilot data or receipts are migrated/deleted by the tool. Fix a faulty candidate through a new immutable version and a separately held-out cohort; retain original reports and failures. This slice supplies no shadow/canary/promotion/rollback runtime and no actual pilot certification.

## Optional retained output-byte verification

Use `python3 scripts/learning/evaluate_paired.py /private/bundle.json --output-dir /private/outputs` to verify the actual baseline/candidate raw outputs. Store each distinct output as a regular file named exactly by its SHA-256 (no extension). The operator is responsible for private directory/parent custody and consent; the tool never fetches, executes, modifies or prints these files. The final directory and output files cannot be symlinks. File descriptors are opened relative to the directory with no-follow/nonblocking flags; directories/special files are refused. Limits: 4 MiB each and 64 MiB total across unique outputs. Empty outputs can be verified; repeated references are counted once. Files changing during the read or with a wrong digest reject.

Successful optional verification sets `referenced_output_bytes` to `VERIFIED_LOCAL_BYTES` and includes only unique-output count and total bytes. Missing/unreadable files reject with `OUTPUT_BYTES_UNAVAILABLE`; digest mismatch rejects with `OUTPUT_HASH_MISMATCH`. Error output contains no raw output/path. Without the option the original `NOT_INSPECTED_BY_TOOL` status remains. Byte consistency does not establish quality, identity, original model execution, study freeze time or real-world outcome. It does not grant runtime/promotion authority or compute a production score.
