# OPPO Amara: 48-hour evidence review, 17 November 2026

**Follow-up after ADB reconnection:** direct device journals were recovered and verified. See [DEVICE-FINDINGS.md](DEVICE-FINDINGS.md) for the more specific causes, current settings and repair order. Disconnection statements below describe the initial backend-only stage.

The backend records confirm substantial navigation and verification blockers. Amara continued to complete some work, but these records do not support unattended reliability or a claim that all remaining blockers are identified or fixed.

## Evidence and scope

- Requested window: **15 November 18:23:51 through 17 November 18:23:51 UTC**, equivalent to 21:23:51 Kampala / 19:23:51 Berlin on those dates.
- Initially connected phone: **OPPO CPH1933**, ADB serial beginning `adb-7aef1a4c-`, package `co.sanaa.agent`, **387 / 0.10.369**, last update **14 November 18:52:27 device time (EAT)**. The release package rejects `run-as` because it is not debuggable.
- ADB subsequently lost the phone. Its device list remained empty. Direct journal export, logcat, current permissions, queue and native screen capture were **not obtained**. Zero-byte collection placeholders are not evidence.
- Read-only fallback: local production backend record explicitly labelled OPPO CPH1933, matching installed version. Export contains **1,728 events, 811 heartbeats and 9 application logs**. All events identify build 387. Exported event sequences 34668–36395 are contiguous; this is continuity of the mirrored event stream, not full device logging.
- Private export and SHA-256 manifest: `/tmp/amara-oppo-review-20261117/backend/`. Raw records remain outside Git. [summary.json](summary.json) contains aggregate results and export hashes. [analyze.py](analyze.py) verifies hashes/counts and reproduces the summary.
- Canonical source: `/var/www/cards.sanaa.ug/amara-canonical`, clean at `705332d`, candidate **388 / 0.10.370**. The current Sanaa-Agent workspace is older, dirty source and is not the release authority.

## What actually completed

These are unique effect verifications recorded during the window, rather than generic completed-task counts:

| Capability | Verified effects |
| --- | ---: |
| WhatsApp replies | 28 |
| TikTok posts | 12 |
| WhatsApp owner notifications | 7 |
| WhatsApp group broadcasts | 1 |
| TikTok Stories | 0 |
| TikTok public comments | 0 |

The last two zeros mean no verified effect in the exported window, not proof that no content appeared. No verified TikTok post appears on 17 November. There are no YouTube or Instagram outcome/effect events in this export, so their readiness and scheduling cannot be assessed here.

## Blockers and repair order

### 1. Preserve and investigate uncertain deliveries

**Eight distinct TikTok Story effects, one WhatsApp reply and one TikTok post** end in UNCERTAIN in this event window. All eight Story dispatches led to uncertainty; no Story verification appears. Uncertainty is neither confirmed delivery nor confirmed failure. A Story alert disappearing from later snapshots does not establish recovery: the heartbeat only carries up to 12 alerts.

Next: obtain the retained device journals around each original dispatch and its verifier; inspect exact original account/content/destination evidence. Keep original receipts and duplicate suppression. Do not repost or resend to test whether an uncertain action worked. Expired Stories may no longer be independently verifiable.

### 2. WhatsApp incoming replies: chat identification/context navigation

**133 outcome events across 100 distinct jobs**: 61 completed, 53 failed, 19 escalated. Among failure/escalation events, **71 are UI_MISMATCH and one PRECONDITION_GONE**. Looking only at each job's latest outcome gives 61 completed, 20 failed, 19 escalated. These are job counts, not unique customers or messages.

Only **28 reply effects are VERIFIED**, so the 61 completed jobs must not be reported as 61 sent replies. Four further reply effects end at CLAIMED and one at UNCERTAIN in the exported stream. The exact reason a completed job did not send is unavailable here; read-only/no-action completions are supported by the source.

Next: collect original-message route, header/thread-context comparison, window transitions and final preflight diagnostics. Reproduce the observed layout and write matching behavioral fixtures before adjusting selectors or timing. Retain exact target/message/context checks and existing-reply detection. The backend categories cannot distinguish a stale notification route from a changed thread or another selector mismatch.

### 3. TikTok community comments: current photo/comment-reader navigation

**75 distinct community jobs**: 47 failed, 9 partial, 19 skipped; none completed. Failure categories across all outcomes include **46 UI_MISMATCH and 10 UNKNOWN**, with 19 uncategorized skips. Nine public-comment effects reached CLAIMED; no dispatched or verified comment event appears.

