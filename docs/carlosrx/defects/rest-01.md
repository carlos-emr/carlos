# Rx: Editing a favourite that has no frequency stores "OD" (once daily) in it

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 14](README.md#repair-14). Text checked by a second reader.

## What happens
A favourite without a frequency, for example a cream with "Apply as directed", becomes a once-daily favourite as soon as anybody edits it, even when only the name is changed. The editor has no empty choice for the frequency: it shows the first entry of its list ("OD") and saves it. Every prescription made from this favourite afterwards is stored as once daily, while the paper still says "Apply as directed". With QR codes switched on, the code on the paper says once daily too, so text and code on one page disagree.

## Steps to reproduce
1. In Rx, add a hydrocortisone cream for a FAKE patient and type the directions "Apply as directed". The card has no frequency.
2. Press "F", name it "FAKE cream directed", then press "Reset".
3. Open the favourites editor ("edit" in the left column). The frequency of this favourite reads "OD", and its list has no empty entry.
4. Change only the name and press "Save Changes".
5. Open Rx again, choose the favourite in the left column and look at "Frequency" on the card. Then save and print.

## Expected
An edit changes only what the person changed. "No frequency" can be shown, kept and chosen.

## Actual
The favourite now has the frequency "OD". The new card reads "Apply as directed" with Frequency "OD", and the prescription is stored with "OD". The paper only says "Apply as directed". A favourite with "BID" that is renamed in the same way keeps "BID".

## Cause
- The list holds the codes of the frequency table, and a saved code that is not in the table. For an empty saved value no entry is selected, so the browser takes the first one: [EditFavorites2.jsp 347-371](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L347-L371).
- The page always sends the value of this list, changed or not: [EditFavorites2.jsp 127](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L127), [EditFavorites2.jsp 172](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L172).
- The server stores it as sent: [RxUpdateFavorite2Action.java 145](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxUpdateFavorite2Action.java#L145).

## Acceptance criteria
- [ ] A favourite without a frequency opens in the editor with an empty first entry selected. An edit of another field leaves its frequency empty.
- [ ] A person can remove a frequency on purpose.
- [ ] A card made from a favourite without a frequency has none, and neither has the stored prescription or the QR code.
- [ ] Unchanged: a frequency from the table ("BID") and a saved frequency outside the table survive an edit of another field.
- [ ] It is decided what happens to favourites that already carry an "OD" their text does not name.
- [ ] `scripts/rx-favorite-save-response.test.js` gets a case for an empty frequency beside "renaming a favorite submits the selected frequency recorded outside the catalog", and `scripts/rx-favorites-choose-drug-playwright-checks.js` renames a favourite without a frequency and reads the stored row.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #7327 (open pull request for the directions reader; it does not change the favourites editor).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every coded field has a visible empty choice, and an editor sends only the fields that the person changed.
