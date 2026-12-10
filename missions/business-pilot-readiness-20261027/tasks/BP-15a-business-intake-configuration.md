# BP-15a business-scoped intake setup and preview

Owner engineering; base ff90242, isolated from frozen canonical regression.
Add optional standard intake fields to the existing encrypted business draft:
service, dates, group size, budget, area, contact preference. Default none.
Native code validates version, exact IDs, order, duplicates and bounds. Save CAS
and revision invalidation remain unchanged. No live qualification/send authority.

Owner chooses fields in setup, saves and previews at most two missing questions
for the exact saved business/revision. Local planner distinguishes supplied,
unclear and refused statuses; never asks refused fields again. All details given
still means HUMAN_REVIEW_REQUIRED, never a qualified lead. Opt-out, human-only
or owner takeover stops questions. Wrong scope rejects. No freeform extraction,
customer storage, model/network calls, app/contact activation or external effects.
English previews are not language certification. Missing human route remains
blocked. Standard schema is an initial supported contract; custom fields and real
reply integration/independent quality remain incomplete, not silently certified.

Tests: config validation, scope/revision, missing/refused/unclear, stop states,
max two questions, empty config, no inferred data/qualification, encrypted profile
reopen, legacy save compatibility, isolation; widget save/preview/error/no-send.
Preserve grace and SideEffectRunner. No schema migration/new database. Forward
rollback retains additive profile fields. No installation or live pilot.
