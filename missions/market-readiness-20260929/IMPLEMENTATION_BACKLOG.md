# Prioritized shipping backlog

## P0 — release gates

1. **Integrate the current source state.** Preserve the archived Avatar Ads prototype; review and commit coherent YouTube/WhatsApp/accessibility changes. Resolve the aggregate `./gradlew test` release-variant stall or define a documented equivalent full test gate. Then run `lintVitalRelease`, `assembleRelease`, inspect signing certificate/ABI/version/SHA-256, and reproduce from that commit. Owner: engineering. Acceptance: clean reviewed source builds and tests reproducibly; no debug certificate in distribution.
2. **Restore OPPO Accessibility and certify each phone separately.** Use the owner-visible recovery path when the phone is available. Do not clear app data, replay uncertain effects, or infer service readiness from an enabled Settings toggle. Owner: device operator. Acceptance: bound, stable service and captured read-only diagnostics after restart/update.
3. **YouTube production qualification.** Complete G3–G7 in `mission/youtube-production-readiness-20260928/MISSION.md`: automatic owner-channel read, account mismatch, queue reason classification/capacity, read-only uncertain reconciliation, dispatch interruption/network matrix, upgrade/rollback, 24-hour and seven-day observation. Owner: engineering plus device operator. Acceptance: zero duplicates, wrong-account/shop/media uploads and unexplained receipt/channel count differences.
4. **WhatsApp group qualification.** Test typed reconciliation and exact group navigation against both installed WhatsApp versions and both devices. Preserve original uncertain receipts and group identity. Owner: engineering plus device operator. Acceptance: no repeat sends, wrong-group sends, false VERIFIED claims or alert storms; report opportunity/dispatch/verification denominators.

## P1 — paid product readiness

5. **Operator status in Amara.** Expose configured versus observed YouTube channel, last verified upload, queue counts by state/reason, next eligible time, group readiness/holds and actionable owner steps. The current home surface is broad but lacks this explicit publishing control panel. Owner: product/engineering. Acceptance: a client can explain why posting is waiting without private logs.
6. **Commercial entitlement and pairing.** Specify the $20/month plan, Soko Terminal pairing, trial/renewal/cancellation/grace period, device replacement, failed payment and support ownership. Implement server-authoritative entitlements before charging. Current staging search found device enrollment/management but no obvious subscription flow. Owner: product/backend. Acceptance: end-to-end paid, expired, cancelled and replaced-device tests.
7. **Privacy and support operations.** Review retention, export/delete, consent, credential handling, diagnostics redaction, support escalation and incident response for paying clients. Owner: product/security. Acceptance: documented and exercised flows, not only policy text.

## P2 — visual finish

8. **Design system across all screens.** Extend the home palette, typography, spacing, motion-reduction and interaction patterns to Work, Market, Chat, Settings, onboarding and Doctor. Add real-device screenshots at compact and large text scales. Owner: design/Flutter. Acceptance: no clipping, readable contrast, keyboard and screen-reader access, visual consistency.
9. **Avatar Ads later.** The prototype is archived because it could not compile and contained simulated enrollment. Reintroduce only after real consent, media, encryption, shop isolation, preview approval and deletion proof. Owner: separate feature mission. Acceptance: its own review and tests, with default OFF.

Publishing safety invariants: never auto-replay VERIFIED or UNCERTAIN effects; require exact account/shop/target/media before dispatch; a tap is not publication proof; account/permission recovery remains owner-visible.
