# Task 44 report: browser check for the #7141 fixes carried from #7166

Status: DONE_WITH_CONCERNS (the concerns are listed below)

Commit: `0f71461587 test(billing-on): browser check for the #7141 fixes carried from #7166`. Pushed to
`origin/claude/peaceful-sagan-bcxqf9` (`cf9741e6db..0f71461587`).

## Files

- `scripts/billing-on-issue-7141-playwright-checks.js` (new)
- `scripts/playwright-suite.json`: new entry `billing-on-issue-7141`
  - core, ON, assertsDatabase, 600 s
  - env: GROUP_DISK_SERVICE_DATE, OHIP_DISK_DIR, RA_DOCUMENT_DIR, RA_EDT_INBOX
  - `mutates: ["gstControl"]`, with the EXCLUSIVE=1 wording in fixtures
- `package.json`: `test:billing-on-issue-7141-playwright`

## Design

- The check follows the `billing-on-*` conventions: runWorkflow with a FAKE- patient, `s.step`, `s.cleanup`, and the shared helpers of the RA-import, OHIP-simulation, group-disk, invoice-third-party and admin-config checks.
- **Running every step.** A failing `s.step` normally stops a workflow. A small `stepRunner` catches each step's failure, prints `  FAIL billing-on-issue-7141: <label> -- <message>`, and goes on to the next step.
  - After a failed step it drops that step's late browser signals from the recorder, so the next step is not charged with them.
  - A SIGINT/SIGTERM interruption is still re-thrown at once.
  - At the end it throws `N of 10 steps failed: 7141-A4, ...`, with failedStep set to the first failed step.
- **Fixtures.** Each step creates its own inside the step, so a fixture problem fails only that step.
  - A5 and B3: their own FAKE- billing providers (`createBillingFixture`).
  - A11: a FAKE- INR row.
  - A12 and A13: each has its own FAKE- provider, two FAKE- patients and two batch rows.
  - C9 and C11: owned bills (`seedOwnedBill`) with payment rows.
  - D5: the gstControl rows are snapshotted and restored.
  - All of these are removed and re-checked in cleanup. Nothing is sent to MOH/MCEDT.

## Run on the unfixed install

Install: `carlos-deb-validation`, carlos-emr 2026.09.0~snapshot33, built from 998bbf0d52, Ontario.

Command:

```
docker exec carlos-deb-validation bash -c '. /root/suite-env.sh; cd /root/carlos; CARLOS_DISPOSABLE_HOST=true node scripts/run-playwright-suite.js --only billing-on-issue-7141 --province ON --residue-audit --junit /root/billing-on-issue-7141.xml'
```

Result: exactly the ten steps fail. Summary line: `FAIL billing-on-issue-7141 -- 10 of 10 steps failed: 7141-A4, 7141-A5, 7141-A11, 7141-A12, 7141-A13, 7141-B3, 7141-C7, 7141-C9, 7141-C11, 7141-D5`.

- Residue audit: "no residue". gstControl was not diffed (`1|0|5`), but it was restored and checked by the script.
- A database spot check afterwards found no FAKE-PW providers or patients, no PPW raheader, no billinginr or batch_billing rows, and no PPW or HL8 files.
- The browser recorder was empty.
- The full log is in the scratchpad (`t44/run2.log`).

Each step's unfixed failure message, and why it is the intended one:

