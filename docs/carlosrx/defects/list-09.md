# Rx: in a wide window the Discontinue box opens partly or wholly outside the page

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 6](README.md#repair-6). Text checked by a second reader.

## What happens
Rx opens in a small window, and there the box that asks why a drug is stopped fits. When the window is maximized on a wide screen, the box opens too far to the left. In a window of 1920 pixels a part of it is cut off, with half of the "Cancel" button. At 2560 pixels the reasons and both buttons lie outside the page, so the drug cannot be stopped there with the mouse. The label "Reason" also stands behind its list, right before the label "Comment:".

## Steps to reproduce
1. Open Rx for a FAKE patient with one drug, and make the window 1920 pixels wide, then 2560.
2. Click "Discon".

## Expected
The whole box is visible, near the drug that was clicked.

## Actual
| Window width | Left edge of the box (it is about 400 pixels wide) |
| --- | --- |
| 1024 | 132 pixels from the left |
| 1366 | 84 pixels from the left, about 400 pixels away from the link |
| 1920 | 47 pixels outside |
| 2560 | 206 pixels outside; only a part of the comment field can be seen |

## Cause
- The page moves the box to the left of the click by the width of the medication list minus 400 pixels. The wider the window, the further away it lands, and nothing keeps it on the page: [`SearchDrug3.jsp:2082-2091`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2082-L2091).
- The same number is meant to be its width, but the style sheet always sets 400 pixels: [`SearchDrug3.jsp:2108-2111`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2108-L2111), [`searchDrug3.css:435-441`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/searchDrug3.css#L435-L441).
- The style sheet switches off every line break on the page, also those between the labels and fields of this box: [`searchDrug3.css:22-24`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/searchDrug3.css#L22-L24).

## Acceptance criteria
- [ ] From 1024 to 2560 pixels, and in a long list that is scrolled down, the whole box is inside the window and near the row.
- [ ] Reason and comment each have their label in front of the field or on a line of their own.
- [ ] Unchanged: the box names the drug.
- [ ] `scripts/rx-discontinue-actions-playwright-checks.js` measures the box at 1024, 1366, 1920 and 2560 pixels.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #6915 (`MED1-D05-02`: the same box keeps the reason of the last drug).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the reason is asked in the standard dialog of the page, which keeps itself inside the window.
