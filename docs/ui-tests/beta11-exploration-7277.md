# CARLOS EMR · Beta11 exploratory Playwright report

[Single tracking issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · 14 December 2026

[Second pass and case ledger](beta11-extended-7277.md) · 72 more cases covering billing, manual lab results, appointments, patient search, prescribing, Vitals and language preservation. Combined results across both passes are 57 passes and 32 failing assertions in 89 cases, grouped into 13 findings. The rest of this page describes the first pass.

## Build and test selection

The tested source is [main at 44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db). Its Maven version is 2026.08.0-beta11. The comparison starts at [2026.08.0-beta10](https://github.com/carlos-emr/carlos/compare/e82bfe3876f40800581c57d28b88adc8f1498d55...44efa2e31597663769ee6704e8d1003e469b00db). The test branch starts at release/2026.08 e795043c7f4. The two branch tips differ, including in ChartSpace and demographic scripts. Recheck on the maintenance line before backporting any fix.

The end-to-end diff contains 5,640 changed files, including 1,346 in src/main/java, 710 in src/main/webapp, 21 under database, 1,163 under src/test and 2,117 under scripts. I grouped UI and service changes by workflow and prioritized cases where a user's second action could invalidate the first, lose data or disagree with another screen.

I searched both suite manifests (1,158 entries on main, 1,157 on release), the check implementations and adjacent standalone browser scripts. No existing suite was run for credit. Shared setup such as signing in or opening a patient is incidental to the new checks.

| Changed area | Existing coverage excluded | Additional question |
| --- | --- | --- |
| Encounter formatting, 05274114a0e | note-format-toolbar-browser-check selects the entire note and checks two Undos | After editing only the middle line, what will the next keystroke replace? |
| ISO addresses, c5b529a6660 and e4a53c3d7d6 | demographic-stored-province and demographic-postal-validation check initial values, unrelated saves and invalid postal codes | Can a slower first lookup replace a more recent choice? |
| Clinical Programs, e795043c7f4, migration 1.0.59.80 | el-jstl-pages inspects list links, facility-disable-browser uses static rows, waiting-list-* covers the separate appointment queue | Do referrals, capacity decisions, staff assignments, queue filters and totals agree? |
| Clinic Messages, e795043c7f4, migration 1.0.59.78 | admin-messages covers the former SystemMessage path and scheduled expiry | Does dismissing a banner affect its sibling or hide a newly edited version? |
| ChartSpace, 05274114a0e, 2467a30b0ed and 308b7b43b1e | chartspace checks read-only widths, focus and injected block responses | Do editor changes, discard and reload respect the selected scope? |

## Environment

- Built with JDK 25.0.3 and Maven 3.9.11 using `mvn -B -ntp -Dmaven.test.skip=true -Dmaven.javadoc.skip=true package`. WAR SHA-256 `cee66d1b4d8b60ec55d23f7e0261d9eb237af8dbc2dbfd471688afce875e0eaf`.
- Deployed Maven's exploded webapp at /carlos in a disposable Ubuntu 26.04.1 container. Tomcat 11.0.29 and Temurin 25.0.5.1 came from the pinned devcontainer image. Used the development server.xml on port 18080, local-only host mapping 19081, America/Toronto, development carlos.properties plus iso3166.2.enabled=true.
- Separate MariaDB 11.8.8 container using .devcontainer/db/scripts/populate_db.sh, Ontario migrations through 1.0.59.80 and synthetic demo records. Chromium 154.0.8037.57 driven interactively with Playwright 1.60.0 on the Debian host.
- This is a direct application test. Package installation, upgrades, front-door behavior, BC-specific workflows, external services, full regression suites and a running beta10 control are outside the evidence. A finding in changed code does not alone establish when the defect first appeared.

## Findings

I would prioritize the first three for release triage. The risk assessments below describe the observed interaction and the potential consequence. No real patient information was used.

### 1. Undo after partial formatting selects the entire encounter note

**High priority.** In a second disposable Tomcat instance with the same WAR and `encounter.render_markdown=true`, I opened the legacy eChart for demo patient 7. Formatting is opt-in. With the default clinic setting the toolbar was absent.

1. Enter three lines, `FAKE start`, `Review plan` and `FAKE end`. Select just the middle line at offsets 11–22.
2. Press Ctrl+I, then Ctrl+Z. Type `Changed` without moving the caret.
3. Both surrounding lines disappear. Undo restored the original characters but selected offsets 0–31. Typing replaced the entire note. Native replacement followed by Undo restored 11–22 and preserved both other lines.

The same failure occurred for Bold, Heading, Bullets, Numbers and Link, both in the live chart and in the isolated script. I restored the initial editor text. I did not sign the note or establish permanent loss. In `js/noteFormatToolbar.js`, `apply` selects the entire textarea for the native replacement command. Test the resulting selection as well as the string.

![Selection immediately after Undo in the running eChart](issue-7277/undo.png)

### 2. Capacity confirmation follows a referral to another program

**High priority.** In Clinical Programs create active, non-confidential **FAKE A Direct** and **FAKE B Direct**, each with capacity 1 and waitlist off. Enroll demo patients 2 and 3 respectively. Create **FAKE C Queue** with capacity 1 and waitlist on.

1. From the Master Record open a referral for another patient. Select full A. Submitting without confirmation correctly asks for it and preserves urgency, reason and multiline notes.
2. Check the capacity box for A. Change to empty C, then to full B. The hidden box stays checked on C and reappears checked on B. Direct A → B also reproduced.
3. Submit without acknowledging B separately. Demo patient 4 was enrolled in B. Both the waitlist screen and the database showed two active enrollments for B's single slot. The checkbox should clear whenever the destination changes.

`programs/programReferralForm.jsp` changes the warning and wrapper visibility in `syncProgramMeta`. The form still carries the previous boolean to `ProgramReferralManagerImpl.referPatient`. The original replay stopped before submission. Once the checkbox resets, the updated replay submits without confirmation, checks the prompt, unchanged enrollments and preserved fields, then confirms and verifies that only B gains an enrollment.

| Before switching | After switching without a second check |
| --- | --- |
| ![A confirmed](issue-7277/program-a.png) | ![B inherits the check in a second run](issue-7277/program-b.png) |

### 3. A delayed US lookup erases a newer Canadian province

**High priority.** Reproduced in **four** combinations, mailing and residential addresses in both Master Record → Edit and Search → Create Demographic. ISO selectors were enabled.

1. Delay delivery of the US division response in Playwright. Select United States, then Canada. Wait for Canada's real response and choose Québec.
2. Release the earlier US response unchanged. Both requests returned 200.
3. Country stays CA, province changes from CA-QC to blank, and the list offers US states such as Alabama. The form value is now an empty string. The user should still see Québec and Canadian options.

The handlers in `js/demographic/province-lists.js` and `js/demographic/registration.js` repopulate lists when responses arrive. Check the most recent choice independently for each address. No patient update or registration was submitted. The evidence establishes an incorrect outgoing form value, not a confirmed database overwrite.

### 4. Calculators takes keyboard focus from Quick Open

**Medium priority.** In the legacy chart, focus Calculators and press Enter. Tab past the last of seven menu entries into Quick Open and type `FAKE`. Down moves focus to Body Mass Index. Up in a separate run moved it to Simple Calculator. The menu remained expanded after Tab. It should close when focus leaves, and Quick Open should receive its own keys. Escape returned focus to the toggle, clicking in the note closed the menu, and Up/Down wrapped correctly inside it.

The document keydown handler in `js/newCaseManagementView.js.jsp` acts while the menu is visible even when the active element is elsewhere. No external calculator was opened.

### 5. ChartSpace shows the wrong preset during a temporary preview

**Medium priority.** From a Family practice chart, choose Edit layout → Cardiology and accept the change. Reopen Layout as text. The exported preset is `cardiology`, including the ECG widget, but both the editor selector and the chart label say Family practice. Before chart reload the live body reports `data-preset="cardiology"`. After the offered reload ECG appeared but the label still said Family practice. A second patient and the provider's saved layout remained on Family practice as intended.

Compare the template reload in `js/chartspace/chartspace-editor.js` with `applyLayout` in `chartspace.js` and the server-rendered layout label. The expected preset indication should follow the preview while retaining the temporary marker. No evidence of cross-patient data mixing.

## Manual test ledger and adjacent workflows

Each row records a distinct observation or a group of related steps. These rows overlap with the replay cases below. Do not add the two sets of results together.

| Workflow | Manual steps and observed result |
| --- | --- |
| Sign-in layout (20675ecf49e) | French Canadian, 320×568, 390×844, 568×320 and 768×1024. Controls stayed within the horizontal viewport. Tab moved from username to password, PIN and Submit as designed. Both visibility buttons updated pressed state, but their accessible names remained in English on the French screen. Track as a localization gap. |
| Clinic banner | Add two future-dated all-clinic messages, dismiss A, refresh the existing day sheet. Only B remained. Edit A without changing expiry and refresh. A reappeared with its revised text alongside B. |
| Clinic message removal | Expire B immediately. Only revised A appeared on refresh. Cancel deleting B and verify that its expired row remains, then confirm deletion and verify A alone remains. |
| Referral to existing chart | Open a Master Record and legacy eChart before submitting a referral. The chart's Clinical Programs panel updated automatically. The already open Master Record still showed no referrals until refreshed. After refresh both showed ENROLLED. Treat this as a refresh limitation. |
| Queue setup | Add a lead to C and assign doctor 999998. Refer patient 5 Routine, then 6 Urgent, both assigned to that provider. Filter C by All Active and Assigned to Me. Urgent sorted first. |
| Queue actions | Hold, Resume and Enroll 6. The program, status and assignment filters persisted. Cancel enrolling 5 at 1/1. Patient 5 stayed waitlisted. Complete 6, enroll 5 and confirm the Completed and Enrolled filters each show the correct single row. |
| Stale form | Open a referral to C for 8. Deactivate C from another window. Submission was refused with an inactive-program explanation. Existing enrollment remained visible. Reactivate C. |
| Staff removal | Save the lead as default and remove that staff member. The default cleared. Existing assigned enrollment stayed visible under Assigned to Me with a Reassign warning. |
| Duplicate and decline | For 9 at full C, unconfirmed submit was refused. Confirmed referral joined the queue. A second confirmed submission was refused as already active. Decline moved it from Waitlisted to Declined. |
| Linked Tickler | Refer 10 to C as Urgent with confirmation and follow-up checked, then withdraw. The Withdrawn filter showed 10. The database showed the linked High Tickler assigned to the creator and completed (C). |
| Report | Run for C with reversed dates. They reordered. Run for the one local day containing the referrals (2026-12-13 in Toronto). The table, CSV and persisted referral statuses agreed. Four referrals, zero waiting, zero on hold, one each enrolled, completed, declined and withdrawn. |
| ChartSpace import | In the template editor omit required header items. The rejected import left the editor open and explained the problem. Correct it with a second header row (phone and city), Labs always visible, six rows, bold and #874e95. The personal layout saved and survived reload, including those exact settings in exported JSON and storage. |
| ChartSpace and old chart | While previewing Cardiology, enter synthetic unsaved text in the embedded note. Cancel both Reload the chart and Open legacy eChart. Both prompts preserved the draft. The other patient's saved layout remained in place. After reloading the preview, the first Discard left ECG and the temporary marker present. A second Discard cleared them. Repeat this sequence when fixing the preset labels. |
| PDF import and existing eForm edit (acc7e8831f1) | In the live Visual eForm Editor import a blank portrait Letter PDF as background, then append a separate landscape Letter PDF. Save as a new form, reopen the saved ID and verify both backgrounds loaded in order (1391×1800, 1800×1391). Cancel an append, then apply a third portrait page and Undo. The original two pages and edit identity survived. Two early image requests returned 404 during initial save, followed by 200 responses and successful reopen. No persistent image loss observed. |
| Prescriptions → Preferred Pharmacy | From a Master Record open Add Pharmacy. Enter phone and fax extensions 003 and 004, a second number with “after 6 pm” and a Notes value. Leading zeros survived formatting, the second phone got the Notes instruction, and Notes was unchanged. Close without saving and reopen. Draft values, invalid state and alerts cleared. No drug catalogue lookup or prescription transmission was tested. |

The French labels and the two refresh observations are follow-ups on #7277. They are separate from the five primary regression groups. The development environment reported an unavailable DrugRef service, an unavailable eForm PDF print renderer and a missing form XML archive directory at startup. I created the archive directory during setup. These paths, printed output, fax delivery, BC billing, lab interfaces and multi-site behavior remain unverified.

## Replay and harness adoption

Run on disposable synthetic data with the default demo login, two full direct programs as described above and the completed queue fixture. Use a Family practice chart with no other open editor for patients 1 and 2. The calendar day must match the clinic's date when the four C referrals were created. The replay reads the finished queue. The manual run created the programs, referrals, clinic messages, layout and eForm in the disposable deployment. The scripts require that shared state. Start with demo patient 10 outside A and B. A successful confirmation enrolls 10 in B. Restore the disposable snapshot before rerunning or comparing queue totals.

Use Node 24 and the repository's Playwright installation. Set the browser and local URL to match the deployment.

```sh
export CHROME_PATH=/usr/bin/chromium
export BASE_URL=http://127.0.0.1:19081/carlos
export QA_QUEUE_DAY=2026-12-13 QA_7277_DISPOSABLE=yes
node --test --test-concurrency=1 scripts/exploratory/note-selection.js scripts/exploratory/province-order.js \
  scripts/exploratory/clinical-transitions.js scripts/exploratory/adjacent-workflows.js
```

| Opt-in script | Pass | Fail | What was verified on beta11 |
| --- | ---: | ---: | --- |
| [note-selection.js](../../scripts/exploratory/note-selection.js) | 1 | 6 | Chromium control plus six partial formatting actions. Same toolbar source on both branches. |
| [province-order.js](../../scripts/exploratory/province-order.js) | 0 | 4 | Two screens × two independent address pairs. Real responses with controlled timing. |
| [clinical-transitions.js](../../scripts/exploratory/clinical-transitions.js) | 0 | 3 | Calculator keyboard exit, direct program switch and temporary preset consistency. |
| [adjacent-workflows.js](../../scripts/exploratory/adjacent-workflows.js) | 3 | 0 | French layout and Tab order, PDF append/cancel/undo and filtered CSV. |
| **Total** | **4** | **13** | **17 cases. Thirteen failing assertions describe five defects.** |

These explicit regression checks assert the desired behavior, so known problems produce a nonzero test result. They stay outside the automatic manifest. The standalone formatting check needs no server. For suite integration, use runWorkflow to own patients, isolate provider layout and program fixtures, restore them on failure, and verify cleanup. Register each lane after its fixtures and assertion failures are resolved. The PDF and layout checks can then share existing login and browser setup without repeating the existing baseline assertions.
