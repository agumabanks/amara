# Reproducing the findings

All outputs use synthetic fixtures and the local working trees. These probes describe build 554 behavior. After a fix, use the expected outcomes in [the tracker](../tickets.csv). Keep the substitute RevenueStore confined to the temporary probe classpath. Never import it into the Android app.

Run from the root of Sanaa-Agent in the configured development environment.

```bash
checks=2026-12-27-amara-client-growth-and-promote/offline-checks
python3 "$checks/check.py"
php "$checks/order-probe.php"
APP_CLASSES=../amara-360-1219-lead/app/build/tmp/kotlin-classes/debug bash "$checks/run.sh"
```

- [scan.txt](scan.txt) records paths grouped by area, the combined digest of tracked names and contents, textual symbol counts and an adjacent server comparison. Adding new tracked documents changes this fingerprint. A single symbol occurrence is a clue to inspect its definition. It cannot rule out indirect integrations. SQLite checks execute the extracted dashboard queries and refund update on in-memory tables. They bypass Android runtime and represent the SQL layer only.
- [orders.txt](orders.txt) comes from the adjacent Cards SokoReadRepository class via its Laravel autoloader, using an in-memory SQLite fixture with two shops for one seller. That fixture explores a possible upstream relationship. Production cardinality remains unverified. No live orders were read.
- [promote.txt](promote.txt) uses compiled debug classes in the existing source/build-554 checkout at b073870 with matching application sources. Java 17, Android SDK 36 and cached Kotlin 2.1.0 and org.json 20180813 jars are required. The JVM calls the actual campaign schedule, admission policy, creative builder and progress calculator. The inquiry probe uses an empty test store per message and trusted synthetic customer inputs. It does not test the Android notification pipeline, suppression decisions or external delivery. The cancellation fixture supplies a prior claim and held rows as inputs.

## Tests run on 27 December

| Suite | Outcome | Boundaries |
| --- | --- | --- |
| Flutter business, commercial, learning, market, group schedule and Promote tests | 77 passed in 14 files, including 32 Promote cases | Tested a source-matched copy with existing Flutter dependencies |
| Promote PHP tests | 12 passed, 155 assertions | Matched backend copy, temporary media and the host Laravel test environment |
| Cards AmaraOrderEvidenceTest | 2 passed, 15 assertions | Adjacent repository, in-memory test connections and synthetic identity |

The following commands show the equivalent test selection on a prepared checkout. Run only with testing configuration. These are separate from the probes.

```bash
repo="$PWD"
(cd flutter_ui && flutter test --no-pub test/{business_*,commercial_*,learning_*,market_*,promote_*,group_status_schedule*}.dart)
(
  cd ..
  export APP_ENV=testing DB_CONNECTION=sqlite DB_DATABASE=:memory: CACHE_STORE=array SESSION_DRIVER=array QUEUE_CONNECTION=sync LOG_CHANNEL=null
  php vendor/bin/phpunit --do-not-cache-result "$repo/backend/promote/tests"
  php vendor/bin/phpunit --do-not-cache-result tests/Feature/AmaraOrderEvidenceTest.php
)
```

No release, physical handset check, live customer data, delivery replay or new campaign was part of these runs.

## Development checks after the baseline

Keep the original output files for comparison. The updated Java probe calculates omissions from the scheduled slots and reads the invitation directly from each generated caption. Android and Flutter tests cover the review screen and activation checks separately.

```bash
./gradlew :app:testDebugUnitTest --offline --no-daemon -Pkotlin.compiler.execution.strategy=in-process \
  --tests 'co.sanaa.agent.core.promote.*' --tests 'co.sanaa.agent.core.work.Promote*' \
  --tests 'co.sanaa.agent.modules.AttentionAdCopyTest' --tests 'co.sanaa.agent.modules.GroupPromotionContentTest' \
  --tests 'co.sanaa.agent.actions.BuyerStoryTest' --tests 'co.sanaa.agent.core.FlutterBridgeParityTest'
checks=2026-12-27-amara-client-growth-and-promote/offline-checks
APP_CLASSES="$PWD/app/build/tmp/kotlin-classes/debug" bash "$checks/run.sh"
(cd flutter_ui && flutter test --no-pub test/promote_boost_test.dart)
```

The [allocation warning](allocation.png) and [confirmation dialog](confirmation.png) were captured using the widget test’s optional `AMARA_BOOST_PREVIEW_DIR` setting. Both use a fictional shop.

[Results after destination review and caption rotation](promote-after-review.txt) use the recompiled changes and local debug baseline described in the [implementation log](../IMPLEMENTATION-LOG.md). The Gradle command above is the standard way to repeat the focused tests on a prepared checkout. The probe’s blocker field describes posting feasibility. An omitted destination appears in the review even when the schedule is feasible.
