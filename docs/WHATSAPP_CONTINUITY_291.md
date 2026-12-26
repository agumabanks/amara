# WhatsApp continuity candidate 291

Owner direction on 20 October 2026 prioritizes unanswered WhatsApp conversations
and lasting conversation context, alongside the ongoing social posting recovery.
All source work, compilation and tests are on the canonical VPS. Device data is
read locally from copies. No installation, live reply/post, live database write,
resolution import, release tag or client service restart is authorized.

This branch descends from posting-navigation commit 5158b103fc9e4fef29f54804ce81001d76e11826,
retaining build289 and both build290 navigation fixes. Version291/0.10.273.

Changes:
- Due missed-message checks use inbound-reply permission independently of outbound
  follow-up permission. Existing limits, shop enrollment, exact identity, owner
  activity, network and delayed reply guards still apply. Follow-up campaigns
  remain separately opt-in. A scan is not a send or proof of an answer.
- If a phone binding is absent, an already-permitted direct contact may be read
  through its original WhatsApp-owned notification route. Shop, directory identity,
  stored source and full original message must bind, then the exact live route and
  message are verified by the existing UI reader. No name search, guessed phone,
  new contact enrollment or fabricated notification trust is introduced. A later
  reply preparation must reverify the route against the newly observed message.
  An expired or unreadable route still holds.
- A screen-observed incoming keeps its durable observation clock across retries.
  It is not repeatedly appended with a new timestamp, so preparation cannot
  manufacture its own context change. Unknown original message time remains
  unknown in the prompt and inquiry metrics.
- A scan cannot re-key the same original incoming or an unresolved original reply
  into a new send. Missing original context stays held. Only a different visible
  incoming can enter normal delayed preparation; original ledger holds remain.
- Older memory recall selects original anchors, recent older turns and explicit
  corrections. Latest question terms precede stale summary terms. Full sections
  stay within their character budget; timestamps/contact/shop isolation remain.
  Memory is bounded retrieval, not a promise of complete recall of every message.
- For newly prepared direct personal requests, a validated personal model proposal
  or the existing narrow personal-message rule produces a fixed honest assistant
  acknowledgement with a tracked owner consultation. Personal model promises are
  still refused. Group/policy/identity/opt-out and send verification gates remain.
  A verified acknowledgement leaves OWNER_REVIEW open and stores the assistant's
  reply so a later coverage scan cannot mistake it for an owner answer. An older
  acknowledgement cannot overwrite a newer incoming source or settle an older
  unanswered recovery case. Immutable retained
  drafts and historical holds are not rewritten, replayed or marked answered.

Limits: unreadable photo/audio content, missing origin routes, absent verified
phone bindings, unavailable business/model evidence and uncertain delivery can
still require owner review. The 30/60-second setting is an eligibility window,
not a guaranteed delivery deadline when phone control or required evidence is
unavailable. Device acceptance is pending separate explicit owner approval.

First-run effects added by 291: no schema migration, preference migration,
backfill, repair, historical import, default change or startup acknowledgement.
With inbound replies enabled, existing active coverage rows can now cause bounded
on-phone reads even if follow-ups are off; a different visible incoming can be
queued after the configured owner window and may lead to a verified reply. New
personal requests may create drafts, consultations, manager notifications and
acknowledgements, keeping the owner request open. These are future live effects
requiring explicit rollout approval. All inherited 288/289 lifecycle, reporting,
scrub, retention, orphan-hold and normal automation effects still apply; TPS287
and OPPO288 have different reporting cutover effects. Fresh per-phone evidence
and an enumerated first-run plan must precede any installation approval request.
