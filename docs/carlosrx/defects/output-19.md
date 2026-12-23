# Rx: A provider who opens a colleague's unsigned prescription gets a signature pad that can only fail

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
When a provider covers for a colleague and opens a prescription that the colleague has not signed, the page offers a signature pad. The covering provider signs and presses "Save". The server refuses, which is right: only the prescriber may sign. The page says "The signature save could not be confirmed", far above the pad and without the reason. The drawing stays on the pad and looks as if it had worked, while the prescription stays unsigned and cannot be faxed.

The same dead end exists when a clinic has switched digital signatures off: the pad is shown, but a signature cannot be stored.

## Steps to reproduce
1. As FAKE provider A, prescribe a drug for a FAKE patient and do not sign it.
2. As FAKE provider B, open Rx for this patient, press "Reprint" and choose the prescription.
3. Draw a signature on the pad and press "Save".

## Expected
No pad. In its place one sentence: "Not signed. Only Dr. A can sign this prescription."

## Actual
The pad is shown. The save is refused (403). The message stands at the top of the window, about 600 pixels above the pad.

## Cause
- The pad is shown for every unsigned prescription when the server setting `rx_signature_enabled` is on, as delivered. The page looks neither at the prescriber nor at the clinic's own switch "Enable Digital Signatures": [ViewScript2.jsp 1836-1855](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1836-L1855).
- The server accepts only the prescriber: [RxRePrescribe2Action.java 458-464](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L458-L464).
- With digital signatures off, the save ends with an error 500 and no signature is stored.
- One general message is used for every failure: [ViewScript2.jsp 1456-1459](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1456-L1459), [ViewScript2.jsp 1526](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1526).

## Acceptance criteria
- [ ] The pad is shown only when the logged-in user is the prescriber and digital signatures are switched on. Otherwise a sentence says who can sign, or that the clinic has switched signatures off.
- [ ] The server still refuses a signature by anyone else.
- [ ] A refused or failed save is reported next to the pad, and the pad shows that nothing was saved.
- [ ] The prescriber sees the pad as today, also when a stamp is on file.
- [ ] `scripts/prescription-signature-playwright-checks.js` gets a case with a second provider and one with signatures switched off.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The case with signatures switched off is read from the code.
- Also on `develop` at `01eeb01d95`: partly. There the pad is hidden when the clinic has switched signatures off, but it is still shown to a provider who is not the prescriber.
- Related: #3330 (closed; the switched-off case, solved on `develop` and not in this release).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the page asks the server what this user may do with this prescription and offers only that, with a reason for what is missing.
