# on-billing: Ontario billing

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- on-billing-1 `/billing/CA/ON/OnAddEdit3rdAddr` (editor of the bill-to addresses), save of an address that the search has found, with a missing or unreadable `id`. Before 500, now 400; nothing is written in either case.
  Addresses: `/billing/CA/ON/OnAddEdit3rdAddrSave`. Test: `ThirdPartyAddressControllerUnitTest`. Recordings: not seen (no story sends such an `id`).
- on-billing-2 `/billing/CA/ON/ViewOnSearch3rdBillAddr` (window in which a bill picks a bill-to address). "Previous Page" and "Next Page" lead to the neighbouring pages of the result. Before, both sent the search
  form of the top without its keyword, and with a script error, because the buttons were named `submit`. "Results based on keyword(s)" and "No results were found" appear only after a search. An address without a postcode
  has its phone number on a line of its own. The fields `param2`, `orderby`, `limit2` and `submit` are gone: no page ever opened the window with `param2`. `limit1` that is no number: before 500 or page 1, now 400.
  Test: `OnThirdPartyBillingAddressSearchViewModelAssemblerUnitTest`, `ThirdPartyAddressPagesJspIntegrationTest`. Recordings: the page itself, in every phase that opens it.
- on-billing-3 `/billing/CA/ON/AddEditServiceCode` (OHIP service codes and their fees). "Save" and "Add Service Code" work in every language: before, the translated text of the button was compared with the English one, so in
  French, Spanish, Polish and Portuguese nothing was saved (#7101). A refusal is red (`alert-danger`; the class `alert-error` does not exist), names the code and leaves it in the box. After the refusal of a date that is taken the
  fields hold what was typed: beside a percentage the fee stays empty, before it became `.00` and the page refused the next Save. An entry without a termination date shows 9999-12-31, before nothing, and Save then stored none.
  An entry number that cannot be read: before 500 (save) or a message (choose), now 400. Search, Entry, Save and Add answer GET with 405.
  Addresses: `/billing/CA/ON/AddEditServiceCode{Search,Entry,Save,Add}`. Test: `ServiceCodeControllerUnitTest`, `ServiceCodePersisterUnitTest`, `AddEditServiceCodeViewModelAssemblerUnitTest`, `ServiceCodePagesJspIntegrationTest`.
  Recordings: the page after every search and save (form, colours).
- on-billing-4 `/billing/CA/ON/ViewBillingONEditPrivateCode` (private service codes of the clinic). Changing or deleting a code that is no longer there says so; before, "is updated" and "is deleted" were shown although nothing had
  happened. Refusals as in on-billing-3. A code without a stored GST flag shows the box without a tick.
  Addresses: `/billing/CA/ON/BillingONPrivateCode{Search,Save,Add,Delete}`. Test: `PrivateServiceCodeControllerUnitTest`, `ServiceCodePersisterUnitTest`, `BillingOnEditPrivateCodeViewModelAssemblerUnitTest`, `ServiceCodePagesJspIntegrationTest`.
  Recordings: as on-billing-3.
- on-billing-5 `/billing/CA/ON/ViewBillingONFavourite` (favourites, "super codes", of the billing form). A share typed as `.85` is stored as `0.85`, nothing else is changed in a number: before, a new favourite with the share `100` was
  stored with `1000`. Diagnoses are stored also when the first box is empty. A search without a name asks for one. A name found in another spelling ("flu" for "Flu") can be saved. A name that somebody else has added since the search
  is refused, before there were two favourites of this name. The page checks all twelve rows for a valid code, before ten.
  Addresses: `/billing/CA/ON/BillingONFavourite{Search,Save,Add,Delete}`. Test: `BillingFavouriteControllerUnitTest`, `BillingFavouriteServiceUnitTest`, `BillingOnFavouriteViewModelAssemblerUnitTest`,
  `BillingFavouritePageJspIntegrationTest`. Recordings: the window (names of the fields and buttons).
- on-billing-6 `/billing/CA/ON/billingON3rdPayments` (payments window of a third-party invoice). Amounts carry `$` whatever language the server runs in; before, the currency sign of the server's own language. An invoice with a
  stored fee that is no number shows that row with "Amount unreadable"; before, the whole window was a failure page. A row whose service somebody has removed since is refused and nothing is recorded; before, the row was
  left out without a word and the rest of the payment recorded. The same goes for a row with an unknown kind of payment. A payment number that cannot be read: before the empty payments page with status 200, now 400; a payment
  that does not exist: before the same, now 404. A deletion ends with a redirect to the window, so a reload does not send it again. The list answers only GET.
  Addresses: `/billing/CA/ON/billingON3rdPayments{Save,View,Delete}`. Test: `BillingOnPaymentsControllerUnitTest`, `BillingPaymentSaveServiceUnitTest`, `BillingOnThirdPartyPaymentsViewModelAssemblerUnitTest`,
  `BillingOnThirdPartyPaymentDetailsViewModelAssemblerUnitTest`, `BillingOnPaymentsPagesJspIntegrationTest`. Recordings: the window (names of the fields), the window of one payment.

## Found, not changed

- `/billing/CA/ON/AddEditServiceCode`: a percentage fee is stored with the amount `.00` and shown so, and the page refuses Save until the user clears the amount (#7168).

## Nothing reaches it

- `/billing/CA/ON/billingON3rdPaymentsDelete`: the payments window has no button for it.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/billing/CA/ON/ViewBillingON3rdPayments` | opened `billingON3rdPayments` | nothing | `/billing/CA/ON/billingON3rdPayments?billingNo=` | none: no page, script or document names it |
| `/billing/CA/ON/billingON3rdPayments?method=viewPayment` | one payment as JSON | nothing | `/billing/CA/ON/billingON3rdPaymentsView?billPaymentId=` | none: it served the window before `viewPayment_ext` |
