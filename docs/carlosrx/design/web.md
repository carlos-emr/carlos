# CARLOS Rx: addresses, scripts and the switch
Working paper of the paused CARLOS Rx work, 23 December 2026, checked against `release/2026.08` at `32c5f4f151`. Where it differs from [decisions.md](../decisions.md), that page wins.

Area: web. Code read: release/2026.08 at 32c5f4f1. No product code was changed. FAKE data only.
**Tested** = I ran it. **Read** = from the source, not run. **Assumed** = my judgement.

Short paths: `J/` = `src/main/java/io/github/carlos_emr/carlos/`, `W/` = `src/main/webapp/`, `S/` = `scripts/`, `T/` =
`src/test/java/io/github/carlos_emr/carlos/`, WAF = `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`.
[data.md](data.md), [engine.md](engine.md), [exit.md](exit.md), [paper.md](paper.md) and [tests.md](tests.md) are the other design reports.
The test scripts are kept with the private evidence.

| Word | Meaning here |
| --- | --- |
| Filter | Code that sees every request before the page does, and every answer after it |
| CSP | A header that tells the browser what a page may load and run |
| Hash | A fingerprint of a file. One changed letter gives another hash |
| Firewall | The web firewall (ModSecurity) that the Ubuntu package puts in front of CARLOS |
| Token | The secret value that proves that a POST comes from a CARLOS page |
| Card | One drug that is being prescribed |

## 1. In short

1. **38 addresses under `/carlosrx/` replace the 72 old ones.** Each has one job and one set of rights.
2. **The strict CSP works.** The header lists the hash of every script, and nothing else runs. I tested the exact text below on a small page
   and on the real new chart of the test install. It is stricter than the project's minimum, `script-src 'self'`.
3. **One shared filter needs one small change** for that. All others stay as they are.
4. **The firewall needs two new rules.** All typed text travels in one field, so one rule covers the whole module. The other is for the
   signature picture. Without them most clinical phrases and every signature are refused. With them, none was.
5. **The link decides which page opens.** 15 links in 13 files ask one class. The old addresses never send anybody elsewhere while legacy is
   offered, because legacy itself goes back to them in about 30 places.
6. **A page left open survives a new sign-in**, but only if it renews its token and drops its old chart context.

## 2. Addresses

### 2.1 Rules for all of them

- Own file `struts-carlosrx.xml` with one include line in `struts.xml:175-191`. Not inside `struts-prescription.xml`: that file goes away with
  legacy. The package name `carlosrx` is free. It must be unique, or Struts drops the actions without a word (`docs/struts-actions-summary.md:163`).
- One action class for each address, in Java package `carlosrx.web`. Spring makes a new one for each request and passes its services to
  the constructor. Model: `J/chartspace/ViewChartSpaceAction.java`. No `method=` switch inside an action.
- One validator checks in a fixed order: verb, sign-in, patient number, rights, access to this patient, owner of the page, content.
  Model: `J/chartspace/ChartSpaceRequestValidator.java`.
- Every request names its patient. Every POST also names the page's owner. A colleague who signs in on the same browser then cannot save
  under the wrong name ([data.md](data.md) 4).
- Each address asks for the rights in its row of the table below. The order is x, w, u, r: who has "w" also has "u".
- An added row carries a one-time number (`FormSubmissionGuard`). A changed row carries the version it was read with. The prescription has its
  receipt ([data.md](data.md) 5.1). The guard lets a request **without** a number pass (`J/utility/FormSubmissionGuard.java:154-156`), so the new actions
  must refuse that.

### 2.2 The list

