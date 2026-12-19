# Recheck of the 19 December audit

The original 219 observations remain frozen at the cutoff. The separate [comparison](ledger-review-2026-12-20.csv) records a read-only check on 20 December between 00:13 and 00:15 EAT, before any software update. Never feed either CSV into dispatch.

| Phone | Actions checked | Same state | Pending changed to uncertain | Still unresolved |
| --- | ---: | ---: | ---: | ---: |
| TPS450M | 152 | 151 | 1 | 59 |
| OPPO CPH1933 | 67 | 67 | 0 | 27 |

The TPS WhatsApp group action at 12:59:32 EAT on 19 December, reference `25644f387cc8`, was pending in the audit. Its durable transaction now reads UNCERTAIN. Its later skip does not prove delivery or authorize another attempt. The other 85 uncertain actions remain uncertain. The review found no basis for replay or for increasing the verified count.

## What was checked

- Both registered handsets were running build 544. Each local database was read into private memory with a zero-length rollback journal, matching headers before and after transfer and a successful SQLite quick check. Each database was checked separately. There was no cross-database snapshot transaction.
- Each short reference selected one complete sales-ledger work ID on its own phone. The original delivery event had to match the audit action, state and second. Sales IDs and evaluation keys use different derivations. The comparison used the app's normal forward mapping from local shop scope and transaction key, checked the full scope and work IDs, then matched the evaluation key and action. Missing or ambiguous matches were ineligible. All 219 matched.
- The check required transaction evidence and a target, a full stored content digest, a compatible transaction time and matching journal observation. Only the original redacted references and classifications are in the comparison. No message bodies, identities or launch tokens are included.
- This confirms retained ledger states. It cannot establish what recipients saw, match every platform account or reconstruct unavailable artwork from the ledger. The original journal and sales record can remain pending after an orphan sweep changes the transaction. No record was rewritten.
