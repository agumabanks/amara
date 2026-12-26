# OPPO conversation and fleet learning, build 385

Build 384 repaired the notification database contention/crash paths and TikTok
47.7.3 Search, feed, result-card, own-Story, expanded-photo and comment-composer
proofs. Its installed APK matched SHA-256
`683464922942ff107ff6c5bfeaa405ebf558ffcebf614e58b5b3dc38b271ca0d`.
The OPPO synthetic Groq preparation completed with a valid schema, and saved Soko
Terminal recovery returned the same signed shop. Those probes did not send messages.
The combined social read exceeded its 45-second broadcast budget; that is not proof
of a completed public interaction. Build 385 moves this read-only certification to
bounded WorkManager work. Public comments still need normal account, relevance,
claim, target, composer, verification and suppression checks.

Normal build-384 runtime subsequently opened discovery and read one post (30.4s
navigation, 44s total preparation), confirming the new navigation path. That cycle
still stalled without a decision. Community discovery now selects a complete bound
result from another creator before opening it, passing over own-account cards and
using the same bounded read scroll when none is available. Reconciliation retains
its original unfiltered read path. Candidate telemetry distinguishes own creator,
eligibility, prior review and unsafe context without exporting post text. This does
not promise an engagement on an irrelevant, reserved, unsafe or previously declined
post, and does not relax the existing comment caps or verification rules.

The owner subsequently requested learning from existing/new messages, owner voice,
less client confusion and a Cards/phone fleet feedback loop. This change implements
retrieval and adaptive Groq prompting, not LLM weight training. Details and limitations
are in `backend/learning/README.md`.

Owner voice uses explicit verified Owner contact sources and original incoming
events in the current shop. Historical provenance stays intact; outgoing bubbles
are not assumed to be owner-authored. Three distinct eligible samples are required.
Profiles are recomputed rather than cached, include only measurements and fixed
greeting words, and take account of deletion/reclassification. Client-specific dated
corrections remain scoped to their thread. Context fingerprints include the active
learning guidance, so an older retained draft cannot silently reuse different tone
or context guidance. Topicless short replies retain bounded historical antecedents.

The existing opt-in authenticated telemetry outbox exports only two coded wording
observations from new, freshly verified direct inquiries. Deduplication persists
after acknowledgement/restart. Backend insights bind to the current signed shop;
shared codes require repeated evidence and expire. The phone maps an allowlist of
codes to compiled guidance; server text cannot become a prompt or action permission.
No message, customer fact, owner quote or style profile enters the shared fleet pool.

Read-only owner diagnostics now expose eligible owner-source/sample counts and
whether voice is ready. Insufficient attribution is visible, not filled with Amara's
own replies or private messages from another shop. Existing privacy, group rules,
owner takeover, exact thread comparison and commerce verification remain active.

Tests cover original-event selection, legacy/assistant exclusion, source
classification/revocation, history boundaries, private wording exclusion, corrections,
topicless recall, cache scope/backend/expiry, arbitrary-code rejection, durable outbox
dedupe and backend auth/current binding/privacy/cohort/replay/age/recipe checks.
The release gate includes the new isolated backend suite. Device evidence, APK/R8
mapping, live deployment hashes and final validation results belong outside Git.

Owner action remains necessary for the YouTube policy attestation/authentication and
the expired uncertain WhatsApp Status campaign. Neither is cleared or replayed by
learning. This release does not prove that every prior ANR has the same root cause
as the confirmed WhatsApp SQLite contention crashes.
