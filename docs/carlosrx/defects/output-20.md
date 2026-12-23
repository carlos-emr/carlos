# Rx: The print window is cut off on the right at every screen size

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The print window has a fixed width, and its content is wider. The right part is outside: with a pharmacy shown, the end of the fax warning, about a third of the signature box and the end of the button "Additional Rx Notes". Without a pharmacy, the date and the right border of the prescription are cut. A larger screen or window does not help. The user has to find a scroll bar inside the window to read the warning or to sign.

## Steps to reproduce
1. Open Rx for a FAKE patient with a preferred pharmacy, on a screen of 1366 or 1920 pixels.
2. Prescribe a drug and press "Save And Print".
3. Read the yellow fax warning and look at the signature box.
4. Do the same for a FAKE patient without a pharmacy and look at the date on the prescription.

## Expected
The whole prescription, the warning, the notes and the signature box can be seen without scrolling sideways, at least from 1366 pixels on.

## Actual
The frame is 946 pixels wide and its content 1,124 pixels, in a browser window of 1027, 1366 and 1920 pixels alike. The warning ends in "because no pharmacy fax n".

## Cause
- The page writes a fixed width on the window: [SearchDrug3.jsp 2326-2327](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2326-L2327).
- When a pharmacy is shown, the page inside asks for a wider window with a style class, but the fixed width wins: [ViewScript2.jsp 1637-1645](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1637-L1645).
- The signature box has a fixed width of 500 pixels beside a prescription of 420 to 600 pixels: [ViewScript2.jsp 1549-1550](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1549-L1550), [ViewScript2.jsp 1850](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1850).

## Acceptance criteria
- [ ] In browser windows of 1027, 1366 and 1920 pixels nothing is cut off on the right, with and without a pharmacy, signed and unsigned.
- [ ] In a narrower window the parts stand below each other. No sideways scrolling is needed to read the warning or to sign.
- [ ] The printed paper keeps its size.
- [ ] A browser check compares the width of the content with the width of the frame, for example in `scripts/rx-preview-pharmacy-playwright-checks.js`.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same values.
- The planned separate prescribing module (CARLOS Rx) must not copy this: the print step is a normal page that adapts to the window, with no frame inside a frame and no fixed widths.