| Address `/carlosrx/…` | Verb | Rights | What it does |
| --- | --- | --- | --- |
| **Pages** | | | |
| `prescribe` | GET | `_rx` r, `_demographic` r | The prescribing page. `medication=` opens the history of one drug. Writes a "read" entry into the audit log |
| `allergies` | GET | `_allergy` r, `_demographic` r | The allergy panel as a page of its own. Does not ask for `_rx` |
| **Lists, JSON** | | | |
| `medications` | GET | `_rx` r | The list with its status, and the stamp that shows later changes. The page draws the timeline from it |
| `medicationHistory` | GET | `_rx` r | Earlier rows of one drug, one of them in full |
| `prescriptions` | GET | `_rx` r | Earlier prescriptions with the state of signature, print and fax |
| `favourites` | GET | `_rx` r | Own favourites and groups, or those of a colleague who shares |
| `pharmacies` | GET | `_rx` r | This patient's pharmacies in order |
| `allergyList` | GET | `_allergy` r | Active and inactive allergies |
| `productInfo` | GET | `_rx` r | Facts about one product |
| **Searches and checks, JSON** | | | |
| `searchDrugs`, `searchPhrases`, `searchPharmacies` | POST | `_rx` r | Typed search. POST keeps typed words out of addresses and server logs |
| `searchAllergies` | POST | `_allergy` r | The same for allergies |
| `prepareCards` | POST | `_rx` w | Makes cards from products, typed names, favourites, drugs to renew or an earlier prescription. Stores nothing |
| `checkCards` | POST | `_rx` w | Takes the whole draft. Reads directions, works out quantity and end date, runs all checks, keeps the copy for a reload ([data.md](data.md) 4). With no card it clears the draft |
| **Writes, JSON** | | | |
| `savePrescription` | POST | `_rx` w | All or nothing |
| `saveStatus` | POST | `_rx` w | What became of a save whose answer was lost |
| `stop`, `deleteMedication`, `undo` | POST | `_rx` u | One drug |
| `saveMedication` | POST | `_rx` w | Long-term, indications, drug form |
| `saveMedicationView` | POST | `_rx` u | Shown in the chart summary or not; order |
| `saveAllergy` | POST | `_allergy` w | Add, change, "no known allergies" |
| `archiveAllergy` | POST | `_allergy` u | Inactivate, reactivate |
| `addFavourites` | POST | `_rx` w | New ones, or copies from a colleague |
| `saveFavourite`, `deleteFavourite` | POST | `_rx` u | Change, group, order; delete |
| `savePharmacy`, `deletePharmacy` | POST | `_rx.editPharmacy` w | The clinic's list. The new form is added to `J/phone/PhoneFields.java:215-220` |
| `savePatientPharmacies` | POST | `_rx` w | The patient's whole list, in order |
| `savePreference` | POST | `_pref` w | One named setting of the signed-in person |
| **Paper** | | | |
| `prescriptionPdf`, `medicationListPdf` | GET | `_rx` r | The PDF ([paper.md](paper.md)). The second can later replace the page that Messenger attaches |
| `saveSignature` | POST | `_rx` w | Drawing or stamp; prescriber only |
| `print` | POST | `_rx` w | Records the print, answers "original" or "copy" |
| `fax` | POST | `_rx` w, `_demographic` r, `_fax` w | Queues the fax |
| `savePharmacyNote` | POST | `_rx` w | Prescriber only |
| `addToNote` | POST | `_rx` w, `_eChart` w, `_casemgmt.notes` w | Adds the text to the chart note |

Renew is `prepareCards`. Reprint is `prescriptionPdf` plus `print`. I went through the 50 legacy routes in use. Two have no
row here. "Update Drugref" belongs to administration. `GetRxPageSizeInfo` is called, but its answer is thrown away. Today's
timeline picture cannot be reused: its class needs legacy (`MeasurementGraphAction22Action.java:50`).

### 2.3 What a request looks like

An ordinary form POST with patient, owner, chart context, row numbers and versions. All typed text goes into one field, `entry`. It is
sent once for each card, change or search, as a small JSON object. Jackson turns it into a record and refuses unknown names. I sent
the shapes through the real firewall engine:

| Shape | Result (tested) |
| --- | --- |
| Shipped rules only | 9 of 21 ordinary texts refused. 40 of 40 signature pictures refused |
| JSON as the request body | Can only be excused by a name pattern that applies to **every** address of CARLOS. 45 cards are refused. Four times slower |
| One field with all cards | 2 of 92 requests with 30 cards refused. Harmless texts of different cards together look like an attack |
| **One `entry` for each card** | **0 of 92 refused** with all 2,738 directions of PR #7327. 0 refused at 15 addresses with the project's clinical phrases. Line breaks pass |

```
SecRule REQUEST_URI "@rx ^/carlos/carlosrx/[A-Za-z]+(?:[;?]|$)" \
    "id:1190,phase:1,pass,nolog,chain"
    SecRule REQUEST_METHOD "@streq POST" \
        "t:none,\
        ctl:ruleRemoveTargetByTag=attack-sqli;ARGS:entry,\
        ctl:ruleRemoveTargetByTag=attack-rce;ARGS:entry,\
        ctl:ruleRemoveTargetByTag=attack-injection-php;ARGS:entry,\
        ctl:ruleRemoveTargetByTag=attack-protocol;ARGS:entry,\
        ctl:ruleRemoveTargetByTag=attack-lfi;ARGS:entry,\
        ctl:ruleRemoveTargetByTag=attack-rfi;ARGS:entry"
```

