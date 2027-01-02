# Messages, ticklers, preventions, vaccine catalogue, review of telephone numbers

The addresses `/messenger*`, `/tickler/*`, `/prevention/*`, `/cvc` and `/admin/phoneReview` of the module "rx". The operations stand in the table of the module
(56 rows with these addresses): old address and parameter, new address, right, callers. Classes are named here without their package
`io.github.carlos_emr.carlos`; pages lie below `src/main/webapp/WEB-INF/jsp`.

## State

Finished, but **its tests have never run** (they waited for a place until the end): the administration of the messenger, three commits:
- `refactor(messenger): give each operation of the messenger administration its own address`: `messenger.config.pageUtil.MessengerGroupController` replaces `MsgMessengerAdminController`
  and `MsgMessengerCreateGroupController` with their forms. `/messenger` (GET) is the page; POST `/messenger/AddMember`, `RemoveMember`, `RemoveGroupMember`, `CreateGroup`, `RenameGroup`,
  `DeleteGroup`. `/messenger/AddGroup` is gone. `MessengerGroupManager.renameGroup` writes the name and the address book in one transaction. Page, menu, five scripts and `moved-operations.tsv` follow.
- the merge of the base, and `test(messenger): the tables of addresses and form fields after the change of the messenger administration`.

Known: main and test sources compile; Checkstyle and all checks that run before a push pass (encoders, page addresses, text keys, licences, integrity values, test names …); 20 node tests of the changed scripts pass;
`page-routes.tsv` and `page-data.tsv` were written from the compiled classes and read. The comparison with the recordings of the old version needs no line for this portion: only moved operations changed.
To run first: `MessengerGroupControllerUnitTest`, `MessengerGroupManagerMembershipUnitTest`, `MessengerRoutesTest`, `GroupsDaoIntegrationTest`, `MsgAddressBookMakerTest`, `MovedOperationsUnitTest`,
`MutatorActionGetRejectionContractUnitTest`, `HttpMethodGuardFilterUnitTest`, `Consolidated3043FieldShimRegressionUnitTest`, `ReturnedOutcomesUnitTest`, `PageControllerWiringUnitTest`, `PageRouteTableUnitTest`,
`PageDataUnitTest`; browser check: `scripts/messenger-group-admin-playwright-checks.js`.

Answers that changed with it (for the list of changes):
- `method=remove` was three operations told apart by which field was missing: a lost `member` deleted the group, a lost `group` took the provider out of all groups. Now each address needs its fields: otherwise 400, nothing changes.
- Bad input is 400 as before, with the general error page instead of `{"success":false,"reason":"invalid"}`; the page never read the reason. 200 for an added member and 409 (`duplicate`, `children`) keep their JSON.
- Renaming (no button leads there): the page came without its lists, now a redirect to `/messenger`; fields `group` and `groupName`. The name no longer stays when the address book fails.
- `/messenger/AddGroup` with `type2=1` also wrote the address book, `CreateGroup` does not, as `method=create` did not. Nothing reads the stored address book.

## Not finished

Everything else is as it was in the base; nothing half converted is on the branch. Open: 44 of the 56 rows. For the next portion there are drafts (`drafts/rx-2/`), never compiled.

## Next steps

**1. Message lists and one message.** Two controllers in `messenger.pageUtil`, and one small class:
- `MsgSessionBeanResolver` (component): makes the session value `msgSessionBean` (number and name of the user) if it is missing or belongs to somebody else. The compose page, the page after sending and the attachment windows
  go to `/index`, which is the sign-in page, when it is missing. That is a real defect: open a message from the chart in a session in which the messenger was never open, then its PDF window. Test first.
  The same lines stand in `MsgSendDemographicMessageController` and `MsgTransferPostItemsController`.
