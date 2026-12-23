# Rx: A login that may only read prescriptions still sees favourites and arrows that do not work

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A clinic can give a person the right to read prescriptions, but not to write them. For such a login Rx hides the drug search, "ReRx", "Del" and "Discon". It still shows the favourites, the arrows that change the order of the medication list, the box "Hide from CPP" and the link "copy" beside "Favorites". Choosing a favourite ends in "The prescription request could not be completed. Your draft has been kept. Please try again.", and trying again cannot help. An arrow does nothing and says nothing.

The supplied roles that may open Rx (doctor, locum, psychiatrist) may also write, so this concerns clinics that made their own roles.

## Steps to reproduce
1. Give a test login that has a favourite only the read right on `_rx`.
2. Open Rx for a FAKE patient with two medications.
3. Choose the favourite. Press an arrow at the end of a row in the medication list. Tick "Hide from CPP". Click "copy" beside "Favorites".

## Expected
Only what the login may do is offered. When the server refuses something, the page says why.

## Actual
All four are refused (HTTP 403), which is right. The favourite gives the general message above, and the arrow gives none. "Hide from CPP" says that the change was not saved and to try again. "copy" ends on a page "Security Exception". The page also reports a script error when it opens, because it prepares a search box that is not there.

## Cause
- The favourites and the link "copy" are drawn without a look at the write right: [SideLinksEditFavorites2.jsp 172-197](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L172-L197).
- "Hide from CPP" and the arrows too: [ListDrugs.jsp 419-437](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L419-L437). "Discon" in the same row does look at it: [ListDrugs.jsp 366-368](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L366-L368).
- The arrows have no answer for a refusal, whatever its reason: [SearchDrug3.jsp 749-769](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L749-L769).
- The search box is left out without the write right, the script for it is not: [SearchDrug3.jsp 918-919](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L918-L919), [SearchDrug3.jsp 2573](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2573).

## Acceptance criteria
- [ ] Without the write right the arrows and "copy" are not shown, "Hide from CPP" shows its state but cannot be changed, and the favourites are plain text or not shown.
- [ ] A refused or failed arrow gives a message for every login, also when the session has ended.
- [ ] Rx opens without a script error for a read-only login.
- [ ] Reading the list, "Print" and the timeline work as today for such a login. This ticket does not decide who may reprint or fax again.
- [ ] With the write right nothing changes. The server still refuses the four requests without it.
- [ ] A browser check signs in with only the read right on `_rx` (the fixture of `scripts/medication-graph-rx-privilege-playwright-checks.js` can make such a login) and finds no control that the server would refuse.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: the ticket [list-22](list-22.md) ("The schedule search shows the 'Rx' button to users who may not open Rx") (logins without any right on prescriptions).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the server tells the page what the login may do for this patient, controls without a right are not drawn, and every refusal is shown with its reason.
