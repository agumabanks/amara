# Autonomous employee gap audit — 2026-09-29

Status: source audit in progress; no live customer messaging or posting in this pass.

## Existing foundation (do not rewrite)

- `HumanConversationEngine` checks reply permission, stable contact/WhatsApp origin, shop identity and instruction-injection guard. It uses local `ChatStore` summaries, recent turns and older evidence, plus `ConversationKnowledge` and a Groq JSON response. A sent turn enters memory only after verified delivery.
- `ManagerConsultations` stores a stable, shop-scoped ASK reference and binds manager answers to the original contact/target. `managerOutbox` persists reports if the work queue is full.
- `SokoApiClient` verifies seller/shop identity across catalogue pagination and stamps offerings with the shop scope. `WhatsAppCommerceAssistant` obtains payment/delivery facts from the Terminal profile and validates Soko payment-link origin.
- `GrowthStore.select` considers unseen eligible offerings before repeats, then uses demand/trend signals inside the rotation pool. WhatsApp groups and TikTok use shop-scoped audience keys. Side-effect ledgers distinguish verified, uncertain and failed publication.

## Confirmed gaps and questions

1. Groq timeout/error still degrades to a generic but fact-safe 1:1 acknowledgment. This pass moved the stable ASK consultation/report ahead of the attempted send, and now holds group fallback replies. Engine-level and live manager-answer tests remain; do not infer the handoff has reached the manager merely because it was queued.
2. `GrowthStore.history` includes PREPARED, FAILED, UNCERTAIN and headline-rejected attempts as if they were exposures. This may prioritize an item that never reached a customer as already promoted. Review separate attempted-vs-verified selection and safe behavior for uncertain effects; never replay the same uncertain work key.
3. This pass added originating `shop_scope` to conversation-engine manager reports. The existing `WorkExecutor` guard rejects a report when the currently verified Terminal shop differs. An explicit queue/restart test of that exact path is still needed.
4. Chat memory is local and durable, but the cross-channel identity and customer-consent model is not yet demonstrated. Do not equate WhatsApp chat memory with a universal customer profile.
5. Device qualification remains narrower than the claim “any Android device.” OPPO Accessibility was enabled but crashed/unbound in the previous read-only check; TPS was bound. UI/app version, OEM background behavior, process death and seven-day soak still need a recorded matrix.
6. YouTube and WhatsApp-group publication still require live G3–G7 and dual-device verification described in `IMPLEMENTATION_BACKLOG.md`. Existing unit tests and one historical Shorts upload do not prove unattended reliability.
7. Subscription/pairing, privacy/export/delete and support operation still lack a paid-client acceptance gate in this mission.
8. WhatsApp inbound work dedupe keys are built from the notification signature, not visibly from Terminal shop scope. The conversation engine rechecks fresh shop identity and scopes memory, but a same-signature event across shop switches needs an explicit isolation/replay test before paid multi-shop use.

## Non-negotiable acceptance metrics

Track per workflow: eligible opportunities, attempted dispatches, verified external effects, uncertain holds, wrong-target/account/shop incidents, duplicate incidents, median/P95 response time, manager consultation completion, unique eligible listings actually verified per cycle, recovery without owner action, and owner interventions. Report denominators and observation period; no synthetic success percentages.
