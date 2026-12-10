# Amara 389 on the OPPO, 18 November 2026

Installed Amara **0.10.371 (389)** over **0.10.369 (387)** on the OPPO CPH1933. The installed APK SHA-256 matches the signed release: `962e0db62ce252d04a4aec94787636e422aecf0e9ca89cfab5608ea9a0c0e77f`. Canonical commit: `56d78ce2d5ef2ef4a75adaaa4fc6632600f6eab2`.

The fresh validation passed 3,027 Android tests in each variant and 174 Flutter tests, as well as backend, offline learning, native, side-effect and redaction checks. The signed release also passed release-vital lint. The first validation hit five creative regressions, which were corrected before the final validation. A later interrupted run reported stale Release XML after the server killed Gradle for lack of RAM. Certification used the subsequent successful run with fresh results for both variants.

All 1,894 pre-install queue keys appeared afterward. Settings, owner power and uncertain counts by capability matched. The foreground service ran and Android reported both Accessibility and the notification listener bound. The temporary inspection hold was released.

| Check | Result on 389 |
| --- | --- |
| Terminal | Read-only recovery returned signed identity for the same shop. |
| TikTok account and Search | Read the owner profile, reached Home, and found a readable post through Search. |
| TikTok comments | The owner-requested community job was admitted, then skipped before a recorded comment attempt. There were two skipped comment jobs and no verified comment in the synced 389 records. The current code requires the verified publication and its offering/account context to enter community discovery. The skip record did not specify the exact missing condition. |
| TikTok posting | A live job escalated because no checked offering met both photo and headline requirements. A separate read-only catalogue probe found a preparable offering but hit `IllegalStateException` before verifying the render. |
| WhatsApp inbound | Synthetic preparation succeeded with signed shop context, 197 catalogue entries and valid model output. No fresh live reply receipt was observed. |
| WhatsApp groups | A live group job skipped because search did not return one exact matching chat. |
| WhatsApp follow-ups and Status | Both enabled. Fresh live deliveries were not observed. |

The update fixes the reproduced TikTok Search overlap and adds Terminal provider-death isolation, bounded WhatsApp navigation recovery, and grounded headline fallbacks. Live comment and WhatsApp delivery remain open. Old uncertain effects stayed held.