The other rules name single addresses. This one covers the module, because one parser reads `entry` everywhere, and a forgotten address
would refuse ordinary text. Script text in `entry` and attack text in any other field are still refused (tested). So are a few harmless
texts, on both pages: "<¾ de dose", "top [scalp]". Every change is checked at once, so the page can say so at the card just edited.

### 2.4 What an answer means

One small class, `CarlosRxReplies`, writes every JSON answer. It turns a missing right into 403 as JSON, so the page can tell CARLOS from the
firewall.

| The page gets | It means | The page |
| --- | --- | --- |
| 200 with JSON and an outcome | Done | Says what was done |
| 400, 403, 404, 409 with JSON | CARLOS refused. Nothing stored | Says why, at the field |
| 401, or any answer that ended at `/logoutPage` | Signed out. Nothing stored | Keeps the entries, asks to sign in |
| 403 with HTML | Refused before CARLOS acted: token, chart context or firewall (all three seen). Nothing stored | Renews the token once and repeats. Then: "A security filter refused this text" |
| Anything else, or nothing | **Not known** | Asks `saveStatus`. Never says "failed" |

## 3. What must learn the new addresses

| Part | Where | What to add |
| --- | --- | --- |
| Firewall | WAF, free numbers from 1190; signature model at `:238-248` | The rule above, and one like 1020 for `signatureImage` at `saveSignature` |
| Firewall tests | `T/app/ClinicalProseWafExclusionRegressionTest.java:131-143, 514`; `S/waf/check-clinical-policy.py:457-459, 794` | An own case, because their tables expect single addresses, and engine cases for each POST address |
| Method filter | `J/app/HttpMethodGuardFilter.java:94, 561-600` | It blocks a GET on names that start with add, save, delete, archive. Add `/carlosrx/stop`, `undo`, `print`, `fax` |
| Token script filter | `J/app/CsrfGuardScriptInjectionFilter.java:199` | Section 4.4 |
| Contract test | `T/app/contract/MutatorActionGetRejectionContractUnitTest.java:165, 1358, 2461-2465` | The package, every action, **and** the folder name: the scan reads only files named `*2Action.java` or in a folder `chartspace`. Without this it skips the new module and stays green |
| Struts | `struts.xml:175-191` | One include line |
| Links in other modules | 13 files, section 6 | Ask `RxPageResolver` |
| Script hashes | `S/chart-script-integrity.js:11-38, 46` and its test | The script list of section 4.6 |
| Test lists | `S/lib/authz-read-routes.js:130-136, 226-232`; `S/lib/mutation-families.js:513`; `S/lib/ui-quality-surfaces.js:21`; `S/deb-upgrade-canaries.js:41`; `S/playwright-suite.json` | Every read, write and screen |
| Documents | `docs/struts-web-endpoints.md`; `docs/security/content-security-policy.md` 2; `docs/struts-actions-summary.md:156` | A short section; one row; one row |

**Nothing to add** (each one read; some also seen live):

| Part | Why |
| --- | --- |
| Firewall rule 1099, WAF `:1071` | It is for line breaks in plain fields. In JSON a line break is written as `\n` (tested) |
| Request limits, `carlos.properties:1486, 1513` | 3,000 requests a minute by default; Rx has no limit of its own |
| `J/sec/LoginFilter.java:463-469, 563` | Sign-in is needed unless excused. Never excuse `/carlosrx/`. Never name a parameter `token`: it can start another kind of sign-in |
| `J/sec/UnauthenticatedRejectionResolver.java:172-186` | A script that asks for JSON gets 401 as JSON (tested). Others are sent to the sign-out page |
| `J/utility/UserActivityFilter.java`, `ResponseDefaultsFilter.java:81, 287-308` | No list of addresses. "Do not store" and the basic CSP come by themselves |
| `W/WEB-INF/Owasp.CsrfGuard.properties:97, 213-231` | All POST need the token. Never add an exception |
| `J/app/LogoutBroadcastFilter.java:312, 366, 497` | Works for the new pages as it is |
| Chart context filter, `J/casemgmt/common/ChartProgramContextFilter.java:66-84` | Checks any address by itself. The page sends the value it was opened with |
| Import maintenance filter, `J/demographic/cdsimport/web/CdsImportMaintenanceFilter.java:49-80` | Closes every address that is not on its list during an import. Rx should be closed |
| Rights objects | Only existing ones are used. Message: `missing required sec object (_rx)` |

