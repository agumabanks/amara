# Daily ad and Promote design refinement

Source baseline: canonical branch `codex/integrated-pilot-candidate-316`, commit `6f115bc`. This is a source refinement after installed build 467, not a new release. Build 467's installed source and APK identity remain those recorded in the groups acceptance mission and handoff.

## Audit and implementation

The audit used the actual Android daily-ad and OfferDesigner renderers. The retained baseline includes all 20 Promote designs in four canvas sizes, plus the daily square/portrait fixtures. The existing editor already supplies AI plans, manual framing/trim/order, collages, picture in picture, drafts and separate primary/portrait approvals; these features were preserved.

Confirmed issues included competing hook/product hierarchy on daily portrait stills, shallow Promote copy areas with independently measured elements, condensed display type, generic openings winning over product identity, and the Flutter instant draft overlooking amount-first prices while AI was pending. Portrait collages could also inherit an unnecessarily short hero window.

The implementation measures brand/logo, complete headline, price and CTA as one layout before drawing. It uses standard sans-serif headline type, reserves price and CTA space, groups the brand and logo for alignment, vertically centres price type in its pill and puts short supporting copy in available space. Commercial headline/brand/CTA overflow returns editing guidance instead of ellipsizing those fields. Supporting details may be omitted from artwork when the complete text does not fit; the supplied caption remains intact.

Daily portrait stills lead with the product name and use smaller supporting hook type. Both daily renderers normalize unqualified Uganda-shilling amounts. `100000/=` becomes `100,000/=`; foreign currencies, qualifiers, deposits, invalid grouping and overflow values retain their original terms. Supporting-copy deduplication recognizes equivalent unqualified price notation without removing qualified terms.

The instant Flutter draft and native planner recognize `100,000/=` and prefer a supplied product statement over stock headings such as “New stock.” Model-proposed copy remains extractive. The local collage idea and narrow portrait collage fallback use the existing larger hero family; server geometry and the upload contract are unchanged.

## Validation

The pre-change focused baseline passed 14 Android tests. The first changed-source run passed 23 of 24 tests and exposed a fractional right-aligned brand overflow. Rounding the text width alone did not resolve it: the second run passed 75 of 76 tests and retained the same containment failure because the adjacent logo width was fractional. The final calculation reserves integral widths for both parts before positioning. The containment assertion was retained. Both failed attempts are preserved at `/tmp/amara-design-20261210/first-native-attempt` and `second-native-attempt`.

The Promote widget suite passed **32 tests**, including the new pending-AI regression for product headline, amount-first price, complete original description and no campaign write. Flutter analysis reported no issues. Side-effect boundary and evidence-redaction checks passed, including the negative fixtures.

A later terminal-bound run was interrupted during compilation (exit 143 and Gradle client disconnection), with no test result. Its log is preserved at `/tmp/amara-design-20261210/interrupted-native-attempt`. The final run uses a detached, validation-only transient systemd job; no production service was restarted.

Final focused Debug native validation passed **76 tests**, with **zero failures, errors or skips**. This includes all Promote tests, daily renderers, selected motion/closing tests and pricing/copy regressions. The logo-and-brand matrix exercised **20 designs × 4 canvases × 3 alignments = 240 cases**, retaining strict containment and no ellipsis on the tested commercial blocks. All **80 modern template/canvas exports** decoded at their contract dimensions and remained distinct within each canvas. Twelve additional single-photo, collage and PiP examples were rendered.

Actual reviewed compositor examples measured **6.000 seconds** (photo), **12.000 seconds** (collage) and **6.000 seconds** (video), all H.264 **1080×1920** with audio tracks and successful full video decoding. First/middle/last frames were inspected. The encoded examples' saved native layers match the final test outputs byte for byte. Measured encoding times in this run were **8.386 s**, **34.075 s** and **13.924 s** respectively; these are encoding observations, not client creation-time measurements.

Private final evidence is at `/tmp/amara-design-20261210/native-final.log`, `native-summary.json`, `final-native-tests`, `export-validation.json`, `render-report.json` and `review-inputs.json`. The validation-only systemd job finished with exit 0 and is inactive. This increment did not run a complete APK release gate and produced no distributable APK.

## Scope and safeguards

No device settings, owner pauses, contacts, campaigns, publication requests, delivery receipts or production server services were changed by this task. The connected devices were listed through the existing ADB bridge; no ADB restart or interactive phone operation was performed. No publication was initiated by this task. TPS's recorded owner stop and all historical publication uncertainty remain authoritative.

Review media stays outside Git. Example prices, brand and contact are illustrative; review exports are not approved client offers. Native renderer tests and decoded exports do not establish physical-device acceptance, independent creation usability, publication reliability, reach or sales. A distributable APK still requires a new versionCode, committed source, the complete release gate and exact-artifact installation verification. The existing Shorts treatment is unchanged.

Visual review found that mixed-aspect collage photos retain visible gutters under the default Fit setting. This preserves their complete source frame; the existing Fill/framing controls can change that tradeoff. The examples demonstrate rendering and improved copy hierarchy, not blanket professional acceptance of every source/layout combination.
