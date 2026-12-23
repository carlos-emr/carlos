# Rx: prescribing a drug again says it was discontinued when only its long-term switch was changed

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The long-term switch in the medication list marks a drug as long-term or not. When a prescriber later prescribes the same drug again, Rx asks: "This drug was discontinued on 2026/12/23 because of Updated Long-term status: ON are you sure you want to continue it?" Nobody stopped the drug. "Cancel" removes the new prescription from the page. A false warning also teaches people to click the true ones away.

## Steps to reproduce
1. In Rx, pick "RAMIPRIL 10MG" in the drug search for a FAKE patient. Under "more" on the card, set the start date and the written date to some weeks ago. Save.
2. Turn on the long-term switch of this drug ("LT Med") and confirm.
3. Pick the same "RAMIPRIL 10MG" again. Or click the drug in the list and press "Represcribe" on its history page.

## Expected
No question. The drug was never stopped.

## Actual
The question above. "Cancel" takes the card away. The question does not come before step 2, when the switch was used on the day the drug was written, or when the drug is renewed with "ReRx" and "Stage Medication".

## Cause
- The switch saves a new copy of the drug and archives the old row with the reason "Updated Long-term status: ON" or "OFF": [`RxWriteScript2Action.java:2619-2629`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2619-L2629).
- The warning looks for the latest event of this product. Archived rows count as a stop unless they were renewed or deleted. The two long-term reasons are not left out: [`RxUtil.java:4681-4710`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L4681-L4710).
- The new copy keeps the old written date, and the archived row gets today's date. So the archived row is the latest event: [`RxUtil.java:4728-4732`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L4728-L4732).

## Acceptance criteria
- [ ] After a change of the long-term switch, on the same or a later day, no way of prescribing the drug again asks this question.
- [ ] Unchanged: after a real stop the question comes, also when the reason is unknown, blank or free text, and also when the long-term switch was used before the stop.
- [ ] `RxRePrescribe2ActionUnitTest` or the unit tests of `RxUtil` cover: switched on, switched off, switched and then stopped.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rule.
- Related: #6487 (made the warning wide on purpose; that must stay, only the two long-term reasons should be left out), #5169 (the new copy that the switch saves).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a change of the long-term mark is an edit of the drug and is never stored as a stop.