## 4. Scripts and the policy

### 4.1 The policy, in full

```
default-src 'none';
script-src 'sha384-…' 'sha384-…' …            one hash for each script file, nothing else
script-src-attr 'none';
style-src 'self';  style-src-attr 'none';
img-src 'self' data:;  font-src 'self';  connect-src 'self';  frame-src 'self';
object-src 'none';  base-uri 'none';  form-action 'none';  frame-ancestors 'self';
require-trusted-types-for 'script';  trusted-types 'none'
```

The page action sets it with `response.setHeader`, as `J/integration/dhdr/web/DhdrWebReplies.java:119` does.

- `data:` is for the tick marks inside Bootstrap's style file.
- `frame-src` is for the PDF. With the policy that [paper.md](paper.md) 5 gives the PDF, it shows and the page may start printing (tested).
- The last line forbids writing HTML text into the page.
- `form-action 'none'` is there for a bad day. If a script did not start, Enter in a search field would otherwise put the typed text into the
  address (tested both ways).

### 4.2 Compared

Chromium 159:

| | A: `'self'`, the minimum in `docs/architecture/mvc.md:28` | B: hashes, plus a nonce for the token script | **C: hashes only** | D: hashes with `strict-dynamic` |
| --- | --- | --- | --- | --- |
| Our own files | run | run | run | run |
| Changed file, inline script, `onclick`, `eval` | refused | refused | refused | refused |
| File linked without a hash | **runs** | refused | refused | refused |
| Script without a hash, added by one of ours | **runs** | refused | refused | **runs** |
| The per-session token script | runs | runs | not needed | not needed |
| Header | fixed | new on every load | fixed for a release, so a test can compare it letter by letter | fixed |

(A nonce is a password for one page load.) **I recommend C.** I also put it on the real new chart page of the install, in my browser only. All 25
boxes loaded, the token arrived, and the browser refused nothing except the tag of section 4.4. That header had 23 hashes and 2,012 characters. The
limit is 16,384 for all headers together (`debian/assets/tomcat/server.xml:87`, nginx `carlos-emr-limits.conf:89`).

### 4.3 Browsers

| | Chrome | Edge | Firefox | Safari, iPad |
| --- | --- | --- | --- | --- |
| Hash for an external script | 59 | 79 | 116 | 15.6 |
| `script-src-attr`, `style-src-attr` | 75 | 79 | 108 | 15.4 |
| Trusted types (last line) | 83 | 83 | 148 | 26 |

Source: MDN browser compatibility data, read on 23 December 2026; rule: W3C CSP Level 3, section 8.4. Older browsers ignore trusted types. A
browser without the first line runs no script at all. So the page carries one line of text, "This page did not start. Use a current browser
or open Rx again", and the start script hides it. I did not find a list of supported browsers in the project documents.

### 4.4 What each filter that adds markup must do

| Filter | Adds today | Must do |
| --- | --- | --- |
| Token script (`CsrfGuardScriptInjectionFilter.java:155, 199`) | `<script src="/carlos/csrfguard">`, never with a nonce | Add **no tag** when the page asks for that, but still collect the page. A new request attribute and one line. The existing "skip" attribute is wrong: it also drops the logout script and the collecting, which keeps long pages from being cut off. Until the change is in, the browser logs one refused script and the page works (tested) |
| Logout script (`LogoutBroadcastFilter.java:497, 592`) | A linked file with a fixed hash, at the end | Nothing. Its hash is in our list. A test compares the two |
| Basic headers (`ResponseDefaultsFilter`, nginx) | More CSP headers | Nothing. The browser obeys all of them together |
| Any later filter | | Only a linked file with a fixed hash that is also in our list |

### 4.5 Styles

Inline styles can be avoided completely (tested). Refused: `style="…"`, `<style>`, `setAttribute('style', …)`. Allowed: classes and
`element.style.width = …`. A linked style file cannot be allowed by hash, so `'self'` is the strictest form. Use Font Awesome as style file and font
(`W/css/fontawesome-all.min.css`), not as script, because the script form writes styles into the page.

