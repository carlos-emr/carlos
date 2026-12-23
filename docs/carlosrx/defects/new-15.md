# Interactions: Well-known dangerous pairs such as nitroglycerin with sildenafil are in no interaction list

> **Draft, not filed.** Priority: high. For: `carlos-emr/drugref2026`. Group: needs a pharmacist first. Text not yet checked by a second reader.

## What happens
CARLOS asks this drug service whether two drugs interact. For some well-known dangerous pairs the service has no record, so the prescriber sees no warning. An example is nitroglycerin with sildenafil, which must not be taken together. The records are missing in the list that a new server starts with and also in the longer list that an update loads.

We looked up 30 pairs that prescribers are taught to watch for. The choice is ours and is no standard. 16 of them are in neither list.

## Steps to reproduce
1. Ask the service for `interactions_byATC` with `C01DA02` (nitroglycerin) and `G04BE03` (sildenafil).
2. As a control, ask it with `R03DA04` (theophylline) and `J01MA02` (ciprofloxacin).
3. In `src/main/resources/interactions-holbrook.txt` search for a record with both codes of step 1, or with the codes of their classes.

## Expected
Pairs that must not be combined, or only with special care, are in the list, with a grade that a clinician has approved.

## Actual
Step 1 answers with an empty list, step 2 with a major interaction. Step 3 finds nothing.

These 16 pairs are missing in both lists, by their own codes and by the codes of their classes. The installed service answered each of them with an empty list:

| Drug | Missing with |
| --- | --- |
| sildenafil | nitroglycerin, isosorbide dinitrate |
| tadalafil | isosorbide mononitrate |
| sertraline | phenelzine, moclobemide, linezolid, tramadol |
| citalopram | quetiapine |
| lorazepam | oxycodone, hydromorphone, methadone |
| oxycodone | gabapentin |
| amiodarone | digoxin, moxifloxacin |
| ramipril | spironolactone, lithium |

## Cause
The interactions come from one file in this repository. Its records are written for some drugs of a group and not for the others. Fluoxetine is listed with phenelzine, sertraline is not. Morphine is listed with lorazepam, oxycodone is not. Enalapril is listed with lithium, ramipril is not:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/docs/drug-interactions.md#L12-L24
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/fetch/DPDImport.java#L783-L790

No test asks for a pair that has to be there.

## Acceptance criteria
- [ ] A pharmacist or prescriber decides which pairs a minimum list must contain and with which grade. The table above is a start.
- [ ] Each added record has a short text and names a public source that may be used.
- [ ] The records cover the whole group where the danger is the same (for example all nitrates with all drugs of the sildenafil group). Records written for a class only help when the ticket [drugdata-01](drugdata-01.md) ("Records written for a drug class are not applied to its drugs") is done; until then they name the single drugs.
- [ ] A server that is already installed gets the added records without losing its other drug data.
- [ ] A new test asks the service for every pair of the minimum list and fails when one is missing.
- [ ] Unchanged: the records and grades that exist today. `HolbrookAvailabilityTest` keeps passing.

## Context
- Checked on: the drug service of CARLOS `release/2026.08` at `32c5f4f151`, installed from the Debian packages on Ubuntu 26.04, and the file in this repository at `a8d500a`. The service was asked directly; no prescribing page was opened.
- Related: carlos-emr/drugref2026#39 (five other faults of this service). A new server also starts with a much shorter list; see the ticket [new-23](new-23.md) ("A new server starts with a short interaction list from 2020") in the CARLOS repository.
- The planned separate prescribing module (CARLOS Rx) must not copy this: it never says "no interaction", only that none is listed, and it can show the date and the source of the list.
