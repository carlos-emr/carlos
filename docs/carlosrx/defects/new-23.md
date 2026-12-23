# Interactions: A new server starts with a short interaction list from 2020 and misses thousands of major pairs

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: needs a pharmacist first. Text not yet checked by a second reader.

## What happens
The drug service of CARLOS EMR comes with two interaction lists. A new server is filled with the short one, with 3,872 records of May 2020. The longer one, with 18,562 records, lies beside it unused until somebody runs "Update Drugref". On a new server a prescriber therefore gets no warning for simvastatin with clarithromycin, warfarin with amiodarone, or allopurinol with azathioprine. The longer list calls all three major. Nothing on the page says that a longer list exists.

## Steps to reproduce
1. Install CARLOS from its Debian packages and do not run "Update Drugref".
2. Ask the installed drug service for the interactions of `C10AA01` (simvastatin) and `J01FA09` (clarithromycin), as the prescribing page does.
3. Look for the same pair in the file `interactions-holbrook.txt` that the installed service contains.

## Expected
A new server warns about the same pairs as a server on which the drug data was updated.

## Actual
Step 2 answers with an empty list. Step 3 finds the pair, graded major. The same is true for warfarin with amiodarone, clopidogrel with omeprazole, allopurinol with azathioprine, and morphine with lorazepam.

| | List of a new server | List that an update loads |
| --- | --- | --- |
| Records | 3,872 | 18,562 |
| Records graded major | 78 | 14,828 |
| Major pairs between single drugs that are on sale | 18 | 4,919 |

None of the pairs that are in both lists is graded lower in the longer one.

## Cause
The package contains a database copy of 2020 and loads it into an empty database:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/rules#L475-L478
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/carlos-emr-drugref.postinst#L196-L203

The longer list is loaded only as one step of the complete drug data update:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/fetch/DPDImport.java#L783-L790

The notes of the package describe that update as a way to get newer products. They do not say that the interaction list is short without it:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/carlos-emr-drugref.README.Debian#L50-L58

An update is not a safe answer today. It takes 15 to 60 minutes and needs a connection to the internet, and it switches some allergy warnings off (the ticket [allergy-03](allergy-03.md) ("Updating the drug data silently removes warnings for recorded AHFS drug classes")).

## Acceptance criteria
- [ ] A clinician has looked at the longer list before clinics get it. 14,740 of its 14,828 major records have no explaining text, and too many warnings are ignored.
- [ ] A new server and an updated server use the same interaction list.
- [ ] The list can be loaded without the complete drug data update. An installed server gets it with a package upgrade and keeps its other drug data.
- [ ] The prescribing page can show which interaction list is in use and its date.
- [ ] Unchanged: every pair that warns on a new server today still warns, with the same grade or a higher one.
- [ ] A test of the packages compares the number of interaction records after a new installation with the file inside the drug service, and asks the service for the five pairs above.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04. The records were counted and the drug service was asked directly. No prescribing page was opened and no update was run.
- Also on `develop` at `01eeb01d95`: yes, the package is filled from the same file.
- Related: carlos-emr/drugref2026#39 (other faults of the drug service). The ticket [new-15](new-15.md) ("Well-known dangerous pairs such as nitroglycerin with sildenafil are in no interaction list") is about pairs that are missing in both lists.
- The planned separate prescribing module (CARLOS Rx) must not copy this: it shows the date of the interaction list, and it says "none listed" and never "no interaction".
