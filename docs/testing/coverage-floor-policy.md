# Candidate Java coverage floors

The baseline covers the Java comparison against `currentMain` in the release
verification plan. Source freshness and coverage acceptance are separate checks.
CI checks freshness on PRs targeting `release/2026.08` and release-branch pushes.
It does not approve a coverage waiver or establish release readiness.

`scripts/coverage/release-coverage-floors.json` is a stable v2 manifest. It pins
the reviewed comparison base and the SHA-256 of a frozen seed in `evidence/`.
The seed retains the entire former policy, byte for byte, including its floors,
refusal lines, exclusions, test counts and nested prior evidence. A small
immutable companion binds legacy exclusions to their exact source blobs. Migration
does not create a new coverage measurement or qualify existing coverage gaps.

Future updates go in `scripts/coverage/floors/<source-path>.json`, one record
per changed source. Each record points to an immutable, SHA-256-named run
document in `evidence/`. Unchanged sources inherit their seed records. Two PRs
that change different Java sources therefore edit different files and retain
their own run provenance after merging. There is no shared candidate-tree
fingerprint or latest-run pointer to refresh on every merge. Concurrent changes
to the same source still require an explicit source/evidence reconciliation.

Each run retains its complete measured Java tree, comparison fingerprint,
source blobs, report hash, baseline commit and test counts. Freshness requires
the candidate's **individual source blob** and fixed comparison base to match
its evidence. Together they identify exactly the changed lines measured for
that source. An unrelated source change does not invalidate those lines. When
a measured commit is available, its full recorded tree, comparison fingerprint
and individual source blobs are also checked. After squash/rebase pruning,
`baselineSourceTree` retains the original tree identity and the immutable run
document retains the individual bindings. Exclusions are also source-bound.

Changed sources without matching evidence, a different comparison base,
missing/stale floors, dirty Java files, corrupt evidence or records attached
to another source still fail. A failed invocation removes any previous result
file before validation, so an old success cannot survive.

Run freshness independently:

```sh
python3 scripts/coverage/check-coverage-floors.py --freshness-only \
  --floors scripts/coverage/release-coverage-floors.json \
  --base <reviewed-currentMain-commit> --output /private/run/freshness.json
```

Coverage acceptance still requires the complete, passing, same-class Java-lane
union produced by `scripts/ci/run-coverage-ratchet.py`. Its invocation of the
floor checker validates freshness before applying line, instruction, branch and
required-refusal assertions. Freshness output explicitly says
`coverageEvaluated: false`; it cannot replace that union result.

A zero line floor on changed executable lines fails as
`unreviewed-zero-floor`, even if a later run happens to cover those lines. A
waiver requires a reason, a named reviewer, a concrete PR review/discussion
permalink and the exact source blob reviewed. An issue link, boolean, blank
explanation or waiver for another blob is insufficient. Review metadata must
refer to an actual approval; filling those fields does not create approval.
Removed, no-longer-zero and nonexecutable waiver entries are rejected. No
waivers were added by this baseline refresh.

Regeneration requires a fresh passing run for the candidate's production and
test sources, its JaCoCo XML, the complete Git comparison, and review of every
changed floor. Keep higher existing metric floors and required refusal lines;
do not lower them to obtain a pass. Enumerate every changed source, retaining
only the documented nonexecutable exclusions. Record current source blobs and
report/test evidence hashes. Never carry a waiver to changed source bytes.

To update floors after a measured run, prepare a v1-shaped run document with
the existing source identity and baseline evidence fields plus the measured
`files` rows (and any documented `exclusions`). A focused document may include
only the selected sources; its metadata must describe the actual run, including
whether it is a focused run or a complete release lane. Import the owned paths:

```sh
python3 scripts/coverage/manage-coverage-floors.py \
  --import-from /private/run/measured-floors.json \
  --source src/main/java/example/Changed.java \
  --source src/main/java/example/OtherChanged.java
```

The importer archives the input unchanged and writes only those source records.
For legacy exclusions without explicit blob fields, it also writes an immutable
companion binding to the original run. Exclusion records must match that binding
even when the measured Git commit is no longer available.
It keeps higher active metric floors and all required refusal checks; it does
not copy unrelated rows from the input. Floors are recorded unrounded, because
the ratchet compares them unrounded. Older floors were rounded to two decimals
and can be above the share they were measured from (91.67 for 11 of 12). The
importer keeps such a floor too, and says so: 90 can just as well be exact, and
one new gap in thousands of instructions rounds to it. Once you have checked
that the source has no new gap, `--correct-rounded-floors` lets the exact share
replace a floor that is only its rounding. A floor of 100 is never replaced.
New zero-floor review metadata must be explicitly present in the input and refer to the measured source blob. An active
review persists when reimporting the same zero-floor source blob, retaining its
original immutable evidence reference. A changed source blob cannot inherit
that review; a floor raised above zero retires the no-longer-needed waiver.
Neither importing evidence nor passing freshness establishes release readiness.
The full ratchet still requires its fresh, passing, same-class native-lane union
for the complete candidate, even though historical per-source floors compose.

Refusal lines are absolute positions within a particular source blob. For
unchanged source bytes the importer retains their union. When that source
changes, the run document must explicitly map every active refusal to its
measured position in the new source, for example:

```json
"refusalLineMappings": {
  "src/main/java/example/Changed.java": {
    "fromSourceBlob": "<previous-source-blob>",
    "lines": {"58": 60, "59": 61}
  }
}
```

Every destination must also appear in that source's measured
`requiredRefusalLines`. Missing mappings, mappings from another blob or dropped
requirements are refused before any source record is updated. Review these
mappings against the source change; old line numbers are never carried blindly
to different source bytes.

If a source is deleted or restored exactly to the reviewed comparison base,
add a source record at its normal path with `schemaVersion: 1`, its `path` and
`kind: "remove"` (via `python3 scripts/coverage/manage-coverage-floors.py --remove --source <path>`).
Removal of a still-changed source fails as a missing floor. For clean-room
rewrites under the attested Clean-Room v2 protocol where a Tier B source file is
replaced from scratch without referencing legacy line numbers, pass
`--allow-cleanroom-rebaseline` with `--import-from` to establish fresh measured
floors and fresh `requiredRefusalLines` for the new source blob while leaving
all unrelated sources unchanged.
For exclusion updates, import the path with a documented nonexecutable
`exclusions` entry; its measured source tree must be available to resolve the
blob, or the input must explicitly retain it in `exclusionSourceBlobs`.

For an existing open PR that still edits the old shared v1 file:

1. Save that PR's v1 document outside the checkout **before** merging the new
   release policy, for example with `git show HEAD:scripts/coverage/release-coverage-floors.json`.
2. Incorporate `release/2026.08` and keep the release's v2 manifest when resolving
   the one-time policy-file conflict.
3. Use `--import-from` on the saved document, selecting only the Java paths owned
   by this PR. Existing higher release floors and refusal lines are retained.
4. Run freshness. If the merge changed an owned source's bytes, measure that
   source again and import its evidence. Unrelated incoming Java changes use
   their own records and do not require rewriting this PR's metadata.

Do not edit the manifest or seed for routine floor updates. A change of reviewed
comparison base is a separate policy migration with newly measured comparisons.

The `0f47111d0e0` merged-source H2 refresh has 34,768 actual test cases,
no failures/errors, and 167 explicit prerequisite/routed skips. It records
508 source-file floors and six package-annotation exclusions, retaining higher
pre-existing floors for 19 files and all four required ZIP refusal lines.
Thirty-two zero floors remain unreviewed. H2 alone also misses 14 line,
13 instruction and 14 branch floors across the full comparison with currentMain.
The Java files changed by PR #6100 meet their retained floors in this report.
These wider comparison gaps are explicit failures;
the required native-lane union and reviewed dispositions remain outstanding.
This refresh is not a passing release coverage receipt.

The `3192f601a58a` refresh includes release `1335e1b28ab4` and the inbox
recovery follow-up. The complete H2 execution records 35,695 cases: 35,479
executed passes and 216 explicit prerequisite/routed skips, with zero failures
or errors. Its source-bound metadata records 673 floors and the same six
nonexecutable exclusions. Higher historical metrics for 47 files and all four
ZIP refusal lines are retained. The full H2 comparison still refuses 77
unreviewed zero floors and misses 33 line, 41 instruction and 29 branch floors.
No waiver or lower threshold is added; the complete native-lane union remains
required. This metadata establishes freshness and does not qualify release
coverage.

The `4159843ab31c` merged-release H2 baseline records 35,804 cases (216 explicit
routed/prerequisite skips), zero failures/errors and 704 source-bound floors.
It retains six nonexecutable exclusions, 54 higher historical metrics and all
ZIP refusal lines, including higher concurrent measurements. There are no
zero-coverage waivers. Seventy-nine unreviewed zero floors and unmet higher
metrics remain refused until the complete same-source native union and review
requirements pass; source freshness alone does not qualify coverage.

The `0c95d9e7cfd1` checkpoint also includes release `ef69eea17a4c` and
preserves both concurrent inbox selection guards and the upload, consent and
OAuth failure-path regressions. Its fresh Ubuntu 26.04/JDK 25 H2 run records
35,817 cases: 35,606 passes, 211 explicit routed/prerequisite skips and zero
failures/errors. The exact five-case permission lane passes separately without skips;
all 6,289 production class hashes remain identical across these executions.
That checkpoint binds 704 floors and six nonexecutable exclusions to that
source and report. Higher historical metrics for 50 files and all four ZIP
refusal lines are retained. Every Java file changed by PR #6100 meets its
retained floors. The full comparison still refuses 79 unreviewed zero floors
and misses 34 line, 42 instruction and 31 branch floors. These failures remain
open; this refresh adds no waiver and does not qualify full release coverage.

