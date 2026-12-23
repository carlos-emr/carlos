# Rx: Small faults in the favourites list, the favourites editor, the groups page and "Copy Favorites"

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The pages around favourites store what they should, but several small faults make people pick the wrong favourite, lose ticks, or not know whether something was saved. They are collected here because one person can fix them in one go.

1. **Names are cut.** In the left column of Rx a name with more than 13 letters is cut after 10. "FAKE Amoxicillin 250 mg child" and "FAKE Amoxicillin 500 mg adult" both read "FAKE Amoxi...". The full name is only in the tooltip.
2. **Ticks are lost.** On the page "Favourite groups" each favourite has its own "Save groups" button. When groups are ticked for two favourites and one button is pressed, the ticks of the other favourite are gone. There is no message. The button is also there when no group exists.
3. **No answer after saving.** "Save sharing preference" on the copy page stores the choice and says nothing.
4. **Error page.** "Copy to my Favorites" without a chosen favourite replaces the page with "CARLOS Error: 400".
5. **Duplicates.** Copying the same favourite a second time makes a second one with the same name. The page says "1 favorites copied to your favorites." both times.
6. **A refusal without a reason.** In the favourites editor a refused change shows "Server Error 409" or "Server Error 400". Which field is wrong is not said.
7. **"Changes saved!" is not announced** to people who use a screen reader.
8. **Two meanings.** "Special Instructions" is the name for the directions in the favourites editor. On the prescription card the same words mean the note to the pharmacy. The left column also has two spellings, "Favorites" and "Favourite groups", one below the other.

## Steps to reproduce
Make two favourites with the names above ("F" on a card).
- 1 and 8: look at the left column of Rx, then open "edit" beside "Favorites".
- 2: open "Favourite groups", create one group, tick it for both favourites and press the first "Save groups".
- 3 and 4: open "copy" beside "Favorites". Press "Save sharing preference", then "Copy to my Favorites" with nothing chosen.
- 5: copy one shared favourite of another provider twice.
- 6: in the editor, add a second line "Qty:30" to the directions, set the quantity to 10 and press "Save Changes" (409). Or set the first dose under "Take" above the second (400).

## Cause
- 1: [SideLinksEditFavorites2.jsp 184-185](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L184-L185), [193-194](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L193-L194)
- 2: one form for each favourite: [FavoriteGroups.jsp 54-67](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/FavoriteGroups.jsp#L54-L67)
- 3: the server sets a mark that no page reads: [CopyFavorites2Action.java 101-114](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/web/CopyFavorites2Action.java#L101-L114)
- 4: [CopyFavorites2Action.java 161-164](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/web/CopyFavorites2Action.java#L161-L164), [192-195](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/web/CopyFavorites2Action.java#L192-L195)
- 5: [RxFavoriteCopyService.java 32-38](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/RxFavoriteCopyService.java#L32-L38)
- 6: [EditFavorites2.jsp 206-209](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L206-L209). For a 409 the server does send the reason: [RxUpdateFavorite2Action.java 212-216](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxUpdateFavorite2Action.java#L212-L216). The main page reads it, the editor does not: [SearchDrug3.jsp 2777-2778](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2777-L2778)
- 7: [EditFavorites2.jsp 312-315](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L312-L315)
- 8: [EditFavorites2.jsp 430](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L430), against the card: [prescribe.jsp 351](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L351). The two spellings: [SideLinksEditFavorites2.jsp 171-172](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L171-L172)

## Acceptance criteria
- [ ] The left column shows enough of each name to tell two favourites apart (wrap the name, or cut it in the middle), and the full name is reachable without a mouse.
- [ ] One "Save groups" stores the ticks of all favourites, or unsaved ticks on other favourites are kept or asked about. Without a group the page offers only "Create group".
- [ ] "Save sharing preference" is confirmed on the page.
- [ ] Copying with nothing chosen keeps the page and says what to choose.
- [ ] A favourite that the person already has is named, and is not copied again without a question.
- [ ] A refused change in the editor names the field or the contradiction. What was typed stays.
- [ ] "Changes saved!" and refusals are announced (`role="status"`, `role="alert"`).
- [ ] The editor calls the directions "Directions" or "Instructions", with the same word as the card. "Favourite" has one spelling.
- [ ] Sharing, copying from another provider, group order and the refusal of foreign or private favourites work as today.
- [ ] `scripts/rx-favorite-groups-playwright-checks.js`, `scripts/rx-favorites-choose-drug-playwright-checks.js` and `scripts/rx-favorite-save-response.test.js` cover the points above. The last one expects the text "Server Error" today.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. For point 5 the own favourites were the source. Point 7 was read in the page, not run with a screen reader.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a favourite is always shown with its full name, its strength and its directions, and every save or refusal is answered on the page in words.