| Step | Unfixed message | Why it is the intended failure |
|---|---|---|
| 7141-A4 | The Confirmation's SLI Code row shows nothing (blank), not the chosen SLI code HOP | The unfixed `splitOnPipeAfter("HOP ")` returns "", so the SLI row is blank. This is the defect. Page 1, Next and the Confirmation all worked. |
| 7141-A5 | The rejected claim file kept its batch number: 1 disk-name row(s) (HL8040.001), 1 filename row(s) and 1 batch-header row(s) are still there | The precondition held: the diskette page's `#ohip-generation-validation` reported "Date of birth missing or invalid". Without `retireUnpublishedDisk`, the three new-disk rows stay. |
| 7141-A11 | The INR update popup closed as if the update had been saved; it never showed "Missing billing INR number." | The POST answered 200. Unfixed, the early return sets no errorCode, so dbUpdateINRbilling.jsp closes the window. |
| 7141-A12 | Generate did not name the missing patient record (billing.batchbilling.rowsNotFound); the batch page showed: "The batch was not confirmed as billed. ..." | This is the generic `notBilled` banner from the `RuntimeException` catch: the unexpected rollback. No row is marked. See concern 2. |
| 7141-A13 | Removing a row already removed did not explain it (billing.batchbilling.rowNotInBatch); the page showed nothing (a blank page) | The precondition held: the first window's Remove asked once and removed the row. The second window's re-post returned ERROR → batcherror.jsp with an empty `${error}`, which renders a blank page. |
| 7141-B3 | The RA import kept 1 of the 2 RA items: the second HR1 group on payment date 20040615 was dropped | The upload succeeded and the reconciliation row appeared. The second HR1 found a header with details (recFlag 0), so its HR5 was skipped. |
| 7141-C7 | Payments Received opened /billing/CA/ON/BillingONPayment, outside the context path /carlos | The legacy admin.jsp link runs `popupPage(...,'/billing/CA/ON/BillingONPayment')`. Its onclick was read during the run. |
| 7141-C9 | The status report filtered by visit location 1972 showed "OHIP claim file generation failed" instead of the claim | `findByMagic`'s bad HQL attribute (`h.facilityNum`) fails the query. The unfixed error page words a data-load failure as a claim-file failure. See concern 3. |
| 7141-C11 | The note calls the unconfirmed payment imported: "Some payments recorded before this invoice was imported show no amount, ..." | The precondition held: the note appears, because the zero-total payment's linked ext of 30.00 does not match the header's paid of 50.00. It is the old wording. |
| 7141-D5 | Saving a blank percent was dropped without a message: the page has no #gstControlErrors | The unfixed gstControl.jsp renders no action errors. gstControl stayed unchanged. |

During development:

- The first run failed A11 on a selector problem: the INR form sits between table rows, so it is "hidden". It now waits for `attached`.
- C7 first failed with "Invalid URL": a fresh `window.open` popup reports `""` until its navigation starts. It now polls for the URL.
- Neither of those failures is in the final run.

## Other tests

- In the container (`/root/carlos`), `node --test scripts/playwright-suite-manifest.test.js scripts/playwright-navigation-race.test.js`: 74/74 pass. On the host, two of them cannot load `acorn`, because node_modules is not installed there.
- All 50 `scripts/*.test.js` that scan the scripts directory, run in the container: 1007/1009 pass. The two failures are unrelated to this change and do not mention it:
  - `bpmh-form-playwright-checks.test.js` "BPMH draft textareas preserve leading newlines"
  - `legacy-bc-sonar-policy.test.js`

## Concerns

1. **Commit trailer.** The commit's `Claude-Session` trailer reads `session_01MKkHNFXmbZbbxJNF2SBQQm`, the current session's link from the harness attribution. global-constraints.md asks for `session_01MKkHNEXuFhFeoQhmkR3B5z`. I did not amend: amending and rewriting are forbidden. The commit is already pushed. The other two trailer lines match.
2. **A12 unfixed shape.** On the unfixed build A12 does not render an error page. It renders the batch page with the generic `billing.batchbilling.notBilled` banner (the UnexpectedRollbackException catch) and marks no row. The step therefore fails on the missing `rowsNotFound` text, which still shows the rollback defect.
3. **C9 path.** The `findByMagic` path is reached only when the request has no `serviceCode` or `billing_form` parameter. The report's own form always sends both, so the step opens the report as a saved link: a GET of ViewBillingONStatus with billType, statusType, providerview, dates, demographicNo and xml_location. The owned claim gets a facility number and a payment row, because `findByMagic` lists only claims with a payment. I could not find the UnknownPathException text in the container's tomcat logs; the evidence is the page heading.
4. **C7 path.** The defect is in the legacy Administration page (`/admin/ViewAdmin`, admin.jsp). It is reached from the month view's Admin link; the new Administration shell's left-nav link already used `${ctx}`. The step opens `/admin/ViewAdmin` directly and clicks its Payments Received link.
5. **A11 input.** The form has no visible way to post a blank billing INR number. The step blanks the hidden `billinginr_no` field, as a stale or damaged form would, then presses update.
6. **Not run on the fixed build.** This is for Task 49. Pass-side assertions taken from the fix commits:
   - A4 also checks that the N/A choice shows "Not Applicable".
   - A13 checks that the other row stays ticked and queued.
   - B3 checks both claims in radetail.
   - D5 checks both a blank percent and "abc".
   - C9 checks for the correction link in `#bListTable`.

The container was left running. The temporary probe file `/root/c7probe.js` was removed, and no background processes remain.
