# Installation setup and business memory

## Guided owner setup

1. Choose business name, category/archetype, public description, location, operating timezone/hours and named owner. Custom category must be supported. Explain that the category is a starting template.
2. Choose the intended jobs: marketing, first-contact inquiries, lead handoff, quote follow-ups, booking reminders, aftercare. Display unsupported jobs as unavailable.
3. Add approved offerings: products, services, experiences, events, subscriptions or appointments. Store prices/currency/tax basis or “quote required,” availability source, capacity, location/coverage, policies and public URLs/assets. Distinguish event dates from recurring service availability.
4. Add public FAQs, brand tone examples, languages and words/claims to avoid. Mark experimental languages; require fluent reviewer sign-off.
5. Add team roles, verified contact bindings, routing rules, backup recipient and response windows. Never assume the phone holder is the business owner or default recipient.
6. Select permitted accounts/apps/contacts, human-only topics, data consent and retention. Choose approval mode first. Explain model/cloud processing before enabling it.
7. Review the complete profile, resolve conflicts, perform read-only account identity checks, run practice scenarios and explicitly activate only certified capabilities. Unanswered setup fields do not silently become permission.

Save progress at each step; resume after restart. Owner can correct or revoke a fact without reinstalling. Show “not provided” instead of fabricating a price, location, language or policy. Provide a simple business switcher and a read-only review screen.

## BusinessContext authority

Use a stable business_id and explicit account bindings throughout knowledge, drafts, assets, schedules, contacts, approvals, jobs, receipts and reporting. Each operation takes business_id from a verified session, not from an LLM guess or customer instruction.

Sources: OWNER_APPROVED_PROFILE, OWNER_APPROVED_DOCUMENT, SIGNED_SOKO_CATALOGUE, VERIFIED_BOOKING_ADAPTER and OBSERVED_CUSTOMER_FACT. Customer facts are conversation-scoped, never public business facts. Model inference cannot silently create authoritative facts.

Each fact stores fact_id, business_id, field/type, value, source/source_reference, classification, allowed_uses, revision, approved_by/at, observed_at, valid_from/to, verification_state and supersedes. Track deletion/revocation tombstones. Updates invalidate affected pending drafts/approvals, and recheck facts at dispatch. A stale price is unknown, not the last price presented as current.

Resolution: use field-specific authority. A live signed catalogue can own price/stock while an owner profile owns tone and escalation. Conflicting authoritative values block the answer and ask an owner; do not apply a universal “newest text wins.” Show source and freshness in owner review. Never bypass TerminalShopIdentity for Soko workflows; add a distinct standalone identity contract and adapters.

## Quick reference and persistence

Store the approved profile locally; build a compact, versioned index/cache for common facts and retrieval by business. Do not scan whole ledgers or call the network/model to retrieve the business name, hours, approved offerings or restrictions. Cache keys include business_id/profile revision; reset on switch, logout, revoke and correction. Cached authority cannot outlive its validity or consent.

Initial acceptance budgets on the named baseline low-end pilot phone, with 1,000 offerings and 10,000 facts: warm basic fact lookup p95 <=100 ms; cold profile load p95 <=500 ms; tab shell visible <=100 ms warm; Settings usable with saved state p95 <=200 ms; power visual feedback <=100 ms and durable acknowledgement p95 <=500 ms. Measure using monotonic traces in a release/profile build, at least 30 cold and 100 warm trials. These are targets, not current achieved timings. Record device/RAM/OS, database size and cache state. Failures and timeouts stay in the results.

No cached “off” screen may be treated as a persisted pause acknowledgement. Until confirmed, show saving/unknown; failure restores the confirmed state and tells the owner. Preserve existing final-dispatch power checks.

## Archetype acceptance

| Business | Relevant basic facts | Additional requirements |
|---|---|---|
| Retail/wholesale | Products, stock authority, currency, pickup/delivery, returns | No invented stock or order confirmation |
| Professional/digital service | Scope, deliverables, quote basis, working hours | No physical-delivery question for digital work |
| Hospitality/tours/events | Experience dates, group size, inclusions, venue, capacity | Verified availability, deposits and cancellation authority |
| Repair/trades | Service area, issue, appointment window, estimate basis | Safety issues and uncertain diagnoses handed off |
| Appointment/subscription | Staff/calendar, duration, renewal terms, consent | No double booking; cancellation and recurring-message limits |

Healthcare, finance, legal, children-related and other high-risk businesses need a reviewed restriction pack. Basic administrative support does not certify advice, transactions, sensitive profiling or unrestricted client access.
