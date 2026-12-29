# CARLOS EMR · Which beta11 behaviors also occur in 2026 OSCAR 19?

14 December 2026 · [Single triage issue #7277](https://github.com/carlos-emr/carlos/issues/7277) · [Draft PR #7278](https://github.com/carlos-emr/carlos/pull/7278) · [Case ledger](issue-7277/intent-recheck.csv)

**Prioritize the saved hospital dates and incomplete claims (#6–7), unreadable CML result (#9), language loss (#11), lost referral (#14) and missing final-day observations (#19).** Matching OSCAR can establish precedent. It cannot establish that a behavior is safe, intended or new since beta10. Differences between builds also need a beta10 run to date them.

## Evidence and scope

I compared the beta11 main WAR at [44efa2e3159](https://github.com/carlos-emr/carlos/commit/44efa2e31597663769ee6704e8d1003e469b00db) with [OSCAR 19 stable b425be066fa](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) dated **13 June 2026**. Direct access to [OSCAR Galaxy's developer links](https://oscargalaxy.org/links-for-oscar-developers/) returned HTTP 403. I used the [project's record of that link](../oscar19-capacity-recovery.md), checked the stable branch on Bitbucket and built that exact revision. All OSCAR results here use that build.

| Browser replay | Checks | Met | Unmet |
|---|---:|---:|---:|
| CARLOS notes, transitions, address, hospital, lab, language and Vitals | 42 | 12 | 30 |
| CARLOS patient lookup | 24 | 22 | 2 |
| CARLOS invoice | 35 | 11 | 24 |
| CARLOS simulation | 175 | 73 | 102 |
| CARLOS shared flowsheet controls | 8 | 4 | 4 |
| **CARLOS total** | **284** | **122** | **162** |
| OSCAR shared controls and legacy paths | 31 | 9 | 22 |

The [original](beta11-exploration-7277.md), [extended](beta11-extended-7277.md) and [Ontario](ontario-7277.md) passes recorded 895 checks. This targeted recheck overlaps those runs. It adds 7 CARLOS invoice, 18 simulation and 8 shared flowsheet cases and changes 6 invoice cases to hospital visits. The ledger counts a test once even when it observes several fields. A mismatch includes unresolved policy expectations. Manual saves and setup attempts are outside the ledger. The tests remain opt-in.

## Hospital Billing and invoice review

| Item | CARLOS beta11 | OSCAR 19 stable | Interpretation |
|---|---|---|---|
| 6. Calendar after Back | Opening and closing shifts dates back one day in Toronto and Vancouver. UTC held. | Toronto moved Nov 2 and 8 to Nov 1 and 7 with no edit. | Shared date defect. Verify actual saved dates after repeated edits. |
| 7. Missing price | Saving can create an empty $0 header for one day or silently drop a line when another service is valid. The priced day survived. | The calendar sorted Nov 4 first. Save produced two $0 headers with **no** lines, even on Nov 10 when a price existed. | Different stored results. Both offered Save without identifying the affected day. |
| 8. Two rates | Review showed $24.68. Stored $24.68 and $46.90 for two units on opposite sides of a rate change. Reverse-order save also matched both rates. | Review showed $24.68. Stored $24.68 for **both** dates. | Keep CARLOS per-date pricing. Disclose the two amounts before Save. |
| 14. Referral | Back dropped manually entered number and name when the default was off. Saving after Back stored a blank number for A005A, A330A and A007A. | A005A also lost both fields on Back when unchecked. Both builds kept them with the default on. | Explicit unchecking intentionally clears both fields. Merely returning from review did not involve unchecking. Preserve the submitted values. |
| 15. Location | All 10 selected locations had blank review labels even with the correct hidden code. HOP survived Back and three direct-save controls kept their codes. | Review displayed HOP and OTN. Back reset each to 3821. | CARLOS display discrepancy with an improvement on Back. Test display and storage separately. |

For #14 the captured first POST contained both manually typed values regardless of checkbox state. See CARLOS billingON.jsp (checkbox handler near line 496) and BillingOnFormViewModelAssembler lines 499–517 for defaulting, and OSCAR billingON.jsp near 1386. For #15 compare the plain-code behavior of OSCAR billingONReview.jsp near 645 with BillingOnReviewViewModelAssembler near 301, which extracts the suffix after a pipe. For the OSCAR replay choose Clinic explicitly. On this demo after Hospital Billing, starting an invoice without a visit type also produced a legacy HTTP 500 in billingON.jsp near line 359 with a null default service type.

## Ontario claims and intent corrections

**16. Withdraw the office warning expectation.** The default “Not Applicable” value is the clinic number 3821. [Ministry v6.2](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf#page=27) §4.7 page 27, positions 59–62, permits four numeric characters for non-hospital diagnostic services. J103C, J301C, J102C and the A007A control all saved 3821 on Clinic Visit (00). With Hospital Visit (02), a selected admission date and the same default, manually typing J102C, J103C, J301C, G104A, G111A or X182B still led to an actionable review without a location warning. Check the grid-derived service flags in checkSli. Five of those six have a demo flag, with J102C the exception. Prior WCB and large-fee observations still require current policy confirmation.

**17. “Pass” has limited scope.** The 178 historical grouped verdicts all used Clinic Visit. That matters for the 745 master-number and 312 admission-date combinations. Do not extrapolate them to hospital visits. A conflicting service prefix and visit type may itself deserve a warning. The archived field rules, the [outgoing-file checks](../testing/ohip-outgoing.md) and the web simulation answer different questions.

| Stored claim change | CARLOS simulation | OSCAR simulation |
|---|---|---|
| A007A control | Pass | Pass |
| A005A no referral, A007A no diagnosis, $34.70 over three units, $5,000.01 | Pass individually | Pass individually |
| C002A no facility | Clinic passed, hospital flagged | Clinic passed, hospital flagged |
| A007A zero units | Flagged | Passed |
| H001A hospital and W001A institution | Missing facility flagged, populated passed | Not run |
| Clinic with 3821 | J103C and J301C flagged, J102C passed | Different catalogue |
| Hospital with 3821 | J103C and J301C flagged, J102C passed | Different catalogue |
| Hospital with HIP or invented XYZ | Both passed on all three J codes | Different catalogue |

Compare checkHeader1 and the three-character location check in OhipClaimFileService near lines 942–953 with OSCAR JdbcBillingCreateBillingFile near lines 361, 382 and 511. The non-clinic facility gate appears deliberate in both. The location check can flag permitted office values and accept an unknown three-letter value. Confirm the scope of the report and name the unchecked rules. Each OSCAR simulation asserted one processed service for the intended patient. Its From bound excluded the starting day, so I used the previous day as From and the target as To. A same-day range processed zero there. CARLOS included the day.

**18. Data review remains open.** OSCAR's supplied demo had 5,134 fee rows, zero flagged for SLI and no J103C/J301C. It cannot validate CARLOS's 11,401 active rows or resolve the 35 archived location differences. No current fee schedule, adjudication, certification or live submission was verified.

## Flowsheets

The comparison used the same synthetic values and observation times in both systems. The CARLOS-only [Ontario report](ontario-7277.md) has the broader template coverage.

- **19. End Date** kept only the midnight asthma plan on 29 February 2024 in both builds. Moving the end to 1 March included 12:34 and 23:59 too. This isolates an upper bound at midnight. A date-only UI needs clear inclusive semantics. Do not assume the noon and late observations were deleted.
- **20. Only out of Range** reset the eight-result history to four before filtering. Both builds highlighted 152/95 and then lost it behind four newer normal readings. Only CARLOS also highlighted 152/81 in the expanded view, consistent with the split-component change in 18acd0d6528. Maintain that improvement. Confirm whether switching views is meant to discard the requested history length.
- **21. Comment scope** matched across builds. With only the latest BP selected, print media showed 115/77 and seven comments including glucose-unselected and older BP notes. With comments off neither showed notes. Last Only hid older asthma cards but kept their comments. The separate Print Comments checkbox may intentionally include every note. Confirm whether to limit it to the displayed results or label it as all comments. This is within one patient. See the comment collection and filtering order in TemplateFlowSheetPage.jspf and TemplateFlowSheetPrint.jsp.

## Other rechecks

| Item | Evidence and decision |
|---|---|
| 1–4 | All six formatting actions selected the whole draft after Undo. Ordinary typing passed. Acknowledgement followed a change of program. A late US response displaced the newer province in all four fields. Down moved focus back to the calculator menu. Preserve the narrower selection, program, country and focused control respectively. These were CARLOS replays. |
| 5 | chartspace-editor.js near 565 treats previews as temporary. No saved-layout loss was demonstrated. Clarify how the selector and labels distinguish the saved preset from the preview seen in export and on reload. |
| 9 | CARLOS CML accepted two lines but the saved ID failed to reopen (HTTP 500). GDML and MDS rejected the submission with drafts intact. For all three OSCAR choices I found no matching hl7TextMessage row after submission, no retained draft and no visible success or error message. Require readable results after success, or a clear rejection before storage with an editable draft. |
| 10 | All three Lab Name choices in both builds stored “Before & after” in the raw message and displayed only “Before”. “Before and after” displayed completely. OSCAR SubmitLabByFormAction writes the chosen name into MSH but uses the CML handler for all three submissions. These are three user choices with a shared legacy parser. |
| 11 | With the same correctly encoded UTF-8 value, OSCAR selected and retained “Bokmål, Norwegian” through an unrelated chart change, verified by reload and SQL. CARLOS offered corrupted text and stored blank. Distinguish this from imported values “NOB” and “French (Canada)” with no matching option. Decide how to preserve those on unrelated edits. |
| 12 | NULL and uppercase D still disagree across CARLOS screens. OscarAppointmentDaoImpl near 178, 533 and 548 treats the day view and next-date queries differently. The latter exclude C by pattern and omit NULL. OSCAR OscarAppointmentDao near 365 also uses the C pattern. Only the CARLOS UI was tested. A synthetic D in the live table does not establish the effect of a normal delete. |
| 13 | CARLOS still displayed literal list tags on invalid input. All four recovery paths passed. The actionable defect is validation text. |

### Why the language differs in the two builds

Both source files store NOB with the UTF-8 bytes C3 A5 for å. The OSCAR build log records processing spoken_languages_codes.properties. Its packaged entry under WEB-INF/classes has the ASCII escape `\u00e5`. The corresponding beta11 WAR entry still has C3 A5. I loaded each packaged file independently using Java Properties.load(InputStream), the Latin-1 path used by both SpokenLangProperties implementations. The OSCAR value was “Bokmål, Norwegian” and the CARLOS value was “BokmÃ¥l, Norwegian”, matching each edit menu exactly. The beta10 POM also lacked native2ascii and neither the language resource nor this loader changed between beta10 and beta11. Check packages as well as source files when retesting.

## Reproduction

Use fresh disposable databases, isolated from external integrations. Earlier reports describe the CARLOS server and fixture options. Run the [comparison](../../scripts/exploratory/ontario-comparison.js) once per application. For CARLOS use the same harness settings as the [Ontario replay](ontario-7277.md#replay-and-limits), with note formatting and enhanced schedule lookup on the corresponding instances for earlier checks.

```sh
export QA_7277_DISPOSABLE=yes CHROME_PATH=/usr/bin/chromium
export BASE_URL=http://127.0.0.1:19081/carlos
node --test --test-concurrency=1 scripts/exploratory/{ohip-invoice,ohip-simulation,ontario-comparison}.js
```

For OSCAR I built a WAR with Maven 3.9.11 and JDK 8 on a separate Tomcat 9.0.125 container, MySQL 5.7.44, UTF-8, empty SQL mode and America/Toronto. Upstream artifact downloads were restricted. I built htmltopdf-java 1.0.9.7 from phc007 source bbed8aa9476d with JNA 5.12.1 and used standard OpenPDF 1.3.30 in place of 1.3.30.jaspersoft.3 via a temporary build descriptor. No application source changes. Results cover browser HTML, print media CSS and selected database checks. They do not qualify a vendor package, Debian install, upgrade or PDF rendering.

1. Import release/OscarON19.sql and release/patch19.sql. Enable workflow_enhance and new_flowsheet_enabled. Provide a writable document directory (here /var/lib/OscarDocument/oscar/document) and finish the demo login setup. The simulated provider is 999998.
2. Load [oscar19-control.sql](../../scripts/exploratory/oscar19-control.sql) into the empty Ontario demo. Verify one synthetic patient, 12 readings, three test rates and eight October claims with eight lines. Use the local app at http://127.0.0.1:19083/oscar. Set O19_USER, O19_PASSWORD and O19_PIN locally for that demo. The optional lab checks query the isolated o19db Docker container and leave synthetic files and rows. The language check toggles the synthetic chart number. Reset the disposable stack after use.
3. With the harness browser settings above, run the following command.

```sh
QA_7277_OSCAR19=yes QA_7277_OSCAR19_LABS=yes node --test scripts/exploratory/ontario-comparison.js
```

The hospital replay stops at review on OSCAR. To repeat the manual save checks on a fresh fixture, choose two units with diagnosis 250. Save X729A for 2 and 8 November 2026, then X730A for 10 and 4 November. Check both headers and lines, including dates without a matching item.

```sql
SELECT h.billing_date, h.total, i.service_code, i.fee
FROM billing_on_cheader1 h LEFT JOIN billing_on_item i ON i.ch1_id = h.id
WHERE h.demographic_no = 727719 AND h.billing_date BETWEEN '2026-11-01' AND '2026-11-30'
ORDER BY h.billing_date;
```

OSCAR diabetes routes diab2 and diab3 returned 404 and 500 on this install. Template startup logged duplicate validation names. I excluded those routes. A legacy simulation script also reported an undefined registerFormSubmit, but each counted case displayed one service and a verdict. No cross-version claim is made about untested templates, CARLOS-only screens or the full set of 21 items. Current publisher access limitations are in the [Ontario report](ontario-7277.md#reference-limits).