### 4.6 One list of scripts

`W/WEB-INF/carlosrx-scripts.json` holds path, hash and page for each file, with the three shared ones: `csrfTokenFetch.js`, `csrfTokenReady.js`,
`logoutBroadcast.js`. The page writes its tags from it. The header is built from it. The integrity tool writes the hashes and fails when a file in
`js/carlosrx/` is not on the list. Two lists would drift apart, and one wrong hash stops the page.

## 5. How the scripts are built

| File in `W/js/carlosrx/` | One job |
| --- | --- |
| `carlosrx-texts.js` | Texts and settings of the page |
| `carlosrx-request.js` | The only file that talks to the server; section 2.4 |
| `carlosrx-draft.js` | Cards in memory, version, warning before the window closes |
| `carlosrx-card.js`, `carlosrx-checks.js` | One card; its check results |
| `carlosrx-search.js` | Search list and its keys |
| `carlosrx-medications.js` | List, renew, stop, history, timeline |
| `carlosrx-allergies.js` | Allergy panel, used by both pages |
| `carlosrx-favourites.js`, `carlosrx-pharmacies.js` | Their panels |
| `carlosrx-paper.js` | Preview, sign, print, fax, note |
| `carlosrx-dialog.js` | Questions, instead of `alert`, `confirm` and `prompt` |
| `carlosrx-chart.js` | Section 7 |
| `carlosrx-start.js` | Starts the page |

With the signature library and the shared files that is 18 hashes. The installed package never lets the browser keep scripts, styles or fonts
(tested: "no-store"), so every opening loads them again. That is one more reason for few and small files.

- Plain files with `defer` and one global name. No jQuery, no Bootstrap script.
- Start data and texts are JSON in `data-` attributes, encoded for HTML. Texts come from the five language files. A test fails for a missing key.
- Rows are copies of `<template>` elements filled with `textContent`. One function draws a row, on loading and after a change.
- Questions use the browser's own `<dialog>`. Under this policy it keeps the focus inside, gives it back, and Esc can be held while there is typed
  text (tested).

**The token.** The page includes `W/WEB-INF/jspf/csrf-token.jspf:54-62`. It reads the token from `/csrfguard` as text and runs nothing of it.
`carlosrx-request.js` waits for `window.csrfTokenReady` and sends the headers `CSRF-TOKEN`, `X-Requested-With` and `Accept: application/json`.

**Signing in again.** Tested on the install: after another sign-in of the same person the token is a new one, and the chart context of the old page is
refused with 403. So "sign in and save", as [data.md](data.md) promises, needs three steps: get the token again, send no chart context any more, repeat the
request. The owner field stops another person.

## 6. The switch

### 6.1 The link decides, not the old address

| Links to | Where | New address |
| --- | --- | --- |
| The prescribing page, 10 | Schedule (2), patient search, master record, legacy chart (2), CAISI, Messenger, REST (2) | `/carlosrx/prescribe` |
| Allergies, 3 | Legacy chart (2), REST | `/carlosrx/allergies` |
| The history of one drug, 2 | `ChartNotesAjax.jsp:538`, `casemgmt/prescriptions.jsp:94` | `/carlosrx/prescribe?medication=…`. They send names today, so they must add the drug's number |

Each link asks one class of the new module, `RxPageResolver`, and hands over the address it has today. It gets the same address back, or the new one. For
people on the legacy page the HTML stays the same, letter by letter. The new chart uses the legacy chart's links, so it follows by itself.

**Why not a redirect at the old address,** as the chart does (`EctIncomingEncounter2Action.java:150-162, 202-207`)? That was my first idea. [exit.md](exit.md) 5 is
against it, and I agree. Legacy goes back to its three addresses itself in about 30 places. Two of them would go wrong (read):

- After saving an allergy, legacy's dialog accepts only an answer that ends at `/rx/showAllergy` (`W/share/javascript/rx-allergy-dialog.js:297-300`). With a
  redirect it would call a stored allergy "not stored", and the user would enter it twice.
- The history page puts a renewed drug into the legacy session and then opens `/rx/choosePatient` (`W/WEB-INF/jsp/rx/StaticScript2.jsp:226-265`). The new
  page would open without that drug.

### 6.2 How the class decides

