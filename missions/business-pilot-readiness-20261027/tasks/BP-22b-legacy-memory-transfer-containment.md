# BP-22b / BP-34b — Contain unscoped legacy memory transfers

Owner engineering. Baseline38ab84a. Status IN_PROGRESS.
Follow mission AGENTS.md for code changes.

Audit: ChatStore exports summaries/offerings with no business scope; LearningLoop
exports unscoped patterns and skill scores; restore merges their content into
active stores. Stamping the current business name/scope on those rows would
misrepresent provenance and permit cross-business memory/learning contamination.

Small safe increment: mark the current legacy memory-transfer format unsupported
for operational import/export. Before calling any export/backend/import routine,
return an explicit paused/unsupported outcome. Preserve all local rows, existing
cloud snapshots, config values, canonical receipts and replay guards. Do not
pretend base64/gzip is encryption. Expose why cloud backup/restore is unavailable
through existing result message; UI must not say Saved/Restored on false result.

No new authority, upload, restore, network call, deletion, schedule change, or
learning promotion. This blocks a hazardous optional capability rather than
silently substituting another business. Automatic callers get the same result.

Tests: configured-on backup/restore fail before touching dependencies/network;
configured-off keeps existing off explanation. Existing codec remains readable
for private migration tooling, not runtime operational import. Legacy records
are not deleted or relabelled. Release requires scoped source records, protected
replay-state migration, privacy/consent and restore rehearsal before replacement
transfer format can be enabled. Rollback revert is technically possible but
must not re-enable unscoped import without a separate safety review.
