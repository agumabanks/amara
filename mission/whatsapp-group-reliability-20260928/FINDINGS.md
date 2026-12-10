# WhatsApp group reliability — two-device diagnostic review

Collected2026-09-28 around00:02–00:04 UTC. This is a diagnostic/code-review mission; no application code changed, no group sent to, no permissions altered and no Avatar Ads work modified. Fresh diagnostic export was requested through the existing DUMP-protected EXPORT_OBSERVATION receiver. That appends diagnostics/copies journals; it does not navigate/send or clear logs.

## Evidence and privacy

Both release APKs reject `run-as`; private ledger/config databases were therefore not copied. Seven exported evaluation journals per phone were collected, plus recent3000-line Logcat requests, installed versions, Accessibility state and device time. Initial compressed archive transfer was truncated; complete extracted members were individually verified, and missing members refetched with gzip. `summary.json` contains per-file SHA256 comparisons against the phone export; only matching files count as complete source evidence. Journals were parsed and identical event records deduplicated. Current exports include multiple installed-build segments; latest-build statistics below select the newest `build_segment` per device, not all historical records.

Raw evidence is private at `/root/.codex/private-evidence/wa-groups-20260928/{oppo,tps}` (owner-only directory). Keep raw Logcat/customer context outside Git and shared reports. Repository summary includes counts, fixed diagnostic reasons, hashed IDs and integrity records only. No screenshots or active navigation were needed. Existing logs may contain sensitive text despite app redaction: future agents must not paste raw trees/messages/contact names into issues.

Device-clock current build segments start2026-09-26T19:38:05Z(OPPO) and19:42:13Z(TPS); package last-update text was22:37/22:42 in device local output. Do not mistake that timezone difference for proof of an APK mismatch. Installed version is0.10.77/90 on both; version alone does not certify source byte identity.

## Current-build observations

| Measure | OPPO CPH1933 | TPS450M |
|---|---|---|
| Observed segment ends |2026-09-28T00:02:25Z|2026-09-28T00:02:25Z|
| WhatsApp version |2.26.36.74|2.26.37.73|
| WhatsApp Business |No installed package details returned|2.26.37.73 installed too|
| Amara Accessibility |Enabled, bound; crashed set empty|Enabled/bound sets empty; crashed set empty|
| WA_BROADCAST outcomes |530 SKIPPED,1 FAILED,2 DONE|1 SKIPPED|
| Distinct group effect receipts observed in this segment |2 latest states VERIFIED|No group effects observed|
| Skipped: unresolved earlier dispatch |371|0|
| Skipped: exact-group navigation failed |159:100 search-result,53 search-surface,6 foreground|0|
| Other broadcast failure |1 morning broadcast composition failure|—|
| Explicit autopilot-disabled outcome |0|1|

`WA_BROADCAST` includes generic/morning broadcast work as well as group promotions, so the1 failed morning task must not be called a failed group send. Likewise530 skips are not530 transmissions: recovery checks produce new work keys. The current segment has only2 verified group effects; it cannot supply a credible group delivery success percentage across historical unresolved sends. Many old receipts may predate the retained journals. The absence of current uncertain effect events does not contradict recovery logs referring to older uncertain receipts.

Retained historical logs also contain Terminal identity recovery errors, older generic recovery wording and picker ambiguity. Do not prioritize historical frequency over the current build's371+159 pattern. Full retained/current/24 h counts are in `summary.json`. Other modules have issues too (e.g. Shorts escalation and TPS TikTok escalations), but this repair mission is deliberately WhatsApp-scoped.

Recent Logcat samples contain no `FATAL EXCEPTION` or `ANR in co.sanaa.agent` string; this bounded ring-buffer sample is not proof of a crash-free day. TPS lacks the service required to operate its UI right now, and an earlier outcome reports autopilot off. Do not enable the owner's switch to inflate activity or treat inactivity as reliability.

## Code findings and confidence

### F1 — Recovery hold amplification: observed

`modules/WhatsAppGroupSettings.kt:due/recoveryChecked` schedules paused groups for checks every30 min. `core/work/sources/WhatsAppGroupSource.kt` issues WA_BROADCAST occurrences keyed on due time; `WorkExecutor.executeWhatsAppGroup` then reports recovery as SKIPPED. This accounts for a large volume of work outcomes without attempted sends. Recovery deserves distinct typed events/dispositions and bounded per-group backoff. Group count and exact per-group recurrence cannot be reliably reconstructed from current outcome fields alone.

