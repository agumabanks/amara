# OPPO blocker repair: candidate 389 / 0.10.371

Based on the owner's two-day OPPO journal review and subsequent instruction to fix the blockers and install a validated update. Installed starting version: 387 / 0.10.369. Current source includes the unreleased 388 active-photo-reader corrections.

## Changes

- Terminal identity and bridge reads now acquire an **unstable ContentProviderClient**, consume/close their cursor while holding that client, and close the client on all paths. A provider-death exception reacquires once; authentication failures and missing providers fail closed. No signed-proof expiry, tenant binding or authorization check is removed. This addresses Android's recorded dependency-death exit when Terminal's provider process died.
- Native OPPO TikTok 47.7.3 Search frames show `btn` Back bounds ending at x=112 and `hy0` query bounds starting at x=103. The prior strict horizontal separation rejected the nine-pixel hit-rectangle overlap. The observed pair now permits overlap of at most 2% of frame width while preserving ordered centres, shared ancestry, classes, fresh window, complete Search header, exact query and no publication/draft controls. All other ID pairs retain strict separation. Fixtures contain synthetic query text and observed header geometry only.
- WhatsApp original-route reading may seek up to three viewports instead of one. Each read rechecks exact chat, owner permission and owner takeover, including after a failed jump. Full incoming-message and later thread checks remain required. Expanded incoming captions are not scrolled away.
- Group/chat search can try the existing bounded word query after the full decorated name has no exact result. The shorter query only locates rows; selection still matches the full original identity and the opened conversation must verify. Overlay validation uses the actual query, and ambiguity remains held.
- Grounded local headline fallback recognizes the service/number-stamp/garment catalogue noun phrases observed in failed morning-broadcast batches. Groq still gets the full title first. Fallback never adds words absent from the title, substitutes a pinned product, relaxes photo validation or invents claims. New service phrases apply to new planning only: historical creative wording and white/black garment evidence retain their previous semantics. Branded chef coats keep that complete three-word identity, and digital menus retain Digital.

## Scope and preserved evidence

Existing eight uncertain Stories, uncertain replies/posts, historical review rows and owner-closed work are preserved. Read-only recovery and a code repair do not establish an earlier delivery. The Search/profile correction also serves the Story verifier's navigation, but it does not prove historical Story publication or resolve expired Stories.

Android thermal scheduling, valid account sessions, usable catalogue photos, owner settings, quiet hours and exact approvals remain real operating prerequisites. No protection is bypassed, no disabled publishing channel is enabled and no publication is replayed.

## Validation and deployment

Focused tests exercise provider death/reacquisition/closure, permission failure, the observed Search geometry and invalid/draft variants, original-message multi-page recovery with owner/header loss, exact group search fallback, and grounded service headlines. The full required clean-source validation must pass before assembling the continuity-signed release.

The owner's instruction authorizes installing the exact validated update on the OPPO. Use the installed continuity signer, preserve app data/settings and owner power, verify the APK's installed hash, then record service health and bounded read-only checks. Existing operational reporting settings remain enabled; their normal pending reports may sync after restart. Installation and live success are recorded outside source after they actually occur.
