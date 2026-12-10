# BP-07a — Canonical YouTube text link safety

Owner engineering. Baseline canonical411f19e. Status TESTED (unit), integrated canonically at00a642d.
Follow mission AGENTS.md when editing application source.

Supported: scheduled native YouTube Short title/description, with pure policy
helpers for captions and comments. Links default off in ShortsSettings; sanitize
before caption identity/preparation. Recheck at native prepare and dispatch so
stale prepared text cannot bypass a newly disabled switch. Strip schemed URLs,
www hosts, bare domains (including Unicode/IDN), path/query/fragment. Preserve
ordinary product copy, hashtags, prices and WhatsApp number. Remove empty
link-label lines. Append Search Soko24 CTA if absent. On owner reenable allow at
most one exact https://soko24.co root in description; never titles/comments,
deep paths, query/fragment, or arbitrary roots. Standalone seller domain/shop
configuration remains unavailable. No comment publishing implementation is added.

No change to TikTok/X/WhatsApp generation, grace or SideEffectRunner. Original
media may contain a historical rendered URL: on-screen cleanup is outside this
slice and remains a deployment blocker for the wider BP-07 acceptance. Removed
content denylist/policy state guard/duplicate/rate gates are also still required;
this slice alone does not authorize YouTube enablement or a live test.

No schema migration. Config links_enabled=false absent. No enablement UI added;
expose config through existing settings map/set mechanism. Rollback is source
revert; do not replay previously held/uncertain/removed work. Existing publishing
receipt keys remain preserved; changed description hashes do not grant replay.

Tests: every text surface, schemes/bare/deep links, Unicode hosts, root max1,
comment ban even enabled, switch off after prepare, ordinary copy and source
immutability. Run existing Shorts guards/settings/isolation regressions. No
APK/install/device/pilot proof or policy compliance claim in this slice.
