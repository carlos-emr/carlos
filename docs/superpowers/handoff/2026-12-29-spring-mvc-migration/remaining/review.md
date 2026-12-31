<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# What the last reviews found, and what nobody has read a second time

31 December 2026. Three reviewers read what was joined after `e8ea1d6a0a9`, each a part that somebody else had written. They read code and compared each old operation with its new handler; they built and ran nothing. **All three approved. No critical and no important finding.** What follows is small and not repaired yet, unless it says so.

## To repair (small)

| Where | What |
|---|---|
| `WEB-INF/jsp/rx/CopyFavorites2.jsp:118`, `carlosrx/CopyFavorites2.jsp:126` | "Save sharing preference" is the first submit button now, so Enter in the form stores the choice. Before, Enter only loaded the list again. See [enter-key.md](enter-key.md) |
| `prescript/web/CopyFavoritesController.java:118,126` | After "Save sharing preference" the list of the chosen prescriber is gone. Before, it stayed |
| `messenger/pageUtil/MessageListController.java` | `unchanged` stays in the address, so opening the list again repeats the message about messages that were not changed |
| `billings/ca/bc/wcb/WcbReportForm.java` | An empty `w_duration=` is stored as 1; it was refused with 400. The page cannot send it. Refuse it, with a test |
| `eform/service/EFormLibraryService.java` (`Template.putInto`) | The page of the eForm editor has no field `formFileName`, so each save there empties `eform.file_name`: the file icon goes from the library and the export takes another name. The release does the same. Keep the stored name when none is sent; the unit test posts a field that no page sends |
| `WEB-INF/jsp/eform/partials/upload.jsp` | After a refused upload all fields are empty. Worth filling them from the form object |
| `eform/web/EFormGroupController.java` (`removeForm`) | `fid=0` is accepted and removes the marker of an empty group. No page sends it |
| `docs/ui-tests/playwright-coverage-plan-2026.08.md:504` | Names `ScatterPlotChartServlet` as something to test |
| `schedule/workspace` | Two lines had converted these five classes. The version with forms and a validator stayed (`1ad459a1737`); nothing of the other one is missing by its tests, but nobody compared the two line by line |
| WAF rules 1050 and 1119 | The comment at 1050 names `_eform` write, the code asks `_admin.eform` or `_admin` write. 1119 has no sender any more |
| `RxEncounterNoteServiceIntegrationTest` | Proves the way back only for a new note, with a mocked draft store. A case for a new version of a stored note is missing |

## Older defects that the reviews met (the release has them too)

- Two people correct the same WorkSafeBC claim: the second save overwrites the first without a word. Adjust Bill has `correctionVersion` for this.
- A double click on Save, Save and Close or Save and Bill of a WorkSafeBC report stores two reports. `FormSubmissionGuard` is the answer.
- "Go Back" of a saved WorkSafeBC bill opens the report without a patient, which is a 400 (`billingCreated.jsp:601`).
- Filing an incoming document writes document, routing, link and note without a common transaction (`unfinished-writes.txt`).
- Two requests at the same moment can both store a new note from the same draft of the encounter (`RxEncounterNoteService.append`).

## Settled

- `RxRePrescribeControllerUnitTest`, case 5: the changed fixture hides no change of behaviour. The old test did not look at the directions in this case.
- The two removed addresses (`/servlet/OscarDownload`, the scatter chart): no caller in CARLOS, its sister repositories or 554 eForm archives.
- The commit text of `b40c94121f0` says that the old controller wrote four records without a transaction. It had one.

- `/billing/CA/BC/ViewGenTA` in `frozen.tsv` has no route any more: it was only the inner step after the upload of a remittance, which `POST /billing/CA/BC/TeleplanReportUpload` does now (`Dnew-bc-commn-47`). The three names `form/formmh…print` of WAF rule 1099 are answered through the closed list in `FormViewRoutes`.

## Nobody has read these a second time

1. **Saving a chart note** (`6ac0ecd8b80`, 184 files): the largest and most delicate change of all. The places to look at are named in [chart.md](chart.md). Do this first.
2. **The eForms of a patient** (joined by `e642373fc33`, 110 files): saving, showing, attaching. Conflicts with the fax and e-mail addresses were settled by hand in `AddEFormController` (`prepareFax`, `prepareEmail`).
3. **Previews, attachments and the routing of an upload** (`eb8a7243cf8`).
4. **Joined last, without any reader:** reports, registry windows, prevention pages and the schedule workspace (`b61468f6f89`), the Inbox Hub (`f6fecb5384f`), Adjust Bill and Bill Status (`8709e45a8cc`).
5. The last commits of the schedule and the fax page of a document, from before `e8ea1d6a0a9`.
6. In the three parts that were reviewed: most unit tests (whether a removed test has a successor), the changed browser checks, `scripts/waf/check-clinical-policy.py`, the boxes of `billingTeleplanCorrectionWCB.jsp` between lines 102 and 520 one by one, response headers of pictures and PDFs compared with the old servlets, the document JSPs line by line.
