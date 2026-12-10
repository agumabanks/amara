# Amara creative refinement · build 191

Owner request: preserve the improved finish, restore strong September sales communication, remove generic image labelling, use `soko24.co → Shop Name`, and improve photo fit and brand variety.

## Evidence

Recovered 11 retained static creatives dated 25–29 September from the Oppo. File dates alone do not prove posting. Four retained videos match successful TikTok action records on 29 September by media identity: lightbox graphics, signature stamp, business cards and bamboo clock. Their timestamps (Africa/Kampala) and SHA-256 are in `evidence/posted-sep29.json`; full videos and frames at 0, 1, 3, 6, 9 and 11 seconds are retained alongside it. No fresh live TikTok verification or performance attribution is claimed.

The earlier pieces use substantial headline weight, strong ink/cream/green colours, prominent imagery and a visible price/contact. Build 190 introduced excessive explanatory copy and a large generic image panel. Some old evidence is itself flawed: the business-card video shows unrelated landscape imagery. Restore the visual hierarchy, not that mismatch.

## Implementation

- New shared square/portrait renderer: concise brand line, bold complete offering headline, prominent aspect-preserving photo, price, optional catalogue WhatsApp number, and one `soko24.co → <shop name>` destination panel.
- Removed generic service/product category text, “Service catalogue image”, filler supporting sentences and “Find this shop”.
- Warm white, deep ink and mint treatments, with existing template selection driving background shapes.
- White backing now fits the image dimensions; photo maintains its aspect ratio rather than sitting small in an oversized box. Existing conservative photo-bound detection remains in place.
- Vertical video retains the image and purchase details through the opening, middle and closing frames; restrained movement preserves readability.
- Creative cache identity advanced to `amara-creative-v11`, new motion to `amara-motion-v10`. Historical motion v9 has its own preserved renderer so retained briefs retain their meaning.
- Existing selection logic, publication receipts and owner permissions are not rewritten by this change.

## Review

Open `comparison.html`. Stamp layout fixtures demonstrate the renderer, not a fresh catalogue-price verification. Historical versus new offers differ; this comparison assesses hierarchy and composition, not conversion effectiveness. Conversion improvements require subsequent enquiry and sales data.

Validation and device installation results are recorded separately when complete. No external publication is used as a test.

Build gate: 1,796 Android tests and 59 Flutter tests passed; release Kotlin compilation passed. Existing deprecated Android/Gradle API, always-true condition and Flutter root-user warnings remain. The frozen source/APK identity is in `validation191.json`.
