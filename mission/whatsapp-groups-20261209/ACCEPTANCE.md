# WhatsApp groups management and delivery

## Build 461 baseline

Build 461 (0.10.440) was validated from clean committed canonical source
`8353ba81da4b35a3628db0ab8f1a7380deb89e92`, tree
`7635901240f9f48f960b1e921b2c9c3746b4b392`. Documentation written afterward does
not change the installed source identity.

The exact validated APK was installed on OPPO CPH1933 and TPS450M, with model,
version and installed APK SHA-256 read back on each device:

`795f1b4afae44bd1b4952a39966a6e9a9432dcbfc3c6dd676c6210b2a69369ab`

Signing certificate SHA-256:
`83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`.
Full validation evidence is outside Git at
`/tmp/amara-validation-8353ba81da4b.UqcrEL`; device evidence is under
`/tmp/group-ads460` and `/tmp/group-ads461`. Private group names, directory
identifiers, receipts, screenshots and customer media must stay outside Git.

## Resulting behaviour

WhatsApp groups have a dedicated Groups / Discover / Settings hub, reachable
from Tools and WhatsApp settings. It provides group filtering, per-group
permissions and delivery status, separate staged discovery, Add by name, invite
preview and the public ad WhatsApp number editor. Discovery and cancelled forms
do not grant posting permission. New entries start without permission; opening
an invite preview does not join a group.

An explicit owner batch admits one durable request for each canonical allowed
group. Linked duplicate directory entries are not extra destinations. Customer
replies, owner stop/grace, account/shop checks, session/daily budgets, duplicate
suppression and uncertain-send holds remain authoritative. Admission is not a
delivery receipt; each row reports its actual result. Verified delivery requires
the canonical effect ledger, not a successful click or worker completion.

Build 461 recognizes WhatsApp's contact selector when its canonical layout,
title and enabled Search control have mounted before the New group row. A real
OPPO read-only probe confirmed that loading order caused the earlier search
timeout. Visible composer/send controls still exclude this selector path.

The per-group Retry unsent request action is restricted to the latest original
completed owner-batch request with a failed-before-dispatch receipt and no effect
of any state. Confirmation rechecks owner/channel/group eligibility and quality
holds; execution retains fresh shop/session and unresolved-delivery checks.
Atomic requeue retains the original key, payload and creation time and increments
its attempt; it cannot reset uncertain or verified sends.

Ads use a larger complete-photo composition and amount-first local pricing,
while retaining units and foreign-currency/quote semantics. The actual verified
live creative was inspected: the product photo was visible, the price read
`40,000/= per piece`, and the saved public ad contact matched. Its generic
attention hook remains a copy-quality limitation, not measured marketing
effectiveness. Existing bound creatives and receipts were not rewritten.

## Validation and physical acceptance

The required clean release gate passed: 3,197 Android tests in each of Debug and
Release, with zero failures/errors/skips and exact baseline comparison; 232
Flutter tests; five native regression groups with zero failures and sanitizers;
Promote backend 12 tests / 155 assertions; publication backend 23 / 293;
learning backend 5 / 28; required source, boundary, evidence and artifact checks.

Both phones passed the build 460 management UI checks before the 461 repair:
Groups / Discover / Settings, manual-add, invite-preview and contact-editor
dialogs opened and cancelled, with directory permissions unchanged.

On installed build 461 OPPO passed those checks again, including the saved
public ad contact. Fresh discovery returned three names, one through the safe
saved-name fallback, and honestly reported a partial scan. Permissions were
unchanged. This is not evidence that every WhatsApp group has been discovered.

TPS was switched off through the owner control at 13:18:56 UTC on 9 December,
before its 461 installation. Installation preserved that state. Its build 461
interactive acceptance and live posting remain pending an explicit owner
decision; earlier build 460 checks do not substitute for those checks.

## Measured bulk request

