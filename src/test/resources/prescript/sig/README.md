# Prescription directions and their answers

The directions here test the reader in `prescript.sig`. They were made up for CARLOS, or others had published them under
a licence that lets us pass them on. Nobody may add text from the records of a clinic or a patient.

| Folder or file | What it holds | What a difference means |
| --- | --- | --- |
| `answer-key/` | Directions with the answer they should get. The column `reader` holds a second, independent reading; it is empty in 403 of 8,657 rows. Rows where the parser conservatively withholds a known quantity (`UNREAD_TEXT`) keep the true quantity and arithmetic in `quantity`/`working` and record `gap=none`. **No clinician has checked these answers yet** | The build fails. Nobody edits an answer to make a test pass |
| `gate-directions.tsv` | Regression gate sets (known errors, dropped release tests, day-by-day schedules, everyday and fresh directions, count-changing sentences, and harmless remarks). **No clinician has checked these answers yet** | Any wrong quantity fails the build |
| `recorded/` | Directions from other people, marked `recorded, not checked`: they show changes and never count as right | Look at every changed number before the file is written again |
| `decisions.tsv` | The reading rules and their reasons. The column `change` in the key names the rule that a row follows. **No clinician has approved them yet** | A new rule needs the approval of a clinician |

## Text from other people

The answers, notes and the selection are ours. The authors below have not checked them and do not endorse them.
Copyright and licence of every file are in `REUSE.toml`; the licence texts are in `LICENSES/`. All sources were opened
on 24 December 2026.

| File | Taken from | Licence | What we changed |
| --- | --- | --- | --- |
| `answer-key/published-doseminer.tsv` | David Selby, *doseminer* 0.2.1, R package, `example_prescriptions`. https://cran.r-project.org/package=doseminer | MIT, © 2021 David Selby | 25 rows. " x 84 days" added to 21 |
| `answer-key/published-fhir.tsv` | HL7, *FHIR* R4 (4.0.1) and R5 (5.0.0), example resources. https://hl7.org/fhir/R4/ and https://hl7.org/fhir/R5/ | CC0 1.0 | 26 rows. " x 84 days" added to 17; one of them is also shortened |
| `answer-key/published-karystianis.tsv` | Karystianis G, Sheppard T, Dixon WG, Nenadic G. *Modelling and extraction of variability in free-text medication prescriptions from an anonymised primary care electronic medical record research database.* BMC Med Inform Decis Mak 2016;16:18, doi 10.1186/s12911-016-0255-x. https://link.springer.com/article/10.1186/s12911-016-0255-x | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | 25 rows. " x 84 days" added to all; one of them is also shortened |
| `answer-key/published-mctaggart.tsv` | McTaggart S, Nangle C, Caldwell J, Alvarez-Madrazo S, Colhoun H, Bennie M. *Use of text-mining methods to improve efficiency in the calculation of drug exposure to support pharmacoepidemiology studies.* Int J Epidemiol 2018;47(2):617-624. https://doi.org/10.1093/ije/dyx264 | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | 4 rows. " x 84 days" added to all |
| `answer-key/published-nhs.tsv` | NHS Digital, *Dose Syntax Implementation for FHIR*. https://nhsconnect.github.io/Dose-Syntax-Implementation/ | Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/) | 12 rows, all without the name of the product. " x 84 days" added to 8; one other is shortened |
| `answer-key/pxcorpus.tsv`, `recorded/pxcorpus.tsv` | Kocabiyikoglu AC, Portet F, Gibert P, Blanchon H, Babouchkine J-M, Gavazzi G. *PxCorpus*, 2022. https://doi.org/10.5281/zenodo.6482587. Paper: https://arxiv.org/abs/2207.08292 | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Word for word: 233 rows in the key, all 1,727 different texts in the recorded file |
| `recorded/faers.tsv` | U.S. Food and Drug Administration, quarterly data files of the adverse event reporting system (FAERS, now AEMS), quarters 2014 Q4, 2016 Q1, 2018 Q2, 2019 Q1, 2020 Q2, 2021 Q4, 2022 Q3, 2024 Q3 and 2026 Q3. https://fis.fda.gov/extensions/FPD-QDE-FAERS/FPD-QDE-FAERS.html | Public domain, [CC0 1.0](https://open.fda.gov/license/), stated for this database at https://open.fda.gov/data/faers/ | 27,978 different texts, word for word except that several spaces became one |

In the key the column `note` says what was changed in a row. HL7® and FHIR® are the registered trademarks of Health
Level Seven International and their use does not constitute endorsement by HL7.

The FDA texts come from reports about patients. CC0 does not settle questions of privacy, so
`scripts/rx/faers-dosage-texts.py` keeps a text only if at least ten different cases contain it. It leaves out every text
with a full calendar date and notes that are no directions, such as a last date, a batch number or a remark about a
patient's records. A search of the list for names and ages on 24 December 2026 found none. Some wordings in
`answer-key/review-7327.tsv` and `answer-key/development.tsv` were first seen in these reports; they are written anew
there, with other amounts, because many of them came from a single case. Short everyday wordings, such as
`Take 1 tab BID`, can stand in both.

## Adding directions

1. Open the licence where the text comes from. It has to fit AGPL-3.0-or-later: CC0, public domain, CC BY 4.0, OGL v3, MIT,
   BSD or Apache 2.0. Never "non-commercial" and never "no derivatives". No licence stated means no.
2. Put the text into the file of its source, never into one of our own files.
3. Keep the text as published. If a length has to be added so that there is a quantity to check, say so in `note`.
4. Name a new file in `REUSE.toml` and in the table above.
