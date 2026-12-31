# Register: what a joined controller does differently

One entry for each answer that is not exactly the old one, with the test that shows it and what a recording can show.

- GR-1 `/admin/SecurityUpdate`: the number of the login may carry a plus sign (`+41`); before, the page answered "failed". `/admin/SecurityDelete`: the number may have spaces around it and a plus sign, and 0 or
  a negative number is answered with "Invalid security identifier."; before, "Security entry not found.". The three operations on one login read its number in one way. No page sends such values.
  Tests: `LoginRecordControllerUnitTest.shouldFindTheLogin_whenItsNumberHasSpacesOrASign`, `shouldDeleteNothing_whenNoLoginHasTheNumber`. Recordings: nothing.
- GR-2 `/billing/CA/ON/ViewGenSimulation` goes. It made a preview of the claims and handed it to the page of `/billing/CA/ON/ViewBillingOHIPsimulation`, which does not show it: that page makes and shows a preview of its own.
  No link, script, document or firewall rule leads to the address. Test: none, the address answers 404 like every unknown one. Recordings: the address itself, if a story opens it directly.
- GR-3 `/billing/CA/ON/ViewInrGenINRbilling`, `/billing/CA/ON/ViewInrOnGenINRbilling`: a refusal speaks the language of the page; before, the first language of the browser. The same holds for the texts that
  `/billing/CA/ON/ViewGenRADesc` makes. Test: `InrBatchBillingServiceUnitTest.shouldSayWhy_inTheLanguageOfThePage` (passed). Recordings: only a phase with a browser in another language.
- GR-4 `/billing/CA/ON/DbManageBillingform{Dx,Premium,PremiumDelete,Delete}`: a write that fails gives the usual 500 page with an incident number; before, 500 with a sentence of its own. Test: `PageExceptionResolverUnitTest`
  (general). Recordings: nothing.
- GR-5 withdrawn: a window that cannot be told to close after the bills are saved (`/billing/CA/ON/ViewInrGenINRbilling`) is logged only, as before.
  Test: `InrBillingControllerUnitTest.shouldReportNoFailure_whenTheBillsAreSavedAndTheWindowCannotBeClosed`.
- GR-6 Twenty-four pages of Ontario billing answer a POST with 405; before, they showed the page: `/admin/GstReport` and, below `/billing/CA/ON/`,
  `ViewBillingONHistory`, `ViewBillingOB2`, `ViewBillingON3rdInv`, `ViewBillingCodeSearch`, `ViewBillingCodeSearchAjax`, `ViewBillingDigSearchAjax`,
  `ViewBillingONDxDesc`, `ViewBillingResearchCodeSearch`, `ViewOnGenRAError`, `ViewBillingClipboard`, `BillingONUpload`, `ViewBillingOBECEA`,
  `ViewInrReportINR`, `InrUpdateINRbilling`, `managePaymentType`, `EditBillingPaymentType`, `ManageBillingformBilltype`, `endYearStatement`,
  `ManageBillingLocation`, `ViewBillingCalendarPopup`, `ViewBillingOHIPsimulation`, `ViewBillingONStatus`, `ViewOnGenRA`.
  Links, menu entries, scripts with GET and redirects open them; no form or script posts to them, and no handler forwards a POST to them. The addresses that keep both methods say why in the Javadoc of their handler.
  Test: the table of the addresses (`PageRouteTableUnitTest`). Recordings: only a phase that posts to every address.
