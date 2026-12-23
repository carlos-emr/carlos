# eForms: the field "druglist_trade" of the perinatal form does not exist, so its Medications box stays empty

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
An eForm can ask for the field `druglist_trade`, the patient's drugs by brand name. The help page of the eForm editor describes it, the visual editor offers it, and the Ontario perinatal eForm that comes with the project uses it for the box "Medications" on page 3. The program does not know this field. It leaves the box empty and says nothing, while other boxes of the form are filled. An empty "Medications" box reads as "takes no drugs".

## Steps to reproduce
1. Make an eForm with two text boxes, one with `oscarDB=druglist_generic` and one with `oscarDB=druglist_trade`.
2. Open it as a new form for a FAKE patient who has current drugs.

## Expected
Both boxes list the drugs, the second one by brand name.

## Actual
The first box is filled. The second is empty, without a message.

## Cause
- The help page and the list of the visual editor name the field: [`Eform_dbtags.html:787-796`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/eform/Eform_dbtags.html#L787-L796), [`visualEformEditor.jsp:1638`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/eform/visualEformEditor.jsp#L1638). The supplied form uses it: [`opr2017.sql:6`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/release/opr2017.sql#L6).
- Only `druglist`, `druglist_generic` and `druglist_line` are defined: [`apconfig.xml:1472-1499`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscar/eform/apconfig.xml#L1472-L1499).
- An unknown field is skipped with a line in the debug log only: [`EFormLoader.java:171-177`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/eform/EFormLoader.java#L171-L177), [`EForm.java:586-589`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/eform/data/EForm.java#L586-L589).
- The same is true for some other names on the help page or in the visual editor, for example `him_her`, `his_her`, `partner_dob2`, `riskfactors`, `todays_notes` and `provider_name` (compared in the files, not run).

## Acceptance criteria
- [ ] `druglist_trade` gives one line per current drug: brand name, dose and frequency, as the help page shows.
- [ ] It follows the same rule for "current" as the other medication fields, and keeps drugs without a frequency and custom drugs.
- [ ] Every field name on the help page and in the visual editor is defined, or is taken off there. `BundledDatabaseApSqlUnitTest` or a new test compares both, and the supplied forms in `release/`, with `apconfig.xml`.
- [ ] A field that the program does not know is reported to the person who uploads or edits the form.
- [ ] Unchanged: `onGTPAL` and `onEDB` stay away, they were removed on purpose.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. That the perinatal form uses the field was read in its file; the form itself was not loaded.
- Also on `develop` at `01eeb01d95`: yes, the field is not defined there either.
- Related: #6922 (`BUG-D11-01`: faults of the medication fields that do exist).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a form that asks for something unknown shows a visible message in the box instead of an empty box.
