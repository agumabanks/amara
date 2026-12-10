# BP-07b — Durable YouTube policy observation and queue parking

Owner engineering. Baselinebb80f7a. Status TESTED (unit), not device/pilot verified.
Follow mission AGENTS.md for application changes.

Detect policy/removal/warning/strike/restricted-upload text without interacting
with any notice. A notice observed in YouTube/Studio freezes the device's YouTube
lane conservatively when actual account is unknown. Persist latch before further
navigation; keep exact text + screenshot private, notify locally, park all pending
and in-flight YouTube jobs as BLOCKED_POLICY (not failed/retried/completed).

Initial clear state is UNKNOWN and requires owner policy review before YouTube
publication; missing/unreadable state cannot be interpreted as healthy. No silent
release; this slice provides no release bridge. Owner-reviewed authenticated
release and screenshot review UI follow before enablement. Parked jobs never
resume when a latch is cleared. Retain policy rows through cleanup/requeue and
completion code; do not alter SideEffectRunner/grace semantics or other channels.

Hook read-only observation into foreground YouTube Short preparation, fill/taps,
verification/dispatch, and periodic internal checks without launching Studio or
clicking notices. Every owner-only label appeal/Take action/training/dismiss is
rejected by Short-specific controls. Broader generic Accessibility and recovery
routes require separate auditing before claiming every YouTube action covered.

Local notification has exact text and private screenshot reference; screenshot
view and confirmed remote owner delivery remain separate acceptance work. No
policy email access or hidden Studio warning detection is inferred from a clean
foreground screen. No platform API used.

Tests: conservative detection with negative normal-copy examples; durable latch
reopen; unknown failclosed; queued/inflight parking with non-YouTube isolation;
completion/requeue/cleanup cannot resurrect parked jobs; Short owner-only labels
rejected. Real notice/device/screenshot delivery acceptance absent.

Policy text potentially contains personal data: keep private app storage, no
Git/customer fixture data or backend upload. Exact private evidence/security and
retention remain BP-22; do not declare production privacy complete. Rollback
must retain latch/parked states and must not use an old binary to resume them.

## Scope extension during implementation
Shared Accessibility click/label/view-ID/text/scroll/navigation entry points now
check YouTube state and reject owner-only controls. Positional YouTube taps are
always denied because their target semantics are unknown. Non-YouTube surfaces
return before policy reads/scans. Terminal recovery's direct back action also
checks YouTube foreground drift. Account inspection checks policy before launch.
Policy source admission suppresses fresh jobs while held and records a named
WorkBlockers entry; Settings explicitly shows UNKNOWN/DETECTED. This reduces
queue churn without describing a hidden Studio screen as clean. Full route/device
audit and screenshot/owner delivery remain acceptance work.