- `MessageListController`, all that answers with a list: `/messenger/DisplayMessages` (GET, POST, refuses `btnDelete`, `btnRead`, `btnUnread`), `ArchiveMessages`, `MarkMessagesRead`, `MarkMessagesUnread`, `ReDisplayMessages`, `DeleteMessage`,
  `DisplayDemographicMessages` (GET, refuses `messageNo`), `UnlinkDemographicMessages`. It replaces `MsgDisplayMessages`, `MsgDisplayDemographicMessages` and `MsgReDisplayMessages`.
  - Prepare the list before the change, so that a refused chart (404) changes nothing. Read `boxType`, `demographic_no`, `searchString`, `btnClearSearch` with `request.getParameter`, as the JSP does, not with a form record:
    a record joins several values of one name, the JSP takes the first, and both must mean the same patient.
  - The status of several messages belongs into `MessagingManager`, without a transaction around all of them: one message that fails must not hold back the others. The page only looks whether `updateFailureCount` is empty.
    No row for a message is no failure; rows only at another clinic are one. Unlinking several messages is one transaction (`MessengerDemographicManager`), after the check that every message is the user's own.
  - `MsgBulkOperationHelper` stays until the compose controller no longer calls it (archive after sending; its test mocks it statically).
- `MessageController`: `/messenger/ViewMessage` (GET, refuses `linkMsgDemo`), `LinkMessageToDemographic` (POST, then a redirect to the message), `ReplyToSender`, `ReplyToAll`, `ForwardMessage` (GET and POST: a reload asks again with GET),
  `ViewMessageByPosition` (GET). It replaces `MsgViewMessage`, `MsgViewMessageByPosition` and `MsgHandleMessages`; `ImportDemographicController` goes.
  - Nobody reads the model values `viewMessagePosition`, `orderBy`, `viewMessageIsLastMsg` and the session value `today`; `viewMessageNo` equals `viewMessageId`. They go, with the check of `messagePosition` and `orderBy`.
  - A message seen through the chart shows only this patient and is not marked as read; one from the box of sent messages (`boxType=1`) is not marked either.
  - `ViewMessageByPosition` fails (500) for the orders `status`, `linked`, an unknown and an empty one; read in the code, so a failing test comes first. Put the query beside `MsgDisplayMessagesBean.estDemographicInbox` with the same order and select list; a failed query stays a 500.
- Pages: `ViewMessage.jsp` (form address `/messenger/ReplyToSender`, a `formaction` on each button instead of its name; `carlosPostForm('LinkMessageToDemographic', …)`), `DisplayMessages.jsp` (buttons twice, `formaction` with the query of the form),
  `DisplayDemographicMessages.jsp` (form address; the sort links stay). `CreateMessage.jsp` keeps the answered message in the address for a reload: decide by the parameter `messageNo`, not by `archiveMessageId`, which is also set after a failed send.
- `scripts/messenger-view-message-body.test.js` reads the source of `MsgHandleMessagesController.java`. The buttons are found by name in `messenger-inbox-actions`, `messenger-select-all`, `messenger-recipient-isolation`,
  `chart-message-followups` and `messenger-demographic-link` (`…-playwright-checks.js`): use `button[formaction*="…"]`. `assertRefused` of `scripts/lib/playwright-harness.js` takes a 404 for a wrong address.
- Keep what these tests prove: `MsgSavedMessageAuthorizationUnitTest`, `MsgHandleMessagesController…UnitTest` (three), `MsgViewMessageController…` (two), `MsgDisplayMessagesControllerTest`, `MsgDisplayDemographicMessagesControllerUnitTest`,
  `MsgReDisplayMessagesControllerTest`, `MsgViewMessageByPositionControllerUnitTest`, `MsgBulkOperationHelperTest`. The tests of the HTTP method alone go.
- `Consolidated3043SpringLifecycleIntegrationTest` names `MsgDisplayMessagesController`; `Consolidated3043FieldShimRegressionUnitTest` counts classes: lower the number with each one that goes.

**2. Attachments:** `/messenger/Doc2PDF` and `/messenger/PreviewChartItem` go into the controller of the attachments when the one-page classes of the messenger are joined. `generatePreviewPDF.jsp` sets `form.action` instead of `isPreview` and
`previewItem`; `MessengerJspRouteMigrationTest` holds both the field and the address. `/messenger/PreviewPDF` is taken: the page that chooses.