### F2 — Receipt reconciliation has fragile admission and missing durable resolution: source-confirmed

`WorkExecutor.kt` scans unresolved effects by display-name target/capability. Its historical photo verification branch is gated by `reason.contains("Uncertain", true)` rather than the persisted dispatch state. ACTING/VERIFICATION_PENDING or differently worded failures can be held without reaching that branch. Within the branch it calls `verifyCaptionedPhoto(target, caption)` and then `recordCheck`/`resume`; it does not visibly persist a resolution linked to the original effect receipt. `SideEffectTransaction.kt` intentionally makes UNCERTAIN terminal. Therefore simply changing that terminal row or marking a setting passed is not a correct fix: add an append-only reconciliation record/derived effective outcome and query it consistently while retaining duplicate protection.

This is a source-level defect/risk consistent with371 holds, not proof that every held receipt was actually delivered. Private receipt rows were unavailable. Require targeted sanitized export before claiming individual root causes or clearing any hold.

### F3 — Group identity and read verification lose route context: source-confirmed, causality to validate

`openWhatsAppGroup(groupId,target)` can use a saved notification route then search chats. But `verifyCaptionedPhoto` takes only a display-name target and calls `openWhatsAppTarget(target)` with its default `searchChats=false`. Recovery does not explicitly establish the correct group route before this verifier. Old delivered group photos can thus be checked through a weaker/different navigation path than normal group opening. Carry the stable directory ID, package and verified route into verification; a notification locator and equal display name alone are not full identity proof.

`isExactWhatsAppConversation` requires an editable composer, coupling readable conversation identity to permission to send. An admin-only/read-only group may expose history but no composer; that should be a typed posting-restriction status, not automatically “not found.” Do not remove posting-permission checks from dispatch when separating these predicates.

### F4 — Search diagnostics conflate causes: observed + source-confirmed

100 result and53 search-surface failures are recorded on current OPPO. `clickSearchResult` returns Boolean for no matches, multiple matches and unrecognized row structures. `WhatsAppTargetMatching` deliberately rejects truncated names, which is a sound identity safeguard; fixing navigation must not replace it with first/prefix-match sends. Capture bounded structural selector evidence, normalize names consistently, distinguish no result/ambiguous/localized/unsupported layout/restricted group/stale saved identity and test real WhatsApp builds. Current logs alone cannot identify which individual groups were renamed, duplicated, inaccessible or affected by UI changes.

### F5 — Alerts remain noisy after reason wording changes: source-confirmed

`WorkBlockers.flag` grants6 h suppression only to reasons starting exactly “Group recovery check unresolved.” Current reasons start “Prior group effect…” or “Exact group conversation…” and instead use the generic30 min interval. Use typed blocker categories and meaningful transition notifications; never hide an active uncertainty as resolved.

### F6 — Photo proof can match old repeated content: source risk

`verifyCaptionedPhoto` looks for full caption, image row and sent/delivered/read marker, including history search. No attempt timestamp or stable message discriminator is passed into it. If the same ad caption was sent on an earlier occasion, finding that older message is not proof of the held attempt. Reconciliation must correlate original receipt/time/media/source context; if available UI evidence cannot uniquely establish it, retain UNKNOWN. Accessibility does not independently prove exact media pixels or WhatsApp server IDs.

### F7 — Fleet/readiness separation: observed

TPS has no bound Accessibility at collection time. Its lack of group successes is not evidence of the same OPPO navigation bug. Recovery skill requires owner-visible service restoration, never protected settings writes. Source currently targets `com.whatsapp`; Business presence must not cause silent destination/app switching. Distinguish permission/service/account readiness from feature OFF and from group-specific failures.

## Priority

1. Export safe receipt/recovery correlation and fix typed, durable read-only reconciliation without resending.
2. Repair exact group navigation/read-proof separation and bounded diagnostics.
3. Stop recovery-check/notification amplification while keeping unresolved work visible.
4. Qualify each phone separately; preserve owner settings, posting cadence and healthy destinations.

See [AGENT-PROMPT.md](AGENT-PROMPT.md) for the executable code mission and review handoff.