Exactly one OPPO bulk confirmation at 12:01:10 UTC admitted five canonical
requests in 404 ms. One delivery was verified 307,117 ms after confirmation.
Three requests were held because older effects remain unresolved. The fifth
failed before dispatch during WhatsApp search, including its automatic retry.
No bulk request was repeated to obtain a better count. An admitted request must
never be described as a completed post.

At 13:56:32 UTC the installed 461 Retry unsent request dialog was confirmed
once for that original failed-before-dispatch request. Readback confirmed the
same creation time/key, attempt incremented from 1 to 2, and immediate eligibility
117 ms after confirmation. It was pending with no effect at the first readback;
this admission alone is not delivery evidence. The view filter and temporary
inspection hold were released afterward.

Final readback of that retry remained **one verified, three held and one failed
before dispatch**, with no pending/in-flight batch request or new effect for the
failed group. The retry passed initial group access and bound a valid ad, then
later failed with the same search-surface reason after preparation resumed.
The loading-order repair is therefore insufficient to claim reliable resumed
navigation. Do not retry the confirmation again based on the successful first
navigation step. Continue with a read-only probe before another repair.

## Build 462 refinement

The physical 461 summary showed zero awaiting delivery review while three groups
were held by older unresolved effects. Their newer schedule rows did not carry
those old states. Build 462 under development classifies the existing failed
recovery check as delivery review, shares its exact reason constant with the
executor, and gives that guidance priority over stale pre-send messages. It does
not alter a receipt, permission, recovery decision or dispatch gate. Focused
coverage checks both newer VERIFIED and NOT_STARTED schedule rows.

The display evidence is also retained across later identity checks and saved-name
corrections. A check that opens a conversation cannot clear an older delivery
hold. Explicit resume or the existing verified-schedule resume clears this
display projection; execution still checks the original unresolved effects and
can retain the hold again. Existing attempt keys, states and receipts remain
unchanged. The interrupted validation of `7a0abfde9553` is retained outside Git;
its Flutter/backend results are not a completed release gate.

A subsequent read-only OPPO probe captured the Chats list with no visible Search
control. Sixteen backward list scrolls restored the home search bar, and a single
normal Search action then opened the canonical editable search input. The 462
navigation repair restores only a unique observed full-width Chats RecyclerView,
with a twenty-scroll ceiling and fresh window/owner checks. Composer, send,
contact-selector, narrow tablet-pane, foreign-window and ambiguous-list surfaces
are excluded. The normal transition still requires the search editor before
entering any group query. This does not establish a new delivery result; the
repaired installed navigation needs the physical acceptance described below.

Build 462 was validated from clean committed source
`852a31bea9360e049d53257f65e102336f39a84a`, tree
`95f2f536115424cdfb94a8cd89b52f2b9524b13e`. Its exact APK SHA-256 is
`311a16f39e8480524a2b8822ee7b8b4cb7f4f4c4d56d36cd54c746dd17acd686`.
Both connected models received that artifact and their installed hashes matched.
TPS's existing Off state was preserved, with no interactive test there.
Evidence: `/tmp/amara-validation-852a31bea936.RkBdrv` and `/tmp/group-ads462`.

The completed gate passed 3,202 Android tests in each variant with zero failures,
errors or skips and exact baseline comparison; 233 Flutter tests; all five native
sanitizer groups; the three backend suites and required boundary/artifact checks.
The earlier interrupted 462 validation remains retained and is not counted as a
completed gate.

On installed 462 OPPO showed three awaiting delivery review, with the older-hold
guidance visible. Fresh discovery returned five names, including three saved-name
matches, honestly marked partial. Group permissions remained unchanged. Manual
addition, invite preview and public-contact editor dialogs opened and cancelled;
the saved public number matched.

A read-only native inspection restored hidden home Search in fifteen scrolls but
did not open the target group. A subsequent probe captured the next blocker:
the result title was ellipsized while its avatar described the complete name as
`name's status. 1 new update`. The older locator recognized picture/group-profile
labels only. No new posting trial was made on 462; the original batch remains one
verified, three held and one confirmed pre-dispatch failure.

