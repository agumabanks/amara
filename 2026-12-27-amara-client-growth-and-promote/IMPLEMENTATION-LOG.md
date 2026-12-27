# Amara client-growth mission implementation log

Date 2026-12-27

## Completed in this pass

### Offer safety

`PromoteDiscount.validationError()` now rejects percentage claims outside 0% through 100%. The check runs before campaign activation and before creative generation. A narrow parser keeps ordinary offers such as `UGX 5,000 off` available for owner review.

### Better demand signals

`RevenueMetricEngine.recordQualifiedInquiry()` now recognizes product variant questions such as size and colour requests. It excludes explicit purchase declines and order or delivery support cases from qualified-purchase demand. The exclusion reason is retained as `CUSTOMER_DECLINED` or `CUSTOMER_SUPPORT`.

### End-to-end evidence

`RevenueObservationPersistenceTest` now covers the live WhatsApp observation path. A buyer asking for a product in size 42 is recorded. A buyer declining purchase and a late-order message are refused for their respective reasons. The current offline probe reproduces the same behavior with the Artemis fixture.

## Verification

- `PromoteCampaignTest` and `PromoteCreativeBuilderTest` completed successfully in the focused Gradle run before this pass.
- `RevenueEvaluationTest` completed with 31 passing tests.
- `RevenueOperatorCharterTest` completed with 11 passing tests.
- `RevenueObservationPersistenceTest` completed with 6 passing tests and zero failures after the integration check was added.
- Current-build offline probe saved at `offline-checks/promote-after-guards.txt`.
- The probe now shows `120% off` blocked before creative generation, `ARTEMIS 42` recorded, decline and late-order messages excluded, and unresolved generic pricing refused.

## Still open

This pass does not claim the full Promote roadmap is complete. The audit still requires destination coverage warnings, shop-scoped dashboard queries, two-line 800/900 headline enforcement across every renderer, richer campaign objective and attribution evidence, and Cards cursor pagination. Those remain planned work in `PLAN.md` and `tickets.csv`.

### Caring product questions

`AttentionAdCopy.question()` now asks footwear shoppers for the size, colour, or use case that helps them choose. School shoes ask about the school run, and sports footwear asks about the activity. This removes the generic fallback for these products while keeping service briefs on their existing service path.

`AttentionAdCopyTest` completed with 7 passing tests after this change.