Canonical candidate 388 already contains a directly relevant pending repair: disabled cached native editor nodes are separated from active photo controls, and the observed parent Comments container is treated as the single entry control. This is documented in `docs/OPPO_ACTIVE_PHOTO_READER_20261114.md`. The connected phone still runs 387. This is a strong candidate for investigation, not proof that every current community failure has the same cause or that candidate 388 is validated for release.

Next: compare fresh native frames and journal selector stages against those fixes. Check current post identity and active/disabled editor evidence, validate the exact canonical candidate, then observe an eligible authorized cycle. Do not relax typed-draft or independent delivery proof requirements.

### 4. TikTok publishing: preparation failures and repeated app-state failures

**84 outcomes across 44 jobs**: 12 completed, **31 escalated with PRECONDITION_GONE**, 41 failed, including **40 APP_STATE and one UNKNOWN**. Latest outcomes per job are 12 completed, 31 escalated, one failed; retries explain the larger failure-event count.

Morning-broadcast logs on both dates also record failed TikTok outcomes, including one explicit missing usable image/caption. That establishes at least one media/preparation issue, but does not explain every PRECONDITION_GONE event. Existing shop/account/content bindings can also produce that category.

Next: use journals to separate unusable catalogue media/headline preparation from profile/account proof, stale creative binding and import/editor layout failures. Verify eligible content first, then the exact pre-dispatch stage. Do not treat a retry as a new delivered post.

### 5. WhatsApp groups/broadcasts and Soko confirmations

Broadcast work has **16 outcomes across 14 jobs**: 11 policy-blocked skips, four UNKNOWN failures, one completed outcome and one verified group-broadcast effect. Latest per-job outcomes are 11 skipped, two failed, one completed. Policy-blocked follow-up alerts also appear, but there are no follow-up outcome events in the window. **Five Soko order confirmations were policy-blocked escalations**; one inventory check was partial with UI_MISMATCH.

Next: inspect actual owner settings, contact/group/shop binding, queue holds and approval requirements. Distinguish intended authorization limits from software dead ends. The backend cannot identify the exact policy from these categories. Do not clear holds or change approvals based only on an alert. WhatsApp Status cannot be independently assessed from the available effect records.

### 6. Device availability, network and missing diagnostic detail

All **811 observed samples report Accessibility bound**; this does not prove uninterrupted binding. Network was ONLINE in 778 samples and OFFLINE in 33; sampling is irregular, so these are not time percentages.

The largest reporting gap is **16 November 12:06:37–22:27:57 UTC (10 h 21 m 20 s)**. Uptime falls from 190,323,017 ms before it to 219,696 ms after it. Source sends Android elapsed realtime, so this is consistent with a phone reboot around 22:24 UTC. It does not identify the reason or establish an Amara crash. Additional gaps last 3 h 8 m 27 s and 2 h 9 m 47 s. Heartbeat reporting also requires owner work permission, enabled reporting/config sync and connectivity; silence has several possible causes.

**Model health is UNKNOWN in this export.** All stored `groq_healthy=false` values are backend defaults: none of the 811 samples lists that field as observed. Likewise zero completed/failed 24-hour counters were never observed. `BackendSync.healthPayload()` omits these fields; backend readers must honor `observed_fields`, as the existing `AmaraFleetStatus::observed()` does. These values do not establish a Groq outage or zero actual work.

All **1,541 outcome events lack detailed `reason_code`**, although failures retain a broad category in `facts`. `AgentEventOutbox.safeReasonCode()` currently recognizes only a few media/network/shop strings. This limits remote root-cause diagnosis; future diagnostics should add bounded stage/reason codes without sending message text, customer identity or credentials. Repeated heartbeat alert counts are cumulative across snapshots and can include earlier days; they were not counted as new failures here.

Next: retrieve device crash/ANR/dropbox/service/boot evidence and retained evaluation segments. Check current battery/background controls and recent network transitions. Improve coded failure-stage coverage where the journal establishes the missing distinction.

## Completion status

Read-only backend extraction and aggregate analysis completed. Counts and hashes are checked by the analyzer. No app code, runtime settings, receipts or services were changed; no build was installed and no external message/publication was triggered. The disconnected ADB phone prevents exact UI root-cause confirmation and direct 48-hour journal recovery. Reconnection is the next dependency for those checks.
