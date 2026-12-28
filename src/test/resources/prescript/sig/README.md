# Prescription directions and their answers

The directions here test the reader in `prescript.sig`. They were made up for CARLOS, or others had published them under
a licence that lets us pass them on. Nobody may add text from the records of a clinic or a patient.

| Folder or file | What it holds | What a difference means |
| --- | --- | --- |
| `answer-key/` | Directions with the answer they should get. The column `reader` holds a second, independent reading where available. It is empty in 487 of 8,741 rows. Rows where the parser conservatively withholds a known quantity (`UNREAD_TEXT`) keep the true quantity and arithmetic in `quantity`/`working` and record `gap=none`. **No clinician has checked these answers yet** | The build fails. Nobody edits an answer to make a test pass |
| `withhold/` | 64 published directions with no product context. The `source` column locates the wording and `note` explains why the total is unknown. | A numeric suggestion or a missing reason fails the build. Inferred fields and save blockers remain unverified. |
| `gate-directions.tsv` | Regression gate sets (known errors, dropped release tests, day-by-day schedules, everyday and fresh directions, count-changing sentences, and harmless remarks). **No clinician has checked these answers yet** | Any wrong quantity fails the build |
| `recorded/` | Directions from other people, marked `recorded, not checked`: they show changes and never count as right | Look at every changed number before the file is written again |
| `decisions.tsv` | The reading rules and their reasons. The column `change` in the key names the rule that a row follows. **No clinician has approved them yet** | A new rule needs the approval of a clinician |

