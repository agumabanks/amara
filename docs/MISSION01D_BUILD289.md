# Mission 01-D — build289, no installation approval

Branch from amara-288-promoted. Four changes only: reporting control; transaction target identity exemption and scrub summary; isolated DUMP-protected read-only report; reporting lock-cycle diagnostics. No platform publishing/status APIs.

publication_reporting_enabled defaults to enabled when absent, retaining OPPO build288 reporting. The owner switch commits an explicit preference; disabled reporting preserves evidence/cutover/alert keys and holds reporting messages. A mixed already-queued digest is held whole. Unrelated messages continue. This does not stop the rest of Amara. No live data repair is included.

Known damage: transaction key SHA256 695d0f58245509053316cb43e0a6db150c70e82951ae78644428c761e4a4af50 has a redacted target. Do not reconstruct or rewrite it during update. Ledger target now follows existing identity-column rules: numeric identity survives; credential-shaped material may still be redacted. All other applicable scrubbing continues.

READ_PUBLICATION_REPORT is an ordered DUMP-protected broadcast to receivers.PublicationReportReceiver in :publication_report_read. It does not initialize AgentRuntime or main-process initialization providers. It opens existing non-WAL stores read-only, with no corruption-repair handler; unavailable/error returns available=false, never zero counts. Lock telemetry goes to OS logcat only, not an application journal. Pending lock observations are in-memory and cannot prove recovery after process death.

Before any installation/update, enumerate every first-run data effect, including pre-existing startup orphan/task recovery, scrubbing, conditional migrations, queue maintenance, worker scheduling, reporting refresh/alerts, pruning and background automation. Obtain explicit written approval of those effects. Deploy alone is insufficient. Build289 is not approved for installation or a promoted tag.