## Build 463 refinement

Status-avatar labels are accepted only as exact search locators, including
positive singular/plural update counts. The existing selector taps the row's
name, never its status ring. These labels do not establish group identity,
populate new-group discovery or grant permission. Ambiguous results and partial
names still fail; the opened conversation and all dispatch checks remain required.

A private read-only OPPO prototype set the owned Search field, selected that
observed row with one name tap and read the matching full group title and group
details. It did not send an ad. Evidence is outside Git under `/tmp/group-ads463`.

Explicit owner-requested group reading also retains its existing allowance for
the owner's initiating click during home-search restoration. Background work
still respects the activity grace, and OwnerPower Off wins in both cases. The
read-only diagnostic worker now reports deferral reasons and bounded navigation
failure metadata, with a 45-second inspection limit and 60-second inspection
pause. Publication budgets, permission checks, unknown-delivery holds and
claim/act/verify/finalize are unchanged. Focused native coverage passed 37 tests.

The clean full release gate passed for source
`ddcc673fba5a12708ebb7c8ae3818ce86fea797a`, tree
`26b648b624fd825e4f62366ca0f0ec3a445a8748`: 3,204 Android tests in each variant,
zero failures/errors/skips and exact baseline comparison; 233 Flutter tests;
five native sanitizer regression groups; all three backend suites and required
boundary, signing and artifact checks. Evidence is outside Git at
`/tmp/amara-validation-ddcc673fba5a.Le8lKN`. The exact tested APK SHA-256 is
`faa73b76e4a7ddba5fe9bf8dc62db8bf0220ef3d563a57a707a26d1201987912`.

At 18:24 UTC the device bridge timed out on device listing and interrupted the
first installation transfer. A second whole-delta transfer also failed. Bounded
512 KiB transfers subsequently reconstructed the exact tested bytes from each
verified installed 462 APK, checking the base, transfer and full result hashes.
The artifact was neither rebuilt nor resigned. Build 463 was then installed on
TPS450M at 18:34:45 UTC and OPPO CPH1933 at 18:39:50 UTC; both installed hashes
matched the tested APK. TPS's owner Off state was preserved without opening its UI.

Installed 463 OPPO passed the management checks. Fresh discovery returned six
names, four through the saved-name fallback; the actual discovery screen showed
one new staged group and correctly marked the scan partial. Permissions stayed
unchanged. Manual addition, invite preview and public-contact editor dialogs
opened and cancelled. The saved public ad number matched `+256709771810`, and
the older delivery holds remained visible. Evidence is under `/tmp/group-ads463`.
The native hidden-search test and any new delivery trial remain pending at this
checkpoint; successful management controls alone do not prove delivery.

Further installed 463 checks did not establish reliable native selection. The
background diagnostic first deferred for incoming replies, then timed out while
an existing TikTok task held the device; a subsequent diagnostic stopped at its
active-claim guard before navigation. These are not evidence of failed group
selection. Separately, the actual owner Open group action reached the matching
Search results but did not produce an observed conversation. The captured row
still exposed the full target in its status-avatar description, and its own
container had one visible name; another message-result name existed elsewhere
in the overlay. No new send was attempted and no 463 delivery retry was confirmed.

The diagnostic observations also showed a real reply backlog draining from seven
to zero. Several old originating notification routes were unavailable or expired;
other replies completed, and unreadable media was escalated. Existing origin
recovery remains restricted to creator-verified active WhatsApp notifications.
It does not guess another conversation. The existing TikTok task subsequently
returned DONE; that outcome alone is not a new publication-ledger verification.

## Build 464 measured checkpoint

The search loop previously ended retries on an accepted selection gesture before
the conversation was verified. Build 464 requires fresh full conversation proof
after selection and settling. An accepted tap with no proven conversation stays
unconfirmed and can retry within the existing bounded search loop. Owner and
foreground permission are rechecked after settling. Composer and send surfaces
are excluded from result selection, so retrying cannot tap a message in an opened
chat. The full-name/status locator and final target/send checks remain strict.

