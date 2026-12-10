# Accessibility recovery — 29 September 2026

## Live devices

Both connected phones initially had Accessibility enabled in Settings but no bound service, and Amara appeared in Android's crashed-services set. The main app processes were alive. Fresh observation exports at approximately 15:06 UTC showed both loops yielding on owner activity; an unreadable foreground while Accessibility is unavailable is conservatively treated as owner activity. The logs do not establish the original crash cause.

TPS450M (`192.168.1.66:5555`) was recovered by cycling its existing Accessibility setting over the explicitly authorized ADB connection. Android subsequently showed the service bound and no crashed services. Its existing scheduled loop resumed, and `post_tiktok` receipt `32e46d95a4796e809dc66b9b961860a4dc0ca14e38029f898196e79a389d6091` became VERIFIED at 2026-09-29 15:13:46.820 UTC (18:13 Uganda). No synthetic publication command was issued. The subsequent scheduled story receipt became UNCERTAIN and was not replayed. WhatsApp Autopilot was not enabled by this recovery.

OPPO CPH1933 (`192.168.1.65:40563`) rejects secure-settings writes. Its visible Accessibility settings were opened, but the foreground repeatedly changed into WhatsApp during inspection. Further taps were suspended while asking that the phone be left available. The owner confirmed someone is using OPPO, so further UI recovery is deferred until it is available. It subsequently went offline; reconnect returned Connection refused. Its last observed Accessibility state remained crashed/unbound. Recovery is incomplete on OPPO.

The repository recovery skill was read during this work. It prescribes owner-visible permission recovery and data-preserving replacement installs. No APK was installed, no app data was cleared, and neither app was force-stopped.

## App changes

- Phone access now presents a guided recovery card that distinguishes disabled permission, enabled/disconnected service, live connection, and unavailable health checks.
- Instructions explain selecting Sanaa Agent, toggling off/on when already enabled, confirming Android's prompt, and returning for verification. Restart/background-activity guidance is available if reconnection fails.
- Polls live health every two seconds while foregrounded, refreshes on resume, cancels polling on background/disposal, bounds a stalled check to ten seconds, and offers retry on failure.
- Enabled but unbound Accessibility is classified BLOCKED with accurate toggle guidance. Its recovery intent opens Accessibility rather than an unrelated vendor autostart screen.
- UI health, watchdog and action availability consistently use service readiness. Actual resumed Accessibility events clear the interrupted flag; a null event does not.
- Health bridge exceptions return a recoverable UI error instead of escaping the coroutine.

## Validation and deployment limitation

Flutter recovery and existing doctor tests: 10 passed. Focused analysis passed before the final bounded-check addition; final checks are recorded separately below.

The normal integrated Android build failed in pre-existing, untracked Avatar Ads scaffolding and KeystoreVault.kt (syntax errors, duplicate repository declarations, unresolved context and API references). Those unrelated sources were left intact. The focused-tests.gradle harness excludes only those sources for native regression validation; it is explicitly not a distribution build configuration. The recovery feature is not installed and this work does not certify a consumer release.

Final recovery UI tests: 2 passed after bounded-check and stale-state handling. Focused Flutter analysis: no issues. `git diff --check`: passed. Native recovery sources compiled with test-only Avatar Ads exclusion; the initial offline regression run could not resolve uncached test dependencies, so an online run was started.

The online focused native run completed successfully: 11 tests, zero failures/errors/skips, using the documented test-only exclusions. This does not clear the integrated release-build blocker.
