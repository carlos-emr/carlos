# Native form JavaScript dependency review

The review covers **61 workflows** from the [capability review](capabilities.md), including 55 registered and 6 direct. It inspects 108 distinct original JSP files and 15,108 declared fields in the primary package definitions. The field count excludes alternate historical layouts. The audit checked package file inventories, manifest digests, allowed file extensions and common script markers in JSON. It found no executable script files in the packages.

## What to keep in CARLOS

- **Shared head.** Load [global-head.jspf](../../src/main/webapp/WEB-INF/jsp/includes/global-head.jspf) once. It already supplies the Bootstrap 5.3.8 bundle, jQuery 3.7.1, compatibility helpers, Oscar.js, global.js, CSRF guard and the shared AJAX helper. Bootstrap styling, Font Awesome and jQuery UI CSS also come from this head. The UI JavaScript widget library is optional. Check requests, initialization order and duplicate bindings in the actual browser.
- **Optional components.** Use the host date picker for reviewed date formats, locale and keyboard behavior. The calendar files already adapt Calendar.setup to Flatpickr 4.6.13. Prefer the supported Flatpickr API for new controls. Test text counters, multiselect and dialog focus with the historical control limits. Timed autosave needs an explicit adapter contract for validation, stale edits, in-flight changes, recovery and record identity.
- **Measurement modal.** The shared [JSP fragment](../../src/main/webapp/WEB-INF/jsp/form/demographicMeasurementModal.jsp) occurs in 3 source sets. Its own counts are 1/8/0/6 and it loads jQuery. Avoid loading another copy in the host. Authorize and reconcile each measurement separately.

## What to replace before retirement

- **Study helper.** Replace positional form indexes in formScripts.js with named groups, field limits and explicit per-action completion rules. Support page navigation, focus, missing answers, escape handling and the original print states.
- **Antenatal script.** Convert the BCAR 2020 dependencies between fields, bulk choices, disabled controls and conditional prompts into validated configuration. Keep clinical import, attachments, saved page coordinates and print operations in the authorized host adapter.
- **Unsaved edits and hover layers.** Replace the 2014 are-you-sure plugin with host-owned dirty state and tested navigation guards. Replace mouseover.js with focusable, dismissible help that preserves the clinical wording and timing. Keep compatibility bridges only for pages that still depend on them.
- **Dynamic evaluation.** 11 source sets contain evaluation markers. Use typed date handling, bounded decimal calculations and explicit line counting. Reproduce validated behavior with boundary fixtures. Never execute a submitted value, a supplied JavaScript expression or a package-provided URL.
- **Privileges and side effects.** Keep authorization, ownership checks, stamp allocation, report creation and clinical writes on the server. A declared action or a successful script load provides no evidence that the corresponding save or print is correct.

## Script references in baseline pages

Counts cover literal includes in the original pages. A shared file can already be supplied by the new head even where its baseline count is zero. Each measured dependency requires a decision before cutover. This inventory does not assess library vulnerabilities.

| Key | Source path | Decision | Forms | Tags |
|---|---|---|---:|---:|
| global | `js/global.js` | Load once | 57 | 84 |
| Oscar | `share/javascript/Oscar.js` | Load once | 2 | 2 |
| ajax | `share/javascript/carlos-ajax.js` | Load once | 1 | 1 |
| jQuery | `library/jquery/jquery-3.7.1.min.js` | Load once | 6 | 8 |
| compat | `library/jquery/jquery-compat.js` | Load once | 5 | 12 |
| Bootstrap | `library/bootstrap/5.3.8/js/bootstrap.bundle.min.js` | Load once | 1 | 6 |
| CSRF | `csrfguard` | Load once | 0 | 0 |
| counter | `js/carlosTextCounter.js` | Use where required | 4 | 7 |
| multi | `js/multiselect-dropdown.js` | Use where required | 1 | 1 |
| UI | `library/jquery/jquery-ui-1.14.2.min.js` | Use where required | 3 | 8 |
| timer | `share/javascript/forms/forms-timed-autosave.js` | Use where required | 2 | 2 |
| dates | `share/calendar/calendar.js` | Use where required | 22 | 42 |
| setup | `share/calendar/calendar-setup.js` | Use where required | 22 | 42 |
| locale | `share/calendar/lang/{locale}` | Use where required | 21 | 41 |
| English | `share/calendar/lang/calendar-en.js` | Use where required | 1 | 1 |
| study | `form/formScripts.js` | Replace | 19 | 20 |
| antenatal | `js/formBCAR2020Record.js` | Replace | 1 | 6 |
| dirty | `js/jquery.are-you-sure.js` | Replace | 2 | 9 |
| hover | `share/javascript/mouseover.js` | Replace | 4 | 7 |

