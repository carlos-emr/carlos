# Rx: When the print window does not load, no message appears, and a second press saves a second prescription

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 7](README.md#repair-7). Text checked by a second reader.

## What happens
"Save And Print" first saves the prescription and then opens the print window. If that window does not load, because of a short network fault or a server error, the user sees an empty white window or nothing at all. Nothing says that the prescription is already saved. The natural next step is to press "Save And Print" again, and that writes a second prescription.

## Steps to reproduce
1. Open Rx for a FAKE patient, add a drug and open the browser's developer tools.
2. Block the address `/rx/viewScript` there and press "Save And Print".
3. Close the empty window, remove the block and press "Save And Print" again.
4. Open Rx again and press "Reprint".
5. As a second case, empty the hidden field `CSRF-TOKEN` before step 2 and do not block anything.

## Expected
A message says: the prescription is saved, the print window could not be opened, try to open it again. A second press opens the same prescription and does not save a new one.

## Actual
- Request lost, or answered with an empty error 500: the window opens white, without a message.
- No token on the page: no window and no message. The reason is only in the browser console.
- In each case the second press made a second prescription. The first one is archived as "represcribed" and stands in the "Reprint" list without a mark.
- If only the inner frame with the prescription is lost, the paper is blank and "Print" stays active. A message appears only after "Print" is pressed.

## Cause
- Every error while opening the window is caught and only written to the console: [SearchDrug3.jsp 2283-2284](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2283-L2284), [SearchDrug3.jsp 2298-2302](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2298-L2302), [SearchDrug3.jsp 2339-2341](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2339-L2341).
- The page sends the request into the new frame and never checks whether a prescription came back: [SearchDrug3.jsp 2304-2325](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2304-L2325).
- The cards stay ready to be saved as a new prescription: [SearchDrug3.jsp 2261-2280](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2261-L2280).

## Acceptance criteria
- [ ] When the print window or its inner frame cannot be loaded, or answers with an error, a visible message says that the prescription is saved and offers to open it again.
- [ ] Opening it again shows the saved prescription. No second prescription is written unless the user changed a card.
- [ ] "Edit Rx", a real correction and a second save still replace the first prescription as today.
- [ ] A browser check blocks `/rx/viewScript`, answers it with an empty 500, and removes the token. It asserts the message and the number of prescriptions. `scripts/rx-double-save-playwright-checks.js` is a good place.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The faults were made in the browser.
- Also on `develop` at `01eeb01d95`: yes, `SearchDrug3.jsp` is the same.
- Related: #6915 (other defects of this page), and the ticket [card-14](card-14.md) ("Nothing says that a prescription was saved, and pressing Save again after printing stores a second one") (the same second prescription when nothing fails).
- The planned separate prescribing module (CARLOS Rx) must not copy this: after a save the page itself says "saved" with the prescription's number, and showing or printing it is a separate step that can be repeated without saving again.
