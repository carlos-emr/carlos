# Rx: in the four-part view the second "Hide from CPP" box of an outside drug saves nothing

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The view "Longterm/Acute/Inactive/External" shows a drug from an outside prescriber twice, once under its type and once under "External". Each row has a box "Hide from CPP", which keeps the drug out of the chart. The box in the second row does nothing. It takes the tick, but nothing is saved. The box in the first row saves the change twice and often says that it was not saved, although it was.

## Steps to reproduce
1. In Rx, prescribe a drug for a FAKE patient. Under "more" on the card tick "Prescribed by Outside Provider" and enter a FAKE name. Save.
2. Choose the view "Longterm/Acute/Inactive/External".
3. Tick "Hide from CPP" in the second row of this drug (the last box of the row). Load the page again.
4. Tick the box in the first row.

## Expected
Both boxes save the change once and show the same state.

## Actual
- Step 3: no request is sent, and the box is empty after the reload.
- Step 4: two requests are sent. In 4 of 5 tries the message "The Hide from CPP change was NOT saved" came although it was saved; one of the two requests was answered with a server error.
- In the view "Current", where the drug stands once, 4 of 4 tries sent one request and were right.

## Cause
- The view loads four lists into one page, and an outside drug is in two of them: [`rx-profile-loader.js:5-15`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-profile-loader.js#L5-L15).
- Every row has an id made from the number of the drug, so the page has the same id twice. The script of each row looks its box up by this id and always finds the first one: [`ListDrugs.jsp:427`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L427), [`ListDrugs.jsp:441-450`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L441-L450).

## Acceptance criteria
- [ ] Each box in each view sends one request and shows the stored state. Both rows of one drug change together.
- [ ] No message about a failure when the change was saved. A real failure still gives the message.
- [ ] The other controls of the second row (ReRx, "Del", "Discon", the switch) also act on their own row.
- [ ] `scripts/rx-cpp-visibility-playwright-checks.js` uses this view with an outside drug and counts the requests.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same script.
- Related: #6915 (`MED1-D05-01`: the headings are shifted, so this box stands under "Location Prescribed").
- The planned separate prescribing module (CARLOS Rx) must not copy this: a medication stands once in a view, and a control finds its row by position in the page, not by an id that can exist twice.
