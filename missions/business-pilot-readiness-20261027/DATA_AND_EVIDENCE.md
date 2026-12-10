# Pilot data and evidence contract

No live pilot data is created by this planning mission. `evidence/` contains an index/collection guide only. Example JSON files are explicitly synthetic. The future implementation must persist real records; documentation alone does not create an evidence pipeline.

## Storage and isolation

Keep business/customer raw data in encrypted application storage and an owner-approved private evidence store, with tenant/pilot access controls. Store screenshots only where needed and consented; they may contain private text even when accompanying prompts are redacted. Never commit raw chats, phone numbers, credentials, tokens or unredacted screenshots. A local screenshot path is not proof an owner received the image.

At setup, disclose external model providers, text fields transmitted, screenshot/vision consent, backend operator roles, host region/provider, backup location and subprocessors. Verify the actual deployment; do not assume data residency from code. Default optional telemetry/artifact uploads off until consent; record each consent revision. Do not expose other clients to pilot reviewers.

Define retention before collection: separate customer content, screenshots, de-identified measurement events and aggregate reports. Suggested starting review windows: raw pilot evidence 30 days after close, de-identified events 180 days, approved aggregates 12 months, all subject to client agreement and applicable requirements. These are proposed defaults, not implemented retention guarantees. Document legal/operational holds, access logs, deletion from device/remote/backups and anonymization limitations. Avoid sensitive birthdays/anniversaries unless purpose and permission are explicit.

## Minimum datasets

- businesses/profiles/facts: scoped IDs, revisions, authority, validity, consent and restrictions.
- pilot_manifests/certificates: contract scope, languages, contacts by private reference, devices, build/artifact hashes, gates and sign-offs.
- opportunities: earliest eligible inbound/due time, workflow, business/account pseudonyms, rule version, exclusion reason, target deadline and cohort.
- attempts/events: stable opportunity/attempt/transaction lineage; timestamps from wall and monotonic clocks where applicable; phase; account/recipient match; approval/grace decisions; dispatch certainty; verification and blocker reason; app/device/build; intervention and error class.
- quality_reviews: sampled record ID, rubric version, independent reviewer, factual correctness, relevance, language/tone, routing, critical defects, disagreement/adjudication. Redacted factual source references.
- handoffs/bookings/followups: originating inquiry, authority, status, acknowledgement, cancellation/opt-out and outcome references.
- health_intervals: observed healthy/unhealthy/unknown coverage, process deaths, crashes/ANRs, storage, network/power and recovery.
- evidence_index: immutable artifact ID, consent scope, private URI, digest, collection time, collector, reviewed_by/at, retention/deletion status and linked record IDs.
- incidents/releases/weekly_reports: cause, remediation, regression fixture, comparable cohorts and scoped claims.

Append original events; corrections reference superseded event IDs. Use idempotent ingestion and preserve device sequence numbers to detect gaps/duplicates. Define clock-skew correction without rewriting original timestamps. Version schemas and migrations, hash exports and record aggregation code/config revisions. Denylist/uncertain-replay records must survive restore and app update without restoring expired client permissions.

## Evidence quality

Native verification must bind exact account, recipient, content/media and timing to the action; a generic toast or old same-title post is insufficient. For consequential outcomes use independent recipient/platform observation where available. Record redaction and screenshots unavailable on older Android versions; do not invent attachments.

An export succeeds only after acknowledged durable storage plus integrity verification. Offline queues are bounded and report unsynced counts/age; rotate safely and surface full-disk/gap conditions. Test restore, integrity, access revocation and deletion. Derive weekly metrics from retained exports using a reproducible command; publish its version and expected checksums in the evidence index.

## Learning records

Persist versioned lessons, candidate diffs, evidence lineage, authority, independent reviews, held-out dataset identifiers/digests, shadow decisions, canary assignments, promotion/rejection, observed effect and rollback records. Link actions to the exact lesson/prompt/model versions used. Retain original observations and append corrections. Separate client facts from anonymized operational patterns and apply consent/deletion to derived datasets. Raw customer messages are never committed as training fixtures. See templates/learning-record.example.json and templates/learning-review.md.