The `1980fc9b3321` checkpoint integrates release `0f73961b3804` (#6104).
Its clean Ubuntu 26.04/JDK 25 H2 run passes 35,683 cases with 211 explicitly
registered routed/prerequisite skips (35,894 total), zero failures/errors, and
all five permission cases pass separately without skips. All 6,291 compiled
production classes remain byte-identical across the focused, permission and
full H2 executions and the source-built WAR/Debian payload. The fresh baseline
binds 710 floors and six nonexecutable exclusions to this source and report,
preserving higher historical metrics for 52 files and all four ZIP refusal
lines. All 15 Java paths changed relative to the current PR base meet their
retained floors. The wider currentMain comparison still refuses 80 unreviewed
zero floors and misses 36 line, 44 instruction and 32 branch assertions.
These are retained failures; no waiver or lower threshold is introduced.
The complete same-source native-lane coverage union remains required.

The `f69b87ad0ff0` refresh is PR #6113 (#5969, #5968), merged with release
`38cfc10c0ae7` (#6100). It changes the source blobs of
`MariaDbCompatibilityDriver.java` and `MariaDbJdbcCompatibility.java` only.
Every other floor and exclusion is unchanged. Its evidence is CI run
42762907938 ("Check Carlos EMR", `tests` job) for that head. The PR merge ref
it checked out has the same tree as `f69b87ad0ff0`. The H2 run records 35,937
cases with 218 explicit routed/prerequisite skips and zero failures or errors.
`baselineReportSha256` is the SHA-256 of that run's
`target/site/jacoco/jacoco.xml` (artifact `java-coverage-42762907938-1`).
`baselineTestReportsSha256` is the SHA-256 over the 2,649
`TEST-*.xml` reports of artifact `java-test-reports`, taken in sorted filename
order as one `<name>\0<sha256 hex of file>\n` line per report.
The driver's changed-line floors rise from 3.29/2.47/1.25 to 48.02/47.62/40.97
(lines/instructions/branches). That is because `MariaDbCompatibilityDriverNumberUnitTest` now runs the
#5968 conversions in the H2 lane. Previously only the physical-MariaDB test
exercised them. `MariaDbJdbcCompatibility.java` rises from 95.36/96.24/88.34 to
97.77/98.14/90.45. No floor was lowered and no waiver was added. Both changed
files meet their floors in this report. The wider currentMain comparison in
this run still refuses 80 unreviewed zero floors and misses 37 line,
45 instruction and 33 branch assertions, all in other files. The same misses
appear in the CI run of `0e86503` without the new tests. That run also
missed all three of the driver's previous floors, which the new tests cover.
These remain open release failures; the complete same-source native-lane union is
still required.

The `2255c1b31db3` review refresh fixes TINYINT(1) object reads for negative
values other than -1 and adds the corresponding numeric-truth boundary cases.
Its clean Ubuntu 26.04/JDK 25 H2 execution records 36,078 actual test cases,
213 explicitly routed/prerequisite skips and zero failures/errors. Counts use
the individual `testcase` elements: Surefire's nested-container header counters
collapse some equal method names. The release evidence parser accepts every
retained identity and skip route across the 2,643 reports. Their digest uses
the same sorted filename/NUL/file-SHA-256 protocol described above.
All 6,292 production class hashes match the separate 35-case physical MariaDB
execution. The driver's floors rise to 51.72/51.34/45.40 percent
(lines/instructions/branches); its source blob and the baseline's source,
comparison and report hashes are refreshed. Every other file floor and all
refusal lines are retained. No floor is lowered and no waiver is added; the
comparison-wide qualification requirements and 80 unreviewed zero floors from
the preceding baseline remain.

The `2766d0fffb89` checkpoint also retains SQL NULL for supported primitive-class
`getObject` requests, while primitive getters still return zero plus `wasNull()`.
Its clean Ubuntu 26.04/JDK 25 H2 run passes 36,087 actual cases with the same
213 explicitly registered skips, zero failures/errors and 2,643 reports. All
6,292 production class hashes match the separate 60-case adapter/physical
MariaDB execution and the source-built packaged WAR. The original Connector/J
9.6.0 jar agrees on all 80 additional typed-NULL observations in both protocols.
The driver's floors rise again to 54.08/53.09/48.79 percent; only that row and
the source/report provenance change. Other floors, refusal lines and the
comparison-wide qualification requirements remain intact, with no lower floor
or new waiver.

The `6b679afc3659` checkpoint extends the same TINYINT(1) truth rule to
`transformedBitIsBoolean=true`. The seven boundary/NULL unit cases exercise
both BIT and BOOLEAN metadata, and the physical cases exercise all four
`tinyInt1isBit`/`transformedBitIsBoolean` combinations in both protocols,
including the integer-object controls. The original Connector/J 9.6.0 oracle
agrees throughout that configuration matrix. Its clean Ubuntu 26.04/JDK 25
H2 execution again passes 36,087 actual cases, with 213 explicitly registered
skips, zero failures/errors and 2,643 reports accepted by the release evidence
parser. All 6,292 production class hashes match the separate 60-case
adapter/physical MariaDB execution and the source-built packaged WAR. The
driver's floors rise to 54.20/53.32/49.00 percent; its source blob and the
source/report provenance are refreshed. Every other floor and refusal line
is retained, including the comparison-wide qualification requirements and
80 unreviewed zero floors. No floor is lowered and no waiver is added.

The `79af8359433b` refresh rebinds PR #6113 to release `070c90d534de` (#6174).
Merging the release had kept an older release identity and the release's
adapter blobs, so freshness failed. The rebuilt file starts from the release's
own floors, which stay authoritative for every row this PR does not change: 1,595
floors, exclusions, refusal lines and the 76 unreviewed zero floors the release
reports. Only the two adapter rows change. Each metric takes the highest of the
release floor, the PR's earlier measurement on the same blob, and a focused
Temurin JDK 25.0.5+8 JaCoCo union run on the merged sources. That union combines
every H2 test class that names either adapter (459 cases) with the 35-case
physical MariaDB 11.8.8 `JdbcConnectorMariaDbIntegrationTest`: 494 cases with
no skips, failures or errors. The driver's floors become 93.89/92.07/84.80
(lines/instructions/branches), up from the release's 62.87/57.25/44.39.
`MariaDbJdbcCompatibility.java` becomes 98.27/98.14/90.45. Its branch floor is
the full H2 suite's 90.45 on this unchanged blob; the focused union reaches
90.21. The release's prior evidence is archived in `baselinePriorEvidence`.
This run proves source freshness and focused PR coverage only, not acceptance
of the complete release-lane union.

The `f9b1b18286d8` refresh follows the CodeRabbit fix for a real BIT(1) column
that `transformedBitIsBoolean=true` reports as BOOLEAN. It changes only the
driver's source blob. The same focused union, now 460 H2 cases plus the 35
physical cases (495 in all, no skips, failures or errors), measures the driver
at 94.00/92.18/85.04. That is above both its release floor and the
93.89/92.07/84.80 recorded for the previous blob, so those are the new floors.
`MariaDbJdbcCompatibility.java` is unchanged and keeps 98.27/98.14/90.45, its
branch floor again the full H2 suite's measurement on that blob. Every other
row, the release evidence in `baselinePriorEvidence` and the release-lane
qualification requirements are unchanged; no floor is lowered and no waiver is
added.

The `ca5a91ac8727` refresh merges release `9c2014ef3867` (#6134) into the PR.
The release's floors file (1,614 rows plus exclusions, refusal lines and its
77 unreviewed zero floors) again supplies every row the PR does not change.
The adapter blobs are unchanged, and the same 495-case focused union rerun on
the merged sources measures them as before: the driver at 94.00/92.18/85.04 and
`MariaDbJdbcCompatibility.java` at 98.27/98.14/90.21, which keeps its retained
90.45 branch floor. Both adapter rows keep their floors; no floor is lowered
and no waiver is added.

The `b75252bf2c47` refresh repeats that procedure for release `0ba9d149d105`
(#6169, #6235, #6155, #6143): the release file supplies every other row, and the
same 495-case union on the merged sources measures both unchanged adapter blobs
exactly as before, so their floors stand.

The `29104a75e4b4`, `50b73f8f1018` and `1c0835e27d85` refreshes do the same for
releases `0c9a1d8414a4` (#6234), `8d45b8007ffa` (#6218) and `8b8b058100c9`
(#6253), with the same measurements and floors.

When #6252 moved the release to per-source records, PR #6113 followed the
documented open-PR procedure. It saved its v1 document from `f340112577`, kept
the release's v2 manifest and imported only its two adapter paths. The importer
archived that document unchanged as evidence `e3805cb4…` and wrote
`floors/…/MariaDbCompatibilityDriver.java.json` and
`floors/…/MariaDbJdbcCompatibility.java.json` with the same floors. Unrelated
release merges no longer require rebinding these records.

The `dd7321db79ee` PR #6102 merged-source refresh uses Debian 13 and Temurin
25.0.3. Its complete H2 run records 35,947 actual cases: 35,736 passes,
211 explicit routed/prerequisite skips, and zero failures or errors. The
source-bound baseline now covers 727 files and the same six nonexecutable
exclusions, retaining higher historical metrics for 56 files and all required
ZIP refusal lines. The 80 unreviewed zero floors remain explicit, with no new
waivers. Source freshness does not qualify the required native-lane union.

The baseline records the fresh JaCoCo XML hash and a test-report inventory
hash: SHA-256 of compact, key-sorted JSON mapping each Surefire XML filename to
the SHA-256 of its unchanged bytes. Counts use the repository's Surefire reader,
which validates nested-container header collisions and counts every testcase.

The PR #6102 review refresh binds the unchanged production tree at `d3234545d1849d582caa2ebd89cbfe94c8c6b6b7`
(and test checkpoint `b91796b3d29b930bf82444eb91de0072a1f512f8`) to an Ubuntu 26.04 /
OpenJDK 25.0.5.0.3 run: 35,964 actual cases, 35,758 passes, 206 exact registered
routed/prerequisite skips, and zero failures/errors. All five permission cases pass
separately. Same-class refusal and compatibility runs pass 367 and 132 cases without
skips; their report inventories are recorded as additional runs, not unique additions
to the full-suite count. All 6,301 compiled production classes match the source-built
WAR. Every one of the 27 Java paths changed against PR #6102's release base meets its
retained floors. Thresholds for those paths only rise; the other historical floors,
required refusal lines and 80 unreviewed zero floors remain. The wider main/release
comparison still has 190 unmet assertions pending the required native-lane union and
review. This refresh establishes source freshness and measured PR coverage, not full
release qualification, and introduces no waiver or lower threshold.

The `d950b07166cc5e5c475762f8db0998f23fbe57a5` follow-up removes numeric-parser
backtracking while retaining the declared numeric grammar. A fresh complete Ubuntu
26.04 / OpenJDK 25.0.5.0.3 H2 execution passes 35,784 cases with 206 exact registered
routed/prerequisite skips (35,990 total), zero failures/errors, followed by all five
required permission cases passing separately against the same compiled classes.
The checkpoint replaces the earlier supplemental-run inventories with this complete
run and its permission lane; those overlapping runs are not added to the total.
All 6,301 production class hashes match the clean source-built WAR. All 27 PR Java
paths meet their retained floors without lowering a threshold or adding a waiver.
The wider comparison still has 190 unmet assertions; complete release native-union
qualification and the existing zero-floor review requirements remain outstanding.

The regex-free follow-up uses the same production Java tree as `277e8dc36a002ff90ba60ed048f2e0a3722e2c99`
(`46d0eea64b355073d44ab1584a6b4634bbb381bf`). Its independent Ubuntu 26.04 /
OpenJDK 25.0.5.0.3 execution records 36,020 cases: 35,814 passes, 206 exact
registered routed/prerequisite skips, and zero failures/errors. All five required
permission cases pass separately. The actual validation commit is recorded in
`baselineTestRunCommit`; its production and test sources match the qualified
source/test trees. Unicode unit letters, ASCII-only whitespace/digit behavior and
a trailing grouping comma have maintained regression coverage. All 6,301 tested
production classes match the clean source-built WAR. All 27 PR Java paths meet
the retained floors; no threshold, required refusal line or waiver is weakened.
The wider comparison retains its 190 unmet assertions and 80 unreviewed zero
floors pending complete release native-union qualification.

The PR #6103 review refresh at `b1bc12cefdd` records a complete Ubuntu 26.04 /
OpenJDK 25.0.5 H2 run: 35,938 test cases, 212 explicitly routed/prerequisite
skips, zero failures and zero errors. Its source-bound baseline has 716 floors
and retains 56 higher historical measurements plus every required refusal line.
The native form-table guard passes both MariaDB cases separately without skips.
The 80 existing unreviewed zero floors remain refused; no waiver or lower
threshold is introduced. This refresh establishes source freshness, and does
not replace the full same-class native-lane union required for release coverage.

The earlier PR #6103 Java source tree `292b72cb296206e802acea052628cf4f53a9d258`
qualifies 35,952 cases with zero failures/errors and 212 registered skips.
One full-suite worker was terminated by shared-host memory pressure; all 347
classes assigned to it were retaken (4,563 cases), including the interrupted
Rourke class. The resulting 2,646 reports match the complete case inventory.
All 6,293 production class hashes and compiled test classes stayed identical
across the full run, retake and separate five-case permission lane. Both native
form-history cases pass separately without skips. The coverage report combines
the surviving workers with the complete worker retake from those same classes.
Its 717 source-bound floors retain 56 higher historical measurements and every
required refusal line. The 80 existing unreviewed zero floors remain refused;
there is no new waiver or lowered threshold.

The final PR #6103 Java source tree `b78f9b0c2e6de829d54f3fde8b96ea17f622e13f`
adds positive coverage for normalized consultation months, clearing a saved period
and retaining unrelated properties. A fresh complete three-worker H2 execution
passes all 35,954 cases with zero failures/errors and 212 registered skips; all
2,646 reports match the complete case inventory. The separate five-case permission
and two-case physical MariaDB lanes pass without skips. All 6,293 production class
hashes remain identical across those executions and the source-built WAR/Debian
payload; compiled test class hashes remain identical across the Java lanes.
All twelve selected ON/BC installed browser checks
pass on Ubuntu 26.04; the installed payload and restored descriptor match that WAR.
The refreshed 717 source-bound floors retain 56 higher historical measurements and
every required refusal line. The changed manager persistence lines, instructions
and branches now measure 100% in this run. The 80 existing unreviewed zero floors
remain refused; this adds no waiver or lowered threshold and does not replace the
complete same-source native-lane coverage union required for broader release coverage.

PR #6102 merges release PR #6103 at `5a85f66af4de862c1abd7791107cd5b9ac57d569`
without changing either parent's production Java blobs. The merged Java source tree
is `bfbc7ef7d080eccc9eb5b551ee8c506b205d09e6`. A fresh Ubuntu 26.04/OpenJDK
25.0.5.0.3 full H2 run executes 36,080 cases with zero failures/errors and 207
registered skips. Four test families then receive 33 additional regression cases
for stale issue identities/editor state, expired sessions, historical page bounds,
missing REST settings and independently encoded CPP issue fields. Their complete
132-case final retake passes without skips; replacing only those four reports
produces the verified complete 36,113-case inventory (35,906 passes, 207 registered
skips). All 6,303 production class hashes remain identical across the full run,
retakes, separate five-case permission lane, two-case physical MariaDB form-history
lane and the rebuilt WAR. Test classes outside the four retaken families remain
byte-identical. Both additional native lanes pass without skips.

All 43 combined production Java paths (27 PR paths against the updated release)
meet retained line, instruction and branch floors. The merged checkpoint retains
all 734 source floors, six nonexecutable exclusions, each parent's higher
thresholds and every required refusal line. Source/tree/comparison, coverage XML
and final report-inventory hashes are refreshed for the merged source. The wider
release comparison still refuses 190 coverage checks, including the existing 80
unreviewed zero floors; no waiver or threshold is weakened, and this checkpoint
does not replace the complete same-source native-lane union for broader release
qualification. Native Node 22.22.1 passes all 7,911 cases without skips,
cancellations or source mutation; Python 3.14 passes 405 CI and 30 coverage-tooling
tests.

PR #6167 merges `main` into `release/2026.08` and adds the corrections from the
promotion review, and brings in `release/2026.08` through #6182. Its Java source tree
is `bb8a8f74d2b7b480067797e566376a66133ee605`. A fresh Ubuntu 26.04/OpenJDK
25.0.5.0.3 full H2 run at `39d8376e1490c2b16475f843ad72af4a8b5f5e94` executes
36,899 cases in one Surefire run with zero failures/errors and 217 registered
skips. This baseline has no retakes and no additional lane: execution data,
coverage XML and the report inventory all come from that single run.

The refresh binds 804 source floors and eight nonexecutable exclusions to that
source and report. The two new exclusions are documentation-only package-info
files changed in this comparison: `documentManager/htmlpdf/support`
(`XhtmlDomUnitTest` exercises the rules it documents) and `admin/service`
(`SecurityRecordUpdateServiceUnitTest`). The floors were refreshed five times in this
PR. The first refresh added 55 sources new to the comparison and raised 74
metrics; the second, after the last product changes, added 15 and raised 4; the
third, after merging `release/2026.08` through #6182, added 3 and raised none;
the fourth, after a log line was sanitized, added none and raised 1; the fifth,
after the chart-issue fix and the follow-up PRs #6188, #6189 and #6190, added 7
and raised 15 (a complete run of 37,037 cases).
Higher historical metrics and every required refusal line are retained, no
waiver is added and no threshold is lowered. Freshness passes.

Coverage acceptance does not, and this checkpoint does not claim it. Applied to
this single H2 run, the floor checker refuses 207 checks: the 77 unreviewed zero
floors, and 130 retained line, instruction or branch floors on 61 files, in a run
that includes no native lane. The complete same-source native-lane union remains
required for release qualification. Native Node 22.23.4 passes all 7,964 cases
without skips, cancellations or source mutation; Python 3 passes the 30
coverage-tooling tests, and 398 of the 405 CI tests: the other seven compare the
shipped `carlos-ctl` pin (1.3.3, from `main`) with the published identity recorded
for 1.3.2 and cannot pass until 1.3.3 is published and that record is updated.

The CDS release integration measures 38,311 Java cases at `57834fb7e141`
(37,935 passes, 376 explicit routed/prerequisite skips, no failures or errors).
Its coverage baseline also includes the fresh MariaDB export run at
`fea89675daa9`: 2,304 cases across 185 suites, with no skips, failures or errors.
All 7,000 production class files were compared individually and are byte-identical
between those runs; the baseline records that manifest and both execution hashes.
These overlapping executions are separate evidence, not 40,615 unique tests.

The regenerated baseline binds 1,263 changed Java paths and nine nonexecutable
package-documentation exclusions. The three new exclusions contain documentation
only and name their concrete contract tests. Historical floors follow the two
schema-parser classes moved into the shared CDS contract package. All 137 higher
historical metric assertions and the required ZIP refusal lines remain intact.
No zero-coverage waiver is added. The source-freshness check passes, while 95
unreviewed zero floors and any unmet higher assertions remain refused by the
coverage gate. This is not full release-coverage qualification.

Test counts use the existing strict `junit_evidence.read_surefire` reader. It
counts every distinct container/case and records the known Surefire 3.5.6 nested
method-name header collision; other inconsistent counters, duplicate cases,
failures and reruns remain refusals. The report-manifest hash uses sorted
name/SHA-256 entries encoded as compact canonical JSON plus a final newline.

The `3528ac5aea96` CDS checkpoint records 38,436 distinct H2 cases across
2,856 suites, including 386 explicit routed/prerequisite skips and no failures
or errors. Its three passing MariaDB CDS executions record 2,416 export cases
across 198 suites, 1,189 import cases across 94 suites and 392 shared cases
across 30 suites, each without skips, failures or errors. All 7,047 production
class files are individually byte-identical between the H2 and native builds.
The baseline records the four execution hashes, the merged JaCoCo report and
the production-class manifest. These executions overlap and are not summed as
unique tests.

This refresh binds 1,292 changed Java paths and the same nine nonexecutable
exclusions. It preserves 191 higher historical metric assertions and all
required refusal lines. Source freshness passes. The current measurements leave
92 executable files without line coverage; retained historical floors leave 88
unreviewed zero floors. Those and unmet historical assertions remain subject to
the coverage gate.
No waiver or lower threshold is introduced. This CDS evidence does not replace
the complete release-lane union required for release coverage acceptance.

The `d074b11dd9a4` checkpoint includes the literal metadata projections, explicit
CLI prescription DAO binding and exact routes for the additional native cases.
Its complete H2 run records 38,437 cases across 2,856 suites, with 387 explicitly
routed/prerequisite skips and no failures or errors. Export passes 2,417 cases
across 198 suites, import 1,189 across 94 and shared 392 across 30, each without
skips or failures. The five permission-sensitive cases also pass as an actual
unprivileged user at `c49ad841853f`, whose Java source and test trees are identical.
All 7,047 compiled production classes match individually across these builds.

The measured union records all five execution hashes. It retains the same
1,292 floors and nine exclusions, all required refusal lines and 190 higher
historical metric assertions. Source freshness passes; 92 files without measured
line coverage, 88 unreviewed zero floors and unmet historical assertions remain
explicit. These overlapping executions are not unique-test sums, and this
checkpoint adds no waiver or lower threshold.


The PR #5706 completion refresh binds the final production Java tree at
`494f6e24cb2051cdf184043637a62bf48cb242ac` to 1,592 source floors and eleven
nonexecutable package annotations. The full JDK 25 H2 execution has 41,314 cases,
zero failures/errors and 474 exactly routed skips. The broad physical MariaDB
execution passes 5,659 cases in 439 suites without skips. Final deadline and
maintenance checks pass 109 cases, connection-policy checks pass 35, and all
five permission cases pass as an unprivileged user. These runs overlap and are
not summed as unique tests.

Earlier executions use `ccf1fc0a23cca5adbfec67925240eb88b8529cad`; 7,646 of the
7,653 final production class files are byte-identical. The report selects the
exact final JaCoCo class IDs, so earlier versions of the seven changed classes
supply no coverage. A missing final-class execution remains uncovered. Each
input records its own source, execution hash and strict report-manifest hash.
This is a source-bound baseline refresh, not a receipt from the separate
all-release-lane ratchet.

All four required ZIP refusal lines and 432 higher historical metrics across
210 files are retained. The full release comparison still refuses 76 unreviewed
zero floors and misses 145 line, 164 instruction and 123 branch floors. Seven
old floor entries are outside the current comparison because their sources
were removed or restored to the reviewed base. No executable exclusion, lower
floor or zero-coverage waiver was added. Passing PR source freshness does not
certify those outstanding release-wide coverage requirements.

The PR #6133 checkpoint at `5a02e389bda` records a fresh complete H2 execution:
36,211 actual cases, zero failures/errors and 219 exact registered routed or
prerequisite skips. Seven physical MariaDB audit-purge cases and five permission
cases pass separately without skips against identical production/test classes.
All 6,311 production class hashes match the isolated source-built WAR. Fifteen
packaging fixtures also exercise a byte-identical preflight helper with JaCoCo.
Two CDS families abort in `BeforeAll` without their protected native selector;
their required 12 and 7 cases remain in `java-cds-native` and are explicitly
recorded in the baseline rather than counted as H2 executions.

The refreshed metadata binds 739 floors and the same six nonexecutable exclusions
to the final Java tree, report and testcase inventory. Every Java file changed by
this PR meets its retained floors. Higher historical metrics and every required
refusal line remain intact. The wider comparison still refuses 194 assertions,
including 79 existing unreviewed zero floors, pending the complete native-lane
union and review. This adds no waiver or lower threshold and does not qualify
the full release matrix.

PR #6135 refreshes the inbox/review source at `3e6960be26b` from a complete
36,223-case H2 run with zero failures/errors and 212 registered routed/prerequisite
skips. Complete final retakes of four augmented action/upload/report-identity
classes pass 144 cases without skips; replacing only those four reports yields
36,230 verified cases (36,018 passes, 212 routed skips). Both focused physical
MariaDB 11.8.8 Flyway lanes pass 116 cases separately for ON and BC, without skips.
All 6,320 production class hashes match across these executions and the
browser-tested WAR; all five Ontario browser checks pass their 19 steps.

The fresh comparison records 752 source floors and the same six nonexecutable
exclusions, preserving 114 higher historical metrics across 53 files and every
required refusal line. All 22 Java paths changed against this PR's release base
meet their retained floors. The wider release comparison still refuses 191
assertions, including 77 unreviewed zero floors; no waiver or threshold reduction
is introduced. This establishes source freshness and measured PR coverage, and
does not replace the complete same-source native-lane union for release
qualification. Node 22.22.1 passes all 7,914 regression cases without skips,
cancellations or source mutation; the release/coverage Python self-tests pass
405 and 30 cases respectively.

## PR #6424 medication coverage

The release plan's 13 Java coverage runs at `477464cf54f6` covered
1,963 of 2,057 executable lines (95.43%) added or revised against
this PR's release base. The floor checker passed for all 46 changed Java
sources across 4,665 executable lines in the fixed historical comparison.
The independently compiled production classes matched all 7,812 fingerprints.
The JaCoCo report reproduced GitHub's H2 line, instruction and branch counters
for every one of the 46 sources. [Source CI](https://github.com/carlos-emr/carlos/actions/runs/46233834400)

The H2 verifier checked 45,056 case identities, with zero failures and
527 registered skips. The generated schema, Ontario Flyway and BC Flyway
passed 3,456, 529 and 400 cases respectively. The archive tests
exercised 545 lines of the legacy CDS export entry point in the combined
measurement. A separate union including the packaged legacy JDBC URL passed
the same 46 floors.

In response to the linked review, commit `39e126dd2d8` lowered 31 numerical thresholds
on 16 changed sources to the measured 13-run values at `477464cf54f6`. The immutable record includes each prior floor, source blob,
measurement and evidence digest. It also records covered and total lines,
instructions and branches for retained and revised code. No waivers were added.
The wider historical release comparison has 472 unmet assertions on 263 other
source files, including 69 unreviewed zero floors.
[Coverage review](https://github.com/carlos-emr/carlos/pull/6424#discussion_r4729862008) · [Measured evidence](../../scripts/coverage/evidence/f61c06e797cf9e47b2be58547f6e8b23f709624a96b6688d22e0812440648214.json)

The November 29 medication review at `b10013897dc6` covers all 47 Java sources
changed by this PR. Across the 13 release-plan executions, 2,167 of
2,252 executable lines changed against the PR base were covered
(96.23%). The 20 revised Java sources have fresh
coverage records. That November 29 update retained or raised each threshold relative to the preceding records. The H2 verifier
checked 45,178 case identities, and all 11 prescription database cases
passed on each of the generated, Ontario Flyway and BC Flyway schemas.
The full release comparison has 472 unmet assertions across 263 sources outside
this PR, including 69 unreviewed zero floors present at release base `4d2e866d7d07`.
[Coverage review](https://github.com/carlos-emr/carlos/pull/6424#discussion_r4732161339) · [Source CI](https://github.com/carlos-emr/carlos/actions/runs/46290921029) · [Measured evidence](../../scripts/coverage/evidence/33592b6bfa50331e2ad154f9d3a8b6348be15ee2e27e297a1a5fc3b6fa0861d0.json)


The measurements above are tied to the named commits. The November 30 comparison on release base `3de4b7e87c5` found 486 unmet assertions across 270 source files. The full numerical comparison for PR #6424 is still open. The affected favourite-loading action reached 100% of its changed lines, instructions and branches on `836164227a0`. [Measured favourite coverage](https://github.com/carlos-emr/carlos/commit/836164227a0dba54689981a1415b1d80814f4829) · [Release comparison](https://github.com/carlos-emr/carlos/pull/6424#discussion_r4732161339)

## PR #6509 security-hardening coverage

The focused measurement at `6b145e1a22c6` covers the 44 Java sources whose coverage
records were stale or missing after PR #6509 changed them: 16 records still bound
to earlier source blobs and 28 sources new to the comparison. That commit merges the
pull request head `f62dbfb398`, so `WsUtils`, `OAuthInterceptor` and
`AuthenticationInInterceptor`, which the head changed again after a first measurement,
are measured at their current blobs. One Temurin 25.0.5.1 Maven run with JaCoCo 0.8.16
executed the 111 test classes that name those sources: 2,918 cases, no failures or
errors, and two skips where `DevelopmentAdminSeedRegressionTest` found no carlos-ctl
checkout. Against the fixed comparison base the 44 sources have 768 changed executable
lines. The run covered 755 of them (98.31%), with 98.56% of their instructions and
96.25% of their branches.

Six new test cases cover the changed lines that left `LoggedInInfo`, the CML
`LabUpload2Action` and `Login2Action` below their retained floors. All 44 sources
meet their floors in this report. The importer kept every higher earlier floor and
raised four metrics: `Contact2Action` lines and instructions, `OscarRequestTokenService`
instructions and `WsUtils` branches. Every one of these sources has a floor above
zero, and no waiver was added. The 69 unreviewed zero floors on other sources are
unchanged. This is a focused measurement, not the release-lane union, and it does
not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/3cf8cc5a97f39a91cdf973734811c6a1cdecb092d4b2395063b0142dcf073bae.json)

## PR #6971 ExcellerisON coverage

The focused measurement at `d8989657930b` covers the 22 Java sources changed by
PR #6971 (ExcellerisON uploads, mapping and corrections, continuing #6965).
Six of them had no floor, and 16 had floors bound to earlier source blobs. One JDK 25
Maven run with JaCoCo 0.8.16 ran the 220 lab, HL7, measurement and lab-upload test
classes: 2,784 cases, no failures or errors, and 64 skips. Against the fixed comparison
base, the 22 sources have 749 changed executable lines. The run covered 678 of them
(90.52%), with 90.31% of their instructions and 82.66% of their branches.

This measurement has no zero floor. The upload `ExcellerisOntarioHandler` record
was a seed zero floor; it is now 91.67% of lines. The importer raised floors on
`ExcellerisOntarioHandler` (parser), `LabUploadWs` and `LabService`. It kept 10
sources' earlier floors, which exceed this focused run. Most of the shortfall is
in lines that other merged PRs changed in the same comparison, for example the
CDS export reads in `MeasurementsExtDaoImpl` and `Hl7TextInfoDaoImpl`. Those floors
still have to be met by the release-lane union. No waiver was added. This
measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/f197956e3371f7b8fd02cf3cd3225743137f8885773e13a4531d7e36840cc711.json)

## 2026.08.0 pre-release fixes coverage

The measurement at `946cc878cc65` covers the 33 Java sources changed by the PR
that fixes the issues from the 2026.08.0 pre-release review (#6986 to #6997
except #6998, #6999 to #7004, #3423 and #6976). Thirteen of them had no floor,
and 20 had floors bound to earlier source blobs. The measured commit has
`release/2026.08` at `5cc14fe639` merged in. One local JDK 25 Maven run with
JaCoCo 0.8.16 ran the complete Java suite: 51,504 cases, no failures or errors,
and 553 skips. Of the skips, 496 are in the `*MariaDb*` test classes, which need
a MariaDB server this run did not provide. Against the fixed comparison base,
the 33 sources have 1,342 changed executable lines. The run executed 1,328 of
them (98.96%).

This measurement has no zero floor. The importer raised floors on
`OhipClaimFileService`, `HRMModifyDocument2Action`, `HRMReportAccess`,
`LabDataController` and `PreventionData` (instructions and branches). It kept
four earlier floors that exceed this run: `CaseManagementEntry2Action`
(instructions and branches), `CommonLabResultData`, `LogAction` and
`PreventionData` (lines). The 14 lines the run did not execute, in
`OhipClaimFileService`, `CommonLabResultData`, `LogAction`, `PreventionData`,
`ChildImmunizationReport` and `FluReport`, were all written by earlier merged PRs
in the same comparison; every line this PR wrote in the 33 sources was executed.
The kept floors still have to be met by the release-lane union. No waiver was
added. This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/1fd4cd91797df4303bb4dd2429b65c8f69d0dd7a790a927d809e000fcf28341d.json)

The changes made in review were measured again at `8b84c743e662`, in the same
way. The PR now changes 36 Java sources: `NoteLockLostException` is new, and
`CaseManagementManager` and `CaseManagementManagerImpl` had floors bound to
earlier source blobs. The complete Java suite ran 51,561 cases, with no failures
or errors and the same 553 skips. Against the fixed comparison base, the 36
sources have 1,456 changed executable lines. The run executed 1,442 of them
(99.04%).

The importer bound the floors of the 15 sources changed in review to their
current blobs. It gave `NoteLockLostException` a floor of 100% on all three
metrics and raised `HRMReportAccess` (instructions and branches). It kept three
earlier floors that exceed this run: `CaseManagementEntry2Action` (instructions
and branches), `CommonLabResultData` and `LogAction`. The `PreventionData` floor
from the first measurement is unchanged. The 14 lines the run did not execute
are the same 14 as before, all written by earlier merged PRs; every line this PR
wrote in the 36 sources was executed. The kept floors still have to be met by
the release-lane union. No waiver was added. This measurement does not qualify
the release coverage.
[Measured evidence](../../scripts/coverage/evidence/935decaa9fd32e7d07ed4cf68c0295d4805056f0ae189f604e7c191f65e611bb.json)

The second round of review changes was measured again at `02a7e17c3761`, in
the same way, with every class compiled from that commit's tree. Five sources
changed in that round: `OhipClaimFileService` (the regeneration of a filed
bonus claim), `EForm`, `HRMReportAccess`, `CommonLabResultData` and
`SendMostResponProv2Action`. The complete Java suite ran 51,576 cases, with no
failures or errors and the same 553 skips. Against the fixed comparison base,
the 36 sources have 1,485 changed executable lines. The run executed 1,471 of
them (99.06%).

The importer bound the floors of the five sources to their current blobs. It
raised `OhipClaimFileService` (lines and instructions) and `HRMReportAccess`
(instructions and branches). It kept two earlier floors that exceed this run.
The first is the 100% branch floor of `OhipClaimFileService`: three conditions
of the new bonus-claim check had no test in this run (a header with no name
that still stores a health number, one that still stores a date of birth, and
NULL identity columns). Two unit tests added after the run reach them, and a
JaCoCo run of `OhipClaimFileServiceUnitTest` alone covers every branch of the
check. The second is `CommonLabResultData`, kept as before. The 14 lines the
run did not execute are the same 14 as before, all written by earlier merged
PRs; every line this PR wrote in the 36 sources was executed. The kept floors
still have to be met by the release-lane union. No waiver was added. This
measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/78f0c9d02e0f76f0caa05440596d1445a51916290ddacd3ed489bd5890299eee.json)

The third round of review changes was measured again at `8cb1f8d395`, in the
same way, with every class compiled from that commit's tree. Three sources
changed in that round: `CommonLabResultData` (a routing commit that fails after
every write is reported as unconfirmed), `ReportReassign2Action` (a Forward to
a number no provider has is refused) and `SendMostResponProv2Action`. The
complete Java suite ran 51,589 cases, with no failures or errors and the same
553 skips. Against the fixed comparison base, the 36 sources have 1,525 changed
executable lines. The run executed 1,509 of them (98.95%).

The importer bound the floors of the three sources to their current blobs and
kept the earlier floors of `CommonLabResultData`, which exceed this run. Of the
16 lines the run did not execute, 14 are the same as before, all written by
earlier merged PRs. The other two are in `CommonLabResultData`: they remove a
lab's unassigned (`0`) routing row when the lab is forwarded. #4670 wrote them;
they count as changed here because this round indented them inside the new
commit check. An integration test added after the run forwards an unassigned
lab and checks that the row is removed, and a JaCoCo run of
`ReportReassign2ActionIntegrationTest` alone executes both lines. The kept
floors still have to be met by the release-lane union. No waiver was added.
This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/2e1c192ae7392017b091d135d4093f67ae4edf5844a727570084bc73414c34c0.json)

`CommonLabResultData` changed once more after that run, in its Javadoc only, so
its floor was measured again at `6fc6b814ef`, in the same way. The complete Java
suite ran 51,590 cases, with no failures or errors and the same 553 skips; that
run includes the integration test added after the previous one. The 36 sources
have 1,525 changed executable lines, and the run executed 1,511 of them
(99.08%). The two lines that removal test covers are executed; the 14 lines the
run did not execute are the same 14 as before, all written by earlier merged
PRs. The importer bound the floor of `CommonLabResultData` to its current blob
and kept its earlier floors, which exceed this run. No waiver was added. This
measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/af685dce5344f106b4b42c3c3621eb989c3becee7cc25ff24ccd4e19b2686fd6.json)

`SendMostResponProv2Action` then gained a refusal of an MRP number that names no
provider, so its floor was measured again at `ab21f5cd27`. This was a focused
run, not the complete suite: the three test classes that name the action
(`SendMostResponProv2ActionUnitTest`, `HrmInboxBulkActionIntegrationTest` and
`MutatorActionGetRejectionContractUnitTest`) ran 330 cases with no failures,
errors or skips. The run executed all 31 changed executable lines of that
source and all of their instructions and branches, so its floor stays at 100%
and is now bound to the new blob. No other floor changed and no waiver was
added. This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/3cdece52624cd53b3c496e84a8c1b9e542cd8807b95736ad423a78dccc5cbd54.json)

## 2026.08.0 second pre-release review coverage

The measurement at `ff91903bac` covers the 47 Java sources changed by PR #7019,
which fixes the issues from the second 2026.08.0 pre-release review (#6910,
#6911, #6915, #6916, #6925, #6935, #6946, #7011 and the related umbrella
issues), after its review and SonarCloud changes. Twenty-one of them had no
floor. Fifteen had source records bound to earlier source blobs, and 11 had only
the seed's floors, which were measured on earlier blobs. One local JDK 25 Maven
run with JaCoCo 0.8.16 ran the complete Java suite on classes compiled from that
commit's tree. In that run the private CDS export document directory was named
below `/tmp`, which the document-storage rule refuses because `/tmp` is writable
by everyone, and one schedule test timed out on an H2 lock. Those 11 classes
were run again alone, from the same classes, with the directory under `/root`
and JaCoCo appending to the same data, and passed. With their reports in place,
the complete suite ran 51,714 cases, with no failures or errors and 553 skips,
496 of them in the `*MariaDb*` test classes, which need a MariaDB server this
run did not provide.

That run left lines this PR wrote in five sources unexecuted. Tests for them were
added in `66911e22ed` and `e29fd9d6be` (test sources only). The six test classes
those commits add or change were then run against the same production classes,
appending to the same execution data: 107 cases with no failures, errors or
skips, recorded as an additional test run in the evidence. Against the fixed
comparison base, the 47 sources have 1,244 changed executable lines, and the
combined run executed 1,189 of them (95.58%).

Of the 55 lines not executed, 53 were written by earlier merged PRs in the same
comparison. Most are native MariaDB reads and writes in `DxresearchDAOImpl`,
`Hl7TextInfoDaoImpl` and `PatientLabRoutingDaoImpl` (the CDS export reads and a
`LOW_PRIORITY` update), which the H2 lane does not reach. The other two are the
`catch` block in `TeleplanAPI` that lets the legacy uploads call the shared
request method: that method throws its not-sent exception only when asked to, and
those uploads never ask, so the block cannot run. Every other line this PR wrote
in the 47 sources was executed.

This measurement has no zero line floor. The importer recorded all 47 sources
against it: the 21 without a floor got their first, and the other 26 were bound
to their current blobs. It raised `ManageTeleplan2Action` (lines and
instructions), `InboxResultsDaoImpl` (instructions and branches),
`Contact2Action` (lines and instructions), `AddEForm2Action` (branches),
`EctDisplayHRM2Action` (lines and instructions) and `LabPDFCreator` (all
three). It kept 12 earlier floors that exceed this run. Seven came from source
records: `ManageTeleplan2Action` (branches), `CaseManagementEntry2Action`,
`AddEditDocument2Action` and `RxRePrescribe2Action` (instructions and branches),
`PreventionManagerImpl` (branches), and `Hl7TextInfoDaoImpl` and
`PatientLabRoutingDaoImpl` (all three). Five came from the seed, so these new
source records carry figures measured on earlier blobs rather than in this run:
`BillingClaimSubmissionService`, `FOBTReport`, `MammogramReport` and `PapReport`
(branches), and `DxresearchDAOImpl` (lines and instructions). The kept floors
still have to be met by the release-lane union, whose native lanes run the
MariaDB reads above. No waiver was added. This measurement does not qualify the
release coverage.
[Measured evidence](../../scripts/coverage/evidence/dbf9962c95ad1572a60281b759ee8a48e7d2c9efca4504a131f70bdaa537df94.json)

The review fixes in `f7e88b5`..`e213b93` changed eight of the Java sources
again, and they were measured at `94d847a6cc`. This was a focused run, not the
complete suite: the 18 test classes that name one of the eight ran 545 cases,
with no failures or errors and 5 skips (the MariaDB-only
`CdsExportProblemRegistryReadMariaDbIntegrationTest`). The importer bound the
eight floors to their new blobs. Each source measured at or above its figure in
the complete run. `PreventionManagerImpl` measured 100% on all three metrics, so
its floor no longer exceeds its evidence. Two floors exceed this run and were
kept: `ManageTeleplan2Action` branches (98.25%, as in the complete run) and
`DxresearchDAOImpl` lines and instructions (36.84% and 29.57%, against the
seed's 41.67% and 35.80%; the misses are the MariaDB-only CDS export reads and
`findActiveCdmPatients`). No waiver was added. This measurement does not qualify
the release coverage.
[Measured evidence](../../scripts/coverage/evidence/47204caa52ca647f4cd69664e519a25646fda5c381ed0017489de36fdcb8b872.json)

Merging `release/2026.08` in at `95a9d916` left 29 sources failing the
freshness check: 11 with no floor and 18 whose floors were bound to other
blobs. Nineteen are sources #7031 changed on the release branch, which recorded
no floors for them, so the release branch fails the same check. The other ten
are the Teleplan send-once, prevention report and inbox sources this PR changed
in review. They were measured at `a2c4e88df1` in a focused run, not the
complete suite: the 131 test classes that name one of the 29 sources ran 2,407
cases, with no failures or errors and 55 skips, all in MariaDB-only classes.
Two more runs appended to the same JaCoCo data from the same production
classes: the 31 test classes that reach the sources only through an interface
or a factory (627 cases, 8 MariaDB-only skips), and the three test classes
`a2c4e88df1` changes (78 cases). That commit adds tests for three guards of the
Teleplan send-once change that the first run left unexecuted. Against the fixed
comparison base the 29 sources have 775 changed executable lines, and the
combined run executed 735 of them (94.84%). Every line this PR wrote in them was
executed, with every branch. The 40 lines not executed were all written by
commits already on the release branch: #7031 and PRs merged before it. Eleven
of them are `Hl7TextInfoDaoImpl`'s CDS export reads and `LOW_PRIORITY` update,
native MariaDB statements the H2 lane does not run.

The importer gave the 11 sources their first floors and bound the other 18 to
their current blobs. `BillingClaimSubmissionService`, `FOBTReport`,
`MammogramReport` and `PapReport` now measure 100% on all three metrics, so the
seed figures they had kept are met, and `ManageTeleplan2Action` measures 100%
branches. Two floors exceed this run and were kept: `OhipClaimFileService`
branches (95.83%; the missed branch is #7031's) and `Hl7TextInfoDaoImpl` (all
three; besides those native statements, it misses branches of the recent lab
status read and the ExcellerisON label history, all written before this PR).
This measurement has no zero line floor and no waiver was added. It does not
qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/a12dba53fd0759d0c1c2f5da682683e2f1ed40e4e1637671899ed4fb0e251e70.json)

After these runs, seven floors this PR records exceed their own evidence:
`OhipClaimFileService` (branches), `CaseManagementEntry2Action`,
`AddEditDocument2Action` and `RxRePrescribe2Action` (instructions and branches),
`DxresearchDAOImpl` (lines and instructions), and `Hl7TextInfoDaoImpl` and
`PatientLabRoutingDaoImpl` (all three). A JaCoCo run of the 146 test classes
that name one of the last five found their gaps unchanged since the complete
run, and all but one in code written by commits already on the release branch:
branches in the three actions, and native MariaDB reads (the CDS export reads
among them) in the two DAOs. The one branch this PR wrote, the case where a
newer editor's cached lock replaces a stale copy while `CaseManagementEntry2Action`
reads the row, has a unit test added after these runs
(`CaseManagementNoteRevisionConflictUnitTest`). The kept floors still have
to be met by the release-lane union, whose native lanes run the MariaDB reads.

The CodeRabbit fixes in `bf7ab404` changed ten of the Java sources again, and
gave `BatchBillingViewModelAssembler` and `BatchBillingViewModel` their first
changes in this PR. They were measured at `01b9fa0c81`, whose Java sources are
those of `acf749d9`, in a focused run, not the complete suite: the 25 test
classes that name one of the ten ran 626 cases, with no failures or errors and
5 skips (the MariaDB-only `CdsExportProblemRegistryReadMariaDbIntegrationTest`).
The first run left code the fixes wrote unexecuted: `TeleplanAPI`'s redirect
check, because no test answered its plain requests (log on, log off and the
rest) at all, or its claim upload with an ordinary reply, and
`BatchBillingViewModelAssembler`'s blank service date after a refusal.
`285ef7f3` and `01b9fa0c81` add tests for them. Against the fixed comparison
base the ten sources have 441 changed executable lines, and the run executed 418
of them (94.78%). Every line and branch the fixes wrote was executed. Of the 23
lines not executed, 21 were written by commits already on the release branch:
`DxresearchDAOImpl`'s MariaDB-only CDS export reads and `findActiveCdmPatients`,
eight debug log lines in `ManageTeleplan2Action`'s other Teleplan actions, and
the `CdmPatientRow` record in `DxresearchDAO`. The other two are `TeleplanAPI`'s
catch of a `TeleplanNotSentException` that its caller never asks for, which the
compiler requires.

The importer gave `BatchBillingViewModelAssembler` and `BatchBillingViewModel`
their first floors, 100% on all three metrics, and bound the other eight to
their new blobs. Every floor rose or held. `TeleplanAPI` now measures 91.67%
lines, 97.17% instructions and 100% branches, and `DxresearchDAOImpl` 45.45%
lines, above the seed's 41.67%. One floor exceeds this run and was kept:
`DxresearchDAOImpl` instructions (35.80%, against 35.20% measured). `DxresearchDAO`
keeps the seed's 0% line floor: its one executable line is the `CdmPatientRow`
record, which only `CDMReminderHlp` builds, and no test reaches either. It stays
among the 60 unreviewed zero floors, and no waiver was added. This measurement
does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/717f48df104110e3427492d139338284bab60155dd8ba4903f4bb637a7610bb4.json)

