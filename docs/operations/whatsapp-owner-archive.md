# Owner-requested WhatsApp archival

Use only after explicit owner authorization to retire unfinished WhatsApp history. This is an administrative disposition, not delivery verification or a repair claim.

The DUMP-protected `co.sanaa.agent.action.OWNER_ARCHIVE_WHATSAPP` receiver accepts `acknowledge_unknown=true` and an explicit `cutoff_at` epoch in milliseconds at least 24 hours old. It schedules a durable, uniquely named worker. There is no automatic/nightly entry point to this action. The worker defers while a delivery is claimed, acting or being verified, or while owner power is off.

Before changes, the app writes and syncs the current blocker/effect snapshot in its private `files/owner-maintenance-archives` directory. Existing transaction, receipt, queue and intake rows remain on-device. Keep external device recovery evidence separately; this snapshot is not a full application backup.

Scope:
- Retire eligible old WhatsApp uncertain attempts through the existing owner archive. Original unknown outcomes remain unchanged; original keys and identical content remain blocked.
- Close old WhatsApp review/pending work and admission overflow. Retain fresh work, running work and future scheduled slots.
- Retire old unresolved customer recovery cases and follow-through records; retain their original message clocks and payloads. Only a genuinely newer inbound can reopen coverage.
- Archive old intake attention records without deleting event identities. Archived notifications cannot be proposed again.
- Archive eligible old WhatsApp task notices. Current device/security/permission/policy warnings remain visible.
- Resume only existing authorized, uniquely identified group uncertainty holds using existing signed-shop restart rules and listing/caption exclusions.

Other modules, their cooldowns, global orphan recovery and media cleanup are excluded. Contact consent, group grants, WhatsApp chats and verified delivery history are retained. Any later new uncertainty is a new blocker and must be investigated, not cleared to make a dashboard green.

Observe `owner_backlog_cleanup` in the evaluation export for counts and `whatsapp_only=true`; a broadcast acknowledgement alone does not prove cleanup completed. Confirm the live queue and group diagnostics afterward. Publication testing must use the normal governed flow and preserve recipient verification.
