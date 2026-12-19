# Native forms on release/2026.08

**Draft for review.** The [test catalogue](qualification-catalog.json) covers 33 workflows and 38 routes. Twenty-one of these workflows are from the 49 in this round. The other 28 lack one or more necessary capabilities. No original workflow has been retired. The qualification catalogue is for an isolated synthetic installation. It must never be substituted for a clinic's deployment policy.

Use the [49-form results](release-trials.md) to distinguish baseline tests, migrations and candidate writes. The [screen and storage checks](evidence/release-2026.08.json) contain synthetic evidence only. The [earlier report](qualification.md) covers the original twelve candidates. See the [implementation and test procedure](implementation.md) for the installation layout.

## Reference builds and scope

The CARLOS port starts from [release base 7a7e485658c](https://github.com/carlos-emr/carlos/tree/7a7e485658c). The unmodified comparison captures use [CARLOS d09ece3](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c) and the original OSCAR EMR 19.5036 application. The databases cover Ontario and British Columbia. OSCAR 19.5040 databases are additional schema inputs. All browser work uses synthetic patients and providers.

The separate [CARLOS forms](https://github.com/carlos-emr/carlos-forms/tree/b1ce78617a7d4c1b615fc118a15e55e6f8e12b06) and [licensed Rourke](https://github.com/carlos-emr/carlos-forms-rourke/tree/da6f29303c3213f3e71791cc2d302d935aecdad2) repositories contain the form definitions. Public availability grants no clinical rights. Use the applicable clinical agreements. Keep the original **Rourke** label and chart identifiers. Only its package directory uses 2000.

### What the original applications did

- CARLOS returned 111 views across 49 workflows, including four FDI popup views and one empty injection display. The selected answer reopened exactly for 45 workflows. Lab Req 2007 and 2010 added whitespace. Letterhead and Invoice returned HTTP 500 on the original save attempt.
- OSCAR 19.5036 supplied 107 captures, including its separate Rourke 2009 combined screen and an empty injection display. Thirty-six selected answers reopened after normalization. Two of those lab requisitions have the same whitespace defect as CARLOS. The two FDI forms saved 72 selections but displayed none when reopened. The first-pass count must not be read as a full-field test.
- Annual, Annual V2, MMSE and Perimenopausal failed on a unit-bearing age in a three-character OSCAR column. Vascular Tracker and Rh Immune Globulin also failed their original write paths. Six supplemental database fixtures were used to exercise migration for those records. The CARLOS release already preserves longer age snapshots through V1.0.59.76.
- The installed OSCAR source lacks the tables for Invoice and BC-AR, BC-AR 2007 and BC-AR 2012. It has no native Rourke 2020 route. An empty JSP or a different edition cannot supply equivalent evidence. Invoice also lacks an approved current CARLOS storage contract.

### Migration

The synthetic comparison covers **46 revisions from 44 workflows, with 8,031 clinical cells**. Forty revisions came from the original GUI and six from SQL fixtures. The transfer used the OSCAR conversion and verification tools, including the P4 copy and P7 comparison. Thirty-six revisions accounted for 6,895 cells and ten rehabilitation revisions for another 1,136. Supplemental rows and subsequent rechecks of the same source rows are counted only once. The target-only BPMH field remained null.

These comparisons do not establish full-clinic compatibility. Complete a restore test from a representative de-identified backup before clinical use. Include duplicate study keys, historical editions, changed column order, mixed date formats, incomplete dates, unknown coded values, whitespace, nulls, long data and provincial variations. Verify every imported record's ownership and immutable release provenance. Require the tested carlos-ctl 1.5.4 changes and the matching schema and migration digests. Keep the data directory separate from the trusted catalogue.

## Release candidate checks

| Cohort | Application evidence | Remaining limits |
|---|---|---|
| Caregiver, Cost Questionnaire, FDI Disability, FDI Function, Grip Strength, Intake Information, Self Efficacy and Self Management | 41 opening views, 56 historical views, 1,076 imported answers, 8 appended revisions and 716 reopened controls. The 10 original rows were unchanged. FDI historical answers reopened and duplicate choices were refused. | The final FDI Function page intentionally displays the walking-aid instruction hidden by the original script. Review that correction. The other 40 opening views matched CARLOS. Retest the active metadata release before promotion. |
| Rourke 2020 | All four individual screens and All matched CARLOS. Tested manual saves, a rejected stale write (409), autosave followed by manual save, history and all 1,551 controls. The six-page report contained all five test markers after text ligature normalization. | CARLOS-only evidence. There is no equivalent native route on OSCAR 19.5036. Independently review graph, measurement, PDF and disclosure behavior with the licensed content. |
| Mental Health Forms 1, 14 and 42, Counseling, Position Hazard and Self Assessment | Six GUI imports, 307 cells, 262 controls and six successful append/reopen trials. Full and viewport images matched CARLOS. PDF tests checked the edited values in nine pages, four save-and-print receipts, a preview without a write, and five archived read-only reports. | Position Hazard has Ontario storage only. Counseling preserves the CARLOS heading, clinic details and date prompt, which differ from OSCAR. |
| Alpha, AdfV2, ImmunAllergies, MMSE and Perimenopausal | Verified 351 controls after edits, 387 unchanged original cells, 236 preserved nulls and five audit receipts. Five browser print actions produced nine pages. Twenty CARLOS comparisons cover blank and imported screens at viewport and full height. New age snapshots include units. The imported age string remains unchanged. | The original OSCAR saves for MMSE and Perimenopausal required SQL fixtures. The MMSE Registration wording differs between the originals and requires authoritative clinical and rights review. |
| Chart Checklist | BC-only contract, 325 controls and 107 calendar pairs. Browser fixtures exercise every status code and both date shortcuts. | Verify the entire BC application and database round trip. Preserve unknown imported status codes and refuse over-width imports. |

All figures refer to the builds actually exercised. A successful screen comparison does not establish print accuracy, side effects, accessibility, alternate languages or complete clinical equivalence. Compare all reachable states and buttons on the final immutable release. Confirm that an ambiguous or stale submission cannot create a duplicate revision.

## Implementation review

The single-page adapter binds each view, class, parent table, typed column and supported action in trusted Java code. An installed package may narrow that contract. It cannot choose a new SQL identifier, supply an executable script or add a report template. Rendering uses the original Struts entry points, chart authorization, a Spring-managed transaction, a typed opening snapshot, a page assembler and the shared JSP. Reports use registered server templates. A save-and-print receipt acknowledges the exact new version even if a later rendering operation fails. Unsaved previews do not consume the editor. History requests verify the patient, version, release and read access.

The original CARLOS CHF calculator assigned F to the hidden sex input in a condition. At age 60 and creatinine 150 µmol/L this returned 33 for both sexes. The corrected handlers retain M and return 44 for the male fixture, retain F and return 33 for the female fixture, and leave missing or nonpositive input uncalculated. The published formula, year-based age approximation and cap are unchanged. Review earlier calculations clinically before relying on them. No historical values are rewritten.

The original CARLOS lab preset parser missed 209 expected selections on 47 of 55 shortcuts. The compatibility adapter accepts the approved historical checkbox encodings and preserves saved orders. An ambiguous Fatigue field and an invalid AHEf test mapping produce explicit warnings. No disputed order is selected automatically. The 2007 table has gaps for ten controls that need separate verification and a lossless storage design before retirement.

## Validation and release gates

The [HL7 validation results](evidence/hl7-2026.08.json) cover 63 Questionnaires plus the layout StructureDefinition. The rendering-critical marker is defined by HL7 SDC. CARLOS defines the rendering extension itself. Offline terminology checks are limited and generated resources lack narratives. Keep hashes, reviewed manifests and archives together. The original test build and the updated release metadata can legitimately have different digests.

Do not remove a legacy handler until the new one covers its actual entry points, implicit defaults, interactions, calculations, growth or medication data, specialist lookups, help, all print paths, history and retries. The verification must include the original screen, persisted SQL values, reopening on the candidate, and a rollback with any old windows still open. Keep a blocked route on its original implementation. Missing required releases and incompatible historical data must produce a visible error. Complete both provincial restore rehearsals, independent clinical sign-off, review resolution and CI before merging.