The SonarCloud cleanups in `d287a69eb9`, the Teleplan Send deadline in
`672c3fbdbe` and the CodeRabbit fixes in `28f9e95433` changed six recorded
sources again and gave `TeleplanResponse` and `TeleplanService` their first
changes in this PR; merging release/2026.08 at `173079c1fa` (#7059) brought
in `EFormBase`, `EFormAssetReferences` and `EFormRenderPdfHtmlComposer`. They
were measured at `64e41a8c61`, whose Java sources are those of `f48b432d3b`,
in a focused run, not the complete suite: the 75 test classes that name one
of the eleven sources, `Hl7TextInfoDao` or `EFormBase.setImagePath`, plus the
`AddEForm2Action` tests, ran 1,644 cases, with no failures or errors and 27
skips (the MariaDB-only `LegacyLabNativeMariaDbIntegrationTest`,
`CdsExportLaboratoryReadMariaDbIntegrationTest` and
`CdsExportLaboratoryWindowMariaDbIntegrationTest`).

The first runs left code this PR wrote unexecuted, and two of the kept floors
out of reach. Only the failure path of the log on that `672c3fbdbe` moved into
`TeleplanService` was tested, and neither null-safe result check that
`28f9e95433` gave `TeleplanResponse`. Each Teleplan download was tested only
for a reply without a result, never one that was answered. `TeleplanAPI`
returned from inside a try-with-resources on a redirect. JaCoCo cannot filter
the null check javac emits before closing the response on such a path, and
`HttpClient` never returns a null response. So no run could take that branch
both ways, and the kept 100% branch floor could never be met (a scratch class
showed the same for every try-with-resources with an early return, with or
without a `finally`). `f48b432d3b` reads the reply only when it is not a
redirect, which leaves the reply null exactly as the return did.
`86aab28877`, `f48b432d3b` and `64e41a8c61` add `TeleplanServiceUnitTest`,
`TeleplanApiClientUnitTest` (the legacy `(username, password)` constructor
to which `672c3fbdbe` added a line), `TeleplanResponseUnitTest` and an
answered-download case in `ManageTeleplan2ActionUnitTest`.

Against the fixed comparison base the eleven sources have 461 changed
executable lines, and the run executed 443 of them (96.10%). Of the 18 lines
not executed, 16 were written by commits already on the release branch:
`Hl7TextInfoDaoImpl`'s MariaDB-only CDS export reads and native low-priority
status update, four `ManageTeleplan2Action` debug log lines for a failed
Teleplan connection, and one line of #7059's `EFormAssetReferences`. The other
two are `TeleplanAPI`'s catch that the compiler requires. Every branch this PR
wrote was taken both ways. The nine missed branches are release-branch code
(`Hl7TextInfoDaoImpl`'s `findRecentLabStatuses` and `findLabelHistory`, and
#7059's `EFormAssetReferences`).

The importer gave the five new sources their first floors. All are 100% on
all three metrics except `EFormAssetReferences`, at 97.73% lines, 99.56%
instructions and 90% branches. It bound the other six to their new blobs.
`TeleplanAPI` rose to 96.00% lines and 98.50% instructions, and
`ManageTeleplan2Action` to 96.61% and 96.28%. Both keep 100% branches. One
source keeps floors above this run: `Hl7TextInfoDaoImpl` holds 90.91% lines,
80.88% instructions and 100% branches, against 71.05%, 71.56% and 83.33%
measured. Its floors come from an earlier, smaller diff, and all its misses
here are release-branch code that the native lanes run. This measurement does
not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/7881c674c88aa9f548c0c46885afb1b32c7b0d78940b10f2be0611bc32d1b3c7.json)

The fixes for CodeRabbit review 6255419654 changed ten recorded sources again:
- `94965ec401d`: Teleplan replies, results and the Send deadline.
- `7e8554b1398`: the Ontario batch refusal form.
- `84775c2fa8f`: the disease registry rebuild.
- `cb17a8b9e0c`: Get Sequence #.
- `36031a94b00`: the APCache saved-form lookup.
- `4440eaf6511`: the log on's result check.

They were measured at `f586b0d987` in a focused run, not the complete suite.
The run used 92 test classes: those of the two earlier focused runs, and every
test class that names one of the ten sources or the action that runs
`DxAssociationRebuildService`. It ran 1,847 cases, with no failures or errors
and 32 skips (the four MariaDB-only integration classes).

The first run at `36031a94b00` left two kept floors out of reach:
- `TeleplanService`'s log on still checked for a reply with a null result.
  `TeleplanAPI` now answers such a reply as no reply, so that half of the
  check could not be taken. `4440eaf6511` removes it.
- No refusal test submitted with both lists at All, so the early return of
  `BatchBillingViewModelAssembler`'s new filter check never ran.
  `f586b0d987` adds that test.

Against the fixed comparison base the ten sources have 481 changed executable
lines, and the run executed 462 of them (96.05%). Every line and branch the
review fixes wrote was executed. Of the 19 lines not executed, 17 were written
by commits already on the release branch:
- `DxresearchDAOImpl`'s MariaDB-only CDS export reads and
  `findActiveCdmPatients`;
- four `ManageTeleplan2Action` debug log lines for a failed Teleplan
  connection;
- the `CdmPatientRow` record in `DxresearchDAO`.

The other two are the catch that `TeleplanAPI` must have for the compiler.

Four branches were missed:
- two in `findActiveCdmPatients`, which is release-branch code;
- two in `ApCacheLookupParameterResolver`, for a saved form row with no form
  id or no patient (#6922, earlier in this PR).

The importer bound all ten sources to their new blobs. Every floor rose or
held, and none is kept above this run:
- `DxresearchDAO` rises from the seed's 0% to 50% lines, because the new
  `AssociationEntry` record is executed. It is no longer a zero floor.
- `DxresearchDAOImpl` rises to 58.62% lines, 53.18% instructions and 66.67%
  branches.
- `ApCacheLookupParameterResolver` rises to 98.67% instructions and 93.75%
  branches.

This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/ab52b1815a9efdbb9d2a0c30ee13805f24ed7124cc9ce7c53a826beeada16231.json)

CodeRabbit's review of `a97f8ba258` found that an APCache lookup for a form
opened without a patient (`demographic_no=null`, as `APCache.js` sends it)
blanked every key. `fc895ebb344` changed one recorded source for it,
`ApCacheLookupParameterResolver`. It was measured at `fc895ebb344` in a focused run
of the two test classes that name it, `ApCacheLookupParameterResolverUnitTest`
and `ApCacheLookupPatientContextIntegrationTest`: 26 cases, with no failures,
errors or skips. The lookup JSP that calls it does not run in these tests.

Against the fixed comparison base the source has 28 changed executable lines.
The run executed all of them and every branch on them, including the two
branches for a saved form row with no form id or no patient that the previous
run missed. Its floor rises to 100% lines, instructions and branches. This
measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/4a531bd2d89997ea2cedea5b6b1cf394b961ef7455672182d0c677d2f11d6fa7.json)

