# BP-07g — validate the control actually clicked

Owner: engineering. State: implementation in progress; no test result yet. Base: `4da4931`.

## Problem

`AccessibilityActions.clickLabel`, `clickExactLabel` and `clickViewId` check the requested selector before resolving a clickable node. A harmless partial selector or opaque resource ID can resolve to “Take action,” “Got it” or a clickable ancestor containing such a control. Checking only the requested string does not enforce the user’s owner-only rule on the actual target.

## Proposed bounded increment

Before generic native label/resource-ID clicks in YouTube or Studio, inspect the actual selected node and clickable ancestor/subtree, with strict node/depth bounds. Refuse ambiguous, unreadable, package/window-mismatched or owner-only controls. Recheck policy state immediately before the callback that performs the click. Keep non-YouTube paths as they are. Never add a policy release or weaken UNKNOWN/DETECTED, power, grace or SideEffectRunner checks.

Use synthetic nodes and a counting action callback to prove zero actions for forbidden actual labels even with innocent selectors, forbidden child labels inside clickable containers, stale/missing state, and unreadable/oversized trees. Test allowed reviewed navigation and other apps separately. Wire the same guard into actual generic click callers; distinguish source-level wiring/unit evidence from real device observations.

## Unresolved scope

No claim about all specialised click paths, arbitrary languages, screenshot-only controls, perfect UI identity or a physical device trace. Inspect existing specialised package checks before claiming complete coverage. No install, live effect or owner-policy interaction. Future integration and release gates remain required; canonical build 314 stays frozen.

## Concrete contract

Add `actions/YouTubeControlClickGuard.kt` and tests. The native generic click helpers pass their actual clickable node and source package/window to the guard. For YouTube/Studio only: require a refreshed visible, enabled clickable target, matching package/window, labelled target or descendants, at most 64 nodes and depth 8, no owner-only labels, and a successful fresh policy/foreground-window check immediately before invoking the action. Refuse tree read/refresh/check failures without invoking the action. Do not catch an action exception as though it proved no dispatch. No persistent data or migrations. No new permission, UI, model, network or release mechanism.

Fixtures use real synthetic AccessibilityNodeInfo trees and a counting callback; cover innocent selectors resolving to forbidden labels, clickable ancestor children, empty labels, stale refresh, wrong package/window, cycles/oversize/depth, policy change at final check and normal reviewed controls. Source review must verify every generic ACTION_CLICK call in clickLabel/clickExactLabel/clickViewId delegates through the guard. Specialised package-bound methods remain separately audited, not certified by these tests.