The clinic's setting has the four values of [exit.md](exit.md) 5: `off`, `choice`, `default`, `only`. The personal choice has three: Clinic default, CARLOS Rx, Legacy.
`off` and `only` beat everything. Otherwise the personal choice counts, and without one the clinic's setting. Whether `off` also refuses saves from
CARLOS Rx pages that are still open is question 4 of [exit.md](exit.md) 12.

The personal choice goes to Preferences > Prescriptions (`W/WEB-INF/jsp/provider/providerpreference.jsp:810`), the clinic's to the keys in
`J/commn/model/SystemPreferences.java:38`. "Clinic default" must be stored as blank. Model: `J/chartspace/ChartSpaceLayoutService.java:184-205`.

### 6.3 The way back, and unsaved entries

- The new module may not know a legacy address. So legacy hands it over: at start-up its two addresses, and after each request its number of unsaved
  entries for this patient. Both go into the small register of [data.md](data.md) 4, which the new module owns. Nothing handed over means no link. So the link
  "Open legacy Rx" disappears with legacy by itself.
- "Open legacy Rx" and "Open CARLOS Rx" stand at the same place on both pages. Each opens the other page for this patient, this once. The setting stays.
- If entries are not saved, the link asks first: "2 entries are not saved. They stay on this page. The other page will not show them." Both pages also
  show the number that waits on the other side.
- Many links use the same window for every patient (seen live). So the new page also warns before it is replaced.

### 6.4 People with only the allergy right

The allergy links lead to `/carlosrx/allergies`, which never asks for `_rx`. The reverse case exists too: a locum has `_rx` and no `_allergy`. The panel then says
"You have no right to see allergies", and each card says that the allergy check was not done.

### 6.5 When legacy goes

The links stop handing over an old address; the compiler and the page check show each place. The class that announces legacy goes, and the way back with it. GET on
the old addresses then leads to the new pages ([exit.md](exit.md) 4).

## 7. Telling both charts

- After a confirmed write the page sends one message on the channel `carlos_chart_refresh_<patient>`: `{nav: 'Rx'}` or `{nav: 'allergies'}`
  (`J/chartspace/LegacyNavbarCommands.java:50-51`). It also sends when the result is not known. No drug, no name.
- The new chart already listens (`W/js/chartspace/chartspace.js:239`). The legacy chart listens only for ticklers (`W/js/encounterLayout.js:159-175`). Add Rx and
  allergies there. The new listener must call `popColumn`, not `reloadNav`: `reloadNav` sends the message again (:138-157), and two charts would refresh each
  other for ever.
- The Rx page listens as well. Allergies changed: check the cards again. Medications changed: say so and load the list again.
- The legacy Rx pages can load the same small file. That arrow is allowed.

## 8. Accessibility: acceptance checks

| # | Check |
| --- | --- |
| 1 | The ten everyday jobs of [tests.md](tests.md) 10 work without a mouse |
| 2 | Tab goes search, cards, Save, then the side panels. No control is left out, as "X", "F" and "more" are today |
| 3 | In the search list arrows move, Enter takes the marked row, Enter without a mark takes **nothing**, Esc closes the list and keeps the text |
| 4 | A dialog takes the focus, keeps it and gives it back. Esc never drops typed text without asking |
| 5 | The focus is always visible: 3 px, contrast at least 3 to 1 |
| 6 | Text has contrast 4.5 to 1. The allergy heading of the new chart has 4.26; use a darker orange |
| 7 | Every target is at least 24 by 24 px. Today 106 to 129 of 135 are smaller |
| 8 | Every button names its drug: "Stop ramipril 5 mg" |
| 9 | Ended, long-term, not checked, no access and error are words, not only colours or signs. Nothing stands only in a tooltip |
| 10 | Results of saving and checking are announced once, not at every key |
| 11 | An error stands at its field, is tied to it, and the first one gets the focus |
| 12 | One main heading with the patient's name, headings in order, landmarks, tables with header cells |
| 13 | At 200 % zoom, and in windows of 1027 by 580 and 900 by 580 px, as the charts open them today (`EctDisplayRx2Action.java:70`, `EctDisplayAllergy2Action.java:67`), nothing scrolls sideways and Save can be reached |
| 14 | No time limit without a warning. No movement when the system asks for less |
| 15 | All five languages, with texts 30 % longer |
| 16 | The axe tool finds nothing "serious" or "critical" with cards, a dialog and the preview open. This check blocks |

## 9. Classes