SonarCloud's analysis of `b0e70c8120` flagged two recorded sources, and
`5cb5a65ffc3` changed both:
- `TeleplanService`: the sequence probe's writer was closed only after a
  successful write (S2093). It is now a try-with-resources.
- `ApCacheLookupParameterResolver`: the `fid`/`efmfid` pair was named three
  times (S1192). It is now read through one helper.

Both were measured at `5cb5a65ffc3` in a focused run of the six test classes that name
either source: 162 cases, with no failures, errors or skips. Against the fixed
comparison base the two sources have 43 changed executable lines, 14 in
`TeleplanService` and 29 in `ApCacheLookupParameterResolver`. The run executed
all of them and every branch on them. Both floors stay at 100% lines,
instructions and branches and are bound to the new blobs. This measurement does
not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/931aacee507e370922c62ef02f3ffa7f7657886e17e230df95940deb6b8f694a.json)

The packaged Ontario server-log audit found one unexplained `ERROR
utils.JAXRSUtils` line. It came from every refused REST chart print
(`GET /ws/rs/recordUX/{n}/print`). The print made its chart-context and
selected-note read decisions inside its `StreamingOutput`. CXF logs any
exception a stream throws while it writes as a failed write, then answers
with the mapped 403. Two sources changed to refuse before the stream starts:
- `CaseManagementPrint`: `f3e37e5cd86` added `requirePrintable`, which shares
  `doPrint`'s read checks through three helpers. `f9c5deb1189` dropped an
  unreachable null check on a note id: `fromLongString` never returns null.
