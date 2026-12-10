# Naalya fresh campaign — 30 September 2026

## Authority and safety boundary

Owner explicitly answered: “Start fresh ads; preserve the old unknown receipts.”
This was a Naalya E-Trade-specific acknowledgment, not permission to erase or resolve
other groups' uncertain deliveries. Four old Naalya group effects from 9–16 September
remain UNCERTAIN. No original effect row was edited or replayed.

## Implemented

- OwnerGroupCampaignRestart stores a separate campaign acknowledgment bound to stable
  group ID and verified Terminal shop scope. Captured effect fingerprints include
  work key, target, content hash and original creation time. Fresh work may proceed
  past only those acknowledged historical effects; new unknown effects still hold.
- Queued old campaign work is retired before new work. Old listing/caption exclusions
  are collected when original queue payloads exist. Legacy Naalya queue payloads are
  absent, so the live acknowledgment has zero listing/caption exclusions: do not
  claim otherwise. Historical content hashes remain protected from exact replay.
- Start requires owner power and existing group promotion permission, unique group
  identity, exact live group conversation verification and a fresh signed shop proof.
  It refuses active or verification-pending sends and does not grant new permission.
- MainActivity, WorkExecutor and Doctor consult this campaign acknowledgment. Doctor
  cannot re-pause the group solely because of those captured historical effects.
- OpenCode LongCat 2.5 Preview implemented the confirmation dialog and “Start fresh
  ads” control. Cancel does nothing; confirmation passes stable ID and explicit
  acknowledgment. Added widget test verifies cancellation and bound confirmation.
- Live Groq HTTP 429 prevented all three unfamiliar headline preparations. A separate
  bounded AdOfferingPreparation fallback now checks remaining locally-grounded titles
  through existing AdHeadline.fallback and the same audience selection. It adds no
  model calls, does not invent claims, does not substitute a pinned offering, and
  still holds if no valid offering is available. OpenCode inspected this task but
  timed out without edits; primary implemented and tested it.

## Live checkpoint before final fallback installation

Both devices reconnected: OPPO192.168.1.65:40409; TPS192.168.1.66:5555.
ADB forwarded on VPS through ADB_SERVER_SOCKET=tcp:127.0.0.1:15037.
APK ba55ce2f286ff5f9fc5071a95e0f352606abe2d5d1ab532ca0d8cb0285cefbc7
installed in place on both, preserving data. This contains campaign restart but NOT
the final catalogue fallback. Final build/deployment/result must be recorded below.

Naalya acknowledgment at1790732958066: stable group
dir-84045e38-05d6-43af-b3d4-9960fd696cb7, signed shop scope708:128,
four captured unknown receipts, no delivery claim. New work hash
d11c48a349befe1653be61c180b6036351566f71c9432543308011aa3adce244
ESCALATED before dispatch because all three headlines were unavailable. No new
Naalya transaction was created. The configured cadence remains120 minutes.

## Validation so far

Campaign policy focused tests and debug package passed. Full Android debug regression
and release Kotlin compilation passed before the final fallback change. Full Flutter
47 tests passed; subsequent 3-group widget tests passed including the new confirmation
test (48 total widget tests now present). Flutter group-screen analysis and formatting
passed. Final fallback focused tests and package are pending at this checkpoint.

## Remaining boundaries

Do not call this paid-client or unattended ready. Groq quota remains a real dependency
for conversation/decision-making despite safe ad-copy fallback. Other groups have
unacknowledged historical uncertainties, ambiguous duplicate names or truncated labels.
Do not broaden this acknowledgment to those groups. Status live verification, release
signing, modern-device qualification and a multi-day soak remain outstanding.

Raw private device databases/XML/journals remain under/tmp outside Git. Keep the large
dirty repository intact. Continue from this document and SESSION_HANDOFF.md.

## Final build and publication evidence

New checkpoint: fallback APK10f8c4f704364177a8f8ee52c180c25e4302d5ae9adb145ddc1100be6295d86f installed both.
Full debug regression/release compile passed. KCU-CRIC and Naalya Community Neighborhood
fresh ads VERIFIED. Naalya E-Trade new work1819a1aa234b1fb2193736e6317c8162972711bb840cd1bf6be6f5f0e7949b12
UNCERTAIN: photo/full caption/delivery marker not proven together. DO NOT replay.
Authors group failed picker_next; GREAT STAHIZA exact header/composer selection failed.
Owner authorized fresh campaigns in all six other groups, preserving old unknowns.
Only KCU/Naalya Community saved restart acknowledgments; four others selection failed.

Owner then requested daily quiet-hours retirement of old group help holds and TPS
YouTube diagnosis. Added nightly stale group review retirement and separate historical
campaign acknowledgments: old24h only, valid signed shop, permitted unique group,
no active/recentunknown effects, original receipts unchanged. Learn before closure.
DEBUG TEST_ENABLE_NIGHTLY_GROUP_CLEANUP enables nightly switch and respects configured
quiet hours/timezone. Final focused tests/package pending session37457; NOT installed.

TPS channel setting absent despite YouTube enabled/audio-cleared. Detection reached
@soko24-co owner channel with Analytics + Edit channel, previously rejected layout.
Added both-control strict owner-page recognition and tests. Added WhatsApp complete
picture-thumbnail exact search locator; NOT group discovery evidence. Next install
final tested APK both, enable nightly both, re-detect TPS channel through UI, verify
saved handle and actual Shorts publication. Reconcile Naalya outgoing row without resend.

The older pending instructions below are historical; continue from this checkpoint.

Pending: install fallback APK on both, offer a new pre-send-safe owner Naalya promotion,
verify exact destination plus outgoing media and a VERIFIED receipt, confirm next due
time, then run Doctor/read-only checks and other eligible permitted group jobs.
