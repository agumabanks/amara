# BP-04b — Scoped fact resolution for safe draft planning

Owner engineering. Pending baseline afterBP-03b. IN_PROGRESS (deterministic resolution slice).
Follow mission AGENTS.md for application changes.

Implement deterministic authority/validity resolution of explicitly scoped facts
before model use. Typed field, value, business/profile revision, source reference,
revision, approval, validity interval, classification, allowed uses and optional
conversation scope. Never derive authority from model/customer instructions.

Owner-approved profile/document and signed catalogue sources can supply public
facts within their declared field ownership. Observed customer facts stay bound
to their conversation and may not be public marketing knowledge. Expired/revoked/
unapproved/conflicting/wrong-business/wrong-profile facts resolve UNKNOWN or
CONFLICT, never newest-text-wins. Conflicting prices cannot be confidently quoted.
Owner preferences and probabilistic hypotheses are not authoritative public facts.

First increment is a domain resolver with no live dispatch or cloud call.
Encrypted profile-owned fact persistence and owner review are follow-on slices;
this resolver alone does not activate a knowledge source. Drafts retain fact IDs
and versions. Runtime admission must recheck profile/consent/fact freshness later;
no current automatic reply/post path gains a standalone-identity bypass.

Tests cover source ownership, consent/use, revision/expiry/revocation, conflicting
sources, customer isolation, provenance, stale cached draft and explicit unknown.
Device lookup latency on1000 offerings/10000 facts remains a physical gate.

## Protected persistence/review continuation
Use existing AmaraMemory artifact_revisions for encrypted versioned fact-review
snapshots, not a competing fact database. Snapshot insertion precedes profile
reference commit; only the profile's exact current revision/reference is active.
Orphans from failed profile writes are inert. Bound encrypted envelope before the
legacy20000-character artifact limit, never accept truncation. Retain old snapshots
for audit;100 reviews/profile bound stops new approvals without deleting history.
Approval uses native system credential flow, exact current business/revision and
1–90day validity. Facts allow drafting only; no send/post/permission grant. Profile
edit clears active review and invalidates pending drafts. Tombstones block read.