- `RecordUxService`: `print` calls `requirePrintable` before returning the
  stream.

Both were measured at `f9c5deb1189` in a focused run of the 19 test classes that
name either source: 330 cases, with no failures, errors or skips. Against the
fixed comparison base `CaseManagementPrint` has 65 changed executable lines, and
the run executed all of them and every branch on them.

`RecordUxService` has 34 changed executable lines. The run executed 27,
including all 10 that these commits changed and both branches on them. The 7 it
did not execute are the left-hand summary checks in `getSummary`. No test in
this run calls that summary, and these commits did not change those lines. The
importer keeps both sources' earlier 100% floors and binds them to the new
blobs. This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/0c56fcd5087506b47d74d04c998a28c365e4cf5a394c5f66be3a00b097fa1784.json)

The same REST chart print had two other gaps, which `f34bf321420` closed in
`RecordUxService`:
- The encounter's chart print and Messenger's chart PDF refuse a print when
  the patient's imported CDS record holds data the legacy print cannot show.
  The REST print did not check, so it streamed a PDF with that data missing.
  It now asks `CdsLegacyProjectionService` about the categories it prints and
  answers 409 before the stream starts.
- `getRecordMenu` logged every call at ERROR with the raw demographic number.
  It now logs at DEBUG with no identifier.

