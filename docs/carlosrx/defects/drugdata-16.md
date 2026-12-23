# Rx: small faults of the drug search bar, the Search window and the panels around a staged card

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text not yet checked by a second reader.

## What happens
A collection of small, independent faults on the prescribing screens, each quick to fix and each pointless to file on its own. Most of them only cost time. One does more: "Inhalations" in the older editor is stored and printed as units.

## Steps to reproduce
Each item below names what to do and what happens. They were all seen on the installed system except the last two, which were read in the code.

- [ ] **The search box is not ready.** Opening Rx leaves the focus on the page body, so the prescriber must click into the drug name box. Typing one or two letters shows nothing at all: the list only starts at three, and nothing says so. There is no busy sign while the search runs, because the element for it holds a commented-out image.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L893-L893
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L997-L997
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2546-L2547
- [ ] **Only "All" can be chosen.** The search filters "Brand", "Ingredient" and "Natural" are drawn beside "All" and all three are disabled, so they look available and cannot be used.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L960-L978
- [ ] **The "Exact" tooltip describes something else.** It reads "Search exactly as typed (right to left)". The option actually matches the beginning of the name: with it on, `ramip` still finds every RAMIPRIL product.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L985-L993
- [ ] **"OMD Lookup" cannot work.** Where the clinic has the external-lookup setting, the link is shown and pressing it raises "Cannot read properties of undefined", because its script reads a form that exists only on the older Search window page. The link is also shown when the setting is present but switched off, because only its presence is tested.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1005-L1007
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx.js#L22-L25
- [ ] **The Search window cuts long names and throws on every search.** Its box takes 16 characters, so `hydrochlorothiazide` becomes `hydrochlorothiaz`. Each search also raises "Cannot read properties of undefined (reading 'checked')" from the route-filter helper, which runs even where the route filter is switched off.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L169-L180
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L236-L238
- [ ] **"Inhalations" is stored as "Units".** In the older editor's unit list two entries carry the same value, so a prescription for inhalations is stored and printed as units.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp#L1514-L1519
- [ ] **The indication window shows an empty box and cut names.** "Dx Quick List" is drawn as an empty titled box whose content is commented out, and the registry list cuts a diagnosis name of more than ten characters to its first six and three dots.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp#L226-L243
- [ ] **The allergy severity legend is printed twice and is incomplete.** It names Mild, Moderate and Severe; the table also uses two more colours, for an unknown severity and for "no reaction", and the same legend is written above and below the list.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L610-L619
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L632-L632
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ShowAllergies2.jsp#L774-L774
- [ ] **The safety lines are English only.** On a French interface the labels and buttons are translated while the allergy lines, the interaction markers, the drug-status line and the "was discontinued" question stay in English, because those strings are written in the code. The ticket [rest-11](rest-11.md) asks for the same for the allergy and interaction lines; do them in one place only.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/allergy-alerts.js#L15-L34
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/rx-interaction-warnings.js#L23-L34
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2046-L2051
- [ ] **Read in the code, not run: the long-term switch does not re-run the interaction check.** Ticking "Long Term" in the medication list refreshes the list only, while the flag makes a drug whose end date has passed count as current for the check, so the markers can be a check behind. Stopping a drug does re-run it.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1378-L1386
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2133-L2136
- [ ] **Read in the code, not run: after a failed search the result list of the Search window reads "no results".** When the drug service cannot be reached, the place for the results shows "Search returned no results. Revise your search and try again.", the same text as after a successful search with no match.
      https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp#L352-L357

## Cause
Each item above links the lines it comes from. They are independent of one another: no single change fixes two of them, which is why they are collected rather than filed apart.

## Expected
Each item behaves as its screen promises: the search box is ready to type in, a filter that is drawn can be used, a tooltip describes its option, a link that is shown works, a long name can be typed, a unit is stored as the unit chosen, an empty box is not drawn, a legend matches its colours, translated screens are translated throughout, the markers follow the list, and a failed search says it failed.

## Actual
As described in each item.

## Acceptance criteria
- [ ] Each box above is ticked off, or closed with a reason.
- [ ] The drug name box takes the focus when Rx opens and says what to do below three letters, without changing when the search fires.
- [ ] A disabled search filter is either made to work or removed from the page.
- [ ] The three texts that are wrong (the "Exact" tooltip, the duplicated unit value, the legend) match what the program does.
- [ ] The strings named above come from the resource files, with the French entries filled in.
- [ ] `scripts/rx-search-keyboard-playwright-checks.js` covers the focus and the short-input hint, and `scripts/drug-search-playwright-checks.js` covers the Search window's field length.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The last two items were read in the code, not run: one needs a long-term drug whose end date has passed, the other needs the drug service to be stopped.
- Also on `develop` at `01eeb01d95`: yes for every item. Some lines stand lower there: in `ChooseDrug.jsp` by one (170-181, 237-239, 353-358), in `WriteScript.jsp` by 39 (1553-1558).
- Related: #6915 (other small faults of the same screens), #7315 (its item on the search list's style after the first card).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every control on its screens is either usable or absent, every user-visible string comes from the resource files, and a browser check asserts the screen is ready to type in when it opens.
