# WhatsApp live repair — 2026-09-30 Kampala

Repository: /var/www/cards.sanaa.ug/Sanaa-Agent. Preserve existing dirty worktree.

Both devices connected: OPPO 192.168.1.65:37659 and TPS 192.168.1.66:5555.
OPPO installed build SHA 7d77a6f502550c76f24383ff23787d223431ae16c879a3fb3c5b216114ffb785 at 03:26:33.
TPS still has the preceding build until the final correction is installed.

Implemented truncated-group-name recovery with preserved IDs/aliases/permissions,
search-result ancestor selection, real Doctor group inspection, alias-aware uncertain-send guards,
media Status caption/share permissions and fresh-publication verification, execution-time Status cadence.
Android full tests and debug assembly passed before subsequent Open group/cooldown corrections.

Live evidence:
- 02:22 failures were pre-send exact-group selection failures involving legacy truncated names.
- Manually opened exact Naalya E-Trade read-only; no ad sent because four unresolved historical sends exist.
- Doctor at 03:30 recovered one name, confirmed one conversation, retained nine uncertain group holds.
- Supervised Soko 24 Business Club. promotion verified at epoch 1790728358539;
  work hash 5c7f558efc8301b8fe78cd927cb3562a4f827475158d2140b478b1ebdc2f3ac5,
  broadcast_group_whatsapp VERIFIED, WA_BROADCAST DONE. This is a real successful send.
- Status test owner-media-status-check:2026-09-30 was unattempted PENDING and delayed by generic
  WA_BROADCAST circuit breaker until 1790779051581. No Status publication proved yet.

Subsequent corrections compiling:
- Owner Open group now uses exclusive exact search, monitor permission, unique identity.
- Doctor skips ambiguous directory entries.
- UI no longer falsely demands fresh notification to open groups.
- Timestamp verification collects text and descriptions separately.
- Status circuit breaker separated as WA_MEDIA_STATUS.
- DEBUG supervised Status hook releases only pending attempt-zero policy deferral on same daily key.

Continue: finish full tests/build, install both devices, trigger same Status hook, inspect publication
and verifier UI evidence. Do not replay an uncertain send. Do not close live delivery holds merely to
reduce issue count. Existing private evaluation files under app files; latest evaluation-1790663569502.jsonl.
OpenCode LongCat bounded task timed out without edits; primary performed the implementation.
Additional live gates: TikTok headline rejections/community unreadable captions; temporary Terminal
identity retrieval failure recovered later with same shop_scope 708:128. Do not expose credentials.

Later verified findings:
- Full native tests and assembly passed twice after corrections (3m25s, 3m33s).
- OPPO installed d2c70ca2ab5ae6e2bb801fdcb499db35055710e6d4328123c3e28b21c8519240.
- TPS disconnected; repeated adb connect returns Connection refused. Do not claim installation there.
- Generic deferPending uses MAX, so cannot release a cooldown. Added releaseUnattemptedOwnerMediaStatus:
  only PENDING, attempt-zero, owner-command media Status. No in-flight or historical effects reset.
- Status test ran, then SKIPPED POLICY_BLOCKED before external dispatch: BusinessChannelPolicy
  omitted POST_WHATSAPP_MEDIA_STATUS. Explicit media capability added while legacy text Status remains held.
- Added MediaStatusChannelPolicyTest for current/missing/wrong shop scope and legacy text rejection.
- Supervised Status key now owner-media-status-check-v2:2026-09-30; prior key proved pre-send rejected.
- Current build session 13175 runs targeted policy tests plus assembly; finish, install OPPO, then test v2.

Latest continuation:
- Policy tests/build passed. Status v2 passed policy but failed before dispatch on missing short headline.
- Status now uses AdOfferingPreparation/AdHeadlinePlanner with rotation/rejection accounting, matching groups.
- Preparation tests/build passed; OPPO installed 4b6b8b844526da2de1ce1589b6060d711b1254673918d356ef9fcbd85d49ea5f.
- Status v3 prepared creative and transaction, but FAILED: external trigger never dispatched. No Send accepted.
- Read-only share-picker reproduction showed exact My status contactpicker_row_name inside non-clickable RadioButton.
  clickExactLabel could not activate it. Changed to unique exact-name bounded clickSearchResult, matching working groups.
- Current build session60013 targeted MediaStatusObservationRuleTest/WhatsAppGroupNavigationTest plus assembly.
  Next: finish, install OPPO, run owner-media-status-check-v4:2026-09-30, watch Status dispatch/verifier.
- Temporary inspection pause300000 set during picker reproduction. Installation restarts process, clearing it.
- Prepared ad binding for v3: work hash980a0039bd28b95dd3795aa2e531506272f291b9209b34e6d6cec73a1df8ede5;
  media59bf33eaa950327962fb125e4b8de4c04d7f4dc77f097c1b4f936769978b7edf.jpg.
  Manual share-picker reproduction did not press Send. Do not report Status delivered yet.

Further verified progress:
- YouTube Short publication a474d37a3c97d38b26654ced0011c1001580bde0bf24a21fbde57901363514c7
  VERIFIED at1790730599329, YOUTUBE_SHORT_PUBLISH DONE. Do not conflate with Status.
- v4 Status9d23785af66aa22810913e842124bf6104d99b59ddf1303a05c48d62e0ab7ce6 was initially
  blocked by media-specific pre-update cooldown. Added cutoff-guarded clearMediaStatusCooldownTrippedBefore,
  only to DEBUG owner-supervised test. History preserved. OpenCode LongCat narrow read-only review completed
  successfully and found no concrete bugs in cooldown reset / pending-attempt-zero release.
- OPPO installed865a36c7d4d42c7ff464310c3eed3e724f963466b4923dd17c338eb7d738d5d8.
- v4 then ran but three headline candidates rejected; SKIPPED before dispatch.
- Added latestPreparedMediaStatus(scope) to read saved bound creative from exactly current signed shop;
  DEBUG supervised v5 uses it to isolate picker/publication from regeneration. Normal executor still
  rechecks shop, permission, cadence and unresolved effects. No old receipts copied/rearmed.
- Added WhatsAppReservedGroupTarget guard in group executor with regression test: legacy You/self/status
  surface rows cannot dispatch as groups. No directory deletion or permission escalation.
- Session83586 currently builds/tests reserved target + Status policy. Next finish, install OPPO,
  run TEST_WHATSAPP_STATUS_PROMOTION v5 and inspect current exact Status receipt.
- TPS continues Connection refused. Do not claim update there. Hold closure/reconciliation still outstanding.

Final connection checkpoint for this continuation:
- Latest tests+debug assembly passed1m55s. Latest APK691344dfdb5afb5305b7c12c30e1e5432683188726a7cc3c3a90b839ed5cb0cb.
- Install failed BEFORE transfer: OPPO device not found. Latest build NOT installed on either phone.
- Local adb devices empty, mdns services empty. Local Mac Wi-Fi192.168.1.67 active; neighbor entries
  for192.168.1.65 and192.168.1.66 present. Both known debugging ports return Connection refused.
- Requires owner to reconnect USB or enable wireless debugging and provide current ports.
- Last installed OPPO build865a36c7d4d42c7ff464310c3eed3e724f963466b4923dd17c338eb7d738d5d8.
- After reconnection: install latest691344... first, run v5 saved-creative Status test, inspect picker and
  actual published Status. Preserve uncertain effect holds. No Status publication verified yet.