It was measured at `f34bf321420` in the same focused run of 19 test classes:
342 cases, with no failures, errors or skips. Against the fixed comparison base
the source has 51 changed executable lines. The run executed 44, including all
27 that `f3e37e5cd86` and `f34bf321420` changed and all 20 branches on them. The
7 it did not execute are still the left-hand summary checks in `getSummary`.
The importer keeps the earlier 100% floor and binds it to the new blob. This
measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/2c2815f763c1607b3235ef538f768613899b16fced32473598946629f5537719.json)

CodeRabbit's review of `77b698e011` found two more gaps in the chart prints,
which `2d8ba17f582` closed:
- Both prints asked `CdsLegacyProjectionService` about the history categories
  only when the CPP was printed. Without the CPP sections, history entries
  among the printed notes print in the notes body by their narrative alone, so
  their imported fields were left out without a word. `CaseManagementPrint`
  now names the print's categories for both prints, the history ones whenever
  notes print.
- Neither print checked `_lab` read before printing labs, and the CDS check
  then told a reader without it whether imported results exist. Both now
  refuse labs with 403 before the CDS check or any output.

They were measured at `30d0cf27d96` in a focused run of 42 test classes, the
19 of the earlier runs and every other class that names
`CaseManagementEntry2Action`: 1309 cases, with no failures, errors or skips.
Against the fixed comparison base the run executed all 75 changed executable
lines of `CaseManagementPrint` and every branch on them, and all 340 of
`CaseManagementEntry2Action` (instructions 98.83%, branches 89.43%; the missed
branches are on lines earlier commits wrote, none on lines these commits
changed). Of `RecordUxService`'s 46 it executed 39, including every line and
branch these commits changed; the 7 it did not execute are still the
left-hand summary checks in `getSummary`. The importer keeps the earlier
floors and binds them to the new blobs. This measurement does not qualify the
release coverage.
[Measured evidence](../../scripts/coverage/evidence/468fffe89e6b459cc43c5d5ae7bfc4a9922c5685a3f17bd35e294adbff03aa8d.json)

SonarCloud then flagged the new `RecordUxService` dependency as field
injection (S6813). `38112a8c3a7` sets it through an `@Autowired` setter, as
`LabService` and `AllergyService` set theirs; runtime behaviour is unchanged.
It was measured at `38112a8c3a7` in the earlier 19-class run: 346 cases, with
no failures, errors or skips. Of the source's 48 changed executable lines the
run executed 41, including the new setter and every line and branch the
chart print commits changed; the 7 it did not execute are still the left-hand
summary checks in `getSummary`. The importer keeps the earlier floor and binds
it to the new blob. This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/cff68fccec597cbe69d681d06f8996421c0214bc9a8d3276e9d1f705117a5f70.json)

release/2026.08 moved to `cc9de630b4` while this pull request was open.
`#7052` (Ontario payment history read from OSCAR 19 data in place, RA files
copied under their stored name) changed 18 Java sources there without
coverage records, so the freshness check failed on the release branch and on
this pull request's merge with it. `9b7ac7fca53` merges release/2026.08 into
this branch, and the 18 sources were measured there in a focused run of the 51
test classes that name one of them or that `#7052` added or changed under
billing: 656 cases, with no failures or errors and 3 skips (the MariaDB-only
`BillingOnInvoiceBalanceMariaDbIntegrationTest`). The importer keeps the
floors recorded before `#7052`, and three sources measured below them:
`BillingOnPayments2Action` (lines 81.58% against 100%, branches 62.22%
against 88.89%; the OSCAR 19 payment amounts on `viewPayment_ext` and the
unlisted-payment row of the payment list did not run), `DocumentUploadServlet`
(lines 91.49% against 92.21%) and `BillingONPaymentDaoImpl` (branches 83.33%
against 87.5%). `BillingOnCorrectionRenderComposer` executed none of its 6
changed lines, the multisite payment block, so its floor is zero without a
review. The release coverage ratchet will report these four until tests reach
those paths. This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/b3041567a4d39fe694f2f0897a81f5369ed6af5843494ae3f0642a889ae8966e.json)

CodeRabbit then found that both selected chart prints read sections the
reader may not read: medications and allergies printed without `_rx` or
`_allergy`, and a preventions print without `_prevention` failed part-way
through the PDF. `b1deaec550e` refuses such a section with 403 before the CDS
legacy-projection check and before any PDF is built. Medications need `_rx`,
labs `_lab`, preventions `_prevention` and allergies `_allergy`, the reads
their chart panels need. One rule, `CaseManagementPrint.unreadablePrintedSection`,
serves the encounter print and the REST record print. The three sources were
measured at `b1deaec550e` in a focused run of 42 test classes: 1317 cases,
with no failures, errors or skips. The run executed every changed line of
`CaseManagementPrint` and `CaseManagementEntry2Action`, including each of the
four refusals in both prints, and 43 of `RecordUxService`'s 50. The 7 it did
not execute are still the left-hand summary checks in `getSummary`. The
importer keeps the earlier floors and binds them to the new blobs. This
measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/40055b45de7683708d48ef6bcc4d94bea1a9bf942c89cd6a507ec7781a04ec04.json)

## PR #7138 pre-release audit fixes coverage

The focused measurement at `c3570a064e` covers the 32 Java sources changed by
PR #7138. That PR fixes the pre-release audit issues #7106 to #7110 and #7112
to #7115:
- encoding in the HRM viewer, the chart's left-navigation titles and the
  legacy lab pages;
- refusing GET writes to the provider fax number and colour;
- routing uploaded labs only to active providers;
- rejecting a whole IHAPOI file when any message fails, or when two of its
  messages share a message id;
- staging each BC billing correction per window, with a digest that sees
  in-place edits to any detail field;
- saving each BC bill review once: a review posted without its token is
  refused, and only one review of a bill saves at a time, against the bill
  revision it was rendered from.

Nine of these sources had no floor, and 23 had floors bound to earlier source
blobs. `release/2026.08` had not moved since the branch point.

One local Temurin JDK 25.0.5.1 Maven run with JaCoCo 0.8.16 ran the 132 test
classes that name those sources: 2,754 cases, with no failures or errors and
52 skips. All the skips are in `LegacyBcTeleplanExportMariaDbIntegrationTest`
and `BcBillingNativeMariaDbIntegrationTest`, which need a MariaDB server this
run did not provide. Against the fixed comparison base, the 32 sources have
891 changed executable lines. The run covered 683 of them (76.66%), with
76.45% of their instructions and 71.36% of their branches.

The first measurement found lines the PR changed that no test executed.
Several were in sources whose retained floors the release-lane union would
then have missed. These included:
- the Disease Registry, resolved-issue, decision-support and measurement
  titles, which had been pinned only by a source-text check;
- `BillingDao.findForUpdate`;
- the IHAPOI unreadable-file, empty-batch and missing-audit rejections.

New tests drive them. Of the 374 executable lines the PR itself changed, the
run executes all but four:
- the two lines of the `NoSuchAlgorithmException` handler for SHA-256 in
  `BillingCorrectionSubmitService.rowState`, which a conforming Java platform
  cannot reach;
- one title line each in `EctDisplayLabAction2` and
  `EctDisplayLabAction22Action`, whose records are seed zero floors.

The importer gave the nine sources their first floors and bound the other 23
to their current blobs. It raised `BillingSaveBilling2Action` to 98.44% lines,
97.73% instructions and 86.96% branches, and `MrpRoutingService` to 100% on
all three. Seven sources keep floors above this run: `BillingmasterDAO` (lines
and instructions), `BillingDaoImpl` (all three), `EctDisplayDxAction` and
`EctDisplayHRM2Action` (lines and instructions), `EctDisplayPrevention2Action`
(all three), `MessageUploader` (instructions and branches) and
`IHAPOIHandler` (lines and instructions). Their shortfalls are all on lines
that other release pull requests wrote; the kept floors still have to be met
by the release-lane union. No waiver was added, and the 60 unreviewed zero
floors are unchanged. This is a focused measurement, not the release-lane
union, and it does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/183ccf1a44c9eaeb7974adae699271000b38df3f1cef30159826221ce045a437.json)

