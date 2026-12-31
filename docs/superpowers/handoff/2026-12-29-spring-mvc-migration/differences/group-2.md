# Register: what the joined controllers of provider and admin do differently

- GR2-1 `/provider/ViewProviderUpdatePassword`: when a rule is broken, the address of the redirect has `+` for a space in `errormsg`; before, `%20`. Deliberate: the form reads it with `getParameter`, so the user sees the same text.
  Test: `PasswordChangeControllerUnitTest.shouldGoBackToTheForm_whenAPostedValueBreaksARule`. Recordings: the header `Location` of this answer.
- Dnew-group-2-1 `/admin/ViewLotNrSearchRecordsHtm`, `/admin/ViewLotNrAddRecordHtm`, `/admin/ViewLotNrDeleteRecordHtm`, `/admin/ViewAdminDisplayMyGroup`, `/provider/ViewProviderChangePassword`,
  `/provider/ViewChangePassword`: a POST is answered with 405; before, it showed the page. Links, menu entries and redirects open these pages, no form or script posts to them, so nobody notices it.
  `/admin/LotNrSearchResults` still answers both, because its form posts the search and the links to further results use GET. So do `/provider/ViewProviderDisplayMyGroup` and `/provider/ViewProviderNewGroup`:
  `providercontrol.jsp` includes them, and an included page is asked with the method of the page around it. Test: the table of the addresses (`PageRouteTableUnitTest`). Recordings: only a phase that posts to every address.
- Dnew-group-2-2 Seven log lines of finished controllers keep the types of the exceptions and the first 32 places in the code of each, but no longer the texts of the exceptions and the names of source files: `/admin/LotNrAddRecord`,
  `/admin/LotNrDeleteRecord` (the database refuses), `/admin/SecurityUpdate`, `/admin/SecurityDelete` (the save, the deletion or its audit entry fails), `/oscarMDS/FileLabs`, `/oscarMDS/FileReport` (a filing is
  refused, or its answer cannot be written). It is the same trace that the page servlet writes. The user sees the same as before. Tests: `shouldLogTheTraceWithoutTheText_…` in `VaccineLotControllerUnitTest`,
  `LoginRecordControllerUnitTest` and `FileLabsControllerUnitTest`. Recordings: the log of a refused filing.

## Found, not changed

- `/provider/ViewChangePassword` (`provider/changePassword.jsp`): no page, script or menu leads to it.
- `/admin/LotNrAddRecord`, `/admin/LotNrDeleteRecord`: the messages are in English only, and an empty (not missing) type or lot number is stored; only the script of the form refuses it.
