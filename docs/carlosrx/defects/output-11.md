# Rx: The fax note in the chart names the wrong prescriber and the time when the window was opened

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 11](README.md#repair-11). Text checked by a second reader.

## What happens
When someone faxes a prescription that a colleague wrote and signed, the text for the chart says "prescribed by" and then the name of the person who is logged in. The time in the text is the time when the print window was opened, not the time of the fax. The chart, which is a legal record, then names a prescriber who did not prescribe, at a time when nothing was faxed.

## Steps to reproduce
1. Dr. FAKE-Colleague prescribes a drug for a FAKE patient and signs it.
2. Another provider of the clinic opens Rx for this patient, presses "Reprint" and chooses the prescription. The paper names Dr. FAKE-Colleague.
3. Wait a few minutes, then use "Fax & Add to encounter note" with a stub fax service, never a real one. Read the text in the chart.

## Expected
"... prescribed by" the prescriber on the paper, "faxed by" the person who pressed the button, with the time of the fax.

## Actual
The paper says "Dr. Foxtrot FAKE-Colleague". The text for the chart is `[Rx faxed to  Fax#:  prescribed by FAKE-Doctor, Delta, 23-Dec-2026 01:34 AM]`, with the name of the logged-in user. (No pharmacy was chosen in this check.) 75 seconds later the time in the text was still 01:34.

## Cause
- The name is always the logged-in provider: [ViewScript2.jsp 798](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L798).
- The time is written into the page when the page is made on the server: [ViewScript2.jsp 790](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L790), [ViewScript2.jsp 800](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L800).

## Acceptance criteria
- [ ] The text names the prescriber of the prescription. When another person faxes it, the text names both, each with the right role.
- [ ] The time is the time at which the fax was queued, taken from the server's answer.
- [ ] The name in the text of "Print & Add to encounter note" is right today and stays right. (That button is only offered to the prescriber who has just saved.)
- [ ] `scripts/rx-fax-notes-lock.test.js` or a browser check with a stub fax covers a colleague's prescription and a window that stays open for some minutes.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The page made its text with the network call replaced; no fax was sent.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #3974 (closed; it added the pharmacy's phone number to the same text).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the server writes the chart entry from the stored prescription and the stored fax job, never from text prepared in the page.
