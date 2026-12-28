# Rourke 2017 native form

The `rourke-2017` package supplies the licensed guide, screen, label, reference and print data. CARLOS supplies the reviewed host route `formrourke2017complete`, the adapter and the transaction. A mounted release needs no clinician activation. The earlier JSP remains a fallback until release gates permit retirement.

## Read and append contract

* Resolve the installed manifest through the host catalogue and use the saved revision’s pin when present. For a historical record require the requested patient and exact `formRourke2017.ID`. Read every column, including stored identity and form creation date. Only a new record receives chart defaults.
* Scope flags by the exact `formRourke2017` discriminator and form ID. Keep absent rows, SQL null, true, false, unknown names and unusual numeric values distinct. A changed radio group must submit every member and at most one true value.
* On the first save of a new 2017 visit, retain the initial **Not discussed** selections that the original editor submitted. A fresh visit has 434 of these. The 2020 edition has 450. Opening the form makes no write. A clinician's explicit choice or clear takes precedence. An edit of an existing record never fills in an absent or empty group. Test both a new visit for a patient with prior visits and a text-only edit of an imported revision.
* Bind `c_startOfGestation` to `start_of_gestation`. Keep `p3_immunization` and `p4_immunization` in `native_form_note` under the exact form class, demographic, new native ID and note key. Never synthesize missing answers from an older record. Values already lost by an old installation require an independent source for recovery.
* Recheck access, editor, patient, selected ID and latest-revision fingerprint. Append one new parent, flags and notes in the host receipt transaction. Reread the candidate and compare all values before commit. A schema mismatch, storage failure or altered value aborts the transaction. MyISAM source dumps cannot provide atomic multi-table writes. Import into the verified CARLOS InnoDB schema first, preserving keys and values.
* A captured CDS data summary includes both revision notes. Match form class, patient and form ID. Keep orphans detached. The approved package and the [legacy Jasper fallback](../cds-export-operator-guide.md#rourke-package-rollout-and-recovery) each print the captured notes once, on guides III and IV respectively. The presence of notes alone does not prevent fallback. Refuse the attachment for ambiguous notes or a rejected package and preserve the reason with the summary.
* Drain old editing tabs before installation. An old full-form submission cannot distinguish an unchecked historical answer from an untouched suggestion. The host refuses stale writes so staff can reopen from the chart and verify the selected version.

## Print coverage for 2.0.4

The guide uses four US Letter sheets. The package stores 1700 × 2200 pixel coordinates at 200 dpi. One 0.36 scale maps the background, text and marks to 612 × 792 PDF points. Each page preserves the original guide geometry. The two-month formula-feeding circle on page II now has an independent check and concern cross. Both supplemental immunization notes have direct placements. The report buffers the entire PDF before delivery and refuses to deliver a clipped or unsupported value.

| Screen controls | Count | Paper handling |
| --- | ---: | --- |
| Scalars with placements | 96 | Direct values including both supplemental notes |
| Positive and concern choices | 868 | 434 groups with one check or one cross. Five additional compound marks use the licensed mappings. |
| Clinical scalars without direct placements | 57 | Show their labels before printing when populated. An Apgar value of zero is an answer. The unset code `-1` is excluded. |
| Other clinical selections | 49 | Warn for each checked classification, exposure or explicit No without a dedicated paper symbol. |
| Not discussed | 434 | Blank on paper. A stored selection appears in the print coverage notice. A suggestion for an absent historical group stays unrecorded. |
| Postal metadata | 1 | `c_fsa` is demographic routing information. |
| Total | **1505** | Each control has a defined handling rule. |

The paper guide prints completed gestational weeks calculated from the stored dates. The start date itself remains a distinct clinical answer and generates a notice. The signature, patient and visit data are never inferred from a print request. The display-only current age is computed from civil dates. Internal keys `ID`, `demographic_no`, `provider_no`, `formCreated`, `formEdited` and `c_lastVisited` are administrative metadata. Stored sex markers appear on the guide. Nonempty historical `c_riskFactors` and additional true imported flags generate a general warning without exposing arbitrary field names.

The form’s Print action lists the affected labels before opening a saved report. Autosave refreshes the list. The notice contains no entered values. Earlier pinned releases retain their own verified layouts and use fallback labels when the release lacks a label list. Automated exports carry the source data summary alongside the guide. An exported guide by itself is incomplete for those entries.

## Comparison with the original paper guide

The four original CARLOS and [Stable 2026](release-2026.08.md#stable-2026-reference-server) Jasper templates use the same 565 text and mark placements. The installed guide retains 562 unchanged. Three concern marks on Guide IV used `OkkConcerns` in both original templates. The actual controls submit `OkConcerns`. The package uses those control names at the original positions for breastfeeding at 18 and 24 months and the 24-month food guide. Preserve any historical key with unexpected spelling for review.

The remaining three positions on the installed guide are the two-month formula-feeding mark and the two immunization notes. This brings the total to 568. The comparison covers template positions and recognized answers. Check the rendered report separately, including individual “No” answers, note overflow and values without an assigned symbol.

## Exact clinical keys without paper fields

The package’s `assets/print.json` supplies `unplacedLabels`. The host verifies its coverage against the form definition. The classifications below apply to release 2.0.4.

### Page I

| Category | Stored screen keys |
| --- | --- |
| Classification and exposure | `p1_birthRemarksr1`, `p1_birthRemarksr2`, `p1_birthRemarksr3`, `p1_2ndhandsmoke`, `p1_alcohol`, `p1_drugs` |
| Birth information | `c_startOfGestation`, `c_APGAR1min`, `c_APGAR5min` |
| Explicit No | `p1_breastFeeding1wNo`, `p1_vitaminD1wNo`, `p1_formulaFeeding1wNo`, `p1_supplementationWater1wNo`, `p1_supplementationOtherFluids1wNo`, `p1_breastFeeding2wNo`, `p1_vitaminD2wNo`, `p1_formulaFeeding2wNo`, `p1_supplementationWater2wNo`, `p1_supplementationOtherFluids2wNo`, `p1_breastFeeding1mNo`, `p1_vitaminD1mNo`, `p1_formulaFeeding1mNo`, `p1_supplementationSolids1mNo`, `p1_supplementationWater1mNo`, `p1_supplementationOtherFluids1mNo` |
| Nutrition notes | `p1_pNutrition1w`, `p1_pNutrition2w`, `p1_pNutrition1m` |
| Education and advice notes | `p1_education1w`, `p1_education2w`, `p1_education1m` |
| Development notes | `p1_development1w`, `p1_development2w`, `p1_development1m` |
| Physical examination notes | `p1_pPhysical1w`, `p1_pPhysical2w`, `p1_pPhysical1m` |
| Immunization notes | `p1_immunization1w`, `p1_immunization2w`, `p1_immunization1m` |

### Page II

| Category | Stored screen keys |
| --- | --- |
| Explicit No | `p2_breastFeeding2mNo`, `p2_vitaminD2mNo`, `p2_formulaFeeding2mNo`, `p2_supplementationSolids2mNo`, `p2_supplementationWater2mNo`, `p2_supplementationOtherFluids2mNo`, `p2_breastFeeding4mNo`, `p2_vitaminD4mNo`, `p2_formulaFeeding4mNo`, `p2_futureIntroductionSolids4mNo`, `p2_supplementationSolids4mNo`, `p2_supplementationWater4mNo`, `p2_supplementationOtherFluids4mNo`, `p2_breastFeeding6mNo`, `p2_vitaminD6mNo`, `p2_formulaFeeding6mNo` |
| Nutrition notes | `p2_nutrition2m`, `p2_nutrition4m`, `p2_nutrition6m` |
| Education and advice notes | `p2_education2m`, `p2_education4m`, `p2_education6m` |
| Development notes | `p2_development2m`, `p2_development4m`, `p2_development6m` |
| Physical examination notes | `p2_physical2m`, `p2_physical4m`, `p2_physical6m` |
| Immunization notes | `p2_immunization6m` |

### Page III

| Category | Stored screen keys |
| --- | --- |
| Explicit No | `p3_breastFeeding9mNo`, `p3_formulaFeeding9mNo`, `p3_breastFeeding12mNo`, `p3_homoMilk12mNo`, `p3_breastFeeding15mNo`, `p3_homoMilk15mNo` |
| Nutrition notes | `p3_nutrition9m`, `p3_nutrition12m`, `p3_nutrition15m` |
| Education and advice notes | `p3_education9m`, `p3_education12m`, `p3_education15m` |
| Development notes | `p3_development9m`, `p3_development12m`, `p3_development15m` |
| Physical examination notes | `p3_physical9m`, `p3_physical12m`, `p3_physical15m` |

### Page IV

| Category | Stored screen keys |
| --- | --- |
| Explicit No | `p4_breastFeeding18mNo`, `p4_homoMilk18mNo`, `p4_breastFeeding24mNo`, `p4_homo2percent24mNo`, `p4_homo2percent48mNo` |
| Nutrition notes | `p4_nutrition18m`, `p4_nutrition24m`, `p4_nutrition48m` |
| Education and advice notes | `p4_education18m`, `p4_education24m`, `p4_education48m` |
| Development notes | `p4_development18m`, `p4_development24m`, `p4_development48m`, `p4_development36m`, `p4_development60m` |
| Physical examination notes | `p4_physical18m`, `p4_physical24m`, `p4_physical48m` |


## Release verification

Run the isolated MariaDB integration suite against a disposable CARLOS schema populated with the synthetic OSCAR 19 source revision. Include an unknown raw flag, SQL-null and false states, a different form discriminator and a trigger that rejects the second note. Confirm the selected source remains unchanged after the append and that the entire failed append rolls back. The tests also inspect each PDF image placement on all four pages for both symbol sets, exercise text overflow, and check the notice labels.

Before retiring the legacy route, require clinician review of the printed guide against the licensed original, all supported locales, historical import reconciliation, stale tabs, access controls, autosave, independent backup restoration and downstream exports. Keep any supplemental clinical print page subject to separate review. Preserve both the former package and its approved manifest digest whenever the current release changes.
