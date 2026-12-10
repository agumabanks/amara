# BP-03a / BP-04a / BP-22a — Portable local business setup foundation

Owner engineering. Baseline canonical00a642d. Status IN_PROGRESS.
Follow mission AGENTS.md for application changes.

Scenario: any owner records basic business information locally, resumes after
restart, edits without reinstalling, switches between separate business drafts.
Scope is draft preparation, not permission to contact clients or publish. UI
must state that saving does not activate accounts, capabilities or automation.
Existing Soko identity and operational profile remain authoritative for current
Soko workflows. No fallback from missing signed identity to this draft.

Fields: stable UUID, revision, public name, category (including custom), description,
timezone, currency, public offerings/FAQ and human-only topics. No customer chat,
credential, birthday or confidential client file. All profiles DRAFT; capabilities
remain disabled. Content is owner-entered, not yet externally verified. Retrieval
requires exact business ID and returns a defensive snapshot. No model writes.

Persistence: separate private preferences storing AES-GCM ciphertext via existing
AndroidKeystoreCodec; opaque business IDs only in index. Keystore loss/corrupt
ciphertext fails visibly, never overwrites or substitutes another profile.
Atomic save + revision comparison under process-wide lock; stale UI save rejected.
Bounds:10 profiles /32KB each. No cloud/export/backup integration; manifest has
allowBackup=false. No schema migration or automatic collection from old config.

UI: Settings entry opens immediately with async loading, plain labels, draft-only
explanation, saved/read-error distinctions, retry, save acknowledgement and stale
revision feedback. Save excludes blank name, invalid timezone/currency and oversized
text. Busy writes disable duplicate saves. No activation/approval switch.

Native components: new BusinessProfileStore, MainActivity bridge methods on IO;
Flutter channel methods and business setup screen/settings entry. No Runtime,
SideEffectRunner, grace, contacts, external platform actions or learning changes.

Tests: store reload/isolation, optimistic revision conflict, corrupt/absent
Keystore, encryption at rest, limits/invalid input, missing profile. Flutter load,
save/error and draft-only explanation; existing Settings regressions. Physical
latency and owner usability remain unverified; no live pilot acceptance.

Rollback source revert; leave encrypted profiles intact. No build/install/live
operation is authorized by this task alone. Next slices: authoritative per-fact
provenance/expiry/revocation, consent, accounts, approved task contracts and safe
scoped retrieval for draft planning, before any final-action admission.
