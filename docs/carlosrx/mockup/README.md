# CARLOS Rx mockup

The [CARLOS Rx proposal](../README.md) includes this interactive preview. It uses one FAKE patient. All actions are simulated locally. Nothing is saved, printed or faxed.

## Open it

- From a checkout: open `docs/carlosrx/mockup/rx-mockup.html` in a browser. The styles and icons are the ones CARLOS ships.
- For somebody without a checkout: `python3 docs/carlosrx/mockup/single-file.py /tmp/rx-mockup.html` writes one file that can be sent. The folder must exist. Do not commit that file.

Use **Show a scene** to choose one of 52 examples, or open a scene directly with `rx-mockup.html?s=allergy`. Add `&bare=1` to hide the mockup controls or `&full=1` to show the page at its full length.

| Group | Scenes |
| --- | --- |
| Write | Opened (`open`), Drug search (`search`), New prescription (`card`), Severe allergy (`allergy`), Major interaction (`major`), Unclear directions (`unclear`), Written numbers (`reader`), As-needed drug (`prn`), Already takes it (`dup`), CustomDrug and Note (`custom`), Something is missing (`gaps`), Limited Use code (`lu`), All fields (`more`) |
| Renew | Represcribe Long Term (`renew`), New drug and renewals (`mixed`), Forgotten ticks (`ticks`) |
| Stop | Discontinue (`stop`), Del (`del`) |
| Print and fax | Saved (`saved`), Print and fax (`print`), After printing (`printed`), After faxing (`faxed`), Sign on the screen (`sign`), Small paper (`pages`), No fax number (`nofax`), Fax not confirmed (`unsure`), Reprint (`reprint`) |
| When something is wrong | Changed elsewhere (`conflict`), Not known if saved (`lost`), Drug database down (`down`), Other states (`states`) |
| Who may do what | May only read (`readonly`), A copy by a helper (`copyro`) |
| Allergies and pharmacy | Allergies (`allergies`), Inactive allergies (`offalg`), Add an allergy (`addallergy`), Custom Allergy (`ownalg`), Pharmacy (`pharmacy`), Find a pharmacy (`findpharm`), Add a pharmacy (`addpharm`) |
| Look up | Drug history (`history`), Reason (`reason`), All details (`details`), All columns (`allcols`), Print the profile (`pprint`) |
| Settings | Favourites (`favs`), Edit a favourite (`favedit`), Copy favourites (`favcopy`), Favourite groups (`favgroups`), Preferences (`pref`), Back to legacy Rx (`legacy`), What moved? (`moved`) |

In **Not known if saved** (`?s=lost`), wait three seconds for a simulated reply confirming the save. Use `?s=lost&save=not-saved` to see the draft become editable again after a confirmed non-save. To compare the same signed prescription with and without a fax account, use `?s=print` and `?s=print&fax=none`.

## Files

| File | What it holds |
| --- | --- |
| `rx-mockup.js` | The mockup. The data stands first, then come 12 parts marked `/* ---- name ---- */`: reader, state, checks, pieces, search, profile, card, panels, print, scenes, draw, actions |
| `rx-mockup-data.js` | Real product names for the search box, from the drug data that CARLOS installs (May 2020). A small sample, not a source for prescribing |
| `rx-mockup.css` | What the mockup adds to Bootstrap 5.3.8 and `share/css/global.css` |
| `single-file.py` | Puts all of it into one file |
| `checks/` | The checks below |

## Check it

The checks need Node 22.12 or newer and two packages that the project's `package.json` already names: Playwright and axe-core. Install them once, at the top of the checkout:

```bash
npm ci --ignore-scripts --no-audit --no-fund
npx --no-install playwright install chromium
```

Then run the checks:

```bash
cd docs/carlosrx/mockup/checks
for part in reader keys safety card list print panels; do node behaviour.js $part; done
AXE=../../../../node_modules/axe-core/axe.min.js node axe.js 1366x768
mkdir -p ../../../../target/rx-mockup
node shoot.js 1366x768 all 1 ../../../../target/rx-mockup     # one picture for each scene, and what is cut off or too small
node full.js 1366 card ../../../../target/rx-mockup/card.png  # one scene at its full length
node words.js ../../../../target/rx-mockup/words.txt          # every visible word, to compare texts with the mockup
```

The pictures and the word list land in `target/rx-mockup` at the top of the checkout. Git ignores that folder.

All 306 behaviour checks passed in Chromium. Axe reported no violations at 1027 × 580 or 1366 × 768 after rechecking the corrected scenes. Some colour contrast checks still require manual review.
