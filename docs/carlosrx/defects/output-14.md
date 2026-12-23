# Rx: After a cancelled print, Rx closes and the chart still says "Prescribed and printed by"

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 10](README.md#repair-10). Text checked by a second reader.

## What happens
"Print & Add to encounter note" writes "Prescribed and printed by" and the user's name into the chart before the print dialog opens. If the user cancels the dialog, for example because the printer is wrong, the text stays in the chart. About one second after the dialog is closed, the whole Rx window closes as well, printed or not. The user has to open Rx again and find the prescription under "Reprint".

## Steps to reproduce
1. Open the chart of a FAKE patient with an open note, and open Rx from it.
2. Prescribe a drug and press "Save And Print", then "Print & Add to encounter note".
3. Cancel the browser's print dialog.

## Expected
The print window stays open, so that the user can choose another printer and print again. The chart does not say "printed" for a print that was cancelled.

## Actual
- The text is already in the note before the dialog opens. After the cancel it still says "Prescribed and printed by FAKE-Doctor, Delta".
- The Rx window closes about one second after the print call has returned. Plain "Print" closes it in the same way. Without pressing either button it stays open.

## Cause
- The text is added first and the print starts afterwards: [ViewScript2.jsp 838-848](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L838-L848), [ViewScript2.jsp 786-787](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L786-L787).
- After the print call the page waits for the focus to come back and then closes the window that contains it: [ViewScript2.jsp 747-755](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L747-L755). A browser does not tell a page whether the user printed or cancelled, so this code cannot know it.

## Acceptance criteria
- [ ] After the print dialog, printed or cancelled, the print window stays open until the user closes it.
- [ ] The text in the chart is right in both cases, for example "Prescribed by" and the name, without the claim "printed". Or it is added after the user has confirmed the print.
- [ ] Pressing "Print" a second time does not add the text twice.
- [ ] A browser check runs both buttons with a print call that returns at once, and asserts that the window is still open and what the note says. `scripts/rx-prescription-lifecycle-playwright-checks.js` expects today that the window closes and is adapted.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, with Rx in its own window. The test browser shows no print dialog; its print call returns at once, as it does after a cancel.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- The planned separate prescribing module (CARLOS Rx) must not copy this: printing never closes anything, and the chart text says only what is certain.