`f59d636b0e` then changed `MessageUploader` and `MrpRoutingService` again
(#7112): an uploaded lab is still routed to a matched provider whose own
record is inactive when their HL7 forwarding rules lead, directly or through
a chain, to an active provider. Both were measured at `d1e3f606f0`, the
merge of release/2026.08 (`87cc584476`, #7142) after that commit, in a
focused run of the 27 test classes that name either source: 362 cases, with
no failures, errors or skips. Against the fixed comparison base the two
sources have 75 changed executable lines, and the run executed all of them
(97.17% of their instructions, 90.74% of their branches). Every line and
branch `f59d636b0e` wrote was executed. The missed instructions and branches
are all in `MessageUploader` lines 267 to 275, which other release pull
requests wrote. `MrpRoutingService` measures 100% on all three metrics.
`MessageUploader` keeps its earlier 100% instruction and branch floors
(96.25% and 88.10% measured). The importer binds both records to the new
blobs. This measurement does not qualify the release coverage.
[Measured evidence](../../scripts/coverage/evidence/f46f0271c1698110905b6fd9b24d4dc4e4302990cf0cf8f1b080b1ae74812e1d.json)

The OAuth 1.0a, measurement write/correction, Rx lookup, and REST hardening
reconciliation (Refs #6177, #6136) was measured at `9522b435df` on OpenJDK 25
in a focused run of 40 unit and integration test classes: 929 tests, with zero
failures, errors, or skips. All 15 changed Java sources meet or exceed their
previous release floors (`MeasurementDao`, `MeasurementDaoImpl`,
`MeasurementManager`, `MeasurementManagerImpl`, `OscarOAuthDataProvider`,
`AccessTokenResource`, `Client`, `OAuth1SignatureVerifierImplementation`,
`OAuthInterceptor`, `RxLookupService`, `GeneralExceptionMapper`, and
`WebServiceLoggingAdvice` measure 100% on lines, instructions, and branches;
`OscarRequestTokenService` rises to 100% / 100% / 90.00%; `MeasurementService`
rises to 100% / 99.80% / 97.76%; `DrugLookUpManager` measures 100% / 100% /
93.18%). The importer binds all 15 per-source floor records to their current
blobs without lowering any floor or adding any zero-floor waiver. This focused
measurement does not qualify full release coverage.
[Measured evidence](../../scripts/coverage/evidence/ba99ca4fe262051c33463dc9b62dfd7939601e103eef43fda027567d6afdbc4d.json)

`e9965454da` retains internal DST overlap-offset extensions on archived
corrections (`originalId`) and restores them during archived-retry detection in
`MeasurementManagerImpl`. It was measured at `e9965454da` on OpenJDK 25 in a
focused run of the 7 measurement unit and integration test classes: 345 tests,
with zero failures, errors, or skips. `MeasurementManagerImpl` measures 100% on
lines, instructions, and branches (295 changed executable lines, zero missed
lines or branches). The importer binds `MeasurementManagerImpl`'s per-source
floor record to its new blob without lowering any floor or adding any
zero-floor waiver. This focused measurement does not qualify full release
coverage.
[Measured evidence](../../scripts/coverage/evidence/56d6140bdc65add6055232fcdd70f4aff887e4e68a850ad14fc4afcbc4b5a03c.json)

At `de230dbdc6`, all 937 tests in the 40 selected classes passed on OpenJDK 25
with no skips. The ten Java sources changed during review have 100% changed-line
coverage. The measurement manager and both DAO implementations also have
100% instruction and branch coverage on changed lines. The import preserved or
raised every existing threshold. This focused run covers the reviewed changes
and leaves full release qualification to the combined suite.
[Measured evidence](../../scripts/coverage/evidence/eb2f158c945eb9a27ecaf1857eafd2ebf41daf12868776f36c50815001dd2116.json)

The combined release pull request #7271 review follow-ups (unmatched lab
review, flowsheet undo, schedule template codes, waiting-list removal, BC bill
reprocessing, digital signatures, the document inbox, the DHIR claim release,
the Ocean eReferral fetch and imported eForm pad signatures) were measured at
`e063ffd3e0` on OpenJDK 25 in a focused run of 60 test classes: 1013 tests,
with no failures or errors. The one skip is the DHIR review browser test,
which aborts by assumption when no browser driver is configured. The importer
binds the 14 changed sources to their new blobs. It raises
`DhirSubmissionService` to 93.94% lines, 92.67% instructions and 80.00%
branches, `DHIRSubmissionManager` to 98.17% instructions,
`DigitalSignatureUtils` to 73.68% branches and `WaitingListAvailabilityService`
to 96.55% instructions and 68.18% branches. Every other floor is kept, including
those above this run (`BillingReProcessBill2Action`, `FlowSheetCustom2Action`,
`DmsInboxManage2Action`, `SubmitImmunization2Action`, `CommonLabResultData`,
`ScheduleTemplateCodeSetting2Action` and `ConsultationWebService` on all three
metrics, `AddEForm2Action` and `DHIRSubmissionManager` on branches,
`DigitalSignatureUtils` on lines and instructions); the release-lane union
must still meet them. No waiver was added, and the 54 unreviewed zero floors
are unchanged. This focused measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/fe65f4f4993afd56721ad195e049088f82803eb3dd4dce03a3305c19873afd2c.json)

The PR #7271 SonarCloud blocker and reliability fixes (`EmailSend2Action`,
`HL7A04Data`, `MeasurementManagerImpl`, the five demographic view gate actions,
`DHIRSubmissionManager`, `InboxService` and `PreventionManagerImpl`) were
measured at `0fc09124d6` on OpenJDK 25.0.5.1 in a focused run of 26 test
classes: 784 recorded Surefire test cases (785 total with JUnit nested
summary), with zero failures, errors or skips. The importer binds all 11
changed sources to their new blobs without lowering any floor or adding any
waiver. It raises `EmailSend2Action` to 98.48% lines and 98.13% instructions,
and `DHIRSubmissionManager` to 98.26% instructions; `MeasurementManagerImpl`
and all five demographic gate actions measure 100% on lines, instructions and
branches. `HL7A04Data`, `InboxService`, `PreventionManagerImpl` and
`DHIRSubmissionManager` (branches) retain their higher existing floors for the
release-lane union. This focused measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/493888a14c9a0005ae3dc5bd3c1a02a391e076b9e1811c351b7570369bf06ac7.json)

The 2026.08 promotion through #7276 combines changes from both branches in
17 Java sources. At `eae055e8c11`, a focused Java 25 run of 64 test classes
passed 3,701 tests without failures, errors or skips. The JaCoCo 0.8.16 report
binds the merged source versions to the existing comparison base. Each metric
retains at least the higher floor from the two branches. No waivers were added.
The full release coverage check still requires the complete test suite.
[Measured evidence](../../scripts/coverage/evidence/aa57ad849e0322a991bfc97194d89d021985b54d53e58dd17cbc9059538afde9.json)

### Promotion review for [#7301](https://github.com/carlos-emr/carlos/pull/7301)

At `23f7adf56c6`, 1,410 focused tests across 56 classes passed
on Java 25 without failures, errors or skips. The [JaCoCo 0.8.16 evidence](../../scripts/coverage/evidence/4d92517507e98b1fb56929277166e0a30bb59976b617e6eae20d010f184e2224.json)
covers the 21 Java sources changed during review. Higher existing thresholds
remain in effect for the full release suite. This run verifies source freshness
and adds no waivers.

The HRM follow-up at `37f12f630e9` passed 86 tests across 11 classes
with no failures, errors or skips. The [updated evidence](../../scripts/coverage/evidence/7d37c72f9a2f7ba5b9fe269f192f361485037507ea1ddda3c2b768f65e314239.json)
covers three Java files and retains all higher thresholds. The H2 cases use
a parsed report with and without an optional health card in both inbox date modes.

## PR #7415 2026.08.0 blocker fixes coverage

