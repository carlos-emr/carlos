# SDD ledger — plan: /home/user/carlos/docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md

Spec: carlos-emr/carlos#7154 (copy: spec-issue-7154.md in this workspace), #7163 Keep checklist.
Branch: claude/peaceful-sagan-bcxqf9. Plan commit 1db8d3b045 (on top of cc560ed1e3 = 998bbf0d52 + #7166).
Execution: Subagent-driven, chosen by the user 2026-12-10.

## Pre-flight scan

Per-task self-consistency: every task's Files/Interfaces/tests were reviewed against c-base (cc560ed1e3) while the plan was written (parts A-E reviewed; Review Focus tests verified present; name cross-check: every consumed name is produced by an earlier task). No task mandates an assert-nothing test or duplicated logic block.

| Tasks | Shared file / interface | Produces vs consumes | Finding |
|---|---|---|---|
| 1, 3 | BillingOnDiskService (+GroupDisk test) | 1 changes regenerateGroupDisk append; 3 changes claim leave-out | Different methods; sequential. OK |
| 2, 3 | OhipClaimFileService (+test) | 2 filedInAnotherBatch; 3 refreshPatientAndCheckSendable | Sequential; line refs shift, find by method name (Global Constraints). OK |
| 5, 6, 7 | BillingClaimSubmissionService, BillingShortcutPg2Service (+tests) | 5 providerNoFromSelection/warningHtml; 6 isMinistryServiceCount backstop; 7 percentSubtotal (JS) | Sequential, distinct methods. OK |
| 7, 8, 9 | ontario-billing-form-regressions.test.js (existing, #7166) | each adds cases | Append-only. OK |
| 9, 12 | billingONCorrection.jsp | 9 must not touch correctionVersion; 12 adds it | Consistent (Task 9 text names Task 12). OK |
| 10, 11, 12 | BillingCorrectionService, refusal exception/page, UpdateBillingOnCorrection2Action test | 10 produces BillingCorrectionRefusedException + correctionRefused result; 11/12 consume | Order matches. OK |
| 10, 13 | struts-billing.xml | 10 correctionRefused result; 13 INR "refused" result | Different actions. OK |
| 12, 24 | BillingOnCorrectionRenderComposer (+test) | 12 compose()/correctionVersion; 24 composePaidAndPayer | Different methods; Task 24 line refs shift after 12 → by method name. OK |
| 12, 13, 50 | docs/form-submission-guard.md | 12 version check text; 13 INR_BATCH scope; 50 final align | OK |
| 13, 14, 16 | ViewInrBillingGeneration2Action, ViewOnInr… | 13 constructors/guard; 14 legacy bill id; 16 creator from session | 16 declares Consumes Task 13. OK |
| 15, 16 | BatchBill2Action | 15 RowNotBilledException; 16 add() creator | Different methods. OK |
| 17, 18 | BillingOnRaService (+test) | 17 claimIdFromAccountingNumber/getRABillingNo4Code; 18 header reuse/RaAlreadyImportedException | Sequential. OK |
| 18, 19, 28, 30, 31 | BillingOnPartialResultBannersJspIntegrationTest | each adds @Tests; 19 adds billingEAreport.jsp to rendered pages | Append-only. OK |
| 22, 23 | FeeScheduleImportService, ScheduleOfBenefitsUpload.jsp (+test) | 22 FeeScheduleAppliedChange(3-arg)/compareBillingCode; 23 consumes | Declared. OK |
| 24, 25, 26 | BillingOnPayments2Action, BillingPaymentDeletionService (+tests) | 24 balance/negative-paid guard; 25 consumes deletion order; 26 DeletedPayment return | Declared. OK |
| 24, 30 | BillingPaymentLedger.balance | 24 produces; 30 consumes | OK |
| 27, 28 | BillingInvoiceTemplate.jrxml / PdfRecordPrinter | 27 template params; 28 template cache | 28 consumes 27. OK |
| 28, 31 | BillingOnStatusViewModel, billingONStatus.jsp, billing-on-status-page.test.js | 28 creates node test + submitForm; 31 adds checkAll cases | Declared. OK |
| 29, 34 | BillingONCHeader1DaoImpl (+IT) | 29 findByMagic/findByMagic2; 34 count_larrykain_other | Different methods. OK |
| 30, 32 | BillingONExtDao/Impl (+IT) | 30 getPayMethodDesc/existsByKeyAndValue; 32 find end-exclusive (only caller GstReportService) | OK |
| 35, 39 | ServiceCodePersister (+test) | 35 private code GST/date; 39 fee-row targeting | Sequential. OK |
| 36, 37 | manageBillingform.jsp | 37 consumes 36's version | Declared. OK |
| 10,22,23,28,30,36,42 | oscarResources_*.properties | distinct keys | Each adds own keys, \uXXXX, all 5 bundles. OK |
| 40, 48 | bonus indicator XMLs | 48 reads them only | OK |
| 44-48 | scripts/playwright-suite.json, package.json | each registers own check | Append-only. OK |
| 50 | node inventory | after last .test.js change (Task 48) | Ordered. OK |

Rulings:
- Ruling: Tasks run strictly in plan order 0→53; shifted line numbers are resolved by method name — Global Constraints already say so — cost if wrong: an implementer edits the wrong hunk; the task review catches it.
- Ruling: Browser Tasks 43-49 run after all code tasks as planned; Docker may need `dockerd` restarted — cost if wrong: time only.

## Task log
- Ruling: Task 0 run by the controller (setup and baseline only, no code) — nothing for a reviewer to judge — cost if wrong: none.
- Ruling: the user (2026-12-10) added: after the PR opens, drive CI green, post my own inline review comments, request CodeRabbit review, fix valid findings, DCO sign-off on every commit — scope of Task 53 and after — cost if wrong: none.
- Note: Maven must run with JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 (shell default is 21).
Task 0: complete (no commits; HEAD 1db8d3b045; baseline 2758 tests, 0 F, 0 E, 11 skipped; node 6/6; keen-gauss and release/2026.08 have nothing new)
- Ruling: user asked (2026-12-10) for any additional tests needed to verify behaviour (unit, integration, node, Playwright); appended to global-constraints.md, which every implementer and reviewer reads — cost if wrong: more test code to review.
- Ruling: commits carry `Signed-off-by: Michael Yingbull <michael@maplecreekmedical.ca>` (user: "sign off dco on my behalf"; identity from #7166's commits), not `-s`, plus the harness Co-Authored-By/Claude-Session trailers — cost if wrong: re-sign later commits. The plan commit 1db8d3b045 (already pushed, doc only) keeps Claude's sign-off; DCO CI accepts any Signed-off-by, and rewriting would need a force-push.
- Task 1 commit re-made as b2a99363e7 (was 6b9fe36437, unpushed) to fix trailers; content identical.
Task 1: complete (commits 1db8d3b..b2a9936, review clean)
- Minor (Task 1, deferred to final fix wave): add `verify(regenA, never()).writeFile(anyString())` in shouldWriteSameBytesAsGeneration_whenRegeneratingTwoMemberGroupDisk.
- Task 2 ⚠️ checked: readInBillingNo() is called only from BillingOnDiskService regenerateGroupDisk (:492) and regenerateSoloDiskFilesAndFinalize (:611); first-time generation never sets propBillingNo. Resolved.
Task 2: complete (commits b2a9936..4810fb0, review clean)
- Minor (Task 2, deferred to final fix wave): move LEFT_OUT_* constants to the class constants block in OhipClaimFileService.
- Task 3 concerns handled: implementer skipped RED; controller ran the new tests against 4810fb0f47's main sources: 6 fail exactly as the brief predicts (WCB x2 incl. site, US-AK, missing province x2, suffix), pins pass; tree restored. WCB with null/blank province stays WCB = brief's isOtherProvince definition. HER 81 chars = brief.
- Ruling: Task 3 fix round 1 also carries two reviewer Minors as added tests (RMB site-file row; PAT+BC keeps PAT) — user asked for full verification tests — cost: two small tests.
Task 3: minor (deferred): `[A-Za-z]{2}` lets lowercase "bc" through to HER as is (pre-existing); LEFT_OUT_* constants declared mid-class.
Task 3: fix round 1/5 (3 addressed, 0 open — real-run left-out row, RMB site row, PAT+BC keeps PAT; commits 7ee11f2..33a8a42)
Task 3: complete (commits 4810fb0..33a8a42, review clean)
Task 4: complete (commits 33a8a42..cba725a, review clean)
Task 4: minor (deferred): no test for sparse DOB (null year/month -> dob < 8 chars) or lowercase/"Female" sex in batch headers; addItems calls requireBillingService only for its throw (comment).
- Task 5 ⚠️ checked: billingShortcutPg2.jsp:85 renders ${shortcutPg2Model.combinedMsgs} raw (pre-rendered HTML by design); the service encodes the code with SafeEncode.forHtml. Resolved. Shortcut Playwright re-run (scripts/billing-on-hospital-shortcut-playwright-checks.js) is carried to the browser tasks (43-49).
Task 5: complete (commits cba725a..6c1cbc1, review clean)
Task 5: minor (deferred): legacy shortcut path persists only percentageRows.get(0) (pre-existing; several percentage codes -> only first stored) — candidate for #7168; unchecked ArgumentCaptor warning and FQ names in BillingShortcutPg2ServiceCalculationUnitTest:158-165; unit "1.0"/"001" warning untested.
Task 6: complete (commits 6c1cbc1..18f748c, review clean)
Task 6: minor (deferred): "HCP|RMB|WCB" inline regex in BillingClaimSubmissionService:84 (constant beside BILLTYPE_MINISTRY_PREFIXES); shouldSaveMinistryClaim_whenUnitIsNull asserts only saved(); static import order in BillingShortcutPg2ServiceCalculationUnitTest.
- Browser re-runs owed (to browser tasks 43-49): billing-on-hospital-shortcut-playwright-checks.js (T5), gap-billing-bill-form-validations-playwright-checks.js (T7).
- Ruling: Task 7 approved; extra behavioural node test for onCheckMaster requested under user's full-test instruction (reviewer Minor 1). Minors deferred: premium free-text 'abc' -> total NaN (pre-existing, same as service rows); clamp writes unformatted nMin/nMax (pre-existing).
Task 7: fix round 1/5 (1 addressed, 0 open — behavioural onCheckMaster node test; commits b15307a..46944dc)
Task 7: complete (commits 18f748c..46944dc, review clean)
- Browser re-runs owed (T8): SLI 'HOP' survives Back to Edit step (added to an existing Playwright script, unrun); single-click grid code added once/unticked not; favourites header no '?' icon, pen inside Edit link opens editor; referral '12' blocks review with 'Wrong referral code!'.
Task 8: complete (commits 46944dc..0dcf8d6, review clean)
Task 8: minor (deferred): duplicate A007A fill in gap-billing-bill-form-validations-playwright-checks.js ~:97-99.
- Browser re-runs owed (T9): billing-on-correction-*-playwright-checks.js.
Task 9: complete (commits 0dcf8d6..ecef5c7, review clean)
Task 9: minor (deferred): third-party fixture returns null for `payment` where the page has a span (JSP :912); no node test for >999999.99 / >2-decimal refusals in validateAllItems.
- Ruling: Task 10 JSP passes the refusal argument as <fmt:param><carlos:encode .../></fmt:param> instead of the brief's ${carlos:forHtmlContent(...)} in a value attribute, because the CI encoder lint rejects the brief's form — same output — cost if wrong: none. Later tasks rendering refusal args (11, 12) should use the same form.
- Ruling: Task 10 approved; reviewer Minors 1-3 fixed now (struts result pinned by test; NULL total/paid third-party settle refused like the Ministry path instead of a 500; log assertion pins bill-id-only) — user: no errors/silent failures — cost: one extra round.
- Browser owed (T10): 409 + Cache-Control no-store via real Struts dispatch on the correction refusal page; check the "Record a refund in the Payments window first" wording is reachable for HCP/RMB/WCB bills.
Task 10: fix round 1/5 (3 addressed, 0 open — NULL balance refusal, struts result pinned, bill-id-only log; commits 022a348..49a770d)
Task 10: complete (commits ecef5c7..49a770d, review clean)
- Ruling: Task 11 — A6's "Status D never marks the items deleted" part is NOT fixed. Marking lines D on bill deletion breaks un-delete (the correction page allows D→O and shows only active lines; the bill would come back with no lines and total 0.00) and makes later saves of a D bill zero its total. No schema-free way to know which lines to restore. The block is removed; the kept behaviour is pinned by tests (delete keeps lines+total; un-delete restores). Add to #7168 — cost if wrong: deleted bills' lines stay active, as before (status quo).
- Ruling: Task 11 — null-safe comparisons in updateBillingItems for legacy NULL item fields (Review Focus 1; user: no errors).
- TODO (controller): comment on #7168 adding the A6 deleted-bill-lines item, and note it in the PR body.
- Done: #7168 comment added for the A6 deleted-bill-lines item (issuecomment-7580006616). PR body must mention it.
- Pending for Task 11 fix round: pre-existing NPE when a bill has a stored billing date and the form posts a blank appointment date (BillingONCHeader1.setBillingDate(null)) — user wants no crashes; refuse visibly or keep the stored date.
Task 11: fix round 1/5 (rulings 1-2 addressed; review then found Important: two-pass matching mispairs same-code lines → silent wrong total (plan-mandated); commits e1f2ce7..3f9917c)
- Ruling: Task 11 Important fixed now via slot pairing on posted ORIGINAL hidden values + id-ordered rendering — wrong money silently is unacceptable — cost: round 2. Also folded: blank appointment-date NPE, blank service-date NPE, validate before header audit row, stale Javadoc.
- Ruling: tasks may have several commits (fix rounds); no squash/history rewrite — constraints' "one commit per task" is about the initial implementation — cost: more commits in PR.
Task 11: minor (deferred): ITEM_FEE_UNAVAILABLE text misleading for a non-numeric amount on a priced code (page JS resets it); null argument renders "Service code  has no fee"; matching algorithm could move to a package-private matcher.
- Browser owed (T11): A6 slot pairing via the real correction page (Task 45 A6 row): two same-code lines, edit slot 0 to the other's values; out-of-date row refusal names the row.
Task 11: fix round 2/5 (5 addressed, 1 open — new: service-code change on a paired row dropped/mispriced; commits 3f9917c..e52083a)
Task 11: minor (deferred): BillingCorrectionRecordService.updateBillingItem (:367) has no callers — dead code candidate.
Task 11: fix round 3/5 (1 addressed, 0 open — code change replaces the line; deleted lines now audited (no readers of billing_on_repo item rows; safe); commits e52083a..99b4b7b)
Task 11: complete (commits 49a770d..99b4b7b, review clean)
Task 11: minor (deferred, final-review triage): case-only code change (a007a vs A007A) replaces the line and stores the posted code un-uppercased/untrimmed (pre-existing for new rows) — consider uppercasing+trimming posted codes.
Ruling: Task 12 keeps bill status in the correction version, so a Payments-window "Save & settle" makes an open correction form stale (a plain payment does not) — the old form would otherwise post the old status back over the settle — cost if wrong: a user re-opens the correction after settling.
Owed to Task 50: node SHA of ontario-billing-correction-regressions.test.js changed (T12). Owed to browser tasks: stale correction save check (T12). Owed to Task 51: BillingOnCorrectionVersion floor.
Task 12: complete (commits 99b4b7b..0c10e20, review clean)
Deferred minors T12: (1) no render==save version parity test (composer test stubs only getBillTo; IT copies service expression); (2) legacy duplicate active due-date ext rows now block opening the page (visible); (3) form-submission-guard.md:129-130 says second click always stale — only when first save changed the version.
Owed to Task 51: T13 floors (InrBillingServiceDateValidator, both INR actions, assembler). Note T13: ViewInrBillingGeneration2ActionIntegrationTest is H2-only (not in MariaDB *Dao*IT job).
Ruling: T13 Important (duplicated A8 guard in both INR actions) is plan-shaped but fixed anyway — extraction is behaviour-neutral and halves the surface — cost if wrong: one extra class.
Task 13: minor (deferred): refusal message gives counts not row names; missing row silently dropped but counted (pre-existing); post-refusal page loses chosen provider (brief-mandated). Task 52 Step 5 must run BillingInrDaoIntegrationTest on MariaDB.
Task 13: fix round 1/5 (2 addressed, 0 open — dedupe into InrBatchBillingService; deliberate H2 failure; commits 9e0f9ed..7a36f4f)
Task 13: complete (commits 0c10e20..7a36f4f, review clean)
Task 13: minor (deferred): InrBatchBillingService takes servlet request/response (web concern in service). Owed T51: InrBatchBillingService floor.
Task 14: controller verified RED for shouldAttachTheDetailToTheNewBill… (expected 501 but was 400 on 7a36f4f main).
Task 14: complete (commits 7a36f4f..ee58b0c, review clean)
Task 14: minor (deferred): import order in ViewInrBillingGeneration2ActionUnitTest.
Task 15: complete (commits ee58b0c..0d07923, review clean)
Task 15: minor (deferred): duplicated removed row counted twice in "{0} of {1}"; wording from first failure kind only; fully-qualified java.util.HashSet.
Ruling: T16 Keep test BillingInrCreationServiceUnitTest does not exist on branch or develop (plan defect); BillingInrCreationService is unchanged and its call is covered by InrBillingCreate2ActionUnitTest (ran green) — cost if wrong: none, service untouched.
Ruling: T16 two commits accepted (no amend allowed); 69cc71f makes ViewGenGroupReport2Action byte-identical to develop, reviewer confirmed behaviour-neutral and merge-tree clean.
Task 16: complete (commits 0d07923..69cc71f, review clean)
Task 16: minor (deferred): OHIP creator assertion not shown RED; BatchBill2Action.add reads session twice; develop-text nits kept for merge identity (new LoggedInInfo(), dup import, double blank line). Forward-merge note: INR unit test setUp conflicts with develop (from T13) — keep both sides.
Task 17: complete (commits 69cc71f..510ef6a, review clean)
Task 17: minor (deferred): inline fully-qualified JUnit param imports. Task 52 must run RaDetailDaoIntegrationTest on MariaDB.
Ruling: T18 review clean but two minors fixed now (cheap, removes order-dependent shared H2 ALTER): @Column(length=65535) on RaHeader.content (test DDL only; no hbm2ddl in main) and a records-vs-claims discriminating test — cost if wrong: RaHeader.java joins Task 51 floors.
Task 18: minor (deferred): zero-claim same-name re-import refused when a pre-fix renamed copy exists (nothing written either way).
Task 18: fix round 1/5 (2 addressed, 0 open — RaHeader.content length mapping; records-vs-claims test; commits a98d99c..c436a7c)
Task 18: complete (commits 510ef6a..c436a7c, review clean). Owed T51: RaAlreadyImportedException, BillingOnRaService, OnRaImportService, RaHeaderDaoImpl, RaHeader. Owed browser: RA renamed-copy banner.
Task 19: complete (commits c436a7c..35e568b, review clean)
Task 19: minor (deferred): pom.xml:116 S2083 comment for the action names stale sinks (FileOutputStream/copyFile); prefix and inbox-copy-failed refusals don't name the file, the latter says "could not be read" though stored; report names >30 chars now cut to 30; PATH_TRAVERSAL_IN suppression on MohFileStore.copyToInbox may be unnecessary. Owed: Sonar S2083 on MohFileStore only if raised after CI; browser Keep check gap-billing-moh-return-files; T51 floors MohFileStore + 2 changed.
Task 20: complete (commits 35e568b..bffc8aa, review clean)
Task 20: minor (deferred): 9[A-M] pattern duplicated in parser and apply service; no parser test for e.g. "9N" still refusing (existing shouldSetVerdictFalse_whenResponseCodeIsNotNumeric covers generic non-numeric).
Task 21: complete (commits bffc8aa..a9983f6, review clean)
Task 21: minor (deferred): no test pins DateTimeException for an impossible date.
Ruling: T22 review Minor #1 (bad file date blocks preview without naming line; Force update drops the line silently) raised to Important — user rule "no silent failures" and the silent drop is new with this task (parse moved to preview) — cost if wrong: one fix round.
Task 22: minor (deferred): HEAD test doesn't assert Allow: POST; one extra DB lookup per preview line; only the 2026-11 master was checked.
Task 22: fix round 1/5 (2 addressed, 0 open — file line errors named + Force applies nothing; refused change by code, numbers as text; commits 48f941c..dfe9c9b)
Task 22: complete (commits a9983f6..dfe9c9b, review clean). Owed T51: FeeScheduleImportService, FeeScheduleAppliedChange, ScheduleOfBenefitsUpload2Action, ScheduleOfBenefitsUpdate2Action. Owed browser: SOB upload line errors/termination display.
Ruling: T23 review Minor #1 (X411C proposed at 0.00 from $0.0001 placeholder) raised to Important — wrong price proposal — cost if wrong: one fix round.
Task 23: fix round 1/5 (2 addressed, 0 open — X411C premise false (ohipFeeAmount rounds), pinned by verbatim test; C-side correction test; commits 5e55253..3fb67e5)
Task 23: complete (commits dfe9c9b..3fb67e5, review clean). Mapping is empirical (layout PDF rate-limited twice). Owed T51: FeeCodeSuffixExceptions. Owed browser T46: ownFeeCodesNote hint.
Task 24: complete (commits 3fb67e5..7822b33, review clean)
Task 24: minor (deferred, FIX IN FINAL WAVE): correction page formatCurrency shows "--$5.00" for negatives (overpaid balance) — one-word format(amount.abs()). Also: now-unused BillingOnHistoryBalanceCalculator.balance and payment DAO find3rdPartyPayRecordsByBill/calculatePaymentTotal/calculateRefundTotal; guard message when net paid already negative. Owed browser: payments window refusal message.
Task 25: complete (commits 7822b33..d61da94, review clean)
Task 25: minor (deferred): inline FQ exception name in action catch; unnamed "P" literal; duplicated setup in two action delete tests.
Task 26: complete (commits d61da94..479b568, review clean)
Task 26: minor (deferred): audit failure logged WARN not ERROR; audit-failure test doesn't assert the warn; import ordering.
Ruling: T27 BillingInvoiceTemplateCompileTest is in surefire-unmatched-baseline.txt so CI never ran it — rename to an included name and drop the baseline line in this task (silent test gap) — cost if wrong: one rename.
Task 27: complete (commits 479b568..eb9ed8d, review clean). (Controller ruling on CI gap was wrong: pom includes **/*Test.java; rename kept for naming guard.)
Task 27: minor (deferred): 120px bill-to box clips very long Bill-To text; `<br />` variants other than `<br/>` print as text; whitespace-only Bill-To counts as none.
Ruling: T28 Important (swallowed Jasper fill/export → empty staged file skipped by lenient concat, still stamped Printed) is in F6 scope though partly plan-mandated — no silent drops — cost if wrong: one fix round.
Task 28: fix round 1/5 (1 addressed, 0 open — per-invoice isPdf + concat skipped-count check; commits 2b5f5f2..0478fa7)
Task 28: complete (commits eb9ed8d..0478fa7, review clean; Minor 1 hash-based template cache key deferred)
Owed (T28): Task 50 node inventory for scripts/billing-on-status-page.test.js + changed Playwright script; Task 51 floors for BillingInvoice2Action, PdfRecordPrinter, HttpMethodGuardFilter, BillingOnStatusViewModel; Task 43-49 run the written list-print 405 Playwright step.
Task 29: dispatched implementer (base 0478fa7)
Task 29: implementer DONE_WITH_CONCERNS (444a4d7; partial RED capture for DAO ITs, extra unit test added); review dispatched
Task 29: complete (commits 0478fa7..444a4d7, review clean)
Task 29: minor (deferred, final wave candidates): zero-path tests use isEqualByComparingTo (impl does setScale(2) so 0.00 holds — add a scale assertion); no test pins RA EXISTS matching on serviceCode; FQ java.math.RoundingMode; partial RED capture. Owed T51 floors: BillingONCHeader1DaoImpl, BillingOnItemPaymentDaoImpl, BillingOnClaimLoader, BillingOnStatusViewModelAssembler. Owed T52 MariaDB: BillingONCHeader1DaoIntegrationTest, BillingOnItemPaymentDaoIntegrationTest.
Task 30: dispatched implementer (base 444a4d7)
Task 30: implementer DONE (52415d6); review dispatched
Task 30: review — spec ✅, quality needs fixes (1 Important: fullLedger==null skip untested). Fix round 1 sent (+ hidden-outstanding Keep test, NFE warn path, action Javadoc).
Task 30: fix round 1/5 (3 addressed, 0 open — zero-activity skip test, hidden-outstanding param test, NFE warn + Javadoc; commits 52415d6..30e9600)
Task 30: complete (commits 444a4d7..30e9600, review clean)
Task 30: minor (deferred): no JSP test for normal payment-type label; status '1' rows untested for existsByKeyAndValue; hibernateTemplate.flush() used for JPA DAO in IT. Owed T51 floors: BillingOnPaymentViewModelAssembler, BillingONExtDaoImpl, BillingOnThirdPartyInvoiceViewModelAssembler/ViewModel, RemovePaymentType2Action. Owed T52 MariaDB: BillingONExtDaoIntegrationTest.
Task 31: dispatched implementer (base 30e9600). Owed browser: one-row Action select-all manual check.
Task 31: implementer DONE (5732d78); review dispatched
Task 31: complete (commits 30e9600..5732d78, review clean)
Task 31: minor (deferred): node #ALL-binding test pins exact expression text (duplicates JSP IT). Owed T50 node inventory: billing-on-status-page.test.js SHA changed again. Owed T51: BillingOnStatusViewModel.
Task 32: dispatched implementer (base 5732d78); told to confirm GstReportService is the only caller of 4-arg ext find before making end exclusive
Task 32: implementer DONE (4ccaaf4; sole caller confirmed GstReportService); review dispatched
Task 32: complete (commits 5732d78..4ccaaf4, review clean)
Task 32: minor (deferred): plan-mandated silent skip of non-3rd-party/deleted bills (consider a "N bills excluded" note? — decided: report scope, not a failure); FQ class names in tests; weak extra-test assertion; N+1 header lookups; header lookups when end date blank. Owed T51: GstReportService, BillingONExtDaoImpl. Owed T52 MariaDB: BillingONExtDaoIntegrationTest.
Task 33: dispatched implementer (base 4ccaaf4)
Task 33: implementer DONE (3dc5281); review dispatched
Task 33: complete (commits 4ccaaf4..3dc5281, review clean)
Task 33: minor (deferred, final-wave candidate): OHIP with null group/specialty widens to any group for that OHIP (assembler always sets both) — no test; no test for matching OHIP + wrong group; "All Providers" gives no hint inactive providers excluded (plan C6-1 decision; mention in PR body). Owed T51: BillingONEAReportDaoImpl. Owed T52 MariaDB: BillingONEAReportDaoIntegrationTest.
Task 34: dispatched implementer (base 3dc5281)
Task 34: implementer DONE (22b4f59); review dispatched
Task 34: review — spec ✅, quality needs fixes (1 Important: getter return lines uncovered). Fix round 1 sent.
Task 34: fix round 1/5 (1 addressed, 0 open — per-getter unit tests both billing modes; commits 22b4f59..2990636)
Task 34: complete (commits 3dc5281..2990636, review clean). Owed T51: VisitReportData, BillingONCHeader1DaoImpl. Owed T52 MariaDB: BillingONCHeader1DaoIntegrationTest (count_larrykain_other).
Task 35: dispatched implementer (base 2990636); asked for unticked→'0' posting check + node test
Task 35: implementer DONE (ff6fde4; toggle already posts 1/0 via setFlag; new node test billing-on-private-code-gst-toggle.test.js); review dispatched
Task 35: complete (commits 2990636..ff6fde4, review clean; 5 minors in task-35-review.md)
Owed (T35): browser check — private code edit: Search shows stored date in flatpickr + checkbox state; untick→save turns GST off. T50 node inventory: scripts/billing-on-private-code-gst-toggle.test.js. T51: ServiceCodePersister, BillingOnEditPrivateCodeViewModelAssembler.
Task 36: dispatched implementer (base ff6fde4); i18n must be \uXXXX escapes; node test for manageType; browser check deferred
Task 36: implementer DONE (30776c0; registered action in contract test; node test manage-billing-form-bill-type-load.test.js); review dispatched
Task 36: complete (commits ff6fde4..30776c0, review clean; 6 minors in task-36-review.md — \p{Cntrl} misses U+2028/2029, refusal doesn't name field, catch has no console trace)
Owed (T36): browser check — Manage Billing Form "A&B #1" loads bill type; 403 shows msgLoadBillTypeFailed. T50: scripts/manage-billing-form-bill-type-load.test.js. T51: ManageBillingFormAdd2Action.
Task 37: dispatched implementer (base 30776c0); must prove delete works for fee-row-less code
Task 37: implementer DONE (b738519; delete of fee-row-less code proven by H2 test); review dispatched
Task 37: review — spec ✅, quality needs fixes (1 Important: null-serviceCode skip untested). Fix round 1 sent (keep guard, add test).
Task 37: fix round 1/5 (1 addressed, 0 open — null-serviceCode skip test; commits b738519..7a17ddf)
Task 37: complete (commits 30776c0..7a17ddf, review clean; 5 minors in task-37-review.md). Owed T51: ManageBillingFormViewModelAssembler, CtlBillingServicePremiumDaoImpl. Owed T52 MariaDB: CtlBillingServicePremiumDaoIntegrationTest. Owed browser: premium tab lists all codes.
Task 38: dispatched implementer (base 7a17ddf); must list setCurrentPercent callers before adding throw; whitespace decision
Task 38: implementer DONE (790efd3; sole setCurrentPercent caller; ' 13 ' trimmed+saved; U+0663 refused); review dispatched
Task 38: complete (commits 7a17ddf..790efd3, review clean; 4 minors in task-38-review.md). Implementer left background work; stopped via TaskStop, tree clean.
Owed (T38): browser — GstControl "5.5" refused nothing saved (extend billing-on-gst-css-benefit-playwright-checks.js). T51: GstControl2Action, GstSettingsService.
Task 39: dispatched implementer (opus, base 790efd3); asked for same-date round-trip test + visible refusals
Task 39: implementer DONE_WITH_CONCERNS (9cabdd3; after refused edit page has no row list → repeated refusal until Search; untested null branch on same-date lookup); review dispatched
Task 39: review — spec ✅, quality needs fixes (2 Important: same-date refusal loses typed min/max/percentage; other-code/missing row selection falls back silently to start prompt). Implementer concern (repeat refusal until Search) ruled acceptable by reviewer (Minor).
Ruling: T39 Important #2 needs a visible error; user rule "no silent failures" overrides brief's "no new message text" — allow one English constant if no existing one fits — cost if wrong: one extra message string.
Task 39: fix round 1 sent.
Task 39: fix round 1/5 (2 addressed, 0 open — typed perc limits kept + upsert for that date; refused entry choice shows new English constant; commits 9cabdd3..8553337)
Task 39: complete (commits 790efd3..8553337, review clean)
Task 39: minor (deferred): stale percLimitDao.findByServiceCode stubs; issue-date change leaves old-date limit. Pre-existing, FINAL WAVE CANDIDATE (silent): one-character perc/min/max (e.g. "5") not stored while page says "is updated" (hasPercWithLimits length>1 guard). Pre-existing: alert-error class unstyled in BS5 on addEditServiceCode; ".00" fee for percentage codes blocks save (visible); malformed-id page style list empty. Owed browser: service code edit older row / same-date refusal round trip. T51: ServiceCodePersister, AddEditServiceCodeViewModelAssembler.
Task 40: dispatched implementer (opus, base 8553337); asked to verify ONLY_FULL_GROUP_BY claim and run on MariaDB if reachable
User instruction (2026-12-10): open DRAFT PR into release/2026.08 and push right after code fixes (Tasks 40-42) complete; put all plan details on the PR; then continue with Tasks 43+.
Task 40: implementer DONE_WITH_CONCERNS (b0eb6a9; verified on local MariaDB 10.11 with FAKE data; breast/cervical/colorectal still fail ONLY_FULL_GROUP_BY before+after — out of D8 scope, add to #7168); review dispatched
Task 40: review dispatched (opus). Task 41: dispatched implementer (base b0eb6a9) in parallel with T40 review (disjoint files).
Task 40: review — spec ✅ (⚠️ Task 48 drill-down expectation needs fixture with a non-refused test outside window for V4571/5551 patients to read "Ineligible"), quality needs fixes (1 Important: eligible=screened−excluded / ineligible=unscreened+excluded mis-counts excluded-unscreened patients, now reachable via dx).
Ruling: T40 counts become per-patient: Eligible=screened AND NOT excluded; Ineligible=NOT screened OR excluded — keeps shipped intent (excluded→Ineligible), totals equal patient count — cost if wrong: one template edit.
Task 40: fix round 1 sent. Concurrency note: T41 implementer running in same tree; both told to stage only own files.
Task 41: implementer DONE_WITH_CONCERNS (49fe377; refusal surfaces via generic billingValidationError.jsp text, not specific wording); review dispatched
Task 41: review — spec ❌/quality needs fixes (1 Important: refusal reaches user only as generic billingValidationError text, no registry/code reason → not actionable). Fix round 1 queued until T40 fix round finishes (one implementer at a time): add a fixed public reason for this refusal (reason-typed exception à la BillingFileWriteException.reason().publicMessage(), shown on billingValidationError.jsp) + test through mapping/JSP; also align "401:" empty match entry with page behaviour (Minor 1).
Ruling: T40 keep refused=2 as excluded in cervical/colorectal — shipped behaviour, ruling named only the arithmetic shape — cost if wrong: one term.
Task 40: fix round 1/5 (1 addressed, 0 open — per-patient Eligible/Ineligible; commits 49fe377..0f776bb)
Task 40: complete (commits 8553337..0f776bb, review clean; minors 2-5 open in task-40-review.md). Follow-up for #7168: breast/cervical/colorectal indicator queries fail under ONLY_FULL_GROUP_BY (pre-existing). Owed: T48 drill-down fixture needs non-refused out-of-window test for V4571/5551 patients; T52 maintainer dashboard check on dev MariaDB.
Task 41: implementer fix round 1 DONE (4254816; PublicReason REGISTRY_CODE_NOT_OFFERED shown on billingValidationError.jsp); re-review dispatched. Task 42: dispatched implementer (base 4254816).
Task 41: fix round 1/5 (2 addressed, 0 open — PublicReason REGISTRY_CODE_NOT_OFFERED on error page; "401:" match; commits 0f776bb..4254816). Controller checked: registry prompt is confirm() with OK/Cancel (billingON.jsp:198), so "Choose Cancel" wording is accurate.
Task 41: complete (commits 0f776bb..4254816, review clean; minors 2,5 open). Owed T51: BillingOnReviewDiagPersister, BillingValidationException, PublicExceptionDetails. Owed browser: registry refusal page shows reason.
Task 42: implementer DONE_WITH_CONCERNS (3bf1786; ViewBillingOnFavourite2Action not registered in GET contract test); review dispatched
Task 42: complete (commits 4254816..3bf1786, review clean; minor: edit test never verifies merge(a)/merge(b)). ViewBillingOnFavourite2Action left unregistered in GET contract (unchanged action) — reviewer agrees. Owed T51: BillingOnLookupService. Owed T52 MariaDB: BillingONFavouriteDaoIntegrationTest.
Code fixes (Tasks 1-42) complete. Opening draft PR per user instruction.
Draft PR #7175 opened (release/2026.08), plan posted as 8 comments (7598913111..7598923247). Next: Task 43.
Task 43: dispatched implementer (background, opus); dockerd not running at dispatch, proxy now 127.0.0.1:36833; reuse c-r08 worktree for unfixed debs.
Subscribed to PR #7175 activity (user approved watching).
CI on 3bf1786: red only on Node Script Regressions (node test inventory/hash manifest stale: new and changed test files) and Evidence adapters and reviewed matrix (coverage floor matrix: sourceBlob and missingSourceFloor entries for changed classes). These are what Tasks 50 and 51 regenerate; no other failures. Remaining jobs still running.
PR finding 4878706213 (SpotBugs IMPROPER_UNICODE, BillingInvoice2Action:298 isPost): fixed locally in cf9741e6db (exact POST match); push with next batch, then reply on the thread.
CI comment posted on #7175 explaining Node inventory + coverage matrix reds (Tasks 50/51). Do not re-comment.
Task 43: complete (no commits; env only). Unfixed debs snapshot33 + carlos-ctl 1.3.9 (source-built, sha matches pin) in scratchpad/debs-unfixed; container carlos-deb-validation up (ON), hospital-shortcut 10/10 PASS. Env notes for later tasks: build with env -u JAVA_TOOL_OPTIONS + proxy via MAVEN_OPTS (FlywayRunnerJdbcTest stderr); up needs APT_FORCE_HTTPS=true; carlos-ctl via candidate_cli_package.py source path; chromium cached in scratchpad/build-cache/chromium. Details: task-43-report.md.
Task 44: dispatched implementer (opus, background), BASE cf9741e6db.
CI Build and analyze on cf9741e: build+tests BUILD SUCCESS; sonar step failed on Maven Central 429 (sonar-maven-plugin pom). Infra rate limit; rerun refused (403, integration lacks actions write); commented on PR; next push re-runs it.
Task 44: implementer DONE_WITH_CONCERNS, commit 0f71461587 (pushed). All 10 steps fail on unfixed for own defect.
Ruling: 0f71461587 carries Claude-Session ...HNFXmbZbbxJNF2SBQQm (subagent session) instead of ...HNEXuFhFeoQhmkR3B5z — keep it; amend/force-push is forbidden and the trailer is informational; Signed-off-by is correct — cost if wrong: one commit with a different session link. Future dispatches: copy the trailer verbatim from global-constraints.md.
Handover: user low on usage; stopped Task 44 reviewer (unreviewed). Handover saved to docs/superpowers/handover/2026-12-10-ontario-billing-inherited-defect-fixes/ and PR comment.
2026-12-11 UTC: resumed after the user authorized implementation. Head d6cfdfd4e9e6fef419cf178ffd18f7df19d632ed, live release tip 399329d395a00b9d947527dfa06170d1dc599e6f, frozen unfixed control 998bbf0d52092d4d6da8979bef17693d7cef647e. The live release tip includes #7165. `git merge-tree --write-tree` returned fc2a523b1055d8bd6b5994a6c014bfa8d6385c29 with no conflict. The PR was ready at resume and was returned to draft. GitHub reports the viewer's subscription state is SUBSCRIBED.
Whole-branch reconnaissance at the incoming head posted 14 inline findings (review 6290986474). Reproduced two data-loss findings against isolated H2 with real DAOs. A comment-only save on a 21-line, $210 invoice left 20 active lines and $200. Reversing a payment taken when a $105 invoice was created removed its GST, provider and addresses while leaving the $105 invoice header. Retest and disposition the findings in the final correction wave.
Focused verification at the incoming head: 371 Java tests and 109 Node tests passed. Source freshness identified 57 missing and 37 stale records for this PR. Node inventory, release evidence/freshness and the Sonar new-code reliability gate are open. Keep the existing passing package smoke, JSP, font, full H2 and MariaDB CI jobs separate from local task evidence.
Built the incoming head on the CI-pinned Ubuntu 26.04 image (sha256:2260313b31c8c011cd2eebe728008efac1b3982be73eb71348ea2648d2c0e09b). Manifest: carlos-emr 2026.09.0~snapshot33 (20a40728a0396e169864ee926ccb6f29b4e4e8b34a5d7902abe6eca5a6bcf34e), carlos-emr-drugref 2026.09.0~snapshot33 (36899ac895cd7768b2c40669cf70c56506c6144a4b631f18175e1389eadf5ca8), carlos-ctl 1.3.9 (d305b2e4569bd17c3a4b26d1d37de00c36c6b17458d1403b3a40193b82009f92). All checksums and `carlos-ctl check` passed. Lintian exited zero with changelog line-length warnings. The incoming package is for diagnostic checks. Task 49 requires fresh final packages and the installed full suite.
Installed Ontario control at the incoming PR head passed `billing-on-hospital-shortcut` 10/10 with Chromium 154.0.8025.0, strict selection/JUnit, residue and server-log audits, and no application restart. Install health, DrugRef and seeded FAKE fixture sign-in passed. Test bundle digest 411ed465a3e6fbcc9336faa89284bb1111ee63fda8c73b2201f0be3ae4cf2842.
Captured GitHub annotations for failed Sonar check 149538151541. Five failure annotations cover ServiceCodePersister nullable Boolean, duplicate ID in billingON.jsp's two service grids, repeated `provider_no` literal in BillingCorrectionService, BatchBillingSubmissionService complexity, and repeated `xml_billtype` literal in BillingShortcutPg2Service. Reconcile these in the correction wave while preserving optional input semantics and native billing grid controls.
Task 44 A13 production correction: the installed browser path passed, and the independent server audit found an ERROR event for a normal stale removal. The focused test against the packaged action failed on expected INFO versus actual ERROR. The patched action and removal-service tests passed 24/24. An independent review confirmed the same localized refusal and selections, POST and privilege gates, one generic INFO event without row data, and ERROR/rethrow for unexpected failures. Recheck the installed log on the rebuilt package.
Task 44 corrective review: scoped re-review approved the final script and opt-in disk helper. Cleanup verifies ownership before deleting. A5 checks disk, filename and header independently, includes private temporary files and filename reservations, and proves the repaired claim generates batch .001. Interrupted, duplicate and unacknowledged POSTs retain fixtures and stop the workflow. C9 checks one invoice row and excludes the other-location control. Failed steps preserve bounded evidence. GST restores its original rows transactionally. Focused compatibility passed 49/49. The earlier exact script 8a08100f passed 10/10 installed steps and the unchanged 24-fixture-table audit on candidate d6cfdfd4e9. Its known A13 ERROR is addressed separately by ff65a1923c4. Paired installed comparison of final scripts against frozen 998bbf0d52 and d6cfdfd4e9 is queued. Do not count it before its receipts arrive.
Task 44 installed comparison complete on unchanged source archive 093b04faaf9740d0a59274979a8eec2f94062c7e534b1296f1307a0b5747d1fc. The Ubuntu 26.04 installed revision 998bbf0d52092d4d6da8979bef17693d7cef647e passed the 10-step hospital-shortcut positive control, then failed exactly the ten named Task 44 checks at their expected assertions. A12 showed the older generic not-billed banner. A13 returned a blank page. Both blank and abc GST submissions showed no refusal on the old build. The old JUnit recorded one failed suite check, no skips, with all ten step names in the browser log. Candidate d6cfdfd4e9 passed 10/10 with strict JUnit. Independent fixture and owner digests matched before/after on both, with no JVM restart. The unfixed server log showed the expected A12/A13 errors. The candidate still carries the known pre-ff65a1923c4 A13 log event. Recheck the final rebuilt package in Task 49. Receipts: baseline snapshot.apRTMd and candidate snapshot.wmfwrA. Baseline EMR SHA-256 26c5677ca1aa249cd6a1504d81ae74ccfc2269c3ae75bbd9c2cb07c6cd44c2ed. Ubuntu Maven rerun on the A13 fix passed 334/334 with zero skips, covering the action, batch removal service, assembler and GET-rejection contract.
Task 45 first paired diagnostic at snapshot.bEj7ic had no residue or restarts. The current-head app confirmed an A10 product defect. It restored the live selections and refused billing after the second tab removed row 2, but the assembler could only decorate rows still in the queue, so the refused row was absent. Red unit reproduction showed both surviving rows and no refused row. The correction displays the unavailable selection with its original submitted position and a disabled control, without fetching its chart. It preserves repeated submitted positions and hides Generate, Remove and Select All when only unavailable rows are shown. Focused Java passed 51/51, all five bundles passed parity/encoding, and the scoped review approved after adding duplicate and all-removed cases. Installed result on the rebuilt candidate is owed to Task 49.
Task 44 scanner follow-up: the user approved replacing the filename expression flagged at 4881990926, 4881990951 and 4881990965. The matcher now parses each production filename shape with a fixed pattern before comparing group and provider ownership literally. It rejects cross-owner and bad suffix combinations, does not touch unproven file contents, and covers numbered copies, preview backups and private write/rollback files. Remittance fixture payment dates use exact record offsets with no dynamic expression. The shared step runner keeps the expected named count and stops on an unacknowledged write. Independent scoped review approved and compatible focused Node tests passed 37/37. Updated paired browser confirmation is queued.
Task 44 scanner review: Semgrep job 149685928649 passed on 953f7aa248a. Posted the fix and focused-test receipts in the three original threads (replies 4882272127, 4882272253 and 4882272386). Repeat the installed file-ownership scenario against the final archived scripts and rebuilt package.
Task 47 runner follow-up: both diagnostic runs hit the Linux single-argument size limit before their invoice cleanup transaction started. The remaining fixture IDs were recorded on the offline installed test targets. The SQL harness now streams each complete bound transaction to one mysql connection with --skip-force, and preserves the existing handling for single statements and insert IDs. The 1,500-statement test reproduced the old failure. Focused Node passed 149/149 and the independent scope review approved. A real MariaDB session accepted a 477,556-byte transaction with 1,500 bound inserts in a temporary table. An independent duplicate-key test exited 1 with error 1062 and never reached the final SELECT or COMMIT.
Task 45 frozen package verification: exact reviewed script bb457ed7d48fbb205a1f855c39506e56c76c4c7bbf462a2423df057e2db6c582 ran on the freshly reinstalled 998bbf0d52092d4d6da8979bef17693d7cef647e, archive 1b8ea8cb497345df4111cef2bfbbf06e22b9795c2737c064862fb95ad0b7767a, receipt snapshot.N5Nsle/baseline. All 18 named assertions reproduced the expected observable failure. Native residue audit was clean and the app did not restart. The package first passed the separate ten-step hospital shortcut control. The expected failing strict-selection and historical server-log receipts are retained. A9 and A15 share one valid review fixture and report their subtotal and total separately. The A11 database format strips the trailing DOB space, so the DOM, acknowledged exact POST and stored HIN cover the original regression. At A16 row seven was untreated, with no page error in this first interaction. A separate native status-switch control will qualify the script-error case. F7 uses authorized writes without the redundant creator fields. The frozen flu claim lacked attribution, and frozen INR and batch created no row on those requests. The case has an independent known-good write on each route and requires each candidate write to be attributed to the session provider. Fixed validation of all cases is owed to Task 49.
Task 46 archived comparison: exact shared source archive 755a8bca20de7daed8372ffcfc881cf1caae40da7de696dd6a1971bfde5a87d3, browser script 03fa2e5ef0142e339e251340f4190e066d1b2172b101fc895c3ed8c9a6bbacbc. snapshot.eYTqTo records eight concrete frozen defects and seven passes on candidate d6cfdfd4e9, with strict JUnit, clean residue and no app restart on either. The fixed audit passed. Expected historical RA and OBEC import errors are preserved with the frozen audit. D3 isolated a product defect: historical termination did not update the correct fee version and changed the later rate. Same-date updates, a repeated file and a malformed later line each behaved correctly on that candidate. The check makes no Ministry transmission and removes only owned files and fixtures. A final screenshot overlay marks the tested results for Task 49 separately from this comparison.
Task 46 D3 owning correction: approved patch ffb32d3c349c96e604a7ae47f06c767d43b39683d85db4ee56224587e244f7b8 uses exact Ontario rows, excludes undated rows from temporal matching, protects current and historical percentage fees and resolves the selected effective date. The earlier diagnostics and committed H2 reproductions confirmed the wrong later-row termination, unchanged predecessor, undated price suppression, percentage placeholder overwrite and cross-region mutation before the respective corrections. Focused JDK25 passed 72/72. Committed H2 across selected and force paths preserved later Ontario and separate BC histories, retained the same-price boundary and empty replay, kept exact future settings, and issued no false applied row for a predecessor already ended. Repeated identical same-start direct application still merges the same ID as Task 22 specifies. Independent scoped review approved. Task 49 owes installed confirmation.
Task 47 unfixed retry: archived source 6cf9202457467f11cfb52da3b5da9802b33df0db8cece5c25e1899ee3f6e7a12, script ab763347a3da14beddf9dfad7669968eb913c212755d685ceb851dd16c7a0239, receipt snapshot.nYYM0g. The fresh offline 998bbf0d package passed the fixture setup control and failed all ten named items at their expected assertions. The frozen form declaring GET was observed without submitting it. The print ceiling was also tested by explicit authorized POST. Native residue and separate invoice-file audits were clean, and Tomcat did not restart. The earlier diagnostics documented an argv overflow before cleanup. Their preserved rows remain in the parked earlier candidate only; the retired frozen container was recreated from the verified packages. The shared stdin transaction fix was present during this clean retry. Task 49 owes all ten on the rebuilt candidate.
Final-wave correction review follow-up for A6 and Task 24: a direct real H2 fixture reproduced a comment-only save soft-deleting active row 21 and reducing 210.00 to 200.00. The reviewed fix derives slots from the rendered active lines, pairs their original fields before mutation, preserves the version check and returns the localized 409 for incomplete, unsupported or mismatched submissions. Clearing an identified row still soft-deletes it. A uniquely identifiable legacy line with NULL units and fee is accepted only on a current version with complete edits. A negative correction balance now formats its absolute amount with one minus sign. Initial full focused wave passed 202 Java cases and four Node checks. The typed full-original mismatch refinement passed 11/11 focused service and action cases after one exact red. Rerun the expanded committed H2, JSP and installed checks in Tasks 49 and 52.
