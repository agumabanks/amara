# BP-27a — Live known-channel application inventory

Owner engineering. Baseline800e356. Status IN_PROGRESS.
Follow mission AGENTS.md for application changes.

Read-only current PackageManager snapshot of known supported app candidates:
WhatsApp, TikTok, Instagram, YouTube, LinkedIn and X. Explicit package visibility
entries for candidate apps; no QUERY_ALL_PACKAGES, launches, logins or account
assumptions. Report INSTALLED, DISABLED, NOT_AVAILABLE or UNKNOWN separately.
Refresh each call (no stale device-map cache). Presence is not ownership,
permission or certified automation; every row remains unbound with no publishing
authority. LinkedIn paid and organic are separately named unavailable capabilities.

Expose inventory via IO bridge; show it in business setup with observation time
and plain warning that accounts still need verification. No app list upload or
Groq transmission. Test package presence/disable/missing/error and no authority
inference. Native/UI tests; device visibility requires installed artifact check.

Official design sources checked27Oct2026:
https://developer.android.com/training/package-visibility/declaring
https://www.linkedin.com/help/linkedin/answer/a423655
LinkedIn Page/ad-account permissions and format/objective requirements are
separate; installing LinkedIn cannot certify paid campaign management. No API,
spend, targeting, appeal or real publication implemented by this slice.