**3. Ticklers:** the loop over the ticked ticklers stands in `DbTicklerMain` and `DbTicklerDemoMain`: one method of a service, four handlers (`CompleteTicklers`, `DeleteTicklers`, `CompletePatientTicklers`, `DeletePatientTicklers`), each back to its list with the
parameters of today (`scheduleNav`, `failCount`, sort; `demoview`, `parentAjaxId`, `updateParent`). The hidden `submit_form` goes, the question before deleting stays. Without a known `submit_form` ticked ticklers became active again; this ends with the two old addresses.
`EditTickler` and `EditTicklerTextSuggest` become independent; each still accepts its own `method` value and refuses the other one with 400. The wrong `creation_date` after an edit (the column updates itself) needs a migration and is not part of this work.

**4. Preventions:**
- `AddPreventionController`: three handlers (`AddPrevention`, `AddPreventionAndSubmit`, `DeletePrevention`) that share the check of the chart, the claim of the form, the lock of the pregnancy, the transaction and the audit. `AddPrevention` must refuse `delete`.
  The button "Save & Submit" is translated in es, fr, pl, pt_BR, the code compares the English text: solved by the address, needs a test. The button needs an id: 14 browser checks find it by its name. `form/formRhImmuneGlobulin.jsp` deletes too.
- Defect to repair, test first: for a patient with the consent `dhir_non_ispa_consent` the prevention is saved and the answer is 500. `prevention/review.jsp:284,294,1067-1069` calls `toInstant()`, but `AbstractFhirMessageBuilder:137` sets a `java.sql.Date`,
  which has none. Use `java.util.Date` in the builder; in the page ask for the missing date first and read both by `getTime()`. `DhirReviewJspBrowserIntegrationTest` uses `java.util.Date` and sees nothing: test with a message of the real builder.
- The two settings pages save inside the JSP (`PreventionManager.jsp:111-147`, `PreventionListManager.jsp:99-101`). The code moves into three handlers; 409 for an old `revision` stays; the numbered fields `onOff<n>` are read from the request.
  Decided: one controller for the five handlers, `prevention.web.PreventionSettingsController`.
- `/cvc` becomes `/prevention/FindVaccines` and `/prevention/FindVaccineLots` in `VaccineCatalogueController`. It refuses in its own form (JSON, 401 and 403), so the right is asked in the handler (`@RequiresSignIn` with the reason).

**5. `/admin/phoneReview`** (GET, still accepts `method=view`) and `/admin/phoneReviewMarkSeen` (POST).

**6. Firewall** (`debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`): rule 1117 names `prevention/(?:AddPrevention|AddPreventionAndSubmit|DeletePrevention)`; rule 1099 gets `prevention/AddPreventionAndSubmit|prevention/DeletePrevention`.
The messages and the ticklers of this list need no change. `ClinicalProseWafExclusionRegressionTest` and `scripts/waf/check-clinical-policy.py` hold the rules.

Kept exactly, because other systems, installed eForms or stored settings use them: `/prevention/ViewPreventionIndex?demographic_no=`, `/tickler/ViewTicklerDemoMain?demoview=`, `/messenger/DisplayDemographicMessages?demographic_no=`, `/messenger/SendDemoMessage?demographic_no=`.
`HttpMethodGuardFilter` refuses GET on names that begin with add, save, delete, update: a page needs another name.

## Found, not changed

Read in the code, not tried on a running system.

- `messenger/data/ContactIdentifier.setCompositeId(String)` loses the clinic location of an identifier with four parts.
- `messenger/DisplayDemographicMessages.jsp`: the link "all messages" of the patient's list leads to the inbox.
- `MessagingManagerImpl.setMessageRead` asks `_msg` update: a user who may only read messages gets a 403 when he opens one from his inbox.
- `MsgDisplayMessagesBean.getOrderBy` fails on an empty text; the list is then shown empty.
- `scripts/gap-provider-messenger-write-to-encounter-playwright-checks.js:49,73`: the audit text is stored data and stays `MsgWriteToEncounter2Action`; check that the script expects it.
- Nothing reaches: `/messenger/RenameGroup`, `/messenger/Transfer/SelectItems`, `/messenger/Transfer/PostItems`, `/tickler/AddTickler`, `/tickler/ViewIndex`; `MessengerGroupManager.replaceGroupMembers`, `MsgMessengerGroupData`, `MsgAddressBook`.
