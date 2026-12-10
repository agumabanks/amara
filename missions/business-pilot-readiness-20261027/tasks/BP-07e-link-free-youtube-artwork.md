# BP-07e YouTube artwork without generated links

Owner engineering; parent07 stays IN_PROGRESS. Policy hold remains closed.
Add optional YouTube-only creative flag omitted from ordinary creative JSON.
Only current portrait motion render is supported; old/square paths refuse flagged
specs instead of falling back to templates with URLs. Sanitize all displayed copy
(headline/brand/price/motion fields), replace generated domain footer with search
CTA. Preserve source catalogue/media URLs as asset locators, not rendered text.
TikTok defaults/serialization remain unchanged. YouTube creates a distinct bound
media cache key so an old linked render cannot be reused after source upgrade.

Pre-existing TikTok exports and source images can contain embedded URLs; no OCR
claim removes those pixels. Export reuse must remain blocked without explicit
independently reviewed media evidence (no such evidence path exists yet). This
slice does not unblock YouTube or certify all input photos link-free. Record this
as a media review blocker. Tests serialization default/flag roundtrip, displayed
copy sanitization, unsupported renderer refusal and YouTube branch integration.
No schema/migration, live action, new install or runner/grace semantics change.
