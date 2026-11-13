OPPO reliability changes, candidate 384 / 0.10.366

The installed 382 source is canonical commit cbfa370. This candidate incorporates the previously prepared 383 reliability patch (SHA-256 b443c71d063f1823c575977cb6044e7d1909c4c463a9a7605ea97772ccc37c6c) and the following corrections from the November 13 device review. The separately prepared neural Work UI is retained in its existing review checkout and is not part of this candidate.

- Share a reference-counted WhatsApp intake database helper across notification, work and diagnostic callers. Concurrent opens must not race SQLite journal configuration, and closing one facade must not close another caller's pool.
- Persist notification receipts on a serialized IO lane with bounded lock-contention retries. Keep notification identities and original times; retain admission-before-send separation. Avoid reading accessibility event source nodes for events that do not need editable-text classification.
- Recognize the observed TikTok 47.7.3 public Search header, complete feed bundle, Profile tab and profile-photo control. Bind reused resource IDs to their live semantic role, geometry and window. Recognize the own-Story viewer count variant and bounded reading of subsequent existing own Stories. Only fresh exact account, artwork, headline, price and brand proof can certify a Story.
- Normalize Unicode message spacing while retaining full, case-sensitive WhatsApp origin text matching.
- Use catalogue-only headline model requests and a 256-token completion budget; retain title grounding, validation and bounded fallback. Expose observed credential cooldowns without model health probes.
- Clear durable Terminal session alerts whenever a fresh signed identity is verified, including after process restart.
- Include the prepared owner-authenticated, evidence-bound YouTube policy review UI and media-candidate checks. Policy review requires the actual owner's confirmation and native authentication; parked jobs and uncertain receipts are not released or rewritten.

Synthetic UI fixtures preserve observed control IDs, ancestry and geometry only. Queries, identities, captions, counters and sounds are synthetic; account biographies, search history and artwork are excluded. Private diagnostics and build evidence remain outside Git.

Full validation must use scripts/release/validate.sh from a clean committed tree. Installation uses only the exact validated and certificate-compatible artifact. Source/unit verification does not establish customer delivery or platform publication. The original ANR's precise cause is not established by a database-crash stack; bounded runtime observation remains required. Historical uncertain work is held rather than automatically replayed.
