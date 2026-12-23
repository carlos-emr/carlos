# Rx: "Represcribe Long Term Meds" says nothing when there is nothing to renew, and one faulty drug stops all

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The link "Represcribe Long Term Meds" puts all long-term drugs of the patient on new cards. When the patient has none, nothing at all happens on the screen, so it looks as if the link is broken. When one of the drugs cannot be renewed as it is stored, none is staged. The message then says what is wrong, but not with which drug. With ten long-term drugs the prescriber has to find the faulty one by trying each.

## Steps to reproduce
1. Open Rx for a FAKE patient without drugs and press "Represcribe Long Term Meds".
2. Save three drugs with Long Term "Yes". In the database of a test system, set one of them to a minimum dose of 3 and a maximum of 2 (`takemin`, `takemax` in `drugs`), as an older or imported record can have it.
3. Reload the page and press the link again.

## Expected
1. "This patient has no long-term medication to renew."
2. The message names the drug that cannot be renewed. It is a decision for the maintainers whether the others are staged.

## Actual
1. No card, no message.
2. No card is staged. "The maximum dose must be at least the minimum dose." The drug is not named. The same happens when the three drugs are ticked with "ReRx" and staged together.

## Cause
- The server answers an empty list like any other list, and the page shows nothing for it: [SearchDrug3.jsp 2156-2159](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2156-L2159).
- All drugs are checked in one block, and the first one that fails ends the whole request. Its name is not passed on: [RxRePrescribe2Action.java 736-749](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxRePrescribe2Action.java#L736-L749), [SearchDrug3.jsp 2776-2783](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2776-L2783).
- That nothing is staged is pinned by a unit test today: `shouldKeepTheWholeRenewalBatchUnstaged_whenHistoricalDoseBoundsAreReversed`. That the drug is not named is not.

## Acceptance criteria
- [ ] With nothing to renew, the page says so.
- [ ] When a drug cannot be renewed, the message names it, for this link and for several drugs ticked with "ReRx".
- [ ] It is decided whether the other drugs are staged. If so, the unit test above is changed with the decision.
- [ ] Unchanged: stopped, deleted and short-term drugs are not staged, and drugs of another patient are refused.
- [ ] `scripts/rx-represcribe-long-term-playwright-checks.js` gets a patient without long-term drugs and one with a faulty row.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The faulty row was made in the database.
- Also on `develop` at `01eeb01d95`: yes, the same in the page and on the server.
- Related: #6915 (item `BUG-D05-01`, done: the cards of the same link came without their checks).
- The planned separate prescribing module (CARLOS Rx) must not copy this: an action on several drugs reports one result for each of them, by name, also when the list is empty.
