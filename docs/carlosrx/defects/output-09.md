# Rx: When a fax is refused, the page wipes the reason at once

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 11](README.md#repair-11). Text checked by a second reader.

## What happens
The server checks a prescription fax before it goes into the queue. When it refuses, it writes the reason in plain words, for example that the prescription is not signed or that the pharmacy was changed meanwhile. The page puts the prescription back over this message at once. The user sees a short flicker and an active Fax button, and does not know that nothing was sent, or why.

## Steps to reproduce
Use a test clinic with a stub fax line, never a real one.
1. Open the print window of a signed prescription for a FAKE patient, with a pharmacy that has a fax number.
2. In another window, change that pharmacy's fax number.
3. Press "Fax" in the first window.

## Expected
The reason stays on the page until the user closes it: "Not faxed: ...". Then the user can correct it and fax again.

## Actual
The message is replaced by the prescription. In a check of the page alone, with the refusal text put into the frame by hand and the page's own clean-up run after it, the text was gone after 74 milliseconds. No other message appeared.

## Cause
- The server answers with a text inside `fax-failure`. For the steps above it is "Error: Pharmacy fax changed. Reload the preview.": [FrmCustomedPDFServlet.java 531-536](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L531-L536). Other reasons are sent in the same way, for example: [FrmCustomedPDFServlet.java 169-170](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L169-L170), [FrmCustomedPDFServlet.java 433](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L433), [FrmCustomedPDFServlet.java 517](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L517).
- The page only tests that this element exists. It never reads the text: [ViewScript2.jsp 524-525](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L524-L525), [ViewScript2.jsp 567-570](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L567-L570).
- The clean-up loads the prescription into the same frame again, over the message: [ViewScript2.jsp 1186-1207](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1186-L1207).

## Acceptance criteria
- [ ] After a refusal the server's reason is shown outside the frame, near the Fax buttons, as an alert. It stays until the next fax or until the user closes it.
- [ ] The prescription is still put back into the frame, so that a second try works as it does today.
- [ ] A fax that was queued, and one whose result is not known, behave as before.
- [ ] The test "explicit fax-failure restores controls but fax-success retains the queue lock" in `scripts/rx-fax-notes-lock.test.js` also checks that the reason is on the page.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent: the page half was run by hand, the server half is read from the code.
- Also on `develop` at `01eeb01d95`: yes. The request goes to `/rx/faxPrescription` there, but the page handles a refusal in the same way (`ViewScript2.jsp` lines 529-530, 574 and 1191).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every refusal by the server is shown to the user in words, next to the button, and stays until it is dealt with.
