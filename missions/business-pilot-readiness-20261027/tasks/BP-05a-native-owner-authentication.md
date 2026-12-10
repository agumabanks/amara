# BP-05a — Bound native owner authentication for protected setup decisions

Owner engineering. Baseline followingBP-04b. IN_PROGRESS.
Follow mission AGENTS.md for application changes.

New fact approval and policy release must not accept a boolean from a model,
customer message or Flutter as proof of owner identity. Use Android system device
credential confirmation initiated only by an explicit owner UI action. Require
secure device; no PIN/password is read, stored, typed or sent to Groq by Amara.
No fallback that silently treats an unlocked/non-secure phone as authenticated.

Native ephemeral challenge binds exact purpose/business/profile revision/payload
and callback. One pending challenge, monotonic expiry, consume once on any result;
cancellation/process death/timeout cannot execute a deferred action. Only the
Activity's system result callback may authorize the bound native action. Nothing
is persisted as a reusable owner-auth token or returned to a model/client.

While owner authentication is pending, automation mutations and screenshot
capture must stop; protected credential screen checks remain after timeout or
restart. No change to fast owner OFF/grace/SideEffectRunner semantics. Read-only
policy hold observations retain blocks; auth cannot dismiss a YouTube notice.

Unit tests: purpose/scope binding, parallel request rejection, timeout/cancel,
replay, restart and no automatic authority. Native Activity/device flow and
physical credential-screen noninteraction need controlled device evidence.
This component alone grants no business/account/channel permission. Owner role
and signed pilot scope remain separate from possession of the device credential.

## First complete integration
Use the native authorization flow for deleting an isolated business draft. This
provides a real owner workflow before fact approval/policy release use it. Bind
business UUID, expected revision and payload hash; remove only this draft after
system credential confirmation, retaining an opaque deletion tombstone. Never
clear canonical receipts, business permissions, policy latches or other profiles.
Report encryption-key cleanup uncertainty separately from logical removal.
Request codes are durably allocated and never reused, so a late response from an
old prompt cannot approve a new action after recreation/restart. No secure screen
lock means refusal with owner guidance, not a consent-bypass fallback.
