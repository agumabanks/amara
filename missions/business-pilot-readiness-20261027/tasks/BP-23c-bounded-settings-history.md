# BP-23c — bound a stalled Settings activity read

Owner: engineering. Base isolated `3c7e6a4`; exact approved 315 APK remains unchanged. Scope: Settings activity details only, no native effects or permissions.

Scenario: the summary loads, but the details bridge never completes. `_detailsRefreshing` stays true forever; the owner sees stale refreshing text and later refresh cannot retry. Bound the existing read to ten seconds, display the existing unavailable state, and release the refresh guard. A late result from the timed-out future must never overwrite a newer successful read or owner switch. Explicit refresh can retry immediately; periodic history throttle remains unchanged.

Change settings_screen.dart and existing responsiveness widget tests. Test pending read, ten-second timeout, owner controls still visible, explicit refresh/new success, and old future completion cannot reintroduce an error/count or overwrite owner power. Retain all existing tests and run full Flutter analysis/tests. No database/schema/network/consent/grace/SideEffectRunner change. No claim of physical latency or universal instant loading; native bridge work may continue after the UI timeout. No install or build-315 artifact modification. Future release requires new exact artifact approval and required gates.
