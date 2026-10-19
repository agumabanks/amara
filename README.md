# Amara canonical source

This checkout at /var/www/cards.sanaa.ug/amara-canonical is the future source authority. See AGENTS.md, docs/SOURCE_POLICY.md and docs/source-origins.json. Old mission trees and the older dirty Sanaa-Agent repository are preserved, not release build inputs.

This consolidated baseline includes work newer than installed287 and is not an installed287 reproduction. Its inherited Gradle version label remains287 for baseline analysis only; any next distributable APK must receive a new versionCode. No APK installation or Phase4 implementation is authorized by consolidation.

Run scripts/release/validate.sh on the VPS from a clean committed checkout. It executes the default Flutter suite, Android Debug/Release, boundary/redaction and native tests, and records source/APK/DEX/certificate evidence externally. Android has four documented known test failures; any unexplained change blocks validation. Flutter must pass.

No private device snapshots, chats, contact exports or signing keys belong in Git. Development and tests must preserve owner stop, no-replay and evidence-first behavior. All future branches must merge here before builds are promoted. Historical upstream README/release instructions are preserved in docs/ but this policy takes precedence.