Bounded diagnostic events record hashed target identity, search-scope properties,
name-locator counts, gesture acceptance and actual conversation confirmation.
They contain no raw group name or query. This adds evidence for the next physical
run without asserting that gesture cancellation caused the installed 463 gap.
Focused coverage, including compilation of the actual accessibility actions,
passed 50 tests. The full clean release gate subsequently passed for source
`ea892c8aafffa46c79e3500c8160cef0ecec82f9`, tree
`c36008b4250aa0883cfe720e2d1ac447596e50d0`: 3,208 Android tests in each variant,
zero failures/errors/skips and exact baseline comparison; 233 Flutter tests;
five native sanitizer groups; all backend suites and required boundary/artifact
checks. Evidence: `/tmp/amara-validation-ea892c8aafff.x5jldV`.
The exact tested APK SHA-256 is
`f9443fde621475ae7999353532747ea490169332c1ee8af19c61417202548cd1`.
TPS450M received that artifact at 20:26:16 UTC and OPPO CPH1933 at 20:34:15 UTC;
both installed APK hashes matched. TPS remained Off without an interactive test.

The actual owner Open group check on installed 464 again reached the exact full
query in Search but did not establish an opened conversation. The run avoided
reconnecting UiAutomation during native gestures and used a bounded, owner-aware
wake loop without changing persistent sleep settings. No search selection event
was observed. A subsequent normal background attempt recorded `search_input:
editable search field unavailable; no send attempted`. This is a real pre-send
navigation gap, not a verified delivery. No new bulk confirmation or unsent retry
was submitted on builds 462, 463 or 464. The four earlier tests of management
forms and discovery are explicitly the build 463 baseline, not repeated 464
acceptance.

## Build 465 refinement and measured acceptance

The text-entry binding previously required the search field to keep its original
screen rectangle after ACTION_SET_TEXT. The refinement reacquires the unique
known search role in the same window and checks its current bounds against the
current viewport. A legitimate layout change can therefore retain its binding.
Changed field identity/window/package, ambiguous editors, composer/send surfaces,
owner stop and protected authentication still prevent editing. A changed query
still stops entry instead of overwriting an owner's search. This is a targeted
repair hypothesis; the captured failure does not by itself prove a geometry change.

Local diagnostic outcomes now record entry verification and binding rejection
flags even when optional fleet telemetry is disabled. They retain no raw search
query or group name. The next installed test must establish full conversation
identity before any proven-no-effect retry; compilation or a successful text edit
alone cannot establish reliable group navigation or distribution.

The clean release gate passed for source
`74fb9240207105f88b32f15e00c61dfbdb7ecaa2`, tree
`3bd401a503cfc87a6ebd6f5f67cc4ffbaf789482`: 3,212 Android tests per variant,
zero failures/errors/skips and exact baseline comparison; 233 Flutter tests;
five native sanitizer groups and all backend/boundary/signing/artifact checks.
Evidence: `/tmp/amara-validation-74fb92402071.Qppi7f`. The exact APK SHA-256 is
`40d3922a7192b4bcf5c1ec06d15dfcf735e5b4e13b848c485eef0504edd68f38`.
Installed hashes matched on TPS450M at 21:47:45 UTC and OPPO CPH1933 at
21:50:13 UTC. The earlier runner attempt failed because HOME/PUB_CACHE were
missing; generated tool state was preserved outside Git, the environment was
corrected, and the complete gate reran from clean source. That incomplete
attempt is not counted as release validation.

Actual installed OPPO Open group acceptance passed at 21:55 UTC. Native entry
verified the query while recording `geometry_changed=true`, then selected one
fully identified row and confirmed the conversation 13,319 ms after the owner
Open action. The private read confirmed full group title/details, a usable empty
composer and no Send surface, with permissions unchanged. This establishes that
the original fixed rectangle rejected a legitimate layout change. A second
read-only opening at 22:12 UTC also passed. TPS retained OwnerPower Off and passed
fresh post-install passive health, not interactive posting acceptance.

