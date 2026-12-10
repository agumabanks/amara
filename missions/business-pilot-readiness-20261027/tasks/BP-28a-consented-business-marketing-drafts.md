# BP-28a public business marketing drafts with scoped model consent

Owner engineering; BP-04/05/22/28/30 coupled draft-only slice. Implement in an
isolated worktree while clean canonicalbb21b4f serial regression runs. Merge
committed changes to canonical only after its run terminates. No platform action,
new provider key, automatic publishing, paid campaign launch or live model test.

Scenario: owner saves/reviews any business public profile, chooses an organic
channel/language and requests a marketing draft. Unreviewed/expired/wrong business
facts block. Separately disclose external processing host/model/purpose, require
native device credential for exact business/profile/provider/model/expiry consent.
Consent defaults off. No customer chats, private topics, screenshots, device memory
or Terminal identity fallback enter prompts. No silent current-business fallback.

Consent uses protected profile alias and exact profile revision;1–30day validity.
Revocation is immediate local owner control, no authentication prerequisite. Bind
pending grant to monotonic consent generation; revocation/profile edits/provider
or model changes invalidate previous/pending authority. Missing/corrupt state fails
closed. Recheck facts/consent before each actual provider attempt and after response.
Already transmitted data cannot be recalled; disclose this explicitly. Existing
Groq gateway/retry/rotation behavior for other callers remains unchanged.

Native enforced task contract allows PUBLIC_MARKETING_DRAFT only. Channel enum
LinkedIn/Instagram/TikTok/YouTube/X controls copy brief; paid LinkedIn launch and
all account access remain unavailable. Exact business/current profile/fact review,
consent revision, host/model, channel/language and source references retained.
Language output is experimental pending fluent review. Never call a draft correct,
approved, delivered or published merely because Groq returned text.

Bounded schema output title/body/source field names; no tool action/recipient or
spend permission from generated text. Owner sees UNREVIEWED draft with sources,
freshness and uncertainty. Model-supplied sources must be a subset of supplied
facts; this is provenance validation, not semantic truth proof. Missing facts or
sensitive/unsupported work must remain explicit unknown or human handoff.

Use existing encrypted artifact revision ledger for scoped draft snapshots; no
second general memory DB. Bound envelopes before legacy truncation, bound retained
history without silently deleting receipts. Edits/revoke leave historical drafts
retained but unusable for new generation/publishing. No automatic export/restore.
Deleted/tombstoned profile or lost key cannot read another business's content.

Tests: consent off/cancel/revoke-during-grant/expiry/model or endpoint change/wrong
profile, corrupt key, scope isolation; request count0 without consent; model failure,
revocation during request/retry and stale response rejection; no private context;
wrong fact references; channel-specific brief and draft-only result. UI pending/
error/retry/approval disclosure; existing business/Settings regressions. Physical
setup/model quality/latency and actual Groq call remain UNVERIFIED until consented
pilot. No SideEffectRunner/grace changes, no credentials in test fixtures/logs.
