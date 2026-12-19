<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->

# BC WCB physician reports

The BC-WCB chart item and billing popup both open `billing/CA/BC/viewformwcb`. The gate maps the registered `.do` link to that action. The trusted route identifies package `bc-wcb`, edition `legacy`, form class `WCB`, family `bc-wcb` and the BC `wcb` table. Registration, archived releases and the shared ledger follow the same installation procedure as other mounted native forms. No new WCB table or patient conversion is needed.

## Clinical workflow

* The existing BC billing controller authorizes the view. The mounted package also checks chart and form access and binds the editor to the authenticated actor, patient, record and package release. A previous report must belong to the requested patient. It opens read-only. Printing and cancelling that view create neither a report nor a bill.
* New reports use the chart, selected billing provider and BC injury locations. The claim and employer pickers use this patient's prior reports. Fee, diagnosis, body-part and injury searches still open the corresponding CARLOS billing support pages. Choosing a prior claim populates the eleven original answers. Closing a picker preserves the current entries.
* The Questionnaire carries the approved page layout and clinical controls. The installed workflow describes report sections, radio-to-column codes, lookups, fee choices and available actions. The CARLOS component provides the date picker, character counters, visibility rules, browser print and validation. The package cannot supply executable code, URL destinations or a storage handler.
* To save, supply a real date of injury. BC requires dates of birth, injury and service. Missing or invalid mandatory dates stop the submission. The mounted writer never infers an injury date from the day of entry. Earlier reports with historical blank or zero dates stay unchanged. Review the chart to correct an invalid birth date before creating a new report.
* Teleplan narratives and diagnosis require printable ASCII, with line breaks allowed in narratives. The report supports 160 characters for prior problems, 800 for clinical information, 240 for restrictions and 120 for diagnosis. Oversize narratives stay in the editor for correction. The server independently validates submitted values.
* Save opens the newly created report read-only. Save and Close uses the original completion page. Save and Bill sends the saved report ID, diagnosis, service date and ordered nonblank fee items to the BC claim screen. The billing popup can hide Save and Bill. Opening the claim screen does not submit it to the payer.
* Each new mounted report uses a Spring transaction for the clinical insert and ledger receipt. An exact repeat of the same operation recovers its committed ID. Changed submissions under the same command are refused. Historical reports, their billing numbers and their billed status are never edited by this form.

## Release checks

Use a disposable BC chart and the BC billing permissions required for each operation. Verify both the native entry and the link from billing, including a saved report with a chart mismatch, a blank injury date, a changed report type, Form Needed cleared, the two fee fields and all three submission paths. Compare the saved answers against the source row and check the ledger mapping. Verify that no billing line exists before a clinician explicitly proceeds with the billing workflow. Retain this distinction when reviewing historical OSCAR data.
