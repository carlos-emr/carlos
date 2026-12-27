# Evidence for 49 additional native forms

The original applications and the release candidate ran on isolated synthetic charts. This table reports the selected field after a save and reopen on each original. The import column distinguishes a GUI save from a supplemental database fixture. Each entry in the [detailed results](evidence/release-2026.08.json) includes the screen hashes and the available database checks. A dash means the necessary source was absent.

The [historical installation trials](release-2026.08.md#supplemental-historical-installations) cover the three older BC-AR forms and Personal Invoice separately. The table below reports the first stock trial only. The [OSCAR source replay](source-replay.md) covers the complete 61-workflow inventory and distinguishes the 5036 and 5040 database patches.

| Form | CARLOS views | OSCAR 19 views | CARLOS original | OSCAR 19 original | Imported cells | Release trial |
|---|---:|---:|---|---|---|---|
| ADFv2 | 1 | 1 | reopened | reopened | 68 GUI | update reopened (62 controls) |
| ALPHA | 1 | 1 | reopened | reopened | 48 GUI | update reopened (42 controls) |
| Annual | 2 | 2 | reopened | failed | 119 SQL | update reopened |
| Annual V2 | 2 | 2 | reopened | failed | 198 SQL | update reopened |
| BC-AR | 3 | 3 | reopened | table absent | — | synthetic BC history (844 controls) |
| BC-AR 2007 | 3 | 3 | reopened | table absent | — | synthetic BC history (930 controls) |
| BC-AR 2012 | 3 | 3 | reopened | table absent | — | synthetic BC history (959 controls) |
| BC Birth Sum 2008 | 1 | 1 | reopened | reopened | 218 GUI | update reopened (213 controls) |
| BC-INR | 1 | 1 | reopened | reopened | 168 GUI | update reopened (157 controls) |
| BC-LabourBirth | 1 | 1 | reopened | reopened | 210 GUI | update reopened (205 controls) |
| BC-NewBorn | 3 | 3 | reopened | reopened | 353 GUI | update reopened (456 controls) |
| BC-NewBorn 2008 | 3 | 3 | reopened | reopened | 649 GUI | update reopened (516 controls) |
| BC-WCB | 1 | 1 | reopened | reopened | 54 GUI | update reopened (59 controls) |
| BPMH | 1 | 1 | reopened | reopened | 11 GUI | historical read and new saves |
| Caregiver | 3 | 3 | reopened | reopened | 53 GUI | update reopened (47 controls) |
| Chart Checklist | 1 | 1 | reopened | reopened | 333 GUI | update reopened (325 controls) |
| CHF | 1 | 1 | reopened | reopened | 189 GUI | update reopened (181 controls) |
| Cost Questionnaire | 3 | 3 | reopened | reopened | 65 GUI | update reopened (59 controls) |
| Counseling | 1 | 1 | reopened | reopened | 26 GUI | update reopened (8 controls) |
| FDI Disability | 6 | 6 | reopened | lost checks | 332 GUI | update reopened (160 controls) |
| FDI Function | 9 | 9 | reopened | lost checks | 412 GUI | update reopened (200 controls) |
| Grip Strength | 1 | 1 | reopened | reopened | 14 GUI | update reopened (8 controls) |
| Growth 0-36m | 1 | 1 | reopened | reopened | 131 GUI | update reopened (126 controls) |
| Growth Charts | 1 | 1 | reopened | reopened | 261 GUI | update reopened (256 controls) |
| Health Passport | 2 | 2 | reopened | reopened | 265 GUI | update reopened (259 controls) |
| ImmunAllergies | 1 | 1 | reopened | reopened | 25 GUI | update reopened (18 controls) |
| Intake Information | 5 | 5 | reopened | reopened | 156 GUI | update reopened (150 controls) |
| Invoice | 1 | 1 | failed | table absent | — | synthetic schema only (16 controls) |
| Lab Req | 1 | 1 | reopened | reopened | 70 GUI | update reopened |
| Lab Req 2007 | 1 | 1 | whitespace differs | whitespace differs | 121 GUI | update reopened |
| Lab Req 2010 | 1 | 1 | whitespace differs | whitespace differs | 137 GUI | update reopened |
| Letterhead | 1 | 1 | failed | reopened | 26 GUI | update reopened (13 controls) |
| Mental Health | 3 | 3 | reopened | reopened | 73 GUI | update reopened (81 controls) |
| Mental Health Form1 | 1 | 1 | reopened | reopened | 40 GUI | update reopened (34 controls) |
| Mental Health Form14 | 1 | 1 | reopened | reopened | 14 GUI | update reopened (8 controls) |
| Mental Health Form42 | 1 | 1 | reopened | reopened | 32 GUI | update reopened (28 controls) |
| MMSE | 1 | 1 | reopened | failed | 30 SQL | update reopened (21 controls) |
| Pall. Care | 1 | 1 | reopened | reopened | 95 GUI | update reopened (89 controls) |
| PeriMenopausal | 1 | 1 | reopened | failed | 216 SQL | update reopened (208 controls) |
| Position Hazard | 1 | 1 | reopened | reopened | 97 GUI | update reopened (91 controls) |
| Rh Immune Globulin | 3 | 3 | reopened | failed | 81 SQL | update reopened |
| Rourke | 3 | 3 | reopened | reopened | 425 GUI | update reopened |
| Rourke2006 | 4 | 4 | reopened | reopened | 627 GUI | update reopened (618 controls) |
| Rourke2009 | 4 | 5 | reopened | reopened | 1227 GUI | isolated Ontario pilot (1217 controls) |
| Rourke2020 | 5 | 0 | reopened | route absent | — | CARLOS only |
| Self Assessment | 1 | 1 | reopened | reopened | 98 GUI | update reopened (93 controls) |
| Self Efficacy | 8 | 8 | reopened | reopened | 49 GUI | update reopened (43 controls) |
| Self Management | 6 | 6 | reopened | reopened | 55 GUI | update reopened (49 controls) |
| Vascular Tracker | 1 | 1 | reopened | failed | 160 SQL | update reopened |

See [qualification limits and release decisions](release-2026.08.md). The earlier [12-workflow trial](qualification.md) has its own scope and reference builds.
