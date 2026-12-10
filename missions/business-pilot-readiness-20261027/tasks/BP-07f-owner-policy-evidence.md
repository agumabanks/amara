# BP-07f authenticated local policy evidence viewer

Owner engineering. Dependency native owner challenge and policy latch. This slice
adds local evidence viewing only, no release API or notice interaction. Unknown,
warning, missing text, failed capture and corrupt/key-unavailable states remain
visible as uncertain. It must never mark the warning resolved or replay a queue.

Native read-only screen behind exact device-credential callback. Do not return raw
notice text/image bytes to Flutter, model or generic action tool. An unexported
native screen must require a one-use process-local presentation ticket, expire it,
refuse recreation without fresh authorization and use FLAG_SECURE. Shield native
screen accessibility/snapshot and automation mutations throughout presentation,
not only while the Android credential prompt is open. Activity close/process
loss cancels presentation access. No protected credentials are read or typed.

Decrypt exact captured text only locally. Private screenshot canonical path must
stay in files/evidence/screenshots; refuse symlinks/outside paths, decode with
bounded dimensions/bytes and show capture failure separately. No screenshot/path
from caller input; only durable policy-store reference. Compare evidence hash/time
selected for owner prompt to current stored notice on opening; changed evidence
requires reauthorization. Notify with explicit local review action where supported;
notification permission/delivery remain device gates. Remote owner delivery needs
separate consent, recipient verification and evidence, not a path in a message.

Tests: missing/expired/replayed/wrong evidence ticket, changed evidence, corrupt key,
unsafe screenshot path, screen privacy protected for entire lifecycle, no release/
queue mutation/appeal/training/dismiss and secure screen marker. Device secure
prompt/accessibility/screenshot tests required before claiming owner-only privacy.
Existing SideEffectRunner/grace unaffected; all actions remain held on this account.