| Name | Job |
| --- | --- |
| `CarlosRx…Action` | One address each: validator, one service call, answer |
| `CarlosRxRequestValidator` | The fixed order of checks |
| `CarlosRxPageViewModel`, `CarlosRxAllergyPageViewModel`, each with its `…Assembler` | One unchangeable record for each page, in one request attribute |
| `CardEntryDto`, `ChangeEntryDto`, `SearchEntryDto` and the answer records | What comes in `entry` and what goes out |
| `CarlosRxReplies` | Writes JSON with `<`, `>` and `&` escaped, "no-store", returns `NONE` |
| `CarlosRxScripts`, `CarlosRxContentSecurityPolicy` | One list, tags and header |
| `RxPageResolver` | Decides which address a link gets. Names no old address |
| `OtherRxPageService` | The register that legacy fills |
| `LegacyRxPageService` (legacy side, new) | Announces legacy's addresses and unsaved entries; deleted with legacy |

New files are AGPL-3.0-or-later. A file adapted from ChartSpace, such as the validator, keeps GPL-3.0-or-later ([exit.md](exit.md) 8). Nothing here copies legacy code.
Names follow `docs/architecture/layer-names.md`.

## 10. Decided against

| Idea | Why not |
| --- | --- |
| `script-src 'self'`, as [paper.md](paper.md) 5 and [tests.md](tests.md) 9 still say | Section 4.2 |
| A nonce for the token script | The header changes at every load, and the script is not needed. It is the fallback if the filter change is refused |
| JavaScript modules | Their imports need an inline table of hashes; without it the browser refused them (tested) |
| The newer header `Integrity-Policy` | It refused all our scripts (tested) |
| JSON as request body | Section 2.3 |
| A redirect at the old addresses | Section 6.1 |
| An interface that legacy fills in | The new page would run legacy code, and a fault there would break it. Handing over two addresses and a number is enough |

## 11. Risks

| Risk | What catches it |
| --- | --- |
| One wrong hash and the page is dead | One list; hashes compared with the packaged files; a browser check on the package counts refused items: none allowed; the "did not start" line |
| A shared script changes and our list does not | Unit test against `LogoutBroadcastFilter.java:592` and `csrf-token.jspf` |
| A new address answers GET, or lacks a right | Every action is listed as read or write with its rights; one test calls each with GET and without each right |
| The contract scan skips the module | A test that it finds as many actions as `struts-carlosrx.xml` has. `S/validate_struts_actions.sh` checks each mapping |
| The firewall refuses ordinary text | Engine test with clinical phrases for **each** POST address in the file |
| A link is forgotten, or an old address starts to redirect | A closed list of files that may name an old address; a test that the three old addresses open legacy for `off`, `choice` and `default` |
| An old page saves as another person | Test with two sign-ins in one browser |
| Two charts refresh each other | Browser check with both charts open |

## 12. New findings

1. Two legacy steps depend on where an old address leads, the allergy dialog and Renew on the history page (section 6.1).
2. Chart context and token both end with the sign-in (tested).
3. The strict policy also fits the delivered new chart page, except for the tag of section 4.4.
4. The contract test skips a new package without a word.
5. Texts of several cards in one field can look like an attack together, though each passes alone (tested).
6. The firewall can cut an answer that shows certain saved words ([new-11](../defects/new-11.md)). The new pages need a test in both directions.
7. The links to the province's drug history (`W/share/javascript/dhdr/dhdr-rx-links.js:145, 206`) use legacy objects and a way of reading HTML that the policy
   refuses. The new page needs its own.
8. `S/lib/master-record-scripts.js:45` accepts only `script-src 'self'`. The new pages need a check of their own.

## 13. For the owner

1. **Browsers.** CARLOS Rx would not start in Firefox before 116 and Safari or iPad before 15.6. I recommend yes.
2. **The shared token filter.** May it get the one-line change of section 4.4? I recommend yes. Without it everything works, but the browser logs one refused
   script at every opening, and the check "nothing refused" needs an exception.
3. **"Save and print".** Which right does it need? To be settled together with the table of section 2.2.

## 14. Not checked

- CARLOS Rx itself does not exist. The policy was tried on a local page with the real shared scripts, and on the delivered new chart page in my browser.
- The filter change is not built. Firefox and Safari were not tried.
- The firewall rules ran on the real engine alone, not on the installed server.
- Screen readers. Real people with a keyboard only.
- Whether installed clinic forms link to the old addresses ([exit.md](exit.md) 14 found none on the test install).
