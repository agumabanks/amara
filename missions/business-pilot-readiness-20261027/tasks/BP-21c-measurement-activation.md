# BP-21c — Default-off scoped measurement activation

Owner: engineering. Baseline 5be872c. Status TESTED (unit); integrated Android2475 / Flutter87 passed at411f19e.
Follow mission AGENTS.md for application changes.

Scope: gate only new BP-21 automatic opportunity/event collection, not legacy
sales events or business delivery. Inputs: local pilot configuration with exact
scope, consent revision and expiry. Default/missing/expired/other-scope values
refuse collection. No production setter or owner UI is added; activation remains
unavailable until signed setup is wired in BP-02/03/22. Model/customer text never
writes this configuration. Recheck at disposition so a previously opened token
cannot write after revocation or expiry. Coverage must behave unchanged while
disabled. Existing records/reporting remain readable; no replay/backfill.

Storage: separate private SharedPreferences, no new customer data, migration or
retention change. Revocation is enabled=false; retained receipts remain.
Tests: absent consent, blank revision, expiry, wrong scope, explicit activation,
revocation between open/disposition, coverage state unchanged. Existing ledger,
coverage and intake regressions remain green. Device/pilot verification absent.
Rollback: revert code; do not delete rows. No release/install/public action.
