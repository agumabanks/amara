# BP-07d YouTube content uniqueness

Owner engineering; dependency policy hold remains closed, no owner release.
Account-scoped local encrypted history of content reservations, written durably
before external dispatch. Compare title and description separately to the last20
reservations on that exact normalized handle. Unicode NFKC/case/spacing cleanup,
character-trigram Dice similarity default0.86; exact equal always duplicate.
Either surface over threshold rejects DUPLICATE_CONTENT. Empty/oversized content,
corrupt/lost-key history or failed persistence cannot admit. Persisted original
work key may resume preparation only for exact original text; drift rejects. No
post-success write window. Failed/uncertain reservations are retained conservatively,
not evidence of successful publication, and never removed to enable retries.

No model rewrite loop or removed-content semantic equivalence claim. Hash IDs and
encrypted title/description only; bounded10000 records hard stop without eviction.
Last20 controls comparison only, not storage retention. No cross-business/content
logs. Other platforms and runner/grace unchanged. Local history is not account-wide
coordination; pre-existing/other-device history needs verified import/shared guard
before release. Unknown media lineage/removal notices remain separate blockers.

Tests exact/nearly-identical one-name changes, Unicode casing/width, distinct copy,
short titles, independent accounts, reopen, same-key drift, corrupted ciphertext,
bounded input/history, and final-publisher preflight integration. Physical/pilot
false-positive/false-negative quality and export/retention remainUNVERIFIED.
