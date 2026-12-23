# Charts: Medications and Allergies keep the old list after a change in Rx or Allergies

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 12](README.md#repair-12). Text checked by a second reader.

## What happens
A doctor has a patient's chart open, opens Rx from it, prescribes or stops a drug and goes back to the chart. The "Medications" box still shows the list from before. The same happens with the "Allergies" box after a change in Allergies, and in both charts, the legacy chart and ChartSpace. Nothing says that a box is out of date. The doctor can write the note or advise the patient from a list that is no longer true.

## Steps to reproduce
1. Open the legacy chart of a FAKE patient. Click the heading "Medications", prescribe a drug, press "Save" and close Rx.
2. Look at the "Medications" box of the chart, which is still open.
3. Do the same with "Allergies" and a new FAKE allergy.
4. Repeat this with the patient open in ChartSpace as well (Preferences > eChart > "Open Charts in ChartSpace (Preview)").

## Expected
Both charts show the change within a few seconds, without loading the page again. The description of ChartSpace plans it so: "A box reloads by itself after something is added" ([`README.md:33`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/docs/chartspace/README.md#L33)).

## Actual
Both boxes stay as they were: 4 seconds after the save, 3 seconds after a stop, and 5 seconds after the window was closed. Only a reload of the chart shows the change. When `reloadNav('Rx')` or `reloadNav('allergies')` was called by hand, both charts were right within 3 seconds.

## Cause
- No page of Rx or Allergies tells the chart about a change. The tickler pages show how it is done: [`ticklerAdd.jsp:589-597`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp#L589-L597).
- The legacy chart can also reload a box when the window opened from it is closed. Preventions switch this on, Medications and Allergies do not: [`EctDisplayPrevention2Action.java:112-113`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayPrevention2Action.java#L112-L113), [`EctDisplayRx2Action.java:63-73`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayRx2Action.java#L63-L73), [`EctDisplayAllergy2Action.java:62-70`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayAllergy2Action.java#L62-L70).
- ChartSpace already listens for such a message: [`chartspace.js:1740-1752`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/chartspace/chartspace.js#L1740-L1752). The legacy chart listens for ticklers only: [`encounterLayout.js:159-172`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/encounterLayout.js#L159-L172).
- For the fix: `reloadNav` posts a message itself, so a listener in the legacy chart that calls it would start an endless loop: [`encounterLayout.js:138-157`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/encounterLayout.js#L138-L157). When the box is not on the page, the address it reads there is undefined.

## Acceptance criteria
- [ ] After each of these, both charts show the new state without a page reload: save, renew, stop, delete, long-term switch, order, "Hide from CPP", and add, change or remove an allergy.
- [ ] This also holds for a chart that did not open the window, for example when Rx was opened from the schedule.
- [ ] Unchanged: text typed in the note, and all other boxes. Two open charts do not reload each other again and again. A chart without the box reports no error.
- [ ] `EctDisplayPrevention2ActionUnitTest` is the pattern for the test of the two headings. A browser check with both charts open changes a drug and an allergy and reads both boxes.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #7318 (open pull request for ChartSpace; it does not change this).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every saved change sends one message with the patient and the kind of change, and every open page of that patient reloads its list.
