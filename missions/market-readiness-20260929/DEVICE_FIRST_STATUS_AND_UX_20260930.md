# Device-first Status and UI continuation — 2026-09-30

This note supersedes the device/build state in older handoffs. Worktree: `/var/www/cards.sanaa.ug/Sanaa-Agent` on `sanaa-vps`. Preserve its large pre-existing dirty state; do not reset it. Raw phone screenshots and logs stayed under `/tmp`, outside Git.

## Implemented in source

- Added `WhatsAppStatusSource` to propose an owner-opted-in photo Status at the owner-selected interval, within the existing work scheduler. It is OFF by default, respects quiet hours and external-send permission, and stops on an unresolved prior media-Status effect.
- `WorkExecutor.executeWhatsAppMediaStatus` selects a rotating listing from the currently signed-in Soko Terminal shop, durably binds the draft, renders the portrait creative, rechecks owner permission and shop identity at dispatch, and records a side-effect receipt. No platform-wide Soko catalogue lookup is intended.
- Media Status verification now requires the exact caption read-only on an own-Status surface, not simply in the share composer. If that observation fails, the result is uncertain and further scheduled Status posts hold. This path is not yet proven end-to-end on either live device; the owner setting remained OFF during install.
- Removed the old daily text Status leg from `MorningBroadcastModule` so it cannot compete with the media scheduler. A legacy direct text-Status work path still exists and should be reviewed before a commercial release.
- OpenCode LongCat 2.5 Preview simplified the Home attention card to one summary plus a detail sheet; primary integrated its test changes and updated `work_blockers_test.dart`. The detail sheet preserves all issue reasons and actions.

## Verification and devices

- Full Flutter UI suite: **47 passing**; Flutter analysis passed.
- Focused Status-source, Status-verification and morning-broadcast Android tests passed. Complete `:app:testDebugUnitTest :app:assembleDebug --offline` passed on 2026-09-30. Separate `:app:compileReleaseKotlin --offline` passed. `git diff --check` passed. These do not substitute for a signed release package or live publication proof.
- Final installed debug APK SHA-256: `1de19afe1bc3f547b760bc1c7cbad0a777e453707e2a85f260f334a8eb5b84cd`, version `0.10.84` / code `97`, with the same debug-signing identity used for in-place upgrades. Not a signed client release.
- Installed in place, no data wipe: OPPO `192.168.1.65:37659` at device `lastUpdateTime=2026-09-30 01:03:40`; TPS `192.168.1.66:5555` at `01:04:43`. Both launch, have live app PIDs and bound Accessibility service. The first 1,200 app-PID logcat lines after launch had no matched fatal exception. OPPO Home visibly shows the new compact attention card; TPS switched into TikTok under autonomous work before the screenshot, so its Home was not visually checked.
- OPPO Home still reports **39 issues to review**, with 37 needing review. This is not market readiness. A cleaner card must not obscure the need to resolve those issues.
- The first two read-only issue details on OPPO were (1) a WhatsApp broadcast held because a prior group effect may have dispatched, and (2) a TikTok post prepared no acceptable grounded headline from the checked offerings, so nothing was dispatched. The first needs receipt reconciliation, not forced retry; the second needs catalogue/headline investigation. No issue was dismissed.
- A further six-sheet scroll showed repeated `Wa broadcast` issues; this is evidence of many group-related holds in the 39, not 39 independent hardware failures. The full list was not exhaustively classified. Do not bulk-close it just to make Home look clean.

## Live publication gates still open

- Naalya E-Trade exact phone-bound group `dir-84045e38-05d6-43af-b3d4-9960fd696cb7` is permitted and set to 120 minutes but paused by four historic UNCERTAIN effects. Do not force a group ad or clear those receipts without exact target/message evidence.
- WhatsApp media Status automation is installed but OFF by default and not live-qualified. A single controlled owner-approved Status attempt, followed by observation of the actual own Status and no replay, is needed. The current read-only verification may fail if WhatsApp hides its caption in the node tree; that must remain an uncertain hold, not a false success.
- The current own-Status observation has no pre/post freshness comparison, so a historically identical caption could otherwise look like proof. Add fresh publication identity or time-bound evidence before calling unattended Status verification production-grade.
- OPPO YouTube Shorts has locally verified history, but the newest upload receipt still lacks external channel reconciliation. Do not claim this build published a new Short. TPS is active on TikTok, not proof of YouTube.
- For direct-chat delay/manager handoff, wait for a fresh phone-bound inbound from Sanaa One `+256780559481` and test the owner-first wait. Do not send via the duplicate name-only entry.
- Still required before paying clients: signed release, Android device/version matrix and multi-day unattended soak, real WhatsApp group and Status proof, YouTube channel proof, owner/manager conversation tests, and the Play foreground-service review. Never claim literal consciousness or guaranteed human impersonation.

## Next actions

1. Collect fresh, privacy-minimized OPPO/TPS diagnostics and inspect the 39 OPPO blockers by category; prioritize real delivery blockers without dismissing receipts.
2. Reconcile the four Naalya uncertain group effects from exact WhatsApp evidence. Only then allow the existing two-hour schedule to resume.
3. Qualify one controlled WhatsApp media Status on a phone with the owner setting deliberately enabled, and refine observation if WhatsApp's live UI differs. Stop on uncertainty.
4. Independently reconcile the newest OPPO YouTube Short on the signed-in channel; do not replay a potentially completed upload.
5. Re-test phone-bound Sanaa One inbound/owner-response timing when a fresh message arrives. Keep signed-release and 24/7 soak as explicit launch gates.
