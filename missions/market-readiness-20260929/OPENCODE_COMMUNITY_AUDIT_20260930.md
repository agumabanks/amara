# TikTok Community Silent Failure Audit — 2026-09-30

## Scope

Files edited:
- `app/src/main/kotlin/co/sanaa/agent/modules/TikTokSocialCycle.kt`
- `app/src/main/kotlin/co/sanaa/agent/modules/TikTokCommunityObservation.kt`
- `app/src/main/kotlin/co/sanaa/agent/modules/TikTokCommentNotifications.kt` (contains `TikTokCommentInbox`)
- `app/src/test/kotlin/co/sanaa/agent/modules/TikTokCommunityObservationTest.kt`

Files read but NOT edited (out of scope):
- `app/src/main/kotlin/co/sanaa/agent/actions/TikTokSocialSurface.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/TikTokCommunityWork.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/WorkExecutor.kt`
- `app/src/main/kotlin/co/sanaa/agent/modules/TikTokNotificationReview.kt`

## Diagnosis

### Bug 1: Unbounded discovery/timeout (FIXED in prior session)

**Cause:** `surface.discover(query)` and `surface.profile()` had no timeout wrappers. A slow or hung TikTok UI could block the community cycle indefinitely.

**Fix:** Added `withTimeoutOrNull(20_000L)` around `surface.discover()` and `withTimeoutOrNull(25_000L)` around `surface.profile()`. Added `TikTokCommunityBudget` to track wall-clock time and bound the decision phase to 140s total, with per-model-call allowance capped at 20s.

### Bug 2: MODEL_DEFERRED misclassification (FIXED in prior session)

**Cause:** When the model was unavailable, `outcome` was set to `"MODEL_DEFERRED"` but never reset when later posts received valid decisions. A single model timeout permanently disabled the model for the rest of the cycle (`modelAvailable=false`), and the final outcome misrepresented the cycle as a model outage even when the fallback successfully handled later posts.

**Fix:** Added `modelFailureKind` tracking (TIMEOUT, KEY_NOT_CONFIGURED, PERMANENT_CLIENT, POLICY_REJECTED, LOCAL_PREPARATION_FAILURE, RATE_LIMITED, etc.). Added `budgetOutcome()` function that returns `"NO_RELEVANT_POST"` when validated decisions exist with no model failure, and `"BUDGET_DEFERRED"` otherwise. Added typed failure classification in `TikTokCommunityObservation.failure()`.

### Bug 3: store.decision() before store.reserve() — silent comment loss (FIXED)

**Cause:** `store.decision(post.key, decision)` was called at line 143, BEFORE the `store.reserve()` check at line 153. If `store.reserve()` returned `false` (daily limit reached, already reserved, duplicate response), the decision was already persisted. On the next cycle, `store.needsReview()` returned `false` (decision exists and is < 7 days old), so the post was permanently skipped. The comment was silently lost with no retry path.

**Fix:** Moved `store.decision()` to AFTER the reserve check. The decision is now only stored when:
- `reserved` is true (comment was dispatched), OR
- `willComment` is false (action is "skip" or failed validation — a definitive non-dispatch)

When `willComment` is true but `reserved` is false, the decision is NOT stored, leaving the post eligible for retry on a later cycle.

### Bug 4: Reserve failure silent — outcome not updated (FIXED)

**Cause:** When `store.reserve()` returned `false`, the loop continued to the next post without updating `outcome`. If all posts failed to reserve, `outcome` stayed `"NO_RELEVANT_POST"`, misrepresenting the failure as "no relevant posts found" when the real issue was a reservation failure (e.g., daily limit).

**Fix:** Added `outcome = "RESERVE_FAILED"` when `willComment && !reserved`. Added `RESERVE_FAILED` handling in `TikTokCommunityObservation.status()` (returns `SKIPPED`) and `failure()` (returns recoverable `APP_STATE` failure with 5-minute retry).

### Bug 5: Discovery stall not detected (FIXED in prior session)

**Cause:** `surface.next()` could silently fail to advance to a new post (e.g., swipe gesture completed but feed didn't change). The cycle would re-read the same post, increment `observed`, and eventually exit with `"NO_RELEVANT_POST"` — a false empty discovery.

**Fix:** Added `TikTokDiscoveryTracker` that tracks seen post keys. If `discovery.observe(post.key)` returns `false` (already seen), the loop breaks with `outcome = "DISCOVERY_STALLED"`. Added `DISCOVERY_STALLED` handling in `TikTokCommunityObservation`.

### Bug 6: Shop/account identity not bound to observations (FIXED in prior session)

**Cause:** Community observations and comment inbox entries were not bound to the shop scope and account handle that were active when they were created. If the owner switched shops or accounts, historical observations could be incorrectly attributed.

**Fix:** Added `shop_scope` and `account_handle` columns to `TikTokCommentInbox` (schema v3). Added `currentShopIdentity()` check in `TikTokSocialCycle` to verify the community account matches the selected posting account. Added preflight check for account changes during discovery.

### Bug 7: Backup blocking interaction outcome (FIXED in prior session)

**Cause:** `runtime.memoryBackup.backupNow()` was called synchronously before returning the cycle summary. If the backup timed out or failed, it could delay or block the interaction outcome.

**Fix:** Removed the synchronous backup call. The summary now includes `backup_pending: true` and relies on `InternalSource` to schedule durable backup work independently.

## Tests

All tests pass:
- `TikTokCommunityObservationTest` — 11 tests including new `RESERVE_FAILED`, `DISCOVERY_STALLED`, `BUDGET_DEFERRED`, and typed model failure classification tests
- `TikTokCommentInboxTest` — 3 tests (dedup, reservation survival, daily limit)
- `TikTokCommentNotificationsTest` — 2 tests (parsing, worthReview)
- `TikTokCommunityWorkTest` — 3 tests (session bounds, unrelated work, queue preservation)

## Regression Prevention

- `TikTokCommunityBudget` ensures the decision phase cannot exceed 140s wall-clock
- `TikTokDiscoveryTracker` prevents counting the same post twice
- `store.decision()` is only called after successful reservation or for definitive skips
- `RESERVE_FAILED` outcome is distinct from `NO_RELEVANT_POST` and `MODEL_DEFERRED`
- Model failure kinds are typed and classified (non-retryable for config/policy errors, retryable for transient errors)
