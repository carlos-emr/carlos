<!--
Copyright (c) 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Ontario specifications in release 2026.08: corrections to the traceability matrices

The traceability matrices for HRM, OLIS and eReferral are part of sealed provenance packages, which are not edited
after they are merged. This page lists the rows that read differently in release 2026.08. Where a matrix and this page
differ, this page is right.

None of these features has been certified. A passing automated test shows what CARLOS does with the test data; it is not
evidence that OntarioMD or Ontario Health has accepted it.

## Hospital Report Manager (HRM)

Matrix: [`hrm-v4.3-traceability-matrix.md`](security/cleanroom/track2-hrm/hrm-v4.3-traceability-matrix.md)

| Row | In release 2026.08 |
| --- | --- |
| HRM01, connection settings | The host key is pinned by a complete SHA-256 fingerprint. The settings page refuses any other form, and says so when a stored secret can no longer be read. |
| HRM02, character sets and size | A report that is not valid UTF-8 is read as windows-1252 when a byte from 0x80 to 0x9F occurs, otherwise as ISO-8859-1. A UTF-8 byte order mark is accepted. A file whose declared encoding is unknown is refused, and an alert records every file that was not UTF-8. The limit of 25 MiB applies to reports that arrive from HRM; reports already in the document store are read up to 64 MiB. |
| HRM04, practitioner matching | The college in the address counts even when `OMD_match_using_OLIS_identifier_type` is off. A provider record without a licence type stays eligible in that case. Active records come before inactive ones. If several still fit, the report stays unassigned. |
| HRM05, status banners | `S` is signed and has no banner. `C` is cancelled ("null and void" in HRM 4.3, data element 77). `P` is preliminary. `D` and any other code get a neutral notice to check with the sender, because HRM 4.3 does not define them. HRM has no code for an amended report: a changed report arrives as a new version with status `S`. The words and codes `X`, `A` and `F` do not occur in HRM messages and are read only for rows from other sources. |
| HRM05, versions of a report | The newest version is the one with the latest message date, then the latest HRM processing date, then the one stored last. A cancelled status plays no part in this. A message that repeats the content of an earlier version is a new version when its message date, or else its processing date, is later than that of the newest one, as when a hospital sends a cancelled report again. Otherwise it is a duplicate. A report that was marked as independent is not grouped by its report number (`HRMDocument.independent`, migration `V1.0.59.118`). |
| HRM08, confidentiality statement | The clinic's statement is on every page of a printed text report (HRM04.03). |
| HRM09, fetching by hand | Everyone who may read hospital reports (`_hrm`) can fetch them from the Inbox, at most every five minutes (`HrmFetchController`). Administrators also have the button on the settings page. |
| HRM10, outages | The lease between two downloads runs on the database's clock, and one that ends too far ahead is taken over. An outage has one open alert that is updated. Skipped and broken-off downloads count towards it, and a failed fetch by hand raises it at once. An acknowledged alert stays silent for that outage only. Failed files are fetched again in turn, so one file that ends every download does not hold back the others. |
| HRM10 and HRM12, automatic fetching | Polls are at least 30 minutes apart. A file is skipped only while its size and time are unchanged; migration `on/V1.0.59.117` adds the two columns this needs. A file refused for its size or name raises the alert `FILE_REFUSED`. A report is on the disk before the file is deleted from the HRM server. |
| HRM11, audit | The row for a downloaded attachment names the patient and is written before the file is sent. Changes, sign-off, filing, forwarding and printing of a report write audit rows. These name the patient's internal number and may hold an earlier description, so they are patient data, unlike the polling tables this row speaks of. |
| Fixture `fake-hrm-version-amended.xml` | A changed and signed (`S`) later version with the same facility report number. |
| Fixture `fake-hrm-version-cancelled.xml` | A cancelled (`C`) later version with the same facility report number. |

## Ontario Laboratories Information System (OLIS)

Matrix: [`olis-v4.4-traceability-matrix.md`](security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md)

[OLIS in release 2026.08](olis-release-scope.md) says what is offered and corrects the rows on transport, search and
polling. These rows differ as well:

