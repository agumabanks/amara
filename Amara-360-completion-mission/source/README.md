# Amara mission source

GitHub main and the installed development app have separate histories. At the handoff, the app at the root of GitHub main declared build 250. Applying the development changes there directly would mix incompatible versions. These files preserve the canonical changes in the mission directory without overwriting that checkout.

| Build | Canonical commit | Git tree |
| --- | --- | --- |
| 544 | 5633292a00a0900fd50bd5af0cb960302ebb47f2 | 3b8cc92edf1994bd0dbb1dd3d74079e46fdc7a30 |
| 547 | b7b17330ad8b5555a68759317243d5f552b95734 | 1f325c59b22ad0be1e8b927d8e50b794b08d8f00 |
| 548 | bcfa8fd62169407a002d4998069fdfa0bdfa48cc | 3d6b938c037a627870fc7f325693405556528411 |
| 549 | 9990b752a85f86918fcefdc89c497446715debcb | 677f3b586b2aabbc9a93732be51a9c66762cc9cb |
| 550 | 670d16bc643bdad866c706aba8bc378d246166d9 | 5c022834c9bb7b70ad85c78e6b55f3dec5c33c73 |

The incremental Git bundle contains all 41 commits after the build 544 baseline, including merge history. It requires the canonical build 544 objects. The four patches show the full changes by release for code review. Each patch was applied in a temporary Git index and reproduced the corresponding tree above. A recovery test fetched the bundle into a bare repository seeded with 544 and verified the resulting commit and connectivity.

From a repository with canonical build 544, set MISSION to the absolute path of this source directory. The following commands inspect the history without installing an APK or changing the working tree.

```bash
git bundle verify "$MISSION/mission.bundle"
git fetch "$MISSION/mission.bundle" HEAD
git log --oneline 5633292a00a0900fd50bd5af0cb960302ebb47f2..FETCH_HEAD
git rev-parse FETCH_HEAD 'FETCH_HEAD^{tree}'
```

The canonical checkout remains at `/var/www/cards.sanaa.ug/amara-360-1219-lead`. Validation and device results are recorded separately. No private device observations or installation credentials are part of this source handoff.
