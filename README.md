# Chart export with synthetic records

The CLI Spring configuration ran the capture readers, sealed row replay, summary and print generation and CDS 5.2 XML validation on disposable MariaDB databases. This exercise covers the Reports path. It does not test archive delivery or browser interaction.

The packages came from carlos-forms at `c9ded8d` and carlos-forms-rourke at `bc01d53`. All 61 were available. Of these, 28 supply paper and 33 use ordered questions and answers. Only fictional records and test approvals were used.

Ontario generated 51 summaries and 51 prints. BC generated 58 summaries and 58 prints. Both XML files validated. No matching record was refused for the authorized author. A separate run with a different author refused formInvoice with `NOT_AUTHORIZED` and kept its data summary.

An absent table means that province has no such table in its migrated schema, so no record could be seeded. Rourke 2017 and 2020 each printed four guide pages in both runs.

| Package | Table | Paper | Ontario | BC |
|---|---|---|---|---|
| 2minwalk | form2MinWalk | Answers | Printed | Printed |
| adfv2 | formAdfV2 | Answers | Printed | Printed |
| alpha | formAlpha | Answers | Printed | Printed |
| annual | formAnnual | Layout | Printed | Printed |
| annual-v2 | formAnnualV2 | Answers | Printed | Printed |
| bc-ar | formBCAR | Layout | Absent table | Printed |
| bc-ar-2007 | formBCAR2007 | Layout | Absent table | Printed |
| bc-ar-2012 | formBCAR2012 | Layout | Absent table | Printed |
| bc-ar-2020 | formBCAR2020 | Layout | Printed | Printed |
| bc-birth-sum-2008 | formBCBirthSumMo2008 | Layout | Absent table | Printed |
| bc-inr | formBCINR | Answers | Absent table | Printed |
| bc-labourbirth | formBCBirthSumMo | Layout | Absent table | Printed |
| bc-newborn | formBCNewBorn | Layout | Absent table | Printed |
| bc-newborn-2008 | formBCNewBorn2008 | Layout | Absent table | Printed |
| bc-wcb | wcb | Answers | Absent table | Printed |
| bpmh | formBPMH | Layout | Printed | Printed |
| caregiver | formCaregiver | Answers | Printed | Printed |
| caregiver-sf36 | formSF36Caregiver | Answers | Printed | Printed |
| cesd | formCESD | Answers | Printed | Printed |
| chart-checklist | formBCClientChartChecklist | Answers | Absent table | Printed |
| chf | formchf | Answers | Printed | Printed |
| cost-questionnaire | formCostQuestionnaire | Answers | Printed | Printed |
| counseling | formCounseling | Layout | Printed | Printed |
| falls-history | formFalls | Answers | Printed | Printed |
| fdi-disability | formLateLifeFDIDisability | Answers | Printed | Printed |
| fdi-function | formLateLifeFDIFunction | Answers | Printed | Printed |
| grip-strength | formGripStrength | Answers | Printed | Printed |
| growth-0-36m | formGrowth0_36 | Layout | Printed | Printed |
| growth-charts | formGrowthChart | Layout | Printed | Printed |
| health-passport | formBCHP | Layout | Printed | Printed |
| home-fast | formHomeFalls | Answers | Printed | Printed |
| immunallergies | formImmunAllergy | Answers | Printed | Printed |
| intake-information | formIntakeInfo | Answers | Printed | Printed |
| internet-access | formInternetAccess | Answers | Printed | Printed |
| invoice | formInvoice | Layout | Printed | Printed |
| lab-req | formLabReq | Layout | Printed | Printed |
| lab-req-2007 | formLabReq07 | Layout | Printed | Absent table |
| lab-req-2010 | formLabReq10 | Layout | Printed | Absent table |
| letterhead | formConsult | Answers | Printed | Printed |
| mental-health | formMentalHealth | Layout | Printed | Printed |
| mental-health-form1 | formMentalHealthForm1 | Layout | Printed | Printed |
| mental-health-form14 | formMentalHealthForm14 | Layout | Printed | Printed |
| mental-health-form42 | formMentalHealthForm42 | Layout | Printed | Printed |
| mmse | formMMSE | Answers | Printed | Printed |
| pall-care | formPalliativeCare | Answers | Printed | Printed |
| perimenopausal | formPeriMenopausal | Answers | Printed | Printed |
| position-hazard | formPositionHazard | Layout | Printed | Absent table |
| rh-immune-globulin | formRhImmuneGlobulin | Answers | Printed | Printed |
| risk-assessment | formSelfAdministered | Answers | Printed | Printed |
| rourke-2000 | formRourke | Layout | Printed | Printed |
| rourke-2006 | formRourke2006 | Layout | Printed | Printed |
| rourke-2009 | formRourke2009 | Layout | Printed | Printed |
| rourke-2017 | formRourke2017 | Layout | Printed | Printed |
| rourke-2020 | formRourke2020 | Layout | Printed | Printed |
| satisfaction-scale | formSatisfactionScale | Answers | Printed | Printed |
| self-assessment | formSelfAssessment | Answers | Printed | Printed |
| self-efficacy | formSelfEfficacy | Answers | Printed | Printed |
| self-management | formSelfManagement | Answers | Printed | Printed |
| sf36 | formSF36 | Answers | Printed | Printed |
| treatment-preference | formTreatmentPref | Answers | Printed | Printed |
| vascular-tracker | formVTForm | Answers | Printed | Printed |

## Follow-up verification

Both provincial runs also recovered FHIR answers from every generated summary (51 Ontario, 58 BC). All five Rourke packages printed in both provinces. The 2000 edition selects the answers sheet. The 2006, 2009, 2017 and 2020 editions select their four guide sheets, excluding growth charts. The BC guide pages for 2017 and 2020 matched the release renderer at 135 dpi.

The browser screenshots use JSP output from embedded Tomcat with synthetic patient sets, provider, clinic, form and categories. Chromium used the application JavaScript with a simulated job-history response. No live web job or clinical data was used.

## All 61 packages on both test schemas

For the expanded run I copied the two disposable databases, copied just the empty definitions of the missing tables from the other province, and added one fictional saved record per form. The missing tables in the matrix above still apply to stock installations. The test made no product migration. Both runs used the packages from carlos-forms at `c9ded8d` and carlos-forms-rourke at `0358a9f`, including its draft XML mapping. Each of the 61 packages in the matrix printed in both expanded runs.

| Schema | Summaries | Embedded FHIR responses recovered | Prints | Refused | Validated report entries |
|---|---:|---:|---:|---:|---:|
| Ontario | 51 | 51 | 51 | 0 | 102 |
| BC | 58 | 58 | 58 | 0 | 116 |
| Ontario with 10 additional empty tables | 61 | 61 | 61 | 0 | 122 |
| BC with 3 additional empty tables | 61 | 61 | 61 | 0 | 122 |

These were component tests with synthetic grants using the CLI Spring configuration. The separate refusal case and the page comparison above are independent of these counts. XML validation checks the CDS chart structure. It does not establish clinical correctness or equivalence to either legacy export.

## Screenshots

[Chart export](patient.png) · [Patient sets](demographicCdsExport.png) · [Clinic settings](cdsExportSettings.png) · [Export forms](export-forms.png) · [Fictional printed sheet](layout.png) · [Ordered answers](answers.png)
