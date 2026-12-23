# Rx: "Print & Add to encounter note" can leave an open chart unable to save its note

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 10](README.md#repair-10). Text checked by a second reader.

## What happens
The chart of a patient is open on a note that is saved but not signed. Rx is open too, but was not opened from this chart. "Print & Add to encounter note" then writes a new version of the note on the server, and the open chart is not told. From then on the chart cannot save: "Save" only says "Failed to save note! 409". In most cases a reopened chart refuses as well, and what was typed last is lost if nobody copies it.

With the new chart (ChartSpace, a preview that each user can switch on) this is the normal way of working, because it has no link of its own that opens Rx.

## Steps to reproduce
1. Open the chart of a FAKE patient, type a note and press "Save" (not "Sign"). Leave the chart open.
2. Open Rx for the same patient from the schedule, the patient search or the master record, not from the chart. Prescribe a drug and press "Save And Print", then "Print & Add to encounter note".
3. Close the second chart window that opens. In the first one, type one more sentence, wait ten seconds and press "Save".

## Expected
The first chart shows the added prescription text, or says in words that a newer version exists and offers to load it without losing what was typed.

## Actual
- "Failed to save note! 409". The request names version 641 of the note, the newest version is 642 (same note).
- "Sign & Save" instead of "Save" replaces the chart by a page with the text and the words "Your note lock has been lost. Please copy your note text, close this window, and reopen the chart."
- The chart stores a draft a few seconds after typing. With a stored draft, the reopened chart shows this old draft and refuses again. "Edit" on the newer version ends in the same message, and no way out was found on the page. Without a stored draft the newer version opens and can be saved, but the last sentence is gone.
- When the note in the chart was never saved before step 2, the visit ends with two notes.
- Two ways work: Rx opened from the classic chart puts the text into the open note. Plain "Print" does not touch the note.

## Cause
- Outside the chart's own Rx window the page sends the text to the server: [ViewScript2.jsp 838-867](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L838-L867).
- The server adds a new version to the note or to its draft: [RxWriteToEncounter2Action.java 186-199](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteToEncounter2Action.java#L186-L199). It updates an open editor only if the request names one, which it does not here: [RxWriteToEncounter2Action.java 135-137](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteToEncounter2Action.java#L135-L137), [RxWriteToEncounter2Action.java 211](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteToEncounter2Action.java#L211).
- The chart still saves on top of the older version. The server refuses that, as it should: [CaseManagementEntry2Action.java 2207-2212](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2Action.java#L2207-L2212).
- The page shows only the number and offers nothing: [newCaseManagementView.js.jsp 3810-3815](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/newCaseManagementView.js.jsp#L3810-L3815).

## Acceptance criteria
- [ ] After "Print & Add" and "Fax & Add", a chart that is open on the same note can go on: it shows the added text and saves. This holds for the classic chart and for ChartSpace.
- [ ] If a note was changed elsewhere, the message says so in words, keeps the typed text on the page, and offers a way to continue.
- [ ] One visit does not end with two notes because of this button.
- [ ] A newer version is still never overwritten.
- [ ] Rx opened from the classic chart still writes into the open note, and plain "Print" still writes nothing into the chart.
- [ ] `scripts/gap-encounter-rx-script-notes-playwright-checks.js` covers both charts with a saved and with a never saved note, and Rx opened from the schedule.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, in the classic chart and in ChartSpace.
- Also on `develop` at `01eeb01d95`: yes, by reading. `RxWriteToEncounter2Action` still updates the editor only when the request names one, and the chart gives the same message.
- Related: #6916 (item W2B-D06-01, the same kind of lasting refusal after deleting an issue), #6864 (rules for note versions), #7318 (open pull request for the new chart; it does not tell a chart that is already open about the added text), and the ticket [list-07](list-07.md) ("Charts: ChartSpace has no way to open Rx or Allergies").
- The planned separate prescribing module (CARLOS Rx) must not copy this: text goes to the chart through the chart's own editor when one is open, and otherwise into a new note; it never changes a note behind an open editor.
