# CARLOS EMR · Beta11 extended Playwright report · issue #7277

14 December 2026 · [Tracking issue](https://github.com/carlos-emr/carlos/issues/7277) · [Draft PR](https://github.com/carlos-emr/carlos/pull/7278) · [First pass](beta11-exploration-7277.md) · [Case ledger](issue-7277/round-two.csv)

**Release triage.** Review the service-date changes, incomplete claims, lab readback failures and silent language loss before relying on these workflows. The chart and billing tests wrote only disposable data. No claims were transmitted and no external labs were contacted.

## Scope and accounting

I used the [beta10 to main diff](https://github.com/carlos-emr/carlos/compare/e82bfe3876f40800581c57d28b88adc8f1498d55...44efa2e31597663769ee6704e8d1003e469b00db) to choose workflows, then followed the values through the next screen, saved record or downstream viewer. I first drove Chromium interactively with Playwright, then saved the new assertions for replay. Counts reflect the last run of each replay. Manual variations and setup retries add no cases. The 19 failures group into eight findings. They show beta11 behavior, and some involve unchanged code. A live beta10 comparison would be needed to date their introduction.

| New replay | Pass | Fail | New assertion beyond the existing browser harness |
| --- | ---: | ---: | --- |
| [Hospital dates](../../scripts/exploratory/hospital-dates.js) | 1 | 6 | hospital-shortcut checks one date through Back and Save. 7154-claims checks unit and premium behavior. Here we re-open the picker, cross a fee boundary and compare every saved claim to the review. |
| [Manual lab notes](../../scripts/exploratory/lab-notes.js) | 3 | 6 | manual-entry-cumulative checks CML draft recovery and cumulative results. Here we inspect actual submission and the full report for three manual formats with ordinary punctuation and newlines. |
| [Patient lookup](../../scripts/exploratory/patient-lookup.js) | 22 | 2 | next-appointment-lookup uses a regular booking. Here two dates compete across patient and schedule screens. Full Phone search also checks labels and preference marks from copied numbers. |
| [Spoken language](../../scripts/exploratory/spoken-language.js) | 3 | 4 | gap-records-demographic-add-fields and edit-clinical select Afar. Here a stored language must survive changing only the chart number. |
| [Rx monitoring](../../scripts/exploratory/rx-monitoring.js) | 20 | 0 | strength-quantity includes glucose checks and strips. Here we alternate courses on the same card with monitoring, passive wording, follow-up and storage instructions before and after the dose. |
| [Vitals retry](../../scripts/exploratory/vitals-retry.js) | 4 | 1 | measurement-validation, group-entry and popup-opener check refusal, save and note handoff. Here a committed response is lost once or twice. We check the draft lock, recovery and counts plus the actual error text. |
| **Second pass** | **53** | **19** | **72 cases** |
| **Combined** | **57** | **32** | **89 cases and 13 findings across both passes** |

## 6. Hospital Billing can change the service dates on an edit

From Master Record → Hospital Billing, select December 4 and 7, 2026. Enter A007A, one unit, Dx 250 and admission December 1. Click Next → Back to Edit. The text box still shows the right dates. Open Service Date, then dismiss it without changing anything. The selected days and the next confirmation are now December 3 and 6. Repeat Back to Edit, add December 13 and save. [Billing History](issue-7277/dates.png) and the database show December **2, 5 and 13** for A007A. The original two dates moved twice. Each stored fee was $34.70.

The independent replay used the prior month and selected days 14 and 17. Toronto and Vancouver returned 13 and 16. UTC retained 14 and 17. The same bill must keep its local dates after every calendar open. Inspect `billingShortcutPg1.jsp` lines 918–940, where `new Date(dates[i])` reads ISO date-only strings as UTC before local calendar formatting. This is an existing caller of the dated shortcut work in c4b3d219c67.

## 7. A code with no price on one selected date can silently disappear

On the same screen use an Ontario test code effective December 7 at $5.67. Select December 10 and then December 6, two units. Confirmation offers Save for $11.34. Save creates that claim **and a $0 header with no line** on December 6. With another code valid on both dates, the earlier claim has only the other code. No warning identifies the missing line. Selecting the unpriced date first gave a $0 confirmation with Save available.

The replay used X730A and X729A for the temporary rates. The [manual billing history](issue-7277/dates.png) shows equivalent X728A and X727A fixtures in rows 3–6. Checked `billing_on_cheader1` with a left join to `billing_on_item` so empty claims stayed visible. Require a clear correction before committing a partial batch. In `BillingShortcutPg2Service.calculate`, check every requested code against the dated lookup, including the no-result branch.

## 8. Confirmation discloses only the first date's fee

Set $12.34 before December 7 and $23.45 from that date for one service. Select December 4 and 8, two units. [Confirmation](issue-7277/fees.png) lists both dates but only $24.68. [History](issue-7277/dates.png) rows 1 and 2 and the saved items show $24.68 and $46.90. Reversing the date order in the replay changes which amount is disclosed. Both per-date calculations persisted correctly. Show each price before Save. In c4b3d219c67, `BillingShortcutPg2Service` uses the first calculation for review and calculates later dates in `persistBills`.

## 9. A two-line manual lab note can make the saved result unreadable

Create Lab → Add Test. Use a synthetic patient, a unique accession, code 7941, value 4.20 mg/L, range 1–4, abnormal and final. In Lab Notes type “First line”, press Enter and type “Second line”. Submit and accept.

| Format | Observed | Control |
| --- | --- | --- |
| CML | Success banner, message stored, null indexed accession. Opening the saved lab by its generated ID returned HTTP 500. The log showed an HL7 encoding error and a viewer null pointer. | Plain one-line report opened. |
| GDML | Submission failed. Draft preserved. | Joining the lines with a space and retrying the same form succeeded and displayed both phrases. |
| MDS | Submission failed. Draft preserved. | Same successful retry as GDML. |

The first GDML attempt used two tests at different times. A single test and a plain newline reproduced it. Check `SubmitLabByFormController` and `CreateLab.jsp` from 18acd0d6528, then each adjacent `*LabHL7Generator`. The generators append free text directly into NTE. Verify that a success response always corresponds to an indexed, readable lab.

## 10. Lab comments stop at an ampersand

Repeat with “Before & after”. All three formats accepted it. The raw stored HL7 contained the complete phrase. Each full viewer showed only “Before” with a format-specific prefix in CML. “Before and after” displayed completely for all three. A separate [GDML example](issue-7277/gdml.png) shows “First” from “First & second”. Check HL7 subcomponent handling end to end. The comment displayed to a clinician must preserve the full wording.

## 11. Unrelated Master Record edits can erase Spoken Language

Seed `demographic.spoken_lang` with “Bokmål, Norwegian” from `spoken_languages_codes.properties`. Open Master Record, verify the stored spelling, click Edit, change only the chart number and Update Record. The chart number persists. The language column becomes empty. Registration and Edit both offer “BokmÃ¥l, Norwegian”. The exact stored value cannot match it. Two off-list fixtures, “French (Canada)” and “NOB”, also cleared. French, Norwegian and Cree survived.

Follow c5b529a6660 through `edit-view.jsp`, `edit-form-personal.jsp` and the existing `SpokenLangProperties.load(InputStream)` call. Use the resource encoding and preserve unmatched stored values until explicitly changed.

## 12. Day schedule, history and next appointment disagree

Set two future appointments at 09:00 on consecutive days for the same synthetic patient. The second has status t. Vary only the first row. With SQL NULL, [the day sheet](issue-7277/null-day.png) includes the first booking. [Appointment History](issue-7277/null-history.png) omits it even with Show Deleted selected in the manual check. Master Record and enhanced schedule search both skip to the second day. With a synthetic uppercase D in the live table, history and day view exclude it while both next-date displays still pick it. This tests an imported or legacy state. No normal delete workflow was shown to produce that row.

Check `OscarAppointmentDaoImpl` around lines 212, 531 and 540 against the day and availability changes in db99af9ab8d and cdfe1d87c12. SQL `NOT IN ('D')` and `NOT LIKE '%C%'` exclude null. The latter also admits uppercase D. The empty string, c, cS, d, dS and DS were retained, while C and CS moved the next date forward. The demo uses binary status collation.

## 13. Vitals displays markup in validation messages

From an editable eChart open Measurements → Vitals. Enter BP 121/81 and invalid text for heart rate. Two [validation messages](issue-7277/vitals-error.png) display literal `<li>` tags. Both inputs stayed intact. The database and draft had no partial readings. A corrected manual retry saved the pair once. In `Measurements.jsp` following 18acd0d6528 the client already creates list elements and assigns text. Supply plain error strings.

## Other checks and operational limits

- In Vitals, Playwright let the server complete the save, then dropped its HTTP 200 reply. One loss recovered automatically. After two losses, retry from the chart, retry in the popup and chart retry after closing the popup each produced one reading and one copy in both editor and persisted draft. The editor stayed locked until reconciliation. A manual change during uncertainty was refused. Submitting that changed form after chart retry produced an explicit 409 and preserved the first reading.
- All 14 full Phone searches matched the expected inclusion or exclusion of the fixture after cee6d264c3f and 07fca47e14a. They cover four recognized labels, a second number, both single preference positions, punctuation, international prefix, a double marker and incidental text.
- The 20 Rx replays check the parsed frequency, duration, unit, quantity, current card and unchanged directions. The manual pass also moved between passive monitoring, test schedules and conditional text. These are synthetic card calculations only. No prescription was issued or sent.
- Same Ubuntu 26.04 application, MariaDB 11.8.8 and Chromium setup as the first pass, with DrugRef now running on the private network from the pinned 1.0.2 commit bae19b0127a. The enhanced lookup instance used the same main build with `workflow_enhance=true`. All records were synthetic. No Debian installation, beta10 upgrade, packaged proxy, production interface, BC adjudication or other browser engine was qualified. The tests tracked in this PR target the release harness and ran against the pinned main build.

## Replaying the second pass

Run from the repository root with Node 24, Playwright, the default English Ontario demo login and provider 999998. Use a fresh isolated database with the development fixtures. The SQL client must target the same database as the tested app. Export the test client's MYSQL_PASSWORD and, as needed, MYSQL_HOST, MYSQL_USER and MYSQL_DATABASE. This run used a local mysql adapter forwarding commands to MariaDB inside the disposable DB container. Configure LAB_UPLOAD_DOCUMENT_STORE only if the test process has the disposable app's archive directory mounted. The harness removes owned lab rows and warns when synthetic archive files are retained, as happened here.

```sh
export QA_7277_DISPOSABLE=yes CHROME_PATH=/usr/bin/chromium
export BASE_URL=http://127.0.0.1:19081/carlos
node --test --test-concurrency=1 scripts/exploratory/hospital-dates.js \
  scripts/exploratory/lab-notes.js scripts/exploratory/rx-monitoring.js \
  scripts/exploratory/spoken-language.js scripts/exploratory/vitals-retry.js
# Use the matching instance with workflow_enhance=true for the next-date column.
BASE_URL=http://127.0.0.1:19082/carlos node --test scripts/exploratory/patient-lookup.js
```

These are opt-in reproductions with assertions for the desired behavior. Expect a nonzero exit while defects remain. Run serially. Temporary billing codes X729A and X730A must be unused. The shared [demo session](../../scripts/exploratory/demo-session.js) creates a marked patient and uses the harness cleanup path. Manual fixtures, audit trails and lab archives can remain in the disposable environment. Before automatic registration, add interruption handling and archive cleanup, verify each case on release/2026.08, and keep results on #7277. The manifest validation passed 74/74. No production code changed.
