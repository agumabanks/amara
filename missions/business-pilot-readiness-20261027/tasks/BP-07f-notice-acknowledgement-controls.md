# BP-07f — owner-only acknowledgement labels on YouTube

Owner: engineering. Isolated base: `049efba`. Canonical build 314 remains frozen during its separate required validation.

## Scenario and scope

A policy notice may use a generic “Got it,” “OK,” “Close” or “Not now” button. If its notice wording is unrecognised in a previously owner-reviewed state, the existing label rule could permit dismissing it. The user prohibits Amara from clearing or dismissing any policy notice.

Expand the native owner-only label rule for English and selected French acknowledgement/closing controls. Normalise Unicode, case, accents, whitespace and punctuation. Recognise a trailing accessibility “button” or “bouton” label. Conservatively block these generic controls throughout YouTube and Studio, even where an ordinary overlay might require human help as a result. Do not change WhatsApp, TikTok or X behaviour.

## Authority and effects

There is no new release API, state transition, retry or publication authority. UNKNOWN and DETECTED remain fail-closed. No schema, migration, storage, permission, UI or network changes. SideEffectRunner, grace periods and account leases remain unchanged. Do not tap a real policy control during validation.

## Files and acceptance

Change `core/shorts/YouTubePolicyGuard.kt` and its existing unit tests. Even OWNER_REVIEWED must deny the covered labels in both packages; include mixed case, NFKC characters, accent and accessibility suffix variants. Preserve unknown/detected refusal, positional refusal, ordinary reviewed navigation and other-app behaviour. Run policy evidence and queue parking regressions; retain all existing tests.

Tests prove the label decision and queue semantics, not a physical tap trace or comprehensive notice detection. Actual selected-node validation is a separate follow-on concern: a selector can differ from the control ultimately clicked. Do not claim that label predicate tests alone prove all native click paths safe.

## Release and remaining gates

No APK, install or live post in this slice. Future integration requires a fresh exact candidate and full release validation. No downgrade or clearing app data. Account binding, removed-content lineage, owner release, detection coverage, periodic observation, delivered owner notifications and supervised device/pilot tests remain open. English/French platform or language certification is not established by matching these labels.
