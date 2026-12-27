# Revision 5 · FHIR screen comparison

**Historical comparison.** [Revision 6](visual-parity.md) supersedes the Rourke 2017 and BC-AR 2020 results on this page. The earlier figures remain here to preserve the original measurements.

**The opening views of ten rehabilitation forms match stock CARLOS exactly. Rourke 2017 and BC-AR 2020 still differ visibly.** Four opening views match OSCAR 19 exactly. Keep the existing implementations until each form passes the complete [acceptance plan](implementation.md).

## Which screen is which

All replacement captures used the CARLOS Java 25 build with the [required FHIR layout](standards.md) and the historical format-2 qualification policy (since retired in favour of format-1 `authoring/grants.json` and generation `policy.json`). Each of the 12 responses contained the modular form and its structured display payload. All 3,297 control keys matched the installed Questionnaire items. The delivered display matched the verified projection in every case after accounting for the English Internet Access page label. The two references used original JSPs in CARLOS d09ece3 and OSCAR Galaxy 19 build 5036.

[Measurements, capture hashes and package digests](evidence/fhir-r4-initial-screens.json) use a fresh synthetic clinical fixture, Chromium at 1280 × 960, 1× scale, en-CA, Toronto time and the initial viewport. Zero means every pixel matched. The comparison includes text, values, colors and controls with no masks. The counts do not measure clinical severity. No claim extends to off-screen content, other pages, print, other locales, the historical record view or the full entry workflow.

| FHIR-driven candidate | Pixels different from stock CARLOS | Pixels different from stock OSCAR 19 |
|---|---:|---:|
| 2-Minute Walk | 0 | 20,783 |
| BC-AR 2020 | 672,245 | 641,636 |
| Caregiver SF-36 | 0 | 64,654 |
| CES-D | 0 | 0 |
| Falls History | 0 | 0 |
| HOME FAST | 0 | 81,225 |
| Internet Access | 0 | 104 |
| Risk Assessment | 0 | 47,871 |
| Rourke 2017 | 243,430 | 964,144 |
| Satisfaction Scale | 0 | 0 |
| SF-36 | 0 | 9,083 |
| Treatment Preference | 0 | 0 |

All 12 final candidate opens succeeded with HTTP 200 and no browser errors, failed requests, blocked requests, warnings or dialogs. The original applications already differ. Preserve source-specific history when the clinical wording differs. The primary CARLOS Walk assessment and the OSCAR 5036 historical assessment have separate definitions. The table uses the new-record opening view.

## Findings and fixes

- **Rourke 2017** retains the four-page grid, but tab heights, field geometry, calendar controls, border widths, link styling and text area positions differ. The nutrition notes start higher, exposing the next section earlier. The stock OSCAR page requested missing autosave and JavaScript resources. The candidate loaded without those errors. This check does not prove a completed autosave or successful clinical measurement integration. Thirty-eight verified text areas now have advisory print counters. An obsolete reference with no corresponding field was excluded.
- **BC-AR 2020** still differs in toolbar order, spacing, field widths, navigation, control appearance and vertical alignment. The first comparison found lost emphasis for Allergies. Release 0.4.1 restores the bold white-on-red label, 86 small hints and 50 heading styles. It also removes a duplicated section 16 prefix. A fresh live comparison verified the corrected warning, heading and all six pages. All 1,144 bound controls were present. Playwright traversed 1,031 eligible inputs in reference order using actual Tab presses. The page 1 reference is CARLOS, and pages 2–6 use OSCAR 19. The OSCAR page 1 reference disables 11 additional inputs. Its six original pages reported a JavaScript syntax error and two reference pages requested missing images. The new pages completed the checks without these errors. The three BC form table row counts remained unchanged.
- **SF-36** repeats examples in questions 3a and 3b in the original implementation. The new data removes the duplicated text on page 2. A separate comparison against the prior modular renderer isolated those two edits at 1280 and 768 pixels. Page 1 remains identical to stock CARLOS at the tested width.
- **Grip Strength** remains outside the clinical catalogue. In the original package two calculated means could stay blank. A negative preflight against the earlier package now rejects its unsupported calculations. Calculation semantics and verified numeric results are still required before admission.
- **Deployment** initially failed closed on Rourke with HTTP 500 because the freshly restored stock databases lacked the native ledger and supplemental note migration. Applying V1.0.59.85 on both synthetic databases resolved the failure. Database readiness needs an independent check in addition to package preflight.

## What was tested

The Java 25 build passed 379 selected tests. The offline R4 schema check accepted all 63 Questionnaires and the draft CARLOS extension definition. The Java installer verified all 61 inventories, the policy accepted 17 routes for 12 candidates, and browser replay exercised all 63 layout projections. Seven synthetic Rourke round trips checked five editions, including both numeric and p-prefixed layouts for the original form and both 2017 note cases. The 226 acceptance scenarios in the [specification index](specifications.md) are review requirements. Only explicitly reported tests have been executed.

The remaining 49 workflows require integration. Validate every current and source-specific variant through real save, reopen, cancel, navigation, keyboard, locale, print, audit, historical import and rollback checks before switching routes. Preserve affected instruments' licences. No production database was migrated and no original implementation was removed.

## Reproduce the pixel check

Capture the same fixture in isolated systems using identical browser, fonts, viewport, time zone, locale and state. Put each pair in separate directories as `<package-id>.png`. Run the following from CARLOS with Python and Pillow using the [qualification stage](implementation.md#reproduce-the-qualification-stage).

```sh
python3 scripts/native-form-pixel-check.py "$STOCK" "$CANDIDATE" --grants "$stage/general/grants-for-review.json" --grants "$stage/rourke/grants-for-review.json"
# or against an installed generation directory containing policy.json:
python3 scripts/native-form-pixel-check.py "$STOCK" "$CANDIDATE" --generation "$GENERATION_DIR"
```

The checker returns 0 for an exact match, 1 for visual differences and 2 for invalid or incomplete input. Run each source separately. Review every difference, including clinically approved corrections. Preserve the original baseline.
