<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Ontario training clinic review for release/2026.08

The original standalone review used CARLOS commit `c6bbeb5e5c3`. The subsequent development and Debian integration used `46524d579fb`. All names, dates, results and reports describe fictional people. The clinical reference date is 31 August 2026.

## Release integration checks

The pinned installer loads its provincial SQL before installing the native editor. Loading all chart data at once would leave referrals without a usable template. The split import resolves form IDs after those updates. Two provider link tables are excluded from bulk imports and now use guarded inserts. The audit also encountered a MariaDB collation mismatch when comparing names across tables. It now compares the exact stored bytes.

Fresh MariaDB 11.8.8 development and staged Debian loads produced matching audit records for every chart. The Debian check used the pinned CLI on a disposable migrated schema, with the system account, service coordination, Flyway response and optional phone conversion isolated. It tested the installer's demo selection and CLI path independently of a complete package installation. The CLI refused a populated database with no marker. Repeating a successful run repaired a missing PDF and preserved an existing file. BC loaded its own patients and 48 files with no Ontario training forms or PDFs.

## Defects found in the initial training profile

| Finding | Impact | Correction and regression check |
| --- | --- | --- |
| The original consultation records referenced saved forms by `fdid` but had no `consultdocs` rows. | A form could open independently yet be absent from the consultation's attachment list. | Each request now links its own current eForm as type E. Check the owner, date, attaching provider, service, question and recipient against the letter and reply. |
| The training schema omitted Rich Text Letter. The referral template also hard-coded the first doctor's name in its blank version. | All specialties used the same generic form. New forms could show the wrong author. | Install the release's RTL template and its attachment and provider field updates. Use a provider-specific sender on saved forms and an empty sender on a new focused form. Check 640 native letters and 514 focused forms. |
| Historical care was largely undated with no distinction between recall and transfer documents. | Readers could not tell what the practice actually observed or which facts were supported. | Every chart records prior history at intake. There are 602 dated outside summaries and 2,398 histories explicitly identified as unconfirmed. Check each summary against the profile, intake note and PDF. |
| The original continuing medication entries extended from registration to beyond the review date. | Years of treatment could appear as a single prescription. | Keep past treatment in the history. Record a non-authoritative medication reconciliation at the most recent hypertension review and bound its duration. Check for a matching encounter and medical history. |
| Some young children joined too late for infant visits but before the 12-, 15- or 18-month vaccines. Only the first infant had early childhood vaccine entries in the profile. | Preventive care during the transfer period was incomplete. | Add eligible doses after registration only. Check ages and exclude duplicate entries. |
| The growth referral asserted short stature without evidence from the child's measurements. Cataract notes assumed every older patient drove. | Clinical narratives implied findings or activities not established in the chart. | Record family concern about height with specialist review of growth. Describe glare and help with evening transport without assuming driving status. |

## Findings from the independent roster build

* The previous generator extracted demographic fields and embedded template updates. Those dependencies tied the generated SQL to inherited material. Birth dates and sex fields now come from the generator. The devcontainer installs the native editor separately. A missing or ambiguous editor prevents referral writes. The standalone transaction rolls back, while the installer has already committed the first stage.
* The first build of the independent roster exceeded the available time for one provider on 29 December 2025. Routine visits and follow-ups now move to the next open weekday when the provider is full. The audit checks both double-booking and duplicate patient visits.
* The old audit assumed the Rich Text Letter always had form ID 2. The new loader resolves the actual ID of each form, and the audit matches the form name, form ID, saved instance and patient.

## Issues identified during the original build

* Nursing-role notes were hidden in the physician's encounter view. The seed now assigns physician role 1.
* Null encounter timing settings caused the chart notes JSP to return HTTP 500. Both timing flags are now explicit on the training program.
* The viewer had no matching categories for the initial imaging and screening labels. Document rows now use the installed document types, including `radiology`, `lab` and `oldchart`.
* The hand-built Tomcat fixture lacked the incoming document directory. The document viewer failed until it was created. The training bootstrap creates this directory before the viewer opens.

## Scope and limitations

The audit targets data consistency. It cannot establish medical accuracy or confirm that every recommended service was performed. The clinic uses shared scenarios and a selected history of care. A missing earlier record does not establish a negative result. Birth, outside observation, local receipt, consultation, review and encounter dates have separate meanings.

All dispatches are simulated. No emails, faxes, prescriptions, public health submissions or claims were transmitted. The local Tomcat test image lacked the configured server-side Chromium executable, so its eForm PDF preview was unavailable. The independent incoming PDF files can still be read in the CARLOS document viewer. No changes were made to production rendering or delivery configuration.

### Remaining environment findings

In the browser the release RTL template requested the optional clinic script `stamps.js` and a provider-specific `consult_sig_*.png`. Both returned HTTP 404. The stored letters contain the fictional provider name and no signature image. No real signatures were added. Browser editing and viewing incoming PDFs are separate from the missing server-side eForm preview capability.

Hibernate also logged an unknown `RESERVED` column while looking up connection metadata on MariaDB 11.8.8. The application continued starting. The chart import and audit do not issue that metadata query.

### Original standalone verification record

* Loaded into a fresh MariaDB 11.8.8 Ontario development schema with the Ontario devcontainer initializer. No local appointments or physician notes predate registration.
* Checked all 3,000 demographics, 31,097 appointments, 372 ongoing medication records, 17,321 prevention entries, 1,110 directed family links, 3,651 PDFs, 1,154 referral packets and 912 typed lab records.
* Rebuilt the dataset from the standalone sources without a CARLOS checkout. Compared the generated SQL, reports and notices byte for byte.
* Checked a separate eight-patient import with native and focused form IDs 52 and 53. Missing and ambiguous editors and a second load into a populated database were rejected. The test schema in the full devcontainer setup remained empty.
* Confirmed the audit rejects four negative controls in test exports. These included a missing attachment date, a wrong referral owner, an implausible medication duration and a prior chart dated after registration.
* Ran the repository's demo contract, layout, timestamp restoration, strict SQL mode, migration version, RTL signature stamp and RTL measurement loading tests. Of 130 tests, 121 passed and nine were existing TODOs. No non-TODO tests failed.
* Opened charts 1, 2, 3, 5, 17, 21, 23 and 3000 in CARLOS. Confirmed four prior PDFs rendered in the viewer, the native LDL popup showed the matching result, and five completed consultation screens listed the intended attached eForm. Reopened three native RTL letters and two focused forms. Independently entered and saved a pilot letter in the RTL editor. The final cohort is reproducibly generated, with automated checks on every patient and UI checks on this sample.