After the read test, normal cadence produced two distinct group attempts. One
was canonically VERIFIED at 22:03:57 UTC, with the configured public contact and
amount-first price. The other ended UNCERTAIN at 22:02:19 UTC: exact conversation,
photo and complete caption were observed, but the outgoing delivery marker was
not visible. A later exact read at 22:12 UTC showed that matching photo/caption
with a Sent marker and message time 01:01 in device-local time (22:01 UTC).
This physical observation is not a canonical receipt rewrite. Neither these
normal-cadence attempts nor their outcomes are the original owner batch.

The original batch remains one verified, three held and one failed before
send. The planned single unsent retry was not confirmed. The first private UI
helper stopped before opening its dialog because a filter had scrolled offscreen;
its corrected named-card helper reran the fresh audit, found the new normal-cadence
UNCERTAIN effect for that destination, and correctly skipped the retry. No 465
retry intent marker exists. The original attempt stays at two and all original
receipt keys and uncertainty holds remain intact.

## Build 466 receipt visibility refinement

The existing verifier preserves an observed matching row while its upload settles.
With a long complete caption, that can leave a recognized Sent marker clipped
below the chat list and prevent any scrolling to reveal it. The refinement permits
at most three forward list scrolls for one exact complete photo-caption row,
with a recognized marker below its own list viewport. Owner stop/activity, window,
row containment, list identity and caption uniqueness remain guards. Scrolling
is not proof: a subsequent observation must still contain the photo, complete
caption and outgoing delivery marker together. Pending/failed/unknown markers
cannot activate this path. Failure diagnostics distinguish marker kind,
visibility, viewport clipping and reveal attempts. No receipt is rewritten or
publication retried by this code.

The three older held groups and the new normal-cadence uncertain attempt must
not be replayed or have receipts reset to force success. Existing TPS uncertainty holds and its revoked/admin-only destination
remain preserved. Historical campaign reach, conversion and all-media delivery
are not established by this group test.

## Physical clipping refinement for build 467

The build 466 candidate was not installed. Its focused 58 checks, Flutter 233
and Android Debug 3,216 passed, but the complete release gate was interrupted
before completion after the physical probe exposed a missing Android case.
Do not count this as a completed release. Evidence remains outside Git in
`/tmp/amara-validation-fbbf2303a00f.tAkQEj` and `/tmp/group-ads466`.

The exact existing photo was read through Amara's native bound-group read action,
which reported the correct original attempt and caption, with no send or receipt
change. A private read-only scroll then reproduced a matching complete caption
with the recognized Sent tick hidden below the viewport. OPPO returned an inverted
clipped marker rectangle, `[632,1515][675,1475]`, while the list ended at y=1475.
This metadata cannot be used as tap coordinates. Build 467 recognizes that specific
clipped-footer shape within the same row's horizontal span and clipped list edge,
then scrolls only the already bound list. Fresh visible marker proof remains
required; invalid/unknown positions, unrelated rows, owner activity/stop and
ambiguous captions stay excluded. A new regression case uses the measured bounds.

This confirms the verifier's missing viewport-recovery case. The first uncertain
attempt did not record marker bounds, so these later observations cannot distinguish
clipping from a delayed acknowledgement at that earlier instant. No reconciliation,
receipt rewrite, resend or permission change is performed by this refinement.

## Build 467 release and installation, 10 December UTC

The full clean release gate passed for source
`dfcdb444a1a76212ad89a72379e2fb7c0a35bd72`, tree
`ec668d797d6fb19db6f5e4c976b0149919087ec4`. Android Debug and Release each
passed 3,217 tests with zero failures, errors or skips and exact baseline
comparison. Flutter passed 233 tests; all five native sanitizer groups passed.
Promote backend passed 12 tests / 155 assertions, publication 23 / 293 and
learning 5 / 28. Required boundary, redaction, signing and artifact checks passed.
Evidence: `/tmp/amara-validation-dfcdb444a1a7.yZv7BZ`.

