# Rx: "Print" ignores the page size box, which starts with A4, and Preferences do not offer Letter

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The print window has a box "Page size" directly above the "Print" button, but "Print" ignores it. Only a fax uses it. The box starts with "A4 page", which is not the usual paper in Canada. In Preferences the user can choose Default, A4 or A6, but not Letter, so a clinic has to change the box for every fax. Half letter, the usual prescription size, is not in the box; it is only reachable by pressing the Rx logo on the paper.

## Steps to reproduce
1. Open Rx for a FAKE patient, prescribe a drug and press "Save And Print".
2. Look at the box "Page size:". Choose A4, then A6, then Letter, and press "Print" each time.
3. Open Preferences, section "Prescriptions", and look for Letter under "Rx Page Size".

## Expected
The chosen size is used for every output, or the box says that it is for the fax only. Letter is the start value and can be saved as the user's preference.

## Actual
- With A4, A6 and Letter the same page of the same size goes to the printer (box of 431 x 500 pixels, no paper size given).
- The box starts with "A4 page"; "A6 page" and "Letter page" follow. Preferences offer Default, A4 and A6.

## Cause
- The size is read only for the PDF: [ViewScript2.jsp 462](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L462). In this window only the fax and the Rx logo make a PDF, and the logo always asks for half letter: [ViewScript2.jsp 1347](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1347), [ViewScript2.jsp 453](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L453). "Print" prints the preview as it is: [ViewScript2.jsp 747](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L747).
- The list is fixed, starts with A4 and has no half letter: [ViewScript2.jsp 158-165](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L158-L165).
- The preference offers only A4 and A6: [providerpreference.jsp 829-833](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp#L829-L833). "Default" is stored as empty, and then the first entry, A4, is shown: [ViewScript2.jsp 1697-1702](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1697-L1702).

## Acceptance criteria
- [ ] The chosen size is used by print, PDF and fax. If "Print" cannot use it, the box is named "Fax page size" and stands with the fax buttons.
- [ ] The box and the preference offer the same sizes, with Letter and half letter. Without a preference the box shows Letter.
- [ ] A saved preference of A4 or A6 still works.
- [ ] A browser check covers the start value, a saved preference and the size of the PDF. `FrmCustomedPDFServletUnitTest` keeps its tests for the page sizes.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; its use of the size is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the same lists.
- The planned separate prescribing module (CARLOS Rx) must not copy this: paper size is a personal preference with Letter as the start value, and print, PDF and fax all use it.
