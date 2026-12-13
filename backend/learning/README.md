# Conversation learning

This module adds `GET /api/agent/learning-insights` to the existing Cards agent backend.
Use the current device bearer token and current signed shop binding. The endpoint
returns codes selecting compiled context checks on the phone.
It does not return chats, owner style, contact identifiers, raw prompts or actions.

Original incoming messages remain in the phone's existing ChatStore. An explicitly
Owner-classified, unique, verified, monitored direct contact can contribute up to
80 distinct messages from the current shop's last 90 days. Three samples are needed
for a voice profile. Only measurements and a small fixed greeting vocabulary enter
customer prompts. Amara's own replies, unverified outgoing bubbles and legacy imports
do not train owner voice. A directory change or history deletion takes effect on the
next preparation; there is no durable model to unlearn. Current verified prices,
contact permissions, truthful assistant identity and unchanged-thread checks prevail.

Existing and new dated messages also inform contact-specific corrections and recall.
Short pronoun/acknowledgement turns retrieve a bounded historical adjoining window
even without topic keywords. Saved facts remain encrypted, exact-quote/source bound
and isolated to their conversation. This is retrieval and adaptive prompting with
Groq, not fine-tuning or autonomous model-weight updates.

With existing telemetry/configuration opt-in, new explicit-correction and identity-
question observations enter the existing authenticated outbox. These are wording
signals, not proof of an assistant error or a successful answer. Local dedupe survives
upload acknowledgement/restart for 90 days, capped at 50,000 observations. No historical
message backfill is uploaded. Shared-shop context checks need three observations;
cross-shop fleet checks require ten observations from at least three devices within
seven days. Cached codes expire within six hours and bind to shop and backend. Small
cohort/device counts are not exposed. A phone cannot execute remotely supplied prompt
text or use these codes to authorize a send, price, business commitment or publication.

Deployment: copy the controller/service to their matching Laravel app paths, copy
`routes.php` to `routes/agent-learning.php`, and require that file inside the existing
`/api/agent` route group. No schema migration, process restart or message replay is
needed. `AgentEventController.php` is the preserved existing ingestion implementation
used by the isolated tests; no ingestion change is required for these coded events.

Run `/var/www/cards.sanaa.ug/vendor/bin/phpunit -c backend/learning/phpunit.xml`.
The canonical release gate runs this suite as well as the existing publication suite.

The insights response also includes search_refocus, a list of platform and installed version pairs. Each pair requires at least three observed focus recoveries and a majority of attempts among the seller's latest 200 search observations in the last day. Receiving phones can shorten the wait before a single focus retry inside a locally verified search editor. The existing authenticated outbox carries the platform, app version and coded outcome. Input text and screenshots stay on the device.

## Peer observations

The optional version 1 response field `observation_hints` uses events from the
same seller and shop over the past 24 hours. Three distinct local jobs must
have uncertain WhatsApp group chat receipts or failed TikTok feed profile
checks. One different device must have at least three distinct confirmations
from its device verifier and at least 75% confirmed among sampled terminal
effects for that operation. The sample covers up to 200 recent peer outcomes.
Conflicting confirmations are counted as uncertain.

The opt-in client recognizes only `group_receipt` and `profile_settle`. These
add time for a chat to return and refresh accessibility observations. They
expire after at most six hours. No suggested action, identity, raw text,
target, screenshot or observation count is transferred. A peer success
cannot verify local delivery. Prior transactions are never replayed.

## Distribution observations for build 520

The optional distribution_reads array is independent of the two older hints.
Each code selects only a compiled read on a new, eligible task. story_ring waits
for an existing Story, group_viewer refreshes the Status view, comment_footer
waits for the bound tablet composer, and instagram_upload and shorts_upload
extend idle observation inside their existing hard deadlines.

The authenticated endpoint checks the device and active seller and shop. In
the last 24 hours it examines up to 32 recent local results per operation.
Three distinct local misses since a success can select more observations.
After one miss, one other device in that shop must have at least three
distinct verified effects and 75% confirmations in the sample of up to 200
peer outcomes. An uncertain peer result overrides a conflicting verification.
Only explicit composer failures qualify for comment recovery. A newer local
success removes the recommendation at the next successful refresh. The
client cache expires in six hours. These heuristics do not prove causation.

With existing telemetry and configuration sync consent, distribution_setup
traces describe setup on changes and at most once per six hours for unchanged
state. These are readiness observations, never claims, publications or proof
of delivery. They contain fixed codes only. Existing receipts and historical
platform labels are untouched. For Instagram before 520, query post_instagram
and instagram_publish by operation because the platform was recorded as local.
No database migration, automatic backfill, account change or retry is needed.