The eleven [PR #7602 regression cases](answer-key/review-7602.tsv) are synthetic CARLOS examples under AGPL-3.0-or-later.
They cover a warning that agrees or conflicts with the schedule, distinct weekdays in a fortnight, a conflicting stop,
explicit eye sites before a dose and French alternate-day schedules written with digits.
The 25 [schedule cases](answer-key/synthetic-schedules.tsv) and nine [weekday cases](answer-key/synthetic-weekdays.tsv)
are original CARLOS tests under AGPL-3.0-or-later. They cover daily limits, rest periods, tapers, eye treatment, travel
and weekday restrictions. The [PrescribeIT guide](https://specs.prescribeit.ca/R5.3/erx/profile-medicationorder.html)
and [Garcia-Agundez et al.](https://pmc.ncbi.nlm.nih.gov/articles/PMC11195626/) informed the choice of topics.
No text from the workbook or article appendix was included or translated.
The [language design notes](../../../../../docs/rx/sig-language-coverage.md) describe the limits of the published samples.

## Text from other people

The directions retain the licences in the table. CARLOS contributes the selection, answers and notes under
[AGPL-3.0-or-later](../../../../../LICENSES/AGPL-3.0-or-later.txt). The authors below have not checked or endorsed
the answers. [REUSE.toml](REUSE.toml) records the licences and copyright holders for each file, including examples
from older CARLOS tests. The [licence texts](../../../../../LICENSES/) accompany the data.
The original source review was recorded on 24 December 2026.

| File | Taken from | Licence | What we changed |
| --- | --- | --- | --- |
| `answer-key/published-doseminer.tsv` | David Selby, *doseminer* 0.2.1, R package, [`example_prescriptions`](https://github.com/cran/doseminer/blob/9bbc456a374dfa8a59cf2378814926807141a123/R/data.R). https://cran.r-project.org/package=doseminer | [MIT](../../../../../LICENSES/MIT.txt), © 2021 David Selby | 25 rows. " x 84 days" added to 21 |
| `answer-key/published-fhir.tsv` | HL7, *FHIR* R4 (4.0.1) and R5 (5.0.0), example resources. https://hl7.org/fhir/R4/ and https://hl7.org/fhir/R5/ | [CC0 1.0](https://hl7.org/fhir/R5/license.html), © 2011+ HL7 | 26 rows. " x 84 days" added to 17; one of them is also shortened |
| `answer-key/published-karystianis.tsv` | Karystianis G, Sheppard T, Dixon WG, Nenadic G. *Modelling and extraction of variability in free-text medication prescriptions from an anonymised primary care electronic medical record research database.* BMC Med Inform Decis Mak 2016, 16:18, including Additional file 1. https://link.springer.com/article/10.1186/s12911-016-0255-x | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | 25 rows. " x 84 days" added to all; one of them is also shortened |
| `answer-key/published-mctaggart.tsv` | McTaggart S, Nangle C, Caldwell J, Alvarez-Madrazo S, Colhoun H, Bennie M. *Use of text-mining methods to improve efficiency in the calculation of drug exposure to support pharmacoepidemiology studies.* Int J Epidemiol 2018, 47(2), pp. 617–624, [Table 3](https://pmc.ncbi.nlm.nih.gov/articles/PMC5913611/). https://doi.org/10.1093/ije/dyx264 | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | 4 rows. " x 84 days" added to all |
| `withhold/published-karystianis-original.tsv` | Karystianis et al. (2016), [Methods](https://pmc.ncbi.nlm.nih.gov/articles/PMC4748480/#Sec4), [Table 1](https://pmc.ncbi.nlm.nih.gov/articles/PMC4748480/#Tab1) and [Additional file 1](https://doi.org/10.6084/m9.figshare.4429232.v1), Table A.3. One text also appears in McTaggart et al., Table 3. | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | 39 directions. Replaced six nonbreaking spaces with ordinary spaces and removed trailing cell padding. Kept the original wording, including misspellings. |
| `withhold/published-mctaggart-original.tsv` | McTaggart et al. (2018), [Table 3](https://pmc.ncbi.nlm.nih.gov/articles/PMC5913611/#dyx264-T3) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Nine further directions. Row 3 appears under Karystianis with both sources credited. |
| `answer-key/published-nhs.tsv` | NHS Digital, [*Dose Syntax Implementation for FHIR*](https://nhsconnect.github.io/Dose-Syntax-Implementation/). [Standard examples](https://github.com/uk-gov-mirror/nhsconnect.Dose-Syntax-Implementation/blob/fa39c8f2be15ab308e4196f0374b889ee61314ec/pages/explore/dosage-examples-standard.md) and [additional instructions](https://github.com/uk-gov-mirror/nhsconnect.Dose-Syntax-Implementation/blob/fa39c8f2be15ab308e4196f0374b889ee61314ec/pages/explore/dosage-examples-additional.md). | Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/) | 12 rows, all without the name of the product. " x 84 days" added to 8; one other is shortened |
| `answer-key/pxcorpus.tsv`, `recorded/pxcorpus.tsv` | Kocabiyikoglu AC, Portet F, Gibert P, Blanchon H, Babouchkine J-M, Gavazzi G. *PxCorpus*, 2022. [Zenodo release of 25 April 2022](https://doi.org/10.5281/zenodo.6482587). | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Word for word: 233 rows in the key, all 1,727 different texts in the recorded file |
| `recorded/faers.tsv`, `answer-key/faers.tsv`, `withhold/faers.tsv` | U.S. Food and Drug Administration, quarterly data files of the adverse event reporting system (FAERS, now AEMS), quarters 2014 Q4, 2016 Q1, 2018 Q2, 2019 Q1, 2020 Q2, 2021 Q4, 2022 Q3, 2024 Q3 and 2026 Q3. https://fis.fda.gov/extensions/FPD-QDE-FAERS/FPD-QDE-FAERS.html | Public domain, [CC0 1.0](https://open.fda.gov/license/), stated for this database at https://open.fda.gov/data/faers/ | 27,978 different texts, word for word except that several spaces became one. 39 full answers and 16 withholding checks cite exact lines of the recorded table |

### Sources and reuse

- **UK publications.** The 50 examples in the four source lists include two repeats. Both references are kept for each.
  Count rows from one after headings. In Methods read down the left column and then down the right.
  Table A.3 appears as S3 in the publisher catalogue. The 48 original directions have no added duration. The tests
  use published examples only. Access to the underlying CPRD and Scottish PIS records is outside these permissions.
- **PxCorpus.** The transcripts come from the Zenodo dataset. The authors describe the corpus in
  [*A Spoken Drug Prescription Dataset in French for Spoken Language Understanding*](https://aclanthology.org/2022.lrec-1.109/),
  LREC 2022, pp. 1023–1031 ([arXiv:2207.08292](https://arxiv.org/abs/2207.08292)). This paper is a citation only.
  The CC BY 4.0 entry covers the dataset. The PxCorpus tables contain no audio, article text or figures.
- **NHS Digital.** The [guide’s licence notice](https://github.com/uk-gov-mirror/nhsconnect.Dose-Syntax-Implementation/blob/fa39c8f2be15ab308e4196f0374b889ee61314ec/_includes/footer.html)
  covers its published content. The examples use only the directions. No NHS logos or page templates are included.
- **HL7.** All 26 directions can be found in the R5 XML examples. The file names start with the resource
  name and end with the following identifiers before `.xml`.
  - [medicationdispense](https://github.com/HL7/fhir/tree/5.0.0/source/medicationdispense) 0305, 0308, 0319, 0321, 0322, 0325, 0326, 0328
  - [medicationrequest](https://github.com/HL7/fhir/tree/5.0.0/source/medicationrequest) 0304, 0309, 0310, 0314, 0318, 0328, 0331, 0332, 0333, 0339, 0343a, example1, example2
  - [medicationadministration0313.xml](https://github.com/HL7/fhir/blob/5.0.0/source/medicationadministration/medicationadministration0313.xml)

  The examples use only the directions. Third-party terminology is outside the [FHIR licence](https://hl7.org/fhir/R4/license.html).
  HL7® and FHIR® are registered trademarks of Health Level Seven International. Their use does not imply endorsement by HL7.
- **doseminer.** Keep [David Selby’s copyright notice](https://github.com/cran/doseminer/blob/9bbc456a374dfa8a59cf2378814926807141a123/LICENSE)
  and the [MIT permission notice](../../../../../LICENSES/MIT.txt) with the examples.
- **Comparison document.** The [comparison with 2026.08](../../../../../docs/rx/sig-parser-behaviour-changes.md)
  quotes the French rivaroxaban direction from PxCorpus and the 5 ml spoon direction from doseminer.
  Each example retains its source licence.

The `note` column in the answer key records edits to the published examples. When redistributing a table, include the source
credits, change descriptions and licence notices with it.

Data provided by the U.S. Food and Drug Administration (https://open.fda.gov).
The FAERS checks use 55 common impersonal directions already in the filtered sample. The test verifies every citation
against the recorded wording. The FDA supplied no expected answers or calculations. Its
[database description](https://github.com/FDA/open.fda.gov/blob/5591054fa6d4368a08bf1f780b17d5be0f7f2e32/src/pages/data/faers/_meta.yaml)
identifies the data as public domain under CC0. The FDA texts come from reports about patients.
CC0 does not settle questions of privacy, so
`scripts/rx/faers-dosage-texts.py` keeps a text only if at least ten different cases contain it. It leaves out every text
with a full calendar date and notes that are no directions, such as a last date, a batch number or a remark about a
patient's records. A search of the list for names and ages on 24 December 2026 found none. Some wordings in
`answer-key/review-7327.tsv` and `answer-key/development.tsv` were first seen in these reports; they are written anew
there, with other amounts, because many of them came from a single case. Short everyday wordings, such as
`Take 1 tab BID`, can stand in both.

## Adding directions

1. Check the licence for the specific data and version. A public link or a licence on a paper or repository
   does not establish rights to a separate dataset. Check that the terms permit redistribution, modification
   and commercial use alongside AGPL-3.0-or-later. Examples include CC0, public domain, CC BY 4.0, OGL v3,
   MIT, BSD and Apache 2.0. Exclude non-commercial, no-derivatives and unlicensed material.
2. Put the text into the file of its source, never into one of our own files.
3. Keep the text as published. If a length has to be added so that there is a quantity to check, say so in `note`.
4. Name a new file in `REUSE.toml` and in the table above.