The focused measurement at `b72f89830a` covers the 37 Java sources changed by
PR #7415. That PR fixes the 2026.08.0 blockers tracked in #7411:
- schedule template codes found by their exact letter case (#6920);
- Messenger messages with no stored type, deactivated recipients, and a
  message, system message or dashboard report that reaches only some of its
  providers (#6934);
- stored signatures placed in pixels in server-made eForm PDFs (#6927);
- BC claim deletion, unbilling, private payments and Save Bill, decided on the
  stored claim and payment state under the rows' locks, and the BC billing
  report pages (#6880);
- all twelve service-code rows of the Ontario bill entry page (#7168), and
  hospital billing service dates after Back to Edit (#7299);
- Master Record saves, PHS/STAR patient updates and patient labels that lost
  or printed the wrong values (#6919);
- logins with an empty password, or to an account without one (#7055);
- quoted placeholders, list values, brace text and WITH clauses in clinical
  reports, Report by Template and Query by Example (#6942).

Thirteen of these sources had no floor, `BillingHistoryDao` had only its seed
floor, and 23 had floors bound to earlier source blobs. `main` had not moved
since the branch point.

One local Temurin JDK 25.0.5.1 Maven run with JaCoCo 0.8.16 ran the 179 test
classes that name those sources: 3,693 cases, with no failures or errors and
91 skips. All the skips are in `BcBillingNativeMariaDbIntegrationTest` (48),
`TeleplanExportMariaDbIntegrationTest` (34),
`BillingOnSiteVisibilityIntegrationTest` (8) and
`ReportConnectionLeaseIntegrationTest` (1), which need a MariaDB server this
run did not provide. Against the fixed comparison base, the 37 sources have
1,977 changed executable lines. The run covered 1,736 of them (87.81%), with
87.86% of their instructions and 85.03% of their branches. Of the 716
executable lines the PR itself changed, it executed all but one,
`BulkPatientDashboard2Action` line 367, and 463 of their 478 branch outcomes.

`c3f1479bc` adds tests for that line and for two of the branch outcomes, in
`BulkPatientDashboard2Action` and `MsgCreateMessage2Action`. Both sources were
measured again at `1a3bbe6d2`, in a focused run of the four test classes that
name either one: 136 cases, with no failures, errors or skips. With that run,
every line the PR changed is executed, and 465 of the 478 branch outcomes. The
other 13 are fail-closed guards that no input can reach:
- `QueryByExampleSqlValidator`, eight: a table or WITH item without a name
  (lines 436, 476, 499 and 508), a WITH clause with no items (466), a quoted
  name without its closing quote (510), and the null checks on
  `GroupByElement.getGroupingSets` and `Join.getUsingColumns` (597 and 606),
  which JSqlParser 5.3 always initializes;
- `ClinicalReportSqlTemplate` lines 196 and 199, three: a lone quote, or a
  backslash as the last character, inside a literal that `closingQuote` has
  already matched, which can hold neither;
- `BillingHistoryDao` line 183: a null payment type, which its
  `NOT NULL DEFAULT 0` column cannot hold;
- `ScheduleTemplateCodeDaoImpl` line 111: a stored code that is NULL, which
  its `code = ?` query cannot return.

The importer gave 14 sources their first per-source floors and bound the other
23 to their current blobs. It raised `PhsStarHandler` to 81.58% lines and
73.73% instructions, `SQLNumerator` to 100% on all three, `EmailComposeManager`
to 92.75% lines, 94.75% instructions and 81.58% branches,
`ThirdApptTimeReporter` to 89.00%, 90.51% and 71.43%, and
`BulkPatientDashboard2Action` to 97.78%, 99.16% and 95.83%, with smaller rises
for `MsgCreateMessage2Action` and `BillingSaveBilling2Action`. No floor was
lowered. Eight sources keep floors above these runs: `BillingmasterDAO`,
`BillingDaoImpl`, `LegacyJdbcQuery`, `EFormRenderPdfHtmlComposer` and
`QueryByExampleSqlValidator` (all three metrics), `LoginCheckLoginBean`
(instructions and branches), and `DemographicUpdate2Action` and
`PhsStarHandler` (branches). Apart from the validator's eight guards, their
shortfalls are all on lines that other pull requests wrote. The validator's
100% floors were already above `main`'s own last measurement of it (93.91%
lines and 75.58% branches). The kept floors still have to be met by the
release-lane union. No waiver was added, and no new floor is zero. This
focused measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/e44ca9a517a9dcc6f3d3fdb5428e27ac3004a6e5e3c93695a7b4211167e7e88e.json)
and [the second run](../../scripts/coverage/evidence/165e3d3a5426f274526b7d212b46b89b0b398174bad5c96717a19d955b872b94.json)

`c4790af48` corrects the refusal messages of `MessengerGroupManager` and
`MessengerDemographicManagerImpl`, which named a security object other than the
one they check. Both faults were older than this PR. A focused run at
`83ff0b480` of the 17 test classes that name either manager passed 546 tests,
with no failures, errors or skips. It executed every changed line and branch of
both managers, which keep their 100% floors, now bound to the corrected
sources.
[Measured evidence](../../scripts/coverage/evidence/20a5d489364afa1ece85548c5681c746907fa0e0313d0569500684ec8e18de40.json)

`11b79fb5d` splits two combined privilege checks so that each refusal names
the object that was missing: `BpmhFormRetrieve2Action`'s re-check before a
draft, history or print, and `CaseManagementEntry2Action`'s issue write gate.
Both faults were older than this PR. `bdbbb6cc8` adds a comment and a Semgrep
suppression to `BulkPatientDashboard2Action`, which moves its lines. A focused
run at `bdbbb6cc8` of the 29 test classes that name any of the three passed
1,521 tests, with no failures, errors or skips.

The split changed which of `BpmhFormRetrieve2Action`'s lines differ from the
comparison base, and that run measured it just under its floor: 0.02 points
on lines and 0.03 on instructions. `6afecb0ff` adds tests for two refusals the
action already made, which no test reached. A run at that commit of the two
test classes that name the action passed 392 tests. It measured 94.97% of
lines, 94.52% of instructions and 86.46% of branches, all above the old floor,
and those values are the new floor.

These commits leave no changed line or branch unexecuted.
`CaseManagementEntry2Action` keeps its 100% seed floors. This run reached
91.60% of its lines, 91.00% of its instructions and 80.75% of its branches,
and every line it missed was written by another pull request.
`BulkPatientDashboard2Action` keeps 97.78%, 99.16% and 95.83%, now bound to the
moved source. No floor was lowered and no waiver was added.
[Measured evidence](../../scripts/coverage/evidence/a37333bfe8e53ba69ec3a66936a331bd59b6631393579b2f8c6e336a6610b8f4.json)
and [the second run](../../scripts/coverage/evidence/c9fd7140c73c26575957dad20baef63bc9e1e46d0610020c6bf079d11bea4be8.json)

`719a21453` makes an eForm filed through the REST instance API refuse a
message that cannot reach every recipient at the send, through the new
`MessagingManager.sendSystemMessageToEveryRecipient`. That changes
`EFormUtil`, `MessagingManager` and `MessagingManagerImpl`. A focused run at
that commit of the 75 test classes that name any of the three passed 1,483
tests, with no failures or errors. Two were skipped:
`DevelopmentAdminSeedRegressionTest`'s cases for the deb demo data. The run
leaves no line or branch this PR changed unexecuted. It measured `EFormUtil`
at 91.82% of lines, 93.14% of instructions and 89.29% of branches, above its
old floor, and those values are the new floor. `MessagingManagerImpl` keeps
100% on all three metrics, and the interface `MessagingManager` has no
executable line. No floor was lowered and no waiver was added.
[Measured evidence](../../scripts/coverage/evidence/d10cf7710094816c089bded1c8b2c8868d79f138e6ad0677c6ef39d8fede7984.json)

`54135eab0` fixes a fault older than this PR: with no Messenger location
marked current, `MsgMessageData` and `MessagingManagerImpl` failed every
message send with an `IndexOutOfBoundsException` instead of sending from
location 0, as `MessengerGroupManager` already did. `bc0737934` adds a
database test, which found that fault: a REST eForm revision whose message
loses a recipient to deactivation just before the send rolls back with no
message sent. `05efcf322` covers the case where the location lookup answers
null. A focused run at `05efcf322` of the 24 test classes that name
`MessagingManager`, `MessagingManagerImpl` or `MsgMessageData` passed 644
tests, with no failures, errors or skips. It leaves no line or branch this PR
changed unexecuted. Both sources keep 100% on all three metrics, now bound to
the changed sources. No floor was lowered and no waiver was added.
[Measured evidence](../../scripts/coverage/evidence/218921b4f8ac4e1250510950f34e704d5ce0f0ea6126dcfeefe130ac2b3ee3f0.json)

`811959cb1` adds `@Override` to `MessagingManagerImpl`'s two public send
methods, which moves its lines. The same 24 test classes, run at that commit,
passed 644 tests, with no failures, errors or skips, and leave no line or
branch this PR changed unexecuted. `MessagingManagerImpl` keeps 100% on all
three metrics, now bound to the moved source. No floor was lowered and no
waiver was added.
[Measured evidence](../../scripts/coverage/evidence/ac595a48c833b88e43b27bee584a2e29d3c392181747c5d65fe95e7d727324c2.json)

`1de0c9cf4` fixes Ontario hospital billing faults older than this PR. For a
bill of several service dates, the review showed one charge, priced at the
first date's fees, while each date's claim was saved at its own fees (#7283).
A service code with no fee on one of the dates was left off that date's claim
without a word, so a bill of that code alone saved a claim with no items
(#7300). A code typed below a blank row was left off the bill, and a claim
header the save could not write was reported saved. The fix changes
`BillingShortcutPg2Service`, `BillingValidationException` and
`BillingShortcutPg2ViewModel`. A focused run at `a99a5419b` passed 1,235 tests,
with no failures, errors or skips. It ran 67 test classes: the 65 that name any
of the three, `BillingErrorPageNavigationUnitTest` for the error page their
refusals show, and the BC `BillingCorrectionSubmit2ActionUnitTest`, which
shares its class name with an Ontario one. The run leaves no line or branch
this PR changed unexecuted. `BillingShortcutPg2Service` and
`BillingValidationException` keep 100% on all three metrics, now bound to the
changed sources. `BillingShortcutPg2ViewModel` gets its first per-source floor:
100% on all three metrics, over its three changed executable lines. No floor
was lowered and no waiver was added.
[Measured evidence](../../scripts/coverage/evidence/1374b2a032bee55cc8f19388d790dcb10716dafabcc2d05c13e81dcb535bf994.json)

`bcf0b4175` fixes more Ontario hospital billing faults older than this PR.
Codes ticked in page 1's grid were billed at the fee page 1 posted, today's,
on every service date, and a code whose fee had ended was still billed. A
code with two fee rows on one effective date was billed once per row, and a
service date listed twice was billed twice. A code stored with a blank fee,
or with a fee or percentage that is not a number, and a unit count that is not
a number on a bill that is not a Ministry claim, failed the review with an
error page. The fix changes `BillingShortcutPg2Service` and the public message
of `BillingValidationException`. The same 67 test classes, run at `a59ec3a7d`,
passed 1,277 tests, with no failures, errors or skips. The run leaves no line
or branch this PR changed in the three sources unexecuted. The three floors
stay at 100% on all three metrics, now bound to these sources;
`BillingShortcutPg2Service` has 195 changed executable lines. No floor was
lowered and no waiver was added.
[Measured evidence](../../scripts/coverage/evidence/9c8aed0bcc5bf1c787130166210f48369455fa43a85890b34e18493736b68805.json)

The PR #7327 SIG parser review fixes (the thirteen `prescript.sig` sources,
`RxUtil` and `RxInstructionPolicy`) were measured at `97b9f14814`, with
`release/2026.08` merged in, on OpenJDK 25.0.5.1 in an Ubuntu 26.04 container:
a focused run of every prescript `*UnitTest` class and six other classes that
reach `RxUtil`, 108 Surefire reports recording 5,802 test cases (5,807 in
Maven's console summary) with zero failures, errors or skips. The importer
writes the first floors for the thirteen new `prescript.sig` sources and for
`RxInstructionPolicy` at their measured values (lines from 96.00% for `SigToken`
to 100% for `ExactAmount`, `ParsedSig` and `SigClause`; branches from 50.00%
for the `ParsedSig` record to 100% for `ExactAmount`), and binds `RxUtil` to
its new blob. `RxUtil` measures 96.91% lines, 96.41% instructions and 88.97%
branches in this run and retains its higher existing floor of 100% on all
three metrics, which the release-lane union must still meet. No floor is
lowered, no waiver is added, and the 54 unreviewed zero floors are unchanged.
This focused measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/8f08f5af7df15afc1cd6a6e33b7e2d4d69d73115fed66bcb774352ca13a29b7f.json)

The eye-drop allocation follow-up on PR #7327 changed `EyeSiteResolver` again.
It was re-measured at `a6dd0642d8` in the same focused lane and container: 108
Surefire reports recording 5,815 test cases (5,820 in Maven's console summary)
with zero failures, errors or skips. The importer binds the new blob and raises
its floor to 99.16% lines, 99.17% instructions and 92.42% branches. No floor is
lowered and no waiver is added. This focused measurement does not qualify
release coverage.
[Measured evidence](../../scripts/coverage/evidence/d2e42b490ccb6a28ea3da44fe2dd280fd6a7740dffe778b07302429af9e48330.json)

The SonarCloud `java:S5866` follow-up on PR #7327 changed two pattern flags in
`ScheduleParser`. It was re-measured at `d264fee439` in the same focused lane
and container: 108 Surefire reports recording 5,816 test cases (5,821 in
Maven's console summary) with zero failures, errors or skips. The importer
binds the new blob; its floor is unchanged at 99.36% lines, 99.28% instructions
and 94.18% branches. No floor is lowered and no waiver is added. This focused
measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/fd9114d33d1138608d77b44c877a3bb780b8cb7743bacfab3cf0fbbd01664dbe.json)

The second review of PR #7327 changed `SigClauseSplitter`, `ScheduleParser` and
`SigParser`. They were re-measured at `e2f3f706e0` in the same focused lane and
container: 108 Surefire reports recording 5,915 test cases (5,920 in Maven's
console summary) with zero failures, errors or skips. The importer binds the
three new blobs. It raises `SigClauseSplitter` to 99.42% lines, 99.73%
instructions and 93.61% branches, and `SigParser` to 97.97% instructions and
91.07% branches with lines unchanged at 99.14%; `ScheduleParser` is unchanged
at 99.36% lines, 99.28% instructions and 94.18% branches. No floor is lowered
and no waiver is added. This focused measurement does not qualify release
coverage.
[Measured evidence](../../scripts/coverage/evidence/d875ae841e8a19129db98fe9668ee0933c5a9d73056c95d46fbfae039c82dc6e.json)

The OSCAR 19 unit-dose alignment on PR #7327 removed units and IU from the
counted measures in `SigVocabulary`. It was re-measured at `82e43d4eab` in the
same focused lane, on OpenJDK 25.0.5.1 in an Ubuntu 24.04 container: 108
Surefire reports recording 5,831 test cases (5,836 in Maven's console summary)
with zero failures, errors or skips. The importer binds the new blob; its floor
is unchanged at 96.93% lines, 98.53% instructions and 87.20% branches. No floor
is lowered and no waiver is added. This focused measurement does not qualify
release coverage.
[Measured evidence](../../scripts/coverage/evidence/cddef373a4b46dca8c4b32d02819b494133e64ee019118a217227a4a40a3181d.json)

The OSCAR 19 alignment of unit doses written with no method on PR #7327
changed `DoseParser`, `SigParser`, `SigVocabulary` and a Javadoc comment in
`ParsedSig`. They were re-measured at `7a117d7ecb` in the same focused lane and
container: 108 Surefire reports recording 5,972 test cases (5,977 in Maven's
console summary) with zero failures, errors or skips. The importer binds the
four new blobs. It raises `DoseParser` to 96.76% lines, 96.45% instructions and
88.11% branches, `SigParser` to 99.26% lines, 98.26% instructions and 92.37%
branches, and `SigVocabulary` to 96.96% lines, 98.53% instructions and 87.60%
branches; `ParsedSig` is unchanged at 100% lines, 87.06% instructions and
50.00% branches. No floor is lowered and no waiver is added. This focused
measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/97c6356e2694a9143cf2c17a6bec218dd83afc9f5f28bbe664f36ff1a1bd4f5a.json)

The SIG parser pipeline restructuring of PR #7327 changed or added every
`prescript.sig` source except `ExactAmount`, and changed `RxUtil`. They were re-measured at
`f18bfe0b8f` in the same focused lane, on OpenJDK 25.0.5.1 in an Ubuntu 24.04
container: 123 Surefire reports recording 6,313 test cases (6,318 in Maven's
console summary) with zero failures, errors or skips. The importer binds 23
sources to their new blobs: it writes first floors for the eleven new classes
at their measured values (lines from 98.89% for `RouteResolver` to 100%,
branches from 76.92% for `RouteResolver` to 100%), binds the new
`package-info.java` as a documented nonexecutable exclusion, and records the
deleted `SigClause` as removed. It raises at least one metric of
`DispenseCalculator`, `DoseParser`, `EyeSiteResolver`, `ParsedSig`,
`ProductContext`, `ScheduleParser`, `SigClauseSplitter`, `SigLexer` and
`SigParser`. Six sources
measure below a metric of their existing floor in this run and retain the
higher floor, which the release-lane union must still meet: `DispenseCalculator`
(98.86% lines, 99.50% instructions), `SigClauseSplitter` (90.91% branches),
`SigLexer` (96.79% lines, 97.51% instructions), `SigToken` (92.50% lines, 84.78%
instructions, 70.69% branches), `SigVocabulary` (96.76% lines, 86.71% branches)
and `RxUtil` (96.79% lines, 96.39% instructions, 89.30% branches). No floor is
lowered, no waiver is added, and the 54 unreviewed zero floors are unchanged.
This focused measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/d452763364da92cee57912ff87d01fac6289e14fc93f9f5461159c6fbff968fb.json)

Merging `release/2026.08` into PR #7327 moved the licence headers of `RxUtil`
and `RxInstructionPolicy`, and a separate commit then moved every
`prescript.sig` source to the AGPL-3.0-or-later header, after the review
follow-up had changed `SigClauseSplitter`, `SigLexer`, `SigParser` and
`package-info.java`. The 23 executable `prescript.sig` sources, `RxUtil` and
`RxInstructionPolicy` were re-measured at `51f10de08a` in the same focused lane, on OpenJDK 25 in an Ubuntu 24.04 container: 123 Surefire
reports recording 6,331 test cases (6,336 in Maven's console summary) with
zero failures, errors or skips. The importer binds those 25 floor sources and
the `package-info.java` exclusion to their new blobs. It raises at least one
metric of six sources: `DispenseCalculator` to 100% lines, 100% instructions
and 89.86% branches, `RouteResolver` to 79.72% branches, `SigClauseSplitter`
to 100% lines and 100% instructions, `SigLexer` to 100% lines, 99.68%
instructions and 87.88% branches, `SigToken` to 100% lines, and
`SigVocabulary` to 100% lines, 99.69% instructions and 92.31% branches.
`RxInstructionPolicy` keeps its floor of 100% on all three metrics under the
checker's changed-line measure: it has no changed executable line against the
comparison base (0 executable lines). Measured over the whole file, as the
release records it, it is 98.46% lines, 99.27% instructions and 92.86%
branches. Three sources measure
below a metric of their existing floor in this run and retain the higher
floor, which the release-lane union must still meet: `SigClauseSplitter`
(91.44% branches), `SigToken` (99.07% instructions, 81.03% branches) and
`RxUtil` (96.79% lines, 96.39% instructions, 89.30% branches). No floor is
lowered, no waiver is added, and the 469 unreviewed zero floors are unchanged.
This focused measurement does not qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/5e4ccb6ec06ebe92a67214d13c7e5a1189d39ad15b5e3a2ead016a90b0e28a1b.json)

A later fix in PR #7327 changed `ScheduleParser` (a dose written in a
later sentence is no longer read as the first sentence's dose), removed unused
code from `SigParser`, and corrected `package-info.java`. The 23 executable
`prescript.sig` sources, `RxUtil` and `RxInstructionPolicy` were re-measured at
`27bae9517d` in the same focused lane, on OpenJDK 25 in an Ubuntu 24.04
container: 123 Surefire reports recording 6,346 test cases (6,351 in Maven's
console summary) with zero failures, errors or skips. The importer binds the
two changed sources and the `package-info.java` exclusion to their new blobs:
`ScheduleParser` measures 99.42% lines, 99.65% instructions and 96.42%
branches, and `SigParser` 100% lines, 99.19% instructions and 95.92%
branches, each at or above its existing floor. No other source changed, so no
other record is rebound. No floor is lowered, no waiver is added, and the 469
unreviewed zero floors are unchanged. This focused measurement does not
qualify release coverage.
[Measured evidence](../../scripts/coverage/evidence/8602d20c1f4dacf90e5740f78251db1e0dadfaa0fbe505cbf8cc79498e90c20d.json)
