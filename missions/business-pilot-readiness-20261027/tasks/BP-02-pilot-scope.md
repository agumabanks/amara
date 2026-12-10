# Task specification — BP-02 Pilot scope and expectations

Task ID/title: BP-02 — Pilot scope and expectations
Accountable owner: UNASSIGNED — requires the real business owner and phone custodian
Source baseline: canonical `d04b7446cae94f5ee1fe4bf4a74eb1534a8db261`; Sanaa-Agent mission docs
Status: IN_PROGRESS → BLOCKED on owner identity, scope and signature
Reviewer: Business owner, phone custodian, independent reviewer

## Behavior and scope

User/business scenario and problem:
The team has discussed services with a prospective business (Mansa) but has not reconciled the already shared proposal into a signed pilot scope. Without that, any demo or live channel action would imply permissions, response targets and capabilities that have not been agreed.

Exact supported scope:
Produce a capability availability sheet and a draft pilot manifest that enumerate every promised service, its actual evidence level, the exact account/language/device/business scope, response windows, approvers, exclusions, fee and human responsibilities. The sheet must default to "unavailable" for anything not certified.

Unsupported scope and owner-visible explanation:
- No signature can be manufactured by engineering. `signed_by`/`signed_at` remain null until the owner signs.
- No live WhatsApp/Instagram/LinkedIn/French/concierge/booking capability is enabled by this task.
- The manifest is a draft; it is not a contract and not proof of delivery.
- Business name, legal identity, fee, account references and consent references are unknown and must not be invented.

Concrete positive examples and expected outputs:
1. `evidence/bp02/capability-availability.md` lists each capability with implementation/test/device/pilot state and a plain-language reason when unavailable.
2. `evidence/bp02/pilot-manifest.draft.json` validates against `templates/pilot-manifest.example.json` shape with `state: "DRAFT"`, `approved_scope: []`, all gates `NOT_VERIFIED`.
3. A reviewer can see in one place that only one complete workflow (WhatsApp inquiry → human handoff) is the intended first lane, and that it is not yet certified.

Concrete refusal/failure examples and expected behavior:
- If a capability lacks device or pilot evidence, the sheet must say `UNAVAILABLE`, not "included".
- If the owner asks for all channels at once, the sheet must explain staged enablement and refuse to mark uncertified lanes as enabled.
- If account identity or consent is missing, the manifest must remain unapproved and no live action may start.

Dependencies and assumptions requiring evidence:
- BP-01 provenance review and owner confirmation of the canonical base.
- Owner identity, business legal/public identity, consent reference, recipients, accounts, languages, devices, response windows, fee and human escalation.
- The shared Mansa proposal must be attached by reference, not paraphrased away.

## Contract and design

Inputs, authoritative facts and validity:
Owner-provided business facts, signed pilot manifest, current capability evidence, installed build identity. All facts carry an owner reference and revision; unprovided values stay null.

Business/account/recipient identity and allowed destinations:
`business_id`, `account_refs`, `device_refs`, `owner_ref`, `phone_custodian_ref`, `approver_refs` and `handoff_routes` must be explicit. No default account, recipient or owner is assumed from the phone holder.

Permissions, consent, exact approval and grace behavior:
Default mode `APPROVAL_REQUIRED`. Pilot approval never enables grace-period autonomy. Consent is referenced by a private consent record; this task does not collect it.

State machine/checkpoints, side effects and completion proof:
DRAFT → OWNER_REVIEW → SIGNED → ACTIVE → CLOSED. This task reaches DRAFT and stops. Completion proof is the sheet, draft manifest and owner sign-off block; no side effects.

Cancellation/opt-out/owner takeover/pause:
Draft can be withdrawn at any time. Owner pause remains authoritative after signature.

Idempotency, uncertain outcomes and recovery boundaries:
Manifest revisions are append-only; a new revision supersedes the prior. No silent edits to signed scope.

Data schema, migration, retention, export and deletion:
JSON + Markdown evidence only. No customer data. Signed manifest is retained for the pilot and review window defined in DATA_AND_EVIDENCE.md.

Components/files and existing consumers affected:
Mission evidence and docs only. No application source change.

UI language, accessibility and performance budgets:
Plain-language capability sheet suitable for a nontechnical owner; no UI implementation in this task.

Threat/abuse cases and hard enforcement outside prompts:
- No implied permission from a business category.
- No spend approval inferred from organic publishing.
- No synthetic example records may enter pilot aggregates.
- Signed scope is enforced later in code at admission and final action boundaries, not by this document.

## Learning and measurements

Eligible opportunity and matured outcome definition:
Not applicable. The pilot's eligibility rule version and metric definition version must be fixed at signature.

Events/IDs, quality labels and evidence lineage:
`pilot_id`, `business_id`, `business_profile_revision`, `eligibility_rule_version`, `metrics_definition_version`, `quality_rubric_version`.

Relevant lesson/fact versions; adaptation authority; holdout strategy:
No learning candidate during setup.

Metrics and predeclared thresholds; unavailable evidence:
All thresholds copied from METRICS.md with scope-specific targets to be agreed. Unavailable values remain null, never approximated.

## Acceptance and release

Behavioral unit/integration cases with exact expected results:
1. Capability sheet contains no capability marked enabled without a linked evidence level.
2. Draft manifest has `approved_scope: []`, all gates `NOT_VERIFIED`, null signature.
3. Unsupported channels are visibly excluded and explained.
4. Schema check accepts the draft and rejects a draft with a null business_id marked ACTIVE or a gate set to PASS without evidence.

Negative/regression cases and existing routes protected:
No application route is enabled or changed. Existing grace, approval and SideEffectRunner semantics untouched.

Controlled device cases and independent outcome evidence:
None until owner signs and G0 is complete.

Pilot cohort, sample/window, quality reviewer and owner acceptance:
To be agreed. Minimum sample rules from METRICS.md apply per claimed capability.

Source manifest, build/signer/APK/device identities:
Reference BP-01 manifest; no pilot build is authorized by this task.

Rollback/canary plan and preservation of receipts/settings/holds:
Pilot can be closed by owner pause and scope withdrawal; data/receipt preservation follows DATA_AND_EVIDENCE.md.

Remaining blockers, responsible person and next action:
- BLOCKED: owner identity, business details, consent reference, accounts, recipients, languages, devices, fee and human responsibilities.
- BLOCKED: written owner signature.
- Next: schedule an owner scope-review meeting using the capability sheet; record the signed manifest revision before any G1 work is treated as pilot scope.
