### Spec Compliance
- ✅ Spec compliant. Every named hunk is present: RowFailure.Kind + 3-arg ctor (service diff :74), RowNotBilledException (accessors, message format), lockSelectedRows returns sorted REMOVED failures and submitAll returns before validateRows, indexed billing loop wraps createBill..merge, validateRows passes PATIENT_NOT_FOUND, action showRowFailures + RowNotBilledException catch before RuntimeException, four keys in all five bundles (\u escapes, {0}/{1} intact), all listed tests present.
- ⚠️ Cannot verify from diff: reported run (350 tests, 0 failures) and RED output are claims; not re-run. Whole-batch rollback depends on BillingValidationException being a RuntimeException (the new rollback-rule test covers it).
### Strengths
- Rollback preserved: exception is rethrown (service diff catch block), tested by the AnnotationTransactionAttributeSource rule test and a real-proxy H2 test asserting RowNotBilledException rather than UnexpectedRollbackException.
- No PHI: messages/log name rows by place only; action test uses LogCapture to assert no fee code/demographic/provider number.
- Extra tests (duplicate removed row, PATIENT_NOT_FOUND kind retained, default-kind ctor) cover the edges.
- Removed rows are found before any write, so nothing is billed.
### Issues
#### Critical (Must Fix)
None.
#### Important (Should Fix)
None.
#### Minor (Nice to Have)
- BatchBill2Action showRowFailures: REMOVED/PATIENT_NOT_FOUND count uses failures.size(); a row selected twice and removed counts twice in "{0} of the {1} selected rows" (service unit test shouldNameBothAppearances documents this). Wording slightly overstates; harmless.
- showRowFailures picks wording from failures.get(0).kind() only; fine today since a result holds one kind, but a mixed list would be mislabelled. Optional comment.
- BatchBillingSubmissionService lockSelectedRows uses fully qualified java.util.HashSet instead of an import.
### Assessment
**Task quality:** Approved
**Reasoning:** Matches the brief, keeps the all-or-nothing rollback and #7166 behaviour, tests exercise real transaction proxies and refusal paths; only cosmetic nits.
