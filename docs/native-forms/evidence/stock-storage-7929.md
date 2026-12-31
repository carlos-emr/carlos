## Stock Ontario and BC package exercise for #7929

The same 61 packages ran against fresh Ontario and BC schemas through Flyway 1.0.59.134 on Ubuntu 26.04 with MariaDB 11.8.6 and Java 25. The runs used the same form engine and renderers. No historical tables were added to complete the matrix. Each province column shows the writer and the three outputs checked for each saved record. JSON and XML are FHIR R4 QuestionnaireResponse. The digest identifies the exact saving manifest.

The test activated the approved test generation and reopened saved records through a second, read-only catalog. It compared the answers, author, creation time, edit time and manifest with the captured SQL snapshot. It verified that both versions could be replayed and counted the stored revisions. The two packages that lock completed saves rejected attempted corrections. For those, the test created a second independent record.

| Form | SHA-256 prefix | ON | BC | PDF report | Saved records |
|---|---|---|---|---|---|
| 2minwalk | `60485b373780` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| adfv2 | `4ba73c375c2b` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| alpha | `f1e303d57e70` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| annual | `7dac49ce29d1` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| annual-v2 | `6dc79c029b21` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| bc-ar | `8df3e412e0cc` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-ar-2007 | `15cdc0b0a953` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-ar-2012 | `2640eb2c7762` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-ar-2020 | `60972c9bc795` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-birth-sum-2008 | `df35597d1496` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-inr | `9c469eb076c8` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| bc-labourbirth | `27973ba5271c` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-newborn | `848ca7b65be7` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-newborn-2008 | `331038d92d14` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| bc-wcb | `99a6800edc54` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two locked records |
| bpmh | `facf21ea78e7` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two locked records |
| caregiver | `052b5374a4fe` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| caregiver-sf36 | `671f5a8e9368` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| cesd | `d1f2c763832b` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| chart-checklist | `0cb57ff3d1d0` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| chf | `68bb447f54e7` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| cost-questionnaire | `d46b061a8dec` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| counseling | `ef25428a8057` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| falls-history | `883e75ab80c5` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| fdi-disability | `4afc2e0ee63d` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| fdi-function | `7ea01fc1ca3d` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| grip-strength | `827423e1f2ba` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| growth-0-36m | `0cb8ac520395` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| growth-charts | `1a7bf308ef3b` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| health-passport | `2ccdb7c55867` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| home-fast | `baead8aa27a5` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| immunallergies | `b39378929153` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| intake-information | `146d2d2ed17b` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| internet-access | `e45ac75d9fda` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| invoice | `b234854d48cc` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| lab-req | `d5ab925cb5ca` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| lab-req-2007 | `0a1952091a93` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| lab-req-2010 | `139b1328b581` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| letterhead | `ff96279ddea6` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| mental-health | `b05440349e20` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| mental-health-form1 | `c55f6de3ddb1` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| mental-health-form14 | `7c87ac07902f` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| mental-health-form42 | `c20a277e6d34` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| mmse | `04151a3a0db1` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| pall-care | `4c30a3f3a7ae` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| perimenopausal | `d333640bb533` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| position-hazard | `369d09d2ab13` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| rh-immune-globulin | `2be28c23681d` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| risk-assessment | `2344a7bac09e` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| rourke-2000 | `10a3eca967f3` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| rourke-2006 | `4ff67f3de209` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| rourke-2009 | `bf9e3b1d3d4c` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| rourke-2017 | `a27a268fedea` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| rourke-2020 | `1bb2cf3bbe1a` | Generic · PDF JSON XML | Generic · PDF JSON XML | Package layout | Two revisions |
| satisfaction-scale | `008bb1f1de9e` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| self-assessment | `968242cefe30` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| self-efficacy | `39fcdb7447af` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| self-management | `4c9b63da8720` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| sf36 | `3b3b297f001d` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| treatment-preference | `c98a1e378fe8` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |
| vascular-tracker | `2a26127007c1` | Generic · PDF JSON XML | Generic · PDF JSON XML | Ordered answers | Two revisions |

Sources were carlos-forms at `c9ded8d1cd87` and carlos-forms-rourke at `339afc9dfebd`. Only synthetic records were used. All package bytes and licensed assets remained local.

These are store, capture and renderer checks. The PDF check verifies successful PDF production. It cannot establish visual fidelity or clinical suitability. The renderer logged font fallback and warned about footer space for the confidentiality statement or page number on `bc-ar-2020` and `bc-newborn`. Check both at visual review. FHIR checks here confirm release identity. Standalone browser downloads, CDS CLI file delivery, import rehearsals, recipient conformance and clinical review are separate checks. See #7590, #7891, and carlos-emr/carlos-forms-rourke#3.