| Row | In release 2026.08 |
| --- | --- |
| OLIS02, queries over HL7 | `olis/query` takes only `Z01`, `Z02` and `Z50`, the queries about the patient of the open chart. `Z05`, `Z07` and `Z08` can still be built, but no page or route sends them. The connection itself is [not offered](olis-release-scope.md). |
| OLIS03, automatic polling | An outage raises one alert for each cause, and a target that keeps failing while others are read raises its own. An administrator acknowledges them on the settings page (`admin/olis/alert/acknowledge`). Tests: `OlisPollingIntegrationTest`, `OlisPollingSettingsIntegrationTest`. Polling itself is [not offered](olis-release-scope.md). |
| OLIS04, patient consent | In a message from OLIS the consent marks are `ZPD.3` and `ZBR.1`; `ZBX` has no block indicator. Such results stay readable and are marked. The warnings 320 and 920 are read from every repetition of `ERR.1`. They are notices: OLIS has already left out what it withholds, so what it returns beside them stays readable. FHIR answers are handled the same way: a request marked with `ca-on-lab-ext-record-block` was released, so its results are shown and called sensitive, and only the codes 320 and 920 offer an override. The decision to override, its basis and its reason are recorded before anything is sent. An override is read only from the `ZCO` segment of a CARLOS copy, or from a copy in the earlier layout. |
| OLIS05, provincial segments | They are read at the published positions. `OlisHl7Layout` recognises the two layouts that CARLOS wrote itself. The organism on sensitivity panels, the collector's comment and the test method are read and shown. An organism is named only from a coded result. FHIR reading also covers the conclusion, the document of the whole report, components, several reference ranges, and a notice for a listed result that is missing. |
| OLIS06, chart and inbox | A report is filed in a chart on its own only when health number, birth date, sex and last name agree, and it goes to a clinician by licence number, profession and province. The lab forwarding rules of the clinic apply. See [Which chart and inbox a report goes to](olis-release-scope.md#which-chart-and-inbox-a-report-goes-to). |
| OLIS06, duplicates | A report that a laboratory also sends over its own connection is stored once, whichever comes first, when both copies agree. Copies that differ are both shown. See [A report that arrives twice](olis-release-scope.md#a-report-that-arrives-twice). |
| OLIS07, information given with the order | Values with the result status `Z` are shown apart from the results of the laboratory, in the lab viewer and in print. |
| OLIS02 and OLIS07, preview | The result list can be sorted and filtered by the fields of the preview. There is no filter by performing laboratory, no filter that leaves values out, and no filter on single results. Codes for the two code filters are found by name or code (`olis/codes`). A placeholder stands only for a value that the answer itself calls masked. The preview is lost when the page is left, and after 15 minutes. |
| OLIS08, print | The print takes every report of the search. |
| OLIS09, code lists | An uploaded list may be 20 MiB. Its columns are found by their names, and a file that is not a code list is refused as a whole. The page shows how many codes were loaded and how many rows were left out. |
| OLIS10, transaction log | The log also holds the requesting practitioner (migration `on/V1.0.59.129`; older entries have none) and shows the transaction numbers of the server. Prints, imports, refusals and views of the consent report and of this log are also in the CARLOS audit log. |
| OLIS11, firewall | The exemptions are now `1304-1310`, `1184`, `1185`, `1188`, `1320` and `1099`. |
| Fixtures `hl7-rsp-k11-dsc.hl7` and `hl7-earlier-copy-consent-block.hl7` | These use the earlier CARLOS layout, not the published one. The published layout is tested with the `hl7-published-*.hl7` files, and stored CARLOS copies with the `hl7-stored-copy-*.hl7` files. |
| Fixtures `hl7-consent-block-320.hl7` and `hl7-consent-block-920.hl7` | The published answer (`ERP^Z99`, HL7 2.3.1) to a query whose results OLIS withholds: the code is in `ERR.1.4.1` and no report follows. |

## eReferral and eConsult

Matrix: [`ereferral-econsult-smart-traceability-matrix.md`](security/cleanroom/track2-ereferral/ereferral-econsult-smart-traceability-matrix.md)

| Row | In release 2026.08 |
| --- | --- |
| Outbound PCCG and direct partner transport | CARLOS sends only to an HTTPS address of the partner, with the credential entered in the eReferral settings. Sending through the provincial gateway (PCCG) is not available, and the settings refuse such a path. A revocation notice goes only to the partner address recorded with it. |
| FHIR R4 Direct Messaging | The answer that a patient needs to be seen is read under the published addresses of the Ontario guide 0.11 and the pan-Canadian guide 1.0.0-TU. It is stored, and shown on the referral and in the workqueue. A message is known by its direction, the client id of the application, `MessageHeader.source.endpoint` and `MessageHeader.id`, not by the last alone. A repeat with the same `Bundle.id` gets the first answer again. |
| Mandatory revocation | Revocation also erases the appointments and corrections that a partner sent and the earlier texts of the referral (`appointments_json`, `pending_correction_json`, `earlier_texts_json`). Documents that wait for Ocean are not touched. A notice that cannot be sent is kept for the administrator. |
| Consolidated PDF | The downloaded and printed packet does not list attachments. |
| Redacted analytics (`eReferral MDS`) | There is no setting for it on the page. `ereferral_config.cwm_analytics_enabled` has an effect only when a destination is registered in code, and CARLOS registers none. |
| SMART configuration, signing keys and token exchange | New keys sign with RS256 unless RS384 or ES384 is chosen. The first key is created when SMART is switched on. A replaced key stays published for 65 minutes; an administrator can withdraw a key at once. An identity token returns the `nonce` of its request. It is issued when `openid` was granted, and holds `fhirUser` only when that scope was granted too. A refresh for fewer scopes narrows the access token only. The OpenID configuration is served at `GET /fhir/r4/.well-known/openid-configuration` (`SmartSigningKeyUnitTest`). Without a configured FHIR base address, SMART requests are refused. |
| Atomic revocation | `POST /admin/smart/revokeGrantsOfClient` ends the grants of one application (`targetClientId`); the pages of the administration also end those of one provider, those made through ONE ID, or all. A changed registration ends them by itself. |
| `OneIdReturnDestination.ECONSULT_RESUME` step-up recovery | The session keeps nothing about the patient. Each window keeps a note without a name in its own `sessionStorage` (`share/javascript/econsult-resume.js`). `GET /econsult/resume` sends the window back to `GET /econsult` with the patient number and `resumed=1`, which shows the patient and a Continue button. The launch is prepared when Continue asks `GET /econsult` without `resumed`. Tests: `ContextualLaunchPatientContextUnitTest`, `EConsultPatientContextMessageUnitTest`, `EConsultLaunchPageJspIntegrationTest`, `scripts/econsult-resume.test.js`. |
| SMART-protected FHIR R4 read and search | Besides the scope, CARLOS checks the user's own right to the kind of record and to the patient. Reads, searches and refusals are audited under the patient of the record. References inside a `QuestionnaireResponse` point to the CARLOS records, or keep only the name, identifier and kind of what they named. An active referral with a waiting change is `on-hold`. |
| Administration | An audit page (`admin/ereferral/viewAuditLog`) lists the eReferral and SMART entries. An administrator can switch a SMART application off and on. `smart/denied.jsp` uses no script. `ereferral-ui.js` holds only the confirmation question of the forms, so its content differs from the hash in `seals/batch-11c-postflight-subject.sha256`. |
| Non-colliding routes and Nginx/ModSecurity hardening | Rule `1312` covers everything under `/fhir/r4/`, and rule `1316` is the one for `/smart/consent`. Both, and rule `10092` in `main.conf`, keep these requests out of the firewall's audit log. Rule `1186` covers the message box of the eReferral page. |
| Ontario Flyway migration | `on/V1.0.59.115__keep_ereferral_corrections_and_message_identity.sql`, `on/V1.0.59.116__store_ereferral_appointments.sql`, `on/V1.0.59.119__record_when_ereferral_content_was_applied.sql` and `on/V1.0.59.121__track_late_ereferral_answers.sql` belong to this feature as well. |
