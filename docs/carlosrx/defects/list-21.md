# Rx: opening Rx from the schedule search replaces another patient's open chart without a question

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 7](README.md#repair-7). Text checked by a second reader.

## What happens
The search box on the schedule offers "M", "E" and "Rx" beside each patient found. All three open in one and the same window, whatever the patient. A doctor who has the chart of one patient open and then clicks "Rx" for another patient loses the first chart. The window with the note of patient A suddenly shows the prescriptions of patient B. No question comes, also when there is new text in the note, and what was typed in the last seconds is lost.

## Steps to reproduce
1. On the schedule, type the name of a FAKE patient in the search box and click "E" beside the patient. The chart opens.
2. Type a sentence in the note.
3. Go back to the schedule, search another FAKE patient and click "Rx".

## Expected
Rx opens in a window of its own. The first chart stays open with the typed text.

## Actual
Rx of the second patient stands in the window of the chart, without a question. The chart stores a draft every five seconds: a sentence typed seven seconds before the click came back when the chart was opened again, a sentence typed just before the click was gone.

Two more places behave like this:
- The results of the patient search open the master record (the patient's number) and Rx of all patients in one window. Rx of one patient was replaced by Rx and then by the master record of another. When Rx of the first was opened again, the staged drug was still there, the typed directions were not.
- When a user has set "Schedule Navigation" to "Popups" in the preferences, "Msg" and "Consultations" on the schedule replace an open Rx window, with the same loss. With the supplied setting, "Same tab with schedule menu", they do not.

## Cause
- The quick search opens everything with `popupPage`, which has one fixed window name. Only the setting "Tabs" opens a new tab each time (read in the code): [`appointmentprovideradminday.jsp:2751-2767`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp#L2751-L2767), [`schedulePage.js.jsp:510-520`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/schedulePage.js.jsp#L510-L520).
- The patient search has one window name for all patients and all its links except the chart: [`demographicsearchresults.jsp:197-205`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/demographicsearchresults.jsp#L197-L205). So has the schedule for Rx, messages and consultations: [`schedulePage.js.jsp:617-621`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/schedulePage.js.jsp#L617-L621).
- The chart asks before it is left only while a note is being saved, not for typed text: [`newCaseManagementView.js.jsp:5812-5817`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/newCaseManagementView.js.jsp#L5812-L5817).
- The Rx link of the legacy chart does it right, its window name contains the patient's number: [`EctDisplayRx2Action.java:64`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayRx2Action.java#L64).

## Acceptance criteria
- [ ] In the schedule search, the patient search and the schedule, the window name contains the kind of page and the patient. Rx, chart and master record never replace each other, and two patients never share a window.
- [ ] Messages and consultations do not replace Rx.
- [ ] The same link for the same patient still brings the open window to the front, and "Tabs" still opens a new tab.
- [ ] To decide: when a chart or Rx page with text that is not stored yet would be left, the browser asks, or the text is stored first.
- [ ] `scripts/schedule-quick-search-appointment-playwright-checks.js` opens the chart of one patient with typed text, then Rx of another, and finds both windows.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same window names at shifted lines.
- Related: #7315 (item 16, windows between lab and chart), #7331 ("Draft recovery": the last words before a chart is closed).
- The planned separate prescribing module (CARLOS Rx) must not copy this: its window name contains the patient number, no other page uses that name, and leaving with unsaved work asks first.
