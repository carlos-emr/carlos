# Rourke 2017 and BC-AR 2020 screen comparison

**Rourke matched original CARLOS on all four guides and All. BC-AR matched CARLOS on all six pages after the five documented corrections.** All 22 reference PNGs, covering the opening view and full page for each screen, matched the new renderer byte for byte. Two independent live runs reproduced the 22 candidate PNGs. Original BC-AR differs on every page.

These results supersede the two entries in the [initial screen comparison](visual-review.md). The [measurements](evidence/clinical-screen-comparison.json) include unmodified and corrected comparisons, dimensions, PNG hashes, build and package digests, field counts and keyboard results. The source data remain in the [licensed Rourke package](https://github.com/carlos-emr/carlos-forms-rourke/tree/8033b2fd262c175c84fbee63d7c1eac3566d538a/rourke-2017) and [BC-AR package](https://github.com/carlos-emr/carlos-forms/tree/8aa3e86441ac36ad092325f8855516592c32b46f/bc-ar-2020).

## What changed on screen

The pixel counts below compare the unscaled 1280 × 960 opening view with each original. A pixel counts when any colour channel differs. There is no tolerance, crop or mask in the CARLOS comparison. The last column counts differences across the full page against the original Rourke or corrected BC-AR reference.

| View | Full size in pixels | Fields | Original CARLOS | OSCAR 19 | Full page vs target |
|---|---:|---:|---:|---:|---:|
| Rourke I | 1280 × 3044 | 352 | 0 | 1,003,069 | 0 |
| Rourke II | 1280 × 3052 | 356 | 0 | 1,149,636 | 0 |
| Rourke III | 1280 × 3052 | 358 | 0 | 1,037,696 | 0 |
| Rourke IV | 1280 × 3052 | 439 | 0 | 1,048,742 | 0 |
| Rourke All | 4097 × 3076 | 1,505 combined | 0 | 1,006,010 | 0 |
| BC-AR Part 1 | 1280 × 1970 | 349 | 4 | 348,397 | 0 |
| Part 2, page 1 | 1280 × 1547 | 306 | 550,150 | 72,292 | 0 |
| Part 2, page 2 | 1280 × 1412 | 369 | 534,220 | 267,620 | 0 |
| Reference page 1 | 1280 × 1715 | 52 | 774,242 | 724,291 | 0 |
| Reference page 2 | 1280 × 1715 | 52 | 540,081 | 744,730 | 0 |
| Attachments | 1280 × 1329 | 16 | 330,223 | 51,340 | 0 |

### Why the original BC-AR screens differ

1. Part 1 showed four unrecorded initial measurements as zero. Empty blood pressure, heart rate, height and weight stay blank. The original and candidate full-page captures differ by 177 pixels. The four opening-view pixels on Exit were also observed between baseline renders with unchanged control positions.
2. Part 2, page 1 showed the literal string “null” for an absent referral hospital. The empty field stays blank. These blank-state corrections apply to the new-chart fixture. Stored zeroes and free text retain their original bindings.
3. A stray script fragment appeared above pages 2–6, shifting the rest of each page. It is absent in the renderer.
4. The perinatal heading printed section number 16 twice. The translated heading already contains its number. The original CARLOS JSP now uses that heading once.
5. A corrupt reference graphic hid clinical information on page 4. The package and CARLOS now use the [original PNG from CARLOS history](https://github.com/carlos-emr/carlos/blob/9e3a41e87dd/src/main/webapp/form/graphics/BCAR2020_ref_pg1_top.png). Its SHA-256 is `0bbe3eb17a2c216d5f9929b76382265b4ffd393c15656eeba131efe9040de496`. The checklist follows the restored graphic.

A separate baseline applied only these corrections to the original view. For the two blank-state cases the replay was checked against its source before changing the displayed values. No candidate HTML replaced the reference. Original pages 2–6 have different full-page heights, so the report records their dimensions without inventing pixel counts. The additional BC-AR checks at 1024, 1280 and 1440 pixels wide used the packaged layout and production components with a synthetic model and corrected DOM replay. All 36 comparisons passed.

## What was exercised

- Live CARLOS ran the packaged Java 25 application against isolated Ontario and BC synthetic restores. The baseline was [CARLOS d09ece3](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c). Chromium 154 used en-CA, Toronto time and a device scale factor of one. Each response rendered the same geometry as its decoded Questionnaire. Every view opened with HTTP 200 and no browser errors, warnings, failed requests, blocked requests or dialogs.
- The OSCAR 19.5036 Ontario application returned all seven routes. The single Rourke form scrolls horizontally. Each guide was captured from its own column and the full sheet was captured separately. BC-AR was exercised through all six routes. The new controls matched OSCAR by legacy name, type, multiplicity and order for all 2,649 fields. The combined Rourke view adds no bindings. Row counts in 15 monitored OSCAR tables remained unchanged.
- OSCAR's Rourke autosave script and JavaScript servlet returned 404s. Its BC-AR pages had a JavaScript syntax error and missing reference images. The OSCAR comparison establishes field correspondence and documents the different appearance. It cannot establish that the affected legacy actions succeeded.
- A keyboard run checked 1,031 eligible BC-AR fields across all six pages, against CARLOS on page 1 and OSCAR on pages 2–6. The real Rourke calendar rejected 29 February 2023, applied 29 February 2024, and preserved it on cancel without posting a change. Synthetic browser tests exercised bulk edits, import success and failure with simulated service responses, date controls, responsive layouts, toolbars, navigation, suggestions and mirrored fields.
- The targeted Java 25 suite passed 425 tests including save transactions, permissions, historical handling, parsing and layout validation. The seven synthetic Rourke round trips passed. Browser checks covered 37 staged screens and all 63 package layouts. Schema and projection checks covered 15,543 answer bindings across the catalogue.

## Standards and release limits

Both Questionnaires passed the HL7 Java validator against R4 4.0.1 and SDC 4.0.0 Advanced Rendering. The layout StructureDefinition passed the R4 check. The [validation record](evidence/hl7-validation.json) and [rerun instructions](fhir/validation.md) document the two warnings on each Questionnaire per profile, optional narrative and offline language validation. MIME and local answer codes were not externally verified. The [CARLOS extension](standards.md) specifies the visual layout. HL7 defines the mechanism for identifying that extension as critical.

See the [separate populated history and update trial](import-validation.md) for the original OSCAR records. These visual tests cover new synthetic charts at the documented settings. They do not establish cross-browser equivalence, every populated historical state, clinical correctness, independent terminology conformance or end-to-end equivalence of printing and writes. Further acceptance follows the [implementation plan](implementation.md). No production deployment, legacy retirement, change to clinical storage, eForm migration or activation step is part of this release.

## Repeat the comparisons

Install Rourke 2017 version 2.2.2 and BC-AR 2020 version 0.5.1 using format-1 `authoring/grants.json` into a generation `policy.json`, preserving older manifest directories. Use synthetic charts with matching values and date context. Compare identical routes, visible tabs, fonts, browser build and locale after fonts and images have loaded. Record errors and verify the projected geometry before taking screenshots. Keep independently captured originals and corrected references separate.

Place 22 independently captured PNGs per directory using the same filenames on both sides. Include full and viewport images for each guide, All and all six BC-AR pages. The comparison script rejects differing dimensions and exits nonzero on any pixel difference.

```sh
python3 scripts/native-form-pixel-check.py "$REFERENCE" "$CANDIDATE"
node scripts/native-form-screen-checks.cjs "$STAGE"/*
node scripts/native-form-packages-playwright-checks.cjs "$FORMS" "$ROURKE"
node scripts/structured-forms-playwright-checks.js
bash scripts/native-rourke-roundtrip.sh "$ROURKE"
```
