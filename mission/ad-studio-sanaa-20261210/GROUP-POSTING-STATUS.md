# Live WhatsApp group status / 10 December 2026

Checked approximately 12:27–12:29 UTC (15:27–15:29 Uganda time) through the existing ADB bridge. Both models and installed version 467 were verified. This is separate from the uninstalled 468 Studio candidate.

| Device | Current controls | Group findings |
| --- | --- | --- |
| OPPO CPH1933 | Owner On, work loop running, no inspection hold, publishing unpaused, charging at 23%, no global health blocker. | Four canonical destinations have prior-delivery holds. One other normal group promotion is pending and overdue; the queue also retains read-only recovery work. Nineteen incoming replies were pending and one was in flight at the snapshot. Recent outcomes repeatedly fail exact conversation/incoming-message verification. The scheduler explicitly selects eligible incoming replies before routine promotion. |
| TPS450M | Owner On, work loop running, no inspection hold, publishing unpaused, charging at 59%, no global health blocker. | Three configured directory groups: two paused after uncertain deliveries, one paused with SEND denied/revoked after an admin-only restriction. No WA_BROADCAST item was pending or in flight. |

OPPO’s saved group settings record a verified last success at 02:08:07 UTC / 05:08:07 Uganda time today, with the next four-hour opportunity due at 06:08 UTC. This is device ledger evidence; the check did not open WhatsApp to independently inspect that row. It does not establish reliable continuous delivery or successful posting to every group.

The current absence of posts cannot be attributed to low battery or both devices being Off. Earlier handoff control states are historical; fresh On states supersede them. No owner switch, posting pause, group permission or receipt was changed by these diagnostics. Diagnostic logging was requested; the directory helper opens SQLite read-only. No UI navigation, new bulk request, retry, send, installation or publishing action was taken.

The template/UI candidate preserves these posting behaviours and does not resolve them. Remaining work: trace incoming-reply verification failures and resulting promotion delay; review each original uncertain delivery without replay; independently establish current permission in the admin-only group before any allowed promotion. Owner approval is still required for new installation or live publishing under the design-review instruction. Do not clear uncertainty or grant SEND merely to produce a success count.

Private evidence: `/tmp/amara-group-blockers-20261210-current/`. Raw health journals, contacts, group IDs and private database data remain outside the public review bundle and Git.

## Follow-up at 13:49 UTC / 16:49 Uganda time

Both debug connections temporarily disappeared at13:46. Reconnecting the known endpoints succeeded; no ADB/client/server restart was used. Both models and installed467 were verified again. Owner remained On, publication unpaused, inspection false, both phones awake. Charging: OPPO45%, TPS70%. There was no global health blocker.

The OPPO still had six pending WA_BROADCAST items (including read-only recovery work), nineteen incoming replies and the same prior group holds. Eighteen pending incoming messages were52–309minutes old; one was2minutes old. Its failure counter rose75→136, while completed-item count rose92→94. These counters include other kinds of work and do not prove group delivery. A passive screen capture showed an old WhatsApp conversation with outgoing responses following earlier incoming messages. This is a lead for stale/answered-thread admission and bounded verification recovery, not authority to mark a conversation handled or replay a send. The scheduler continues to put eligible incoming replies ahead of routine group promotion.

TPS retained exactly the two uncertain holds and one admin-only denied/revoked group, with no pending group publication. It was displaying an existing own WhatsApp Status; that does not prove a group delivery or identify who published it. No UI navigation, tap, reply, group retry, pause, permission or receipt write was performed by this diagnostic.

The next posting work needs to trace why repeatedly unverified old reply tasks remain eligible, while retaining genuine fresh-customer priority and owner takeover. Review uncertain original group effects separately; do not clear them to improve totals. Private follow-up evidence: `/tmp/amara-group-blockers-20261210-followup-1348/`. Raw chat screenshots and contact identities are excluded from the review bundle and Git.

A bounded follow-up journal covered12:44:11–13:49:11UTC:49 incoming-reply failures, two incoming replies marked DONE and three escalated. All49 failures reported inability to verify the exact conversation and incoming message together. This supports the reply-verification lead;75→136 above is the total failed-work counter, not a separately measured reply-only total.