## Per-form findings

**Counts** give inline script blocks / named functions / event attributes and JavaScript links / code registrations. Totals across source sets are 159 / 1,337 / 7,840 / 30. The separate **JSPs** column counts the reviewed pages and alternative routes. Each original file is counted once per workflow.

The event and link breakdown is `onclick` 3,261, `javascript link` 1,462, `ondblclick` 1,044, `onmouseover` 924, `onmouseout` 924, `onchange` 158, `onload` 54, `onsubmit` 5, `onkeypress` 5, `onkeyup` 3.

**Signals** are manual review prompts in inline code and handlers. `index` includes numeric and variable element lookups, `request` includes explicit AJAX calls, `calculate` identifies likely formulas and `timer` includes delayed callbacks. The scanner excludes external library bodies and counts the shared measurement modal separately. It masks JSP expressions and counts literal tags, named functions and listener patterns without executing loops, evaluating generated markup or tracing runtime calls. A dash means no match. Use the original source links in the capability review and a browser trace to resolve false positives, generated controls, duplicate listeners, dynamic loads and transitive dependencies.

**Package** starts with primary field count. Layout, rules and report indicate the presence of `presentation.json`, `rules.json` and `print.json` respectively. Pending counts reflect `workflow.json` declarations at review time. Absence of a pending list does not qualify a form. Exit-only or unspecified actions require explicit verification against the host. The last column gives one focused check per workflow. Run the complete [acceptance plan](capabilities.md) against CARLOS and each available OSCAR source before removing the legacy route.

