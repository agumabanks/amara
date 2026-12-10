# Implementation prompt

You are responsible for making the YouTube Shorts module in `/var/www/cards.sanaa.ug/Sanaa-Agent` production-ready on the connected OPPO CPH1933.

Read these first:

- `mission/youtube-production-readiness-20260928/MISSION.md`
- `mission/youtube-shorts-repair-20260928/STATUS.md`
- `/root/.codex/skills/amara-apk-device-recovery/SKILL.md`

Work autonomously through gates G1–G7. Do not stop after proposing a plan or after one successful upload. Implement, test, deploy and collect reviewable evidence for every gate that can be completed now. Create bounded observation tooling for the time-based gates and leave it running when appropriate.

Preserve these safety rules:

- Never uninstall Amara or force-stop it.
- Use `adb install -r` for device updates.
- Never change Accessibility or overlay settings directly; use owner-visible Android Settings when recovery is required.
- Never automatically replay `VERIFIED` or `UNCERTAIN` YouTube effects.
- Never publish merely as a deployment test. A live publication is allowed only through the existing owner-authorized recurring Shorts workflow and its cadence/cap controls.
- Never replace exact source media with an arbitrary gallery file.
- Never weaken channel, shop, soundtrack, audience, visibility, digest or publication-verification guards to make a test pass.
- Preserve unrelated working-tree changes. Build from a clean, reviewed integration boundary rather than overwriting unfinished work.

Start by auditing the installed version, live service readiness, current queue, receipts and channel count. Then finish automatic channel selection, reconcile the uncertain upload read-only, classify held rows, add production diagnostics, make the root build reproducible, run the complete test/build suite, deploy with continuity signing to the OPPO, certify services, and execute the scenario matrix.

For each gate, record:

- exact source revision and changed files;
- command/test result and artifact path;
- APK/AAB version, SHA-256 and signing certificate;
- live device evidence and remaining risk.

Do not mark the mission complete until every pass condition in `MISSION.md` is satisfied. If a gate requires a release key, elapsed soak time or owner-visible Android authorization that is unavailable, complete all preceding implementation and evidence first, mark that gate explicitly blocked, and state the single concrete external action required.
