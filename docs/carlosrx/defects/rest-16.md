# Demographics: Saving one change on the Master Record also replaces other values and erases the preferred name

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: outside Rx. Text checked by a second reader.

## What happens
A clerk changes one thing on the Master Record, for example the chart number, and saves. Other fields of the patient change with it. A value that a list on the form does not know is replaced by the first entry, and a field in which nothing was recorded gets a value that nobody chose. The preferred name is erased when "Name Used" is empty. The form already shows the replaced values when it opens, and no message appears.

## Steps to reproduce
1. On a test system take a FAKE patient without a health number and without an enrolment status. (The form refuses to save an invalid health number, and an enrolled patient without a physician. Most patients of the project's demo data have one of these.)
2. Give this patient these values in the database: title "MRS.", an empty "Name Used" (`alias`) with the preferred name (`pref_name`) "FAKE-Donnie", official language "Cree", newsletter "U". Imports, web services and older databases can leave such values.
3. Open the Master Record. It shows the title "MRS.", the language "Cree" and the newsletter "U". Press "Edit", change only the chart number and press "Update Record".
4. Compare the row in `demographic` before and after.

## Expected
Only the chart number and the marks of the change (who, when) differ.

## Actual
| Field | Before | After |
| --- | --- | --- |
| Title | "MRS." | empty |
| Preferred name, with an empty "Name Used" | "FAKE-Donnie" | empty |
| Official language | "Cree", or nothing | "English" |
| Newsletter | "U", or nothing | "Unknown" |
| Health card type | "ZZ", or nothing | "OT" (Other) |
| Country of origin | "ZZ", or nothing | "-1" (Not Set) |
| Spoken language | a language outside the list | empty |
| Patient status | nothing | "AC" (Active) |

A patient status and a residential province outside their lists stayed as they were. The copy of the record that the save writes to the history (`demographicArchive`) holds the new values. The old ones are lost when the record was never saved before.

## Cause
- These lists have no entry for a value they do not know, and some have no empty entry. The browser then selects another one: title [edit-form-personal.jsp 300-312](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L300-L312), official language [383-390](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L383-L390), spoken language [396-401](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L396-L401), newsletter [1026-1041](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L1026-L1041), health card type [1196-1202](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L1196-L1202), country of origin [1461-1467](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L1461-L1467), patient status [edit-form-clinical.jsp 573-578](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-clinical.jsp#L573-L578).
- The save writes every field of the form, not only the changed one: [DemographicUpdate2Action.java 525-537](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicUpdate2Action.java#L525-L537).
- "Name Used" shows only the alias, and its content is written to the preferred name too: [edit-form-personal.jsp 365-367](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp#L365-L367), [DemographicUpdate2Action.java 493-497](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicUpdate2Action.java#L493-L497). A comment in the code says so: [DemographicEditVersion.java 123-127](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicEditVersion.java#L123-L127).
- The province lists show how to do it. They add an entry for an unknown value: [province-lists.js 31-42](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/demographic/province-lists.js#L31-L42).

## Acceptance criteria
- [ ] After a change of one field, every other column of the row is the same as before, for values inside a list, outside it, and empty ones.
- [ ] A recorded value that is not in a list is shown as it is and stays selected.
- [ ] A field without a recorded value is shown as "not set" and stays empty.
- [ ] A preferred name without "Name Used" is shown on the form and is kept.
- [ ] A person can still change or clear each of these fields on purpose.
- [ ] Unchanged: the province code `ON` still becomes `CA-ON`. That is intended (#6986).
- [ ] `scripts/demographic-edit-update-playwright-checks.js` compares the whole row, not five fields. Its header already says that a save also rewrites the newsletter code. `MasterRecordEditPageJspIntegrationTest` covers a value outside each list.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lists, and the save writes all fields there too (read in the code, not run).
- Related: #7284 describes the loss for one spoken language ("Bokmål, Norwegian"). #7003 and #6986 (closed) repaired the same kind of loss for the care team and the province. #6918 is the open list for the Master Record; this fault is not in it.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a form sends only what the person changed, a recorded value outside a list is shown and kept, and "nothing recorded" is never replaced by a default.
