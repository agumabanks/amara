# BP-21g — trustworthy measurement provenance (design gate)

Objective: make retrospective reports distinguish when a fact occurred from when it entered the ledger, without inventing timestamps for existing records. This is not yet implemented or approved as a completed design.

Requirements before implementation:
- Add independently captured ingestion metadata transactionally at the point each opportunity, event, correction and quality review is written. Existing rows must remain intact with explicitly unknown provenance; do not backfill from asserted event times. Handle original created_at carefully and document its actual source. Unknown rows must be surfaced rather than silently represented as known.
- Define scope-bound event-time and knowledge-time cutoffs, inclusivity at each boundary, clock-skew/rollback handling, retries, same-time ordering, corrections referring to events outside the view and late arrivals. Avoid cross-business joins and avoid turning missing evidence into success or exclusions.
- Store each issued report and its exact generation parameters, provenance warnings, content hash, schema/build identifiers and generation time as an immutable, tenant-bound snapshot; label later recomputations and restatements distinctly and reference their predecessor. Specify consent, retention, deletion, export privacy and restored-key behavior before storage. A hash alone does not authenticate origin or establish completeness.
- Detect interrupted writes and process-death windows; transactional writes and report issuance must not produce partial success. Device clock is not independently authenticated; never promise an absolute real-world time from its timestamp alone.
- Migration tests from legacy database versions, unknown rows, old and new mixed records, post-cutoff/backdated insertions and corrections, simultaneous timestamps, rollback, duplicate retries, cross-tenant isolation, process death, backup/restore, consent/revocation and retention, snapshot/restatement consistency. Archive source/build/test identity and run supervised device checks prior to any real pilot claims.

Do not change grace-period or SideEffectRunner behavior. The BP-21e warning is only an interim disclosure; the design and implementation above remain outstanding. No actual pilot reliability or 10/10 score is inferred.