| Package ID | JSPs | Counts | Shared | Optional | Replace | Signals | Package | Retirement check |
|---|---:|---|---|---|---|---|---|---|
| `2minwalk` | 1 | 1/1/5/0 | global | – | study | index, dialog, print | 16, layout | Change one Q2 comment containing both quote types. |
| `caregiver` | 1 | 1/6/22/0 | global | – | study | index, calculate, print | 47, 4 pending | Move backward through all three screens. |
| `caregiver-sf36` | 1 | 1/11/15/0 | global | – | study | print | 204, layout | Enter opposite answers on both SF36 forms for one chart. |
| `cesd` | 1 | 1/4/8/0 | global | – | study | index, calculate, print | 81, layout | Exercise all four alternatives in a forward and reverse item, incomplete page transitions, back edits, independent score vectors and reprint without recalculation. |
| `cost-questionnaire` | 1 | 1/6/12/0 | global | – | study | index, print | 59, 4 pending | Exercise numeric limits, half-unit rounding, Yes/No branches, Back and incomplete completion across three pages. |
| `falls-history` | 1 | 1/1/5/0 | global | – | study | print | 11, layout, rules | Exercise all three histories, blank follow-ups, contradictory imported flags and completion prompts. |
| `fdi-disability` | 1 | 1/9/13/0 | global | – | study | popup, print | 160, 3 pending | Set opposite end points for each scale on one activity. |
| `fdi-function` | 1 | 1/17/19/0 | global | – | study | index, popup, calculate, print | 200, 4 pending | Compare low and high score vectors, vary only a device response, open each illustrated aid and go back from the score page before saving. |
| `grip-strength` | 1 | 1/2/11/0 | global | – | study | eval, index, calculate, print | 8, 3 pending | Test unequal and fractional trials, zero, missing trials and nonnumeric text. |
| `home-fast` | 1 | 1/9/13/0 | global | – | study | print | 63, layout | Exercise floor, lighting, bathroom and mobility items across page boundaries. |
| `intake-information` | 1 | 1/9/13/0 | global | – | study | print | 150, 4 pending | Use an out-of-range value, correct it after the prompt, then update one multi-select answer. |
| `internet-access` | 1 | 1/0/5/0 | global | – | study | print | 12, layout | Try both exclusive pairs, concurrent locations and boundary decimals. |
| `risk-assessment` | 1 | 1/1/5/0 | global | – | study | print | 27, layout, rules | Exercise zero versus missing visits, the highest visit band and separate cardiac diagnoses. |
| `satisfaction-scale` | 1 | 1/5/9/0 | global | – | study | print | 27, layout | Move back from the ratings to change treatment type. |
| `self-efficacy` | 1 | 1/26/52/0 | global | – | study | eval, index, calculate, print | 43, 5 pending | Use complete, just-allowed and too-many-missing vectors for each domain. |
| `self-management` | 1 | 1/21/53/0 | global | – | study | eval, index, calculate, print | 49, 5 pending | Test category boundaries, missing Other details, all six cognitive inputs and the communication average. |
| `sf36` | 1 | 1/11/15/0 | global | – | study | print | 204, layout | Test every page transition, an incomplete group, a Q9 comment and the last Q12 response. |
| `treatment-preference` | 1 | 1/0/5/0 | global | – | study | print | 3, layout | Choose treatment, control, then either on successive versions. |
| `adfv2` | 1 | 1/19/12/0 | global | – | – | index, popup, dialog, print | 62, exit only, 6 pending | Toggle capacity and a linked control, enter a leap-day date, then use Save and Save and Exit. |
| `alpha` | 1 | 1/3/8/0 | global | – | – | dialog, print | 42, exit only, 6 pending | Enter sensitive multiline text using synthetic data, select multiple services, change one Other referral and verify wrapping and line endings after reopen. |
| `annual` | 3 | 2/24/25/0 | global | – | – | popup, dialog, print | 184, exit only, 6 pending | Test both branches and page print. |
| `annual-v2` | 3 | 2/26/24/0 | global | – | – | popup, dialog, print | 367, exit only, 6 pending | Exercise each variant, open and return from consultation, compare new-record defaults with V1 and verify no implicit reuse or conversion of earlier answers. |
| `chart-checklist` | 1 | 2/20/23/0 | global | dates, setup, locale | – | eval, popup, dialog, calculate, print | 325, exit only, 6 pending | Open an empty checklist and compare every status. |
| `chf` | 1 | 3/21/117/0 | global | dates, setup, English | – | index, popup, dialog, calculate, print | 181, exit only, 6 pending | Check all five corrected aliases, units, visit isolation and print. |
| `health-passport` | 2 | 4/23/24/0 | global | dates, setup, locale | – | dialog, print | 259, exit only, 6 pending | Change the last second-page medication and an Other vaccine date. |
| `immunallergies` | 1 | 1/20/5/0 | global | – | – | index, popup, dialog, print | 18, exit only, 6 pending | Test both routes, Other volume, left/right sites and dates. |
| `mmse` | 1 | 1/4/8/0 | global | – | – | popup, dialog, print | 21, exit only, 6 pending | Reopen an existing row with a missing item and recorded total. |
| `pall-care` | 1 | 1/12/16/0 | global | – | – | popup, dialog, print | 89, exit only, 6 pending | Save a partially completed middle visit with a later fourth signature. |
| `perimenopausal` | 1 | 1/12/8/0 | global | – | – | popup, dialog, print | 208, exit only, 6 pending | Exercise Yes/No/blank, variable-length Other values and a fourth-visit change. |
| `position-hazard` | 1 | 1/3/8/0 | global | – | – | popup, dialog, print | 91, exit only, 6 pending | Combine an exposure and free-text biological hazard, print and return to editing. |
| `self-assessment` | 1 | 1/3/4/0 | – | – | – | dialog | 93, exit only, 6 pending | Use multiple simultaneous history flags and a blank quantity. |
| `bc-ar` | 3 | 9/89/453/0 | global | dates, setup, locale | – | eval, index, popup, dialog, calculate, print | 844, exit only, 6 pending | Change a late visit and a risk flag after entering the first page. |
| `bc-ar-2007` | 3 | 9/107/603/0 | global | dates, setup, locale | – | eval, index, popup, dialog, calculate, print | 930, exit only, 6 pending | Reopen a long single-line urine culture entry without truncating its stored value, vary one screening answer and check score boundaries. |
| `bc-ar-2012` | 3 | 8/114/602/9 | global, jQuery, compat | dates, setup, locale | dirty | eval, index, popup, dialog, calculate, print | 959, exit only, 6 pending | Change only ultrasound four and a screening result. |
| `bc-ar-2020` | 6 | 7/2/123/12 | global, jQuery, compat, Bootstrap | multi, UI, dates, setup, locale, modal | antenatal, dirty | request, dialog, calculate, print | 1144, layout | Check first and last pages, long text, duplicate coordinates, other-patient attachments, stale saves and failed child inserts. |
| `bc-labourbirth` | 1 | 2/30/16/0 | global | dates, setup, locale | – | eval, index, popup, dialog, calculate, print | 205, exit only, 6 pending | Cross midnight and a month boundary for rupture, birth and discharge. |
| `bc-birth-sum-2008` | 1 | 2/30/16/0 | global | dates, setup, locale | – | eval, index, popup, dialog, calculate, print | 213, exit only, 6 pending | Exercise multiple analgesia choices, delivery method, missing times, out-of-order dates and a twin reference. |
| `bc-newborn` | 3 | 9/72/28/0 | global | dates, setup, locale | – | index, popup, dialog, print | 456, exit only, 6 pending | Reopen an abnormal exam with comments and later results. |
| `bc-newborn-2008` | 3 | 9/72/18/0 | global | dates, setup, locale | – | index, popup, dialog, print | 516, exit only, 6 pending | Exercise passed versus referred screening, a resolved problem and an empty follow-up. |
| `growth-0-36m` | 1 | 2/18/21/0 | global | dates, setup, locale | – | eval, index, popup, dialog, calculate, print | 126, exit only, 6 pending | Test birth, corrected age and end-of-range dates, mixed units, sparse rows and a changed live birth date. |
| `growth-charts` | 1 | 2/22/43/0 | global | dates, setup, locale | – | index, popup, dialog, calculate, print | 256, exit only, 6 pending | Check first and last rows, a missing height, zero and a rounding boundary. |
| `rourke-2000` | 7 | 6/72/133/0 | global | – | – | popup, dialog, print | 400, no action list | Open both historical URL families for the same row. |
| `rourke-2006` | 5 | 8/68/1043/4 | global | counter, dates, setup, locale | hover | index, popup, dialog, print, timer | 618, report, no action list | Test invalid and leap dates, reset one group, switch pages and reopen a signed visit. |
| `rourke-2009` | 5 | 5/29/1712/0 | global | counter, dates, setup, locale | hover | index, popup, dialog, calculate, print, timer | 1217, report, no action list | Restore populated extra columns and compare the OSCAR and CARLOS page III separately. |
| `rourke-2017` | 5 | 7/30/1055/1 | global, jQuery, compat | counter, UI, timer, dates, setup, locale, modal | hover | index, popup, dialog, calculate, print, timer | 1505, layout, report | Exercise absent, null, false, true and contradictory flags, both note bands, gestational thresholds and reprint after failure. |
| `rourke-2020` | 5 | 7/32/1175/1 | global, jQuery, compat | counter, UI, timer, dates, setup, locale, modal | hover | index, popup, dialog, calculate, print, timer | 1551, report, no action list | Change one field after bulk selection and verify unrelated visits, saved units and date resets. |
| `bc-inr` | 1 | 2/24/11/0 | global | dates, setup, locale | – | index, popup, dialog, calculate, print | 157, exit only, 6 pending | Try missing, duplicate and another patient's results. |
| `bc-wcb` | 1 | 2/19/50/0 | global, Oscar | dates, setup, locale | – | index, popup, dialog, print | 59, exit only, 6 pending | Exercise each action under authorized and denied billing roles. |
| `bpmh` | 1 | 1/4/0/3 | jQuery, compat | – | – | popup | 5, exit only, 6 pending | Add, edit and remove a reported medicine. |
| `invoice` | 1 | 2/8/10/0 | global | dates, setup, locale | – | index, dialog, print | 16, exit only, 6 pending | Assert a visible unavailable result on the stock profiles. |
| `lab-req` | 1 | 1/13/8/0 | global | – | – | popup, dialog, print | 48, exit only, 6 pending | Test a new and existing order with different current provider settings, payer changes, custom tests, print configuration and failure after the order is saved. |
| `lab-req-2007` | 1 | 1/13/8/0 | global | – | – | popup, dialog, print | 94, exit only, 6 pending | Open every preset, save once and reopen through a different preset. |
| `lab-req-2010` | 1 | 1/14/9/0 | global, jQuery | – | – | popup, dialog, print | 96, exit only, 6 pending | Run every alias, including a blocked letterhead and changed provider. |
| `letterhead` | 1 | 3/13/7/0 | – | dates, setup, locale | – | eval, index, popup, dialog, print, timer | 12, exit only, 6 pending | Check missing referral credentials, leading newlines and long wrapped text. |
| `rh-immune-globulin` | 3 | 7/16/7/0 | global, Oscar, ajax | dates, setup, locale | study | popup, request | 96, exit only, 6 pending | Exercise competing workflows and a cross-chart injection ID. |
| `vascular-tracker` | 1 | 1/20/42/0 | global | – | – | index, popup, dialog, print | 122, exit only, 6 pending | Test missing definitions, invalid values and denied chart access. |
| `mental-health` | 4 | 3/33/56/0 | global | – | – | popup, dialog, print | 81, exit only, 6 pending | Compare rostered and ineligible referrals. |
| `mental-health-form1` | 1 | 1/13/8/0 | global | – | – | popup, dialog, print | 34, exit only, 6 pending | Exercise each branch and a partially filled history. |
| `mental-health-form14` | 1 | 1/13/8/0 | global | – | – | popup, dialog, print | 8, exit only, 6 pending | Use different witness and signer names, a long facility name and an invalid date. |
| `mental-health-form42` | 1 | 1/13/8/0 | global | – | – | popup, dialog, print | 28, exit only, 6 pending | Use different values in the repeated blocks. |
| `counseling` | 1 | 1/5/5/0 | – | – | – | dialog, print | 8, exit only, 6 pending | Preserve an imported multiline note with non-ASCII characters. |

## Declared behavior still requiring verification

| Package capability | Workflows reporting it pending |
|---|---:|
| `action-specific-completion` | 8 |
| `average-precision` | 1 |
| `calculation` | 6 |
| `conditional-rendering` | 37 |
| `immutable-demographic-copy` | 1 |
| `locale-parity` | 37 |
| `missing-score-marker-capacity` | 2 |
| `native-actions` | 37 |
| `native-navigation` | 7 |
| `print` | 37 |
| `range-validation` | 5 |
| `validation` | 37 |
| `value-bindings` | 37 |
| `visual-aid-popups` | 2 |

## Reproduce

The script reads baseline `d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c` from local Git without checking it out and verifies the two data repositories. From the CARLOS checkout, adjust the two sibling paths as needed. Omit `--check` to regenerate this document after reviewing package or source changes.

```sh
python3 scripts/native-form-dependencies.py --forms ../carlos-forms --rourke ../carlos-forms-rourke --check
```