Before installation, a read-only OPPO probe reproduced the complete existing
photo-caption row with an invisible Sent tick at `[632,1513][675,1475]`, below
the list ending at y=1475. One acknowledged semantic forward scroll revealed
the same row's visible Sent tick at `[632,748][675,771]`. Caption uniqueness,
conversation identity and unchanged composer contents were checked. No
publication was attempted. This demonstrates that scrolling the bound list
can recover the clipped marker; it is separate from native verifier acceptance.
Private evidence: `/tmp/group-ads467/marker-native-open-cycle.jsonl`.

The exact tested APK, SHA-256
`e22bcdc24bf490f2c1eb9ae3ce4699a014b60c6ca90b5e0c57cc9f9fe01dc412`, was
installed and read back on TPS450M at 00:02:49 UTC and OPPO CPH1933 at
00:04:42 UTC. Its 184,724,853 bytes were reconstructed from a hash-checked
transfer delta without rebuilding or resigning. Installed hashes matched on
both devices. TPS retained OwnerPower Off; OPPO retained OwnerPower On.
Fresh passive health showed no inspection hold on either device, OPPO running
with ad publishing unpaused and TPS not running. These are passive checks,
not evidence of TPS interactive acceptance or universal distribution.

The original five-request batch was read again after installation: one verified,
three held, one failed before send, zero pending or in flight. Its 404 ms admission
measurement is unchanged. The separate later normal-cadence uncertain attempt
remains separate from these counts. No bulk confirmation, unsent retry, receipt
reset or historical reconciliation was performed during this installation.

Installed OPPO native receipt acceptance passed twice: the existing visible
photo-caption row at 00:08:18 UTC, then the deliberately clipped row at
00:09:17 UTC. The latter started with the same complete caption and hidden
Sent tick at `[632,1499][675,1475]`. After the normal owner-activity grace,
the actual 467 verifier emitted one `whatsapp_photo_marker_reveal` with
`scroll_accepted=true` and `resend_attempted=false`, then a successful
`bound_group_read`. That read identified the original attempt and caption,
with `receipt_changed=false` and `dispatch_started=false`. This exercises
the installed recovery branch, rather than only the auxiliary scrolling probe.
Private evidence: `/tmp/group-ads467/native-precheck-clipped.jsonl`,
`native-receipt-visible.json` and `native-receipt-clipped.json`.

A separate read-only database comparison after the native tests confirmed the
uncertain attempt's key, state, creation/update timestamps, evidence, content
hash and receipt were exactly unchanged. Its state remains UNCERTAIN despite
the later physical Sent observation. Final fresh health at 00:09:52 UTC on OPPO
and 00:10:25 UTC on TPS showed no inspection hold. OPPO was running with publishing
unpaused; TPS remained OwnerPower Off and not running. Evidence:
`/tmp/group-ads467/post-native-receipt-preservation.json` and
`/tmp/group-ads467/final-device-state.json`. Documentation updates do not alter
the installed APK's source identity above.

## Discovery limits and remaining work

TPS WhatsApp uses a two-pane tablet layout without a visible Groups filter; all
captured avatar descriptions were generic. Build 461 can match only already
saved, unique, unrevoked complete group names on that surface. Generic photos
and previews cannot establish new group identity or grant permissions. The
observed tablet names did not match its saved directory, so a zero-name partial
result is possible. Add by name remains the supported path for such groups.

Discovery completeness, the three older OPPO delivery holds plus the separate
later uncertain attempt, current-build TPS interactive acceptance,
independent creation-time usability and broader
Promote/editor/distribution acceptance remain open. No sub-three-second
creation or universal posting claim is supported by this evidence.
