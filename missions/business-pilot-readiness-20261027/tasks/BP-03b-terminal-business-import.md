# BP-03b — Explicit owner import of signed Terminal business identity

Owner engineering. Design baselinebb80f7a + pending BP-07b. IN_PROGRESS.
User chose the business logged into OPPO for the first pilot. Shell cannot read
its usable signed identity; app-context verification must be the authority.

Owner-only setup action reads TerminalShopIdentity.read on IO, verifies its
signature/audience/expiry using existing verifier (no acknowledgeScope or refresh that could change queues), then proposes a local draft
with name/scope provenance. Saving/importing does not change selected operational
business, settings, accounts, consent or channel enablement. Never synthesize a
Terminal identity from a manually typed draft.

Keep exact source binding in a native-only import method; normal save cannot
create/change signed binding. Re-import same business returns existing profile
without overwriting owner edits. Signature loss/foreign source/expired identity
fails with retained drafts and a clear error. Timezone/category/currency remain
owner-reviewed draft fields, not inferred signed facts. Test source authority,
idempotence and edits/isolation. No account activation or model transmission.
