# Conversation learning

This module adds `GET /api/agent/learning-insights` to the existing Cards agent backend.
Use the current device bearer token and current signed shop binding. The endpoint
returns only two versioned codes selecting compiled context checks on the phone.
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
