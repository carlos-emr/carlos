# Task 1 report: Group claim file regeneration bytes (A2)

Status: DONE_WITH_CONCERNS (trailer conflict, see Concerns)

## Commit
- `6b9fe36437` fix(billing): regenerate group claim files with the bytes generation wrote (#7154 A2)
  - Signed off with `-s`. Not pushed.

## What was implemented
- `BillingOnDiskService.regenerateGroupDisk` (around line 497): the member join changed from `value.append(objFile.getValue()).append('\n')` to `value.append(objFile.getValue())`. This matches the join `writeGroupMembers` uses. The writer still ends the file with one platform newline (unchanged). A one-line comment explains that member bodies already end with CR.
- `BillingOnDiskServiceGroupDiskUnitTest`:
  - New test `shouldWriteSameBytesAsGeneration_whenRegeneratingTwoMemberGroupDisk`. It generates a two-member group (`bodyA`, `bodyB`), asserts `writeNewFile("bodyAbodyB", ...)`, then regenerates disk 20 and asserts `regenB.writeFile("bodyAbodyB")`.
  - `shouldOmitEmptyProvider_whenRegeneratingGroupDisk`: expectation changed from `writeFile("zero-body\n")` to `writeFile("zero-body")`.

## TDD evidence
RED: `mvn -B -ntp -q test -Dtest='BillingOnDiskServiceGroupDiskUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
- Tests run: 39, Failures: 2, Errors: 0.
- `shouldOmitEmptyProvider_whenRegeneratingGroupDisk` and `shouldWriteSameBytesAsGeneration_whenRegeneratingTwoMemberGroupDisk` failed with "Argument(s) are different!", expecting `"zero-body"` / `"bodyAbodyB"` and getting the newline-suffixed values. This is the expected failure.

GREEN (after the one-line fix): the same command gave Tests run: 39, Failures: 0, Errors: 0, Skipped: 0 (re-run after the comment edit as well).

Keep run: `mvn -B -ntp -q test -Dtest='BillingOnDiskServiceGroupDiskUnitTest,BillingOnDiskServiceUnitTest,BillingOutputFilesUnitTest,OhipClaimFileServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
- GroupDisk: 39 run, 0 failures.
- BillingOnDiskServiceUnitTest: 26 run, 0 failures.
- BillingOutputFilesUnitTest: 8 run, 0 failures.
- OhipClaimFileServiceUnitTest: 50 run, 0 failures.
- This covers the named Keep tests (`shouldIncludeZeroTotalProvider_whenProviderHasClaimItems`, the `BillingOutputFilesUnitTest` keep test, the `OhipClaimFileServiceUnitTest` download/permissions tests, and #7166's retire-group-disk tests).

Other checks: `scripts/lint/check-bdd-test-naming.sh` (repo-wide) passed, scanning 601 files.

## Files changed
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskService.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnDiskServiceGroupDiskUnitTest.java`

## Self-review
- The diff is minimal: one main-code line changed plus a comment, and one test expectation plus one new test.
- The changed executable line (`value.append(objFile.getValue())` in `regenerateGroupDisk`) is executed by the new test. The new branch-free change needs no further coverage.
- No security-sensitive code was touched. No logging, SQL, or output encoding changed.
- The new test name has exactly one underscore and follows the BDD convention.
- The "no Ctrl-Z marker" decision (A2-1) was respected: none was added.

## Concerns
1. **Commit trailer conflict.** The brief and the controller's instructions asked for a `Co-Authored-By: Claude Opus 5.5` trailer. The global constraints say "Never put a model name or ID in a commit". I followed the constraints: the commit carries the `Claude-Session` trailer and the DCO sign-off, but no `Co-Authored-By` line. If the controller wants the Co-Authored-By line, it can be amended into this commit (not pushed yet); this is a decision for the controller.
2. The `global-constraints.md` file changed on disk during the task. I re-checked its commit section and the relevant rules still read as I expected. I did not diff its full content.
3. The scratch RED log was written to the session scratchpad, not the repository.
