# Register: what the joined controllers of provider and admin do differently

- GR2-1 `/provider/ViewProviderUpdatePassword`: when a rule is broken, the address of the redirect has `+` for a space in `errormsg`; before, `%20`. Deliberate: the form reads it with `getParameter`, so the user sees the same text.
  Test: `PasswordChangeControllerUnitTest.shouldGoBackToTheForm_whenAPostedValueBreaksARule`. Recordings: the header `Location` of this answer.

## Found, not changed

- `/provider/ViewChangePassword` (`provider/changePassword.jsp`): no page, script or menu leads to it.
- `/admin/LotNrAddRecord`, `/admin/LotNrDeleteRecord`: the messages are in English only, and an empty (not missing) type or lot number is stored; only the script of the form refuses it.
