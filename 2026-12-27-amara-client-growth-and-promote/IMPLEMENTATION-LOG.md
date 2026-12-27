# Amara client-growth mission implementation log

Date 2026-12-27

## First changes after the audit

### Offer safety

`PromoteDiscount.validationError()` rejects simple percentage claims over 100% such as `120% off`. It does not validate all number formats, labels, widgets or price comparisons. The check runs before campaign activation and before creative generation. A narrow parser keeps ordinary offers such as `UGX 5,000 off` available for owner review.

### Better demand signals

`RevenueMetricEngine.recordQualifiedInquiry()` now recognizes product variant questions such as size and colour requests. It excludes explicit purchase declines and order or delivery support cases from qualified-purchase demand. The exclusion reason is retained as `CUSTOMER_DECLINED` or `CUSTOMER_SUPPORT`.

### End-to-end evidence

`RevenueObservationPersistenceTest` uses a synthetic WhatsApp observation and the local Android ledger. A buyer asking for a product in size 42 is recorded. A buyer declining purchase and a late-order message are refused for their respective reasons. The current offline probe reproduces the same behavior with the Artemis fixture.

## Verification

- `PromoteCampaignTest` and `PromoteCreativeBuilderTest` completed successfully in the focused Gradle run before this pass.
- `RevenueEvaluationTest` completed with 31 passing tests.
- `RevenueOperatorCharterTest` completed with 11 passing tests.
- `RevenueObservationPersistenceTest` completed with 6 passing tests and zero failures after the integration check was added.
- Earlier guard probe saved at `offline-checks/promote-after-guards.txt`.
- The probe now shows `120% off` blocked before creative generation, `ARTEMIS 42` recorded, decline and late-order messages excluded, and unresolved generic pricing refused.

### Caring product questions

`AttentionAdCopy.question()` now asks footwear shoppers for the size, colour, or use case that helps them choose. School shoes ask about the school run, and sports footwear asks about the activity. This removes the generic fallback for these products while keeping service briefs on their existing service path.

`AttentionAdCopyTest` completed with 7 passing tests after this change.

## Promote ideas and destination review

### What a shop owner can try

1. Open **Promote → Choose an item**. Choose a shoe, a receipt book or a qualifying pre-owned phone. Expand **Amara’s WhatsApp idea**. The card explains the suggested approach, what to check first and the openings and invitations for successive posts to a group. Opening the card only reads catalogue data.
2. Select six ready groups and TikTok with six ads. The form shows TikTok with **0 ads** and recommends at least seven. Change the count to seven to see the estimate update. The owner chooses the count and destinations. Cadence, availability and posting permissions still apply.
3. Choose two supporting items and six ads. The first can appear in the fourth ad. The second has no placement until ad eight. The main listing stays in every ad. **Planned ads** and the confirmation dialog show the full campaign totals, including any omissions.
4. For an uploaded offer, **Review destinations** saves the asset and creates a draft. The owner sees the plan before starting. **Not now** leaves a draft. If the full list cannot fit, Amara keeps the draft for review. She no longer starts a smaller subset in the background.

See the [allocation warning](offline-checks/allocation.png) and [start confirmation](offline-checks/confirmation.png). Both are local Flutter widget captures with synthetic data. The test substitutes Roboto for system fonts.

### How the changes work

- **G05** shares the schedule calculation between Android review and dispatch. The live form estimates counts in the same order, with groups first and TikTok last. The confirmation uses Android’s allocation. A change to shop, campaign, status, destination identity, order, label, device, interval, supporting IDs or counts invalidates the displayed plan. A fresh confirmation is required. Pausing and stopping stay available without an activation review.
- **G07 and G08** use three catalogue-based ideas. The idea card and WhatsApp boost captions use the same opening and invitation pairs. Each group advances through the pairs independently by scheduled visit. Rebuilding the same slot preserves its choice. The three pairs repeat after three visits. These are suggestions based on product type. The app has no evidence yet that they increase sales or match a particular shop’s voice. TikTok copy and existing artwork are unchanged.
- **G13** shows outstanding claimed or queued work on a cancelled boost as uncertain. Unclaimed slots are held. Reporting leaves the original receipts intact. Late verification can update the original slot without reopening the campaign.

### Remaining work

The next steps are shop-scoped reporting and brand preferences, stronger offer checks and matching replies to verified orders and refunds. Overdue work on running campaigns still needs separate treatment. The renderer audit and device release checks remain open. No live campaign, outreach or sale was used for these tests.

### Verification for this pass

- 113 focused Android tests passed across 18 classes. Two Gradle attempts ended with signal 15 during Kotlin compilation. The fallback compiled the changed production files, including MainActivity, and the selected tests with Kotlin 2.1.0 against the existing debug classes and Gradle worker classpath. JUnit 4.13.2 and Robolectric ran those tests with the app_debug module name and Java 17 module access. This check covers the changed files and their interactions with the baseline. A clean Gradle build and release verification remain outstanding.
- 36 Promote widget tests and 45 related Flutter tests passed. Dart analysis reported no issues in the five touched Dart files. The screenshot cases are part of the 36.
- The [updated offline probe](offline-checks/promote-after-review.txt) shows the omitted destinations and supporting items. For Artemis the three invitations cover size, colour and styling. A stopped boost with a prior unconfirmed claim has one uncertain result and five held slots.
- TPS450M and OPPO CPH1933 were both unreachable through the configured Android bridge on repeated checks. The release signing environment was incomplete. No APK was installed or distributed.
