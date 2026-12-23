# Rx: saving in the older prescription editor stores and prints the other drug of the draft without its name

> **Draft, not filed.** Priority: critical. For: `carlos-emr/carlos`. Group: [repair 3](README.md#repair-3). Text checked by a second reader.

## What happens
A click on a generic name in the drug Search window leads to the older full-page prescription editor. Its button "Update, Print and Save" saves the whole draft, so every card that is still open in the main Rx window is stored and printed with it. Those other cards are stored wrongly:

- The printed prescription has a line with directions but no drug name, no quantity and no repeats. It stands right under the drug that was written in the older editor.
- The patient's medication list on the Rx page shows the same nameless line as a current medication.
- "Substitution Not Allowed", "Long Term" and the comment that were set on the card are gone.

Nothing warns about any of this. When the prescriber then presses Save in the main window, it answers that the prescription was NOT saved, although both prescriptions are stored and active.

## Steps to reproduce
1. Open a synthetic test patient's Rx page. Choose `RAMIPRIL 10MG` and enter `Take 1 cap PO daily x 30 days`. Under "more" tick "Substitution Not Allowed" and enter a comment; set "Long Term" to Yes. Do not save.
2. Type `metformin` in the search box and press the "Search" button. The Search window opens.
3. Under "Generic Name" click `METFORMIN HYDROCHLORIDE`, on the next page click `ACT METFORMIN 500MG`. The page "Step 3 Write the Prescription" opens. It lists ramipril under "Pending Prescriptions".
4. Choose Take, 1, tab, PO, BID, press "RD", then press "Update, Print and Save". Read the preview.
5. Go back to the main Rx window and press "Save".
6. Open the patient's Rx page again and read the medication list.
7. For comparison, repeat with another test patient, but add metformin in the main window as well and press "Save" there.

## Expected
Both prescriptions are stored and printed with drug name, quantity, repeats and the choices made on the card, as the main window does it in step 7:

```
RAMIPRIL 10MG
Take 1 cap PO daily x 30 days
Qty:30 Repeats:0
SUBSTITUTION NOT ALLOWED
```

## Actual
- The preview shows `ACT METFORMIN 500MG`, `Take 1 Tabs PO BID for 30Days`, `Repeats:0` and below it only `Take 1 cap PO daily x 30 days`.
- The medication list shows an entry `Take 1 cap PO daily x 30 days` without a drug name.
- The stored row has no "no substitution", no long-term mark and no comment.
- Save in the main window: HTTP 409, "The prescription was NOT saved because another window changed this patient's draft. ..."

## Cause
Until it is saved, a card holds only the directions. The main window's save builds the printed text (name, directions, quantity, repeats) and takes over the choices that are still only in the browser:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2110-L2134

The older editor's save takes over the submitted fields for its own card only, checks the other cards, and then stores all of them as they are:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L364-L372
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L408-L426
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L440-L455

The stored text is what is printed and listed:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2104-L2118

## Acceptance criteria
- [ ] No save stores or prints a drug without its name, quantity and repeats. One piece of code builds the printed text for both saves.
- [ ] A card that was not edited in the older editor is either stored with everything entered on it, or it is left in the draft and not stored by that save.
- [ ] After the older editor has stored a card, the main window does not say that it was not saved.
- [ ] Unchanged: the text of the drug edited in the older editor, the main window's own save (step 7), and custom notes, which have no drug name on purpose.
- [ ] `RxWriteScript2ActionCardCorrectionUnitTest` gains a second card that holds plain directions, as the main window leaves it (today its second card already carries a name and a footer). A browser check repeats steps 1 to 6 and reads the stored rows, the preview and the medication list.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, read in the code (lines 330-346, 373, 388-440 and 2138-2162 of the same file).
- Related: #6915 (its items on the "Search Drug" links that lead to the same older pages, on "OID" in this editor, and on other causes of a 409), #7411.
- The planned separate prescribing module (CARLOS Rx) must not copy this: one piece of code builds the text of a prescription for every save, and a window with an older version of the draft cannot store it.
