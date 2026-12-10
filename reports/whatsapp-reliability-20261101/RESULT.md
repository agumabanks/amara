# WhatsApp reliability update — installed on OPPO

Build 359 / 0.10.341 installed in place; exact installed APK SHA-256 53a703e93b3b6ac1351065761089d0cf49b6531256dc3b15df0d718bb6f5ec0a matches the validated release. Clean committed source: 19a067b7466f1fffdde78baa2228791889a59b01. Existing signer and app data retained.

Changes:
- Exact direct greetings and identity questions can prepare a local response without a model credential or catalogue lookup. The 30-second owner window, protected-context checks, permissions and destination/send verification remain mandatory. Substantive questions still use the contextual model flow.
- Duplicate preference quotes in one model response no longer abort the conversation-memory transaction. Multiple exact current-message quotes retain intervening wording, including negation/correction, rather than inferring a preference from array order. Invalid evidence is excluded; encryption, replay/source ordering and contact isolation remain intact.
- Settings → WhatsApp Autopilot → Reply health now shows device-wide direct-message observations for the last 24 hours, verified replies, already-answered, waiting/overdue, needs-review, policy holds and archived records. Calls, groups and manager candidates are excluded. Reply latency uses only verified reply dispositions and original receipt timestamps. No samples means unknown, not zero.
- Reply health has an independent read-only bridge and refresh button. It no longer depends on slower general module history or Terminal IPC. An initially installed build 358 displayed unavailable; this was observed on-device, fixed, revalidated and replaced by 359. Two initial layout fixture failures classified the new read as a write; the fixture was corrected while retaining no-write assertions.

Validation: 2,800 Debug and 2,800 Release Android tests passed, zero failures/errors/skips; 158 interface tests passed; backend 23 tests / 293 assertions; 26 offline tests; five native groups with address/undefined-behavior sanitizers; source boundary and evidence-redaction checks passed. Full individual XML results, toolchain, dependency lock, DEX/ABI and signing manifests retained here.

Physical acceptance on installed 359: reply-health panel loaded, refresh changed displayed time from 13:22 to 13:23, screenshots captured. Settings retained 30-second wait, WhatsApp enabled, inbound replies and always-on coverage; Accessibility and foreground service connected, network online, owner on and no remote pause/lockout. Temporary inspection hold released. OPPO left on reply-health panel.

Observed last-24-hour snapshot at acceptance: 82 direct messages, 13 verified replies, 32 already answered, 0 waiting, 30 needing review, 7 needing no reply. Separate unreadable notification count 34. Median verified reply 1.7 minutes across 13 replies. These are historical device observations, not a new-build success rate or a customer-resolution score. The update has not established consistent 30-second end-to-end delivery or a measured reliability percentage increase. Historical unreadable media, route-verification failures, provider cooldowns and uncertain effects remain reviewable and were not replayed or marked delivered by this update.

No manually authored live customer test message was sent. No new provider APIs, channel permissions, keys or publishing features were enabled.
