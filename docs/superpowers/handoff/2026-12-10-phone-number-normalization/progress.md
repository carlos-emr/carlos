# SDD ledger — plan: /home/user/carlos/docs/superpowers/plans/2026-12-10-phone-number-normalization.md

Spec: /home/user/carlos/docs/superpowers/specs/2026-12-10-phone-number-normalization-design.md (approved 2026-12-10).
Execution: subagent-driven, chosen by owner 2026-12-10.

## Environment
- Part A repo: /home/user/carlos-ctl, branch claude/admiring-planck-pxf5wj (== origin/main 4b8cb5f at start). Push target: same branch.
- Part B repo: carlos, branch must be cut from origin/release/2026.08 (998bbf0d5 at start). Session may push only to claude/admiring-planck-pxf5wj, which in carlos holds the spec/plan on a main base -> see Ruling R1.
- Throwaway MariaDB 10.11.14: socket /tmp/claude-0/s/554167326118/scratchpad/mariadb/run/mysqld.sock (root, no password). Export CARLOS_TEST_MARIADB_SOCKET to it for live tests. Server runs as a background task started by the controller.
- Toolchain present: java, mvn (/opt/maven/bin/mvn), node 22, python3, ruff. groff absent.

## Pre-flight scan
| Rows | Produces vs consumes / self-consistency | Finding |
|---|---|---|
| A1 self | test argv slicing: argv=[java,-cp,cp,class,mode,--route,route,opts...] | `test_launch_adds_each_option_once` slices argv[6:], which starts at the route value; options start at index 7. Ruling R2 |
| A1 -> A2..A5 | phones.feature/run_conversion/valid_area_code/not_stored_lines/deployed_prefix; dbops.java_env, run_flyway(extra_env); Host.phone_conversion | consistent |
| A2 self | refuses "migration pending" via run_flyway("validate") returning nonzero | Flyway validate may pass with pending migrations depending on runner config. Ruling R3 |
| A2 <-> A3 | both edit cli.py (_VERBS/_USAGE vs _NO_ARGUMENT_VERBS) | disjoint regions, consistent |
| A3 self | db-baseline: dry-run counts AND real-run closing line use sevenDigit | both runs call run_conversion("dry-run"); consistent with step 3 |
| A3 <-> A6 | groff check in A6 | groff not installed. Ruling R4 |
| A4 -> A5 | ledger state["phases"]["phones"] {run_id, appended, report} consumed by _row_parity/P7 | consistent |
| A5 self | Step 2 says stop and report to owner if property cannot be expressed | Ruling R5 |
| A* -> B27 | CLI contract (modes, options, env, JSON, exit codes) | contract section is the single source; consistent |
| B0 self | writes "Verified before building" into the plan file | plan lives on the main-based branch, not the release branch. Ruling R6 |
| B6 -> B7/B9/B10/B19 | pending files shrink-only; sections widths/mapping/pending lines | B7 empties widths, B9+B10 empty mapping, B19 asserts no pending; consistent |
| B8 -> B9/B10/B12/B21 | PhoneColumn.assign NULL/'' rule (corrected) ; unchanged values left out of toStore | consistent after correction commit |
| B11 -> B12/B21/B25 | PhoneOriginalRow/Writer shared by DAO and conversion | consistent |
| B13 <-> B14/B15 | B14 removes formatters; B15 adds send-time items to the same policy test | consistent |
| B20 <-> B21 | PhonePreferenceService used by intake | consistent |
| B23/B24 | CDS crosswalk re-review per commit | consistent |
| B25 -> B26 -> B27 -> B28 | conversion run(), CLI main, migration | consistent |
| B28 | writes database/ files | owner granted permission 2026-12-10 |

## Rulings
- R1: carlos work happens in a git worktree at /home/user/carlos-release on a local branch `phone-normalization-release` cut from origin/release/2026.08. Pushing it needs a branch name other than claude/admiring-planck-pxf5wj (which carries main-based history; force-push forbidden). Asking the owner before the first carlos push; work proceeds locally meanwhile — why: session rule forbids pushing other branches without permission — cost if wrong: none, local commits are kept.
- R2: A1 test slices argv[7:] — the plan's index 6 is an off-by-one against its own argv layout — cost: none.
- R3: A2 detects pending migrations the way carlos-ctl already does elsewhere (implementer finds the existing helper, e.g. demo-data's "every migration has run" check or `run_flyway("info")`), not by assuming validate fails — why: Flyway validate behaviour depends on ignoreMigrationPatterns — cost: a different refusal path, same message.
- R4: groff is not installed; A6 checks the man page with `python3 -m unittest tests.test_doc_contracts` and, if available via apt, groff; otherwise noted in the report — cost: a man-page formatting slip could pass.
- R5: A5 does not stop for the owner. If merge parity truly cannot take an expectation for `property`, the implementer applies the spec's stated fallback (excuse `property` by name in the merge check only, still archived) and records it — why: spec names the fallback explicitly — cost: five provider settings unverified by the import.
- R6: B0's "Verified before building" section is written to the plan file on the claude/admiring-planck-pxf5wj checkout (/home/user/carlos), not the release worktree — cost: none.

## Tasks
- Task A1: dispatched (BASE 4b8cb5f, carlos-ctl, sonnet implementer)
- Setup: carlos worktree created at /home/user/carlos-release, local branch phone-normalization-release at 998bbf0d5 (origin/release/2026.08), per R1.
- Task A1: implementer DONE_WITH_CONCERNS (4303175). Carry to A2: CONVERT_VERB constant hides the `carlos-ctl phone-convert` literal from test_verb_references; inline it once the verb is in cli._VERBS.
- Task A1: reviewer dispatched (sonnet, package review-4b8cb5f..4303175.diff)
- Task A1: ⚠️ check run by controller: tests.test_reporting, test_host, test_phones pass.
- Task A1: complete (commits 4b8cb5f..4303175, review clean; pushed to carlos-ctl claude/admiring-planck-pxf5wj)
- Ruling: A2 folds in A1 reviewer minors #1 (inline `carlos-ctl phone-convert` once the verb is registered), #2 (malformed byField entry -> die, not KeyError), #3 (OSError other than missing dir -> warn, not silent), #5 (tests for missing WEB-INF/lib, blank deployed_prefix, version!=1) — owner's no-silent-failure bar and A2 touches phones.py anyway — cost if wrong: a slightly larger A2 diff. #4 (no timeout) accepted as intended: conversion may run long.
- R3 resolved: carlos-ctl's existing guard (dbops.py:997-1006, demo-data Guard B) uses run_flyway("validate") != 0 and documents that validate fails on pending migrations against the deployed WAR's set; A2 follows that same pattern — cost if wrong: shared with demo-data.
- Task A2: dispatched (BASE 4303175, carlos-ctl, sonnet implementer)
- Setup: MariaDB 11.8.10 (archive.mariadb.org bintar, sha256 15ca4027… verified) running for B0 at 127.0.0.1:3311, socket /tmp/claude-0/s/554167326118/scratchpad/mariadb118/run/mysqld.sock, root no password; MariaDB 10.11.14 stays at the earlier socket for carlos-ctl tests.
- Task A2: implementer DONE (9b5f0f7); note: RED shown by stashing source after drafting (not strict TDD order)
- Task A2: reviewer dispatched (sonnet, review-4303175..9b5f0f7.diff)
- Task A2: complete (commits 4303175..9b5f0f7, review clean; pushed)
- Ruling: A3 folds in A2 reviewer minors — one shared summary printer used by phone-convert and db-baseline that also prints `skipped` (table.field + reason), `emptied`, `addedRows`, `zerosOrX`, and warns when a `convert` reports notStored > 0; `feature()` warns (no contents) on ManifestError instead of silent None; _USAGE notes --dry-run needs no stop; the back-up warning test pins call order (warn before launch) — why: owner's no-silent-failure bar; a skipped column must never go unreported — cost if wrong: slightly larger A3 diff.
- Task A3: dispatched (BASE 9b5f0f7, carlos-ctl, sonnet implementer)
- Task A3: implementer DONE (a763b7c); reviewer dispatched (sonnet)
- Task A3: review Needs fixes — spec ❌ (no-marker db-baseline test not byte-identical), Important 1 (existing baseline tests call real phones.feature/run_conversion; break once the marker reaches CARLOS_SRC), Important 2 (failed demo-data conversion strands demo before document seeding; re-run hits early path).
- Task A3: minor (deferred): db-baseline dies if the dry-run Java launch fails before stamping, while db-migrate warns and continues (brief mandates the call).
- Task A3: minor (deferred): feature() warns when the manifest dir exists but the o19map-schema file is missing (load raises ManifestError for a missing file).
- Task A3: minor (deferred): print_summary can die on a malformed `skipped` entry after a committed convert (rc 1 though data changed).
- Task A3: minor (deferred): db-migrate check-failure warning points at `phone-convert --dry-run`, which shows would-change counts, not notStored.
- Task A3: minor (deferred): other run_flyway("migrate") callers set no CARLOS_PHONE_PREFIX — controller check: postinst calls `carlos-ctl db-migrate` (covered); provision.py:644 runs only on an empty schema; o19host.import_schema_upgrade runs before any copy and A4's import step converts copied data with the bundle's prefix. Final review to confirm.
- Task A3: fix round 1/5 dispatched (resume implementer; FIX_BASE a763b7c)
- Controller check: with CARLOS_SRC=/home/user/carlos-release, carlos-ctl at its pre-change base 4b8cb5f already fails test_manifest_loader and test_sql_escape_contract (carlos-ctl main tracks develop's manifests, not release/2026.08) — pre-existing, not caused by Part A. Final review: note in PR.
- Task A3: fix round 1/5 (3 addressed, 0 open; commits a763b7c..59aaf70)
- Task A3: complete (commits 9b5f0f7..59aaf70, review clean after 1 fix round; pushed)
- Task A4: dispatched (BASE 59aaf70, carlos-ctl, sonnet implementer)
- Task A4: implementer DONE_WITH_CONCERNS (a973f7e). Concerns routed: (1) P7 verify not yet told about phones.appended / converted copy-class values → that is Task A5's job; carry to A5 dispatch. (2) appended_row_count_sql gained optional keys= (default unchanged) → reviewer judges. (5) --local-area-code docs → Task A6.
- Ruling: import-o19 --dev-target with the marker present skips the conversion with a warning and a report line, no ledger entry — why: the Java CLI connects with the deployed database's credentials, so it cannot convert a dev target; spec is silent; a dev target is not a clinic install — cost if wrong: a dev-target import keeps legacy numbers (visible in the warning and report). Reviewer still judges the wording.
- Task A4: reviewer dispatched (sonnet)
- Task A4: review Needs fixes — Important 1 (run_id via MAX(id) drifts to an empty repeat run after a resume), Important 2 (--dev-target remedy points at phone-convert, which cannot reach a dev target; --local-area-code silently ignored with --dev-target).
- Ruling (plan defect): the import run id is `SELECT MIN(id) … kind='run' AND route='import'` — why: plan lines 2133/2231 say every convert run writes its own run row (a repeat adds an empty one), and the import route deletes stale archive rows only when no import run is on record, i.e. one import per database — cost if wrong: A5 verification looks up the wrong run. Plan, contract.md and A4 brief updated; plan commit pushed on carlos claude/admiring-planck-pxf5wj.
- Ruling: A4 Minor 3 (area code not kept across --resume → a resumed import silently converts without the operator's area code) upgraded into the fix round — why: owner's no-silent-omission bar; it loses operator input — cost if wrong: a small ledger addition.
- Task A4: minor (deferred): post-convert notStored>0 only warns; contract says 0 after convert.
- Task A4: minor (deferred): _phone_inputs duplicates run_p2's properties parse; phones.ADDED_ROW_KEYS duplicates the manifest's added_row_keys (fails loudly if they diverge).
- Task A4: fix round 1/5 dispatched (resume implementer; FIX_BASE a973f7e)
- Task A4: fix round 1/5 (3 addressed, 0 open; commits a973f7e..7756957)
- Task A4: minor (deferred): a resume that adds --local-area-code after the phones phase already converted without one is accepted and recorded, but has no effect.
- Task A4: minor (deferred): the dev-target refusal says "--dev-target" when only --mariadb-arg triggered it.
- Task A4: complete (commits 59aaf70..7756957, review clean after 1 fix round; pushed)
- Task A5: dispatched (BASE 7756957, carlos-ctl, opus implementer — design-heavy live-SQL verification; R5 carried)
- Setup: the MariaDB 11.8.10 server (3311) hit its background time limit and stopped; restart it (timeout 7200000) right before dispatching B0. Data dir kept at scratchpad/mariadb118/data.
- Task A5: implementer DONE_WITH_CONCERNS (15159f8). R5 fallback NOT needed: property is checked via merge_content_parity(post_copy=). APPENDED_ROW_KEYS["demographicExt"]=["id"] is the single source; A4's keys= and phones.ADDED_ROW_KEYS removed.
- Carry to B27: confirm against the real converter that archive kinds `left` and `noted` leave the stored value unchanged (A5 verification assumes so; the contract leaves their value_after undefined).
- Task A5: reviewer dispatched (opus — complex live-SQL diff)
- Task A5: ⚠️ (break-glass admin provider row never carries contact values) → carry to B27's live run; failure mode is a loud P7 false positive, not silent.
- Task A5: minor (deferred): added phoneComment rows are paired with note-added archive rows by row_key only; their value is not compared with value_after (cheap BINARY <=> fix). phone_preference rows bounded only by key and count.
- Task A5: minor (deferred): a marker problem (unknown kv table) is reported with a lead-in blaming the import state (o19import.py:2671).
- Task A5: minor (deferred): duplicate test_p4_parity_is_not_told_about_phones in two classes (tests/test_phones_mariadb.py:378, :446).
- Task A5: minor (deferred): a field named twice in the marker is deduplicated silently (phones.py:272).
- Task A5: complete (commits 7756957..15159f8, review clean; pushed)
- R4 moot: groff-base installed via apt; A6 runs groff as the brief says. Task A6: dispatched (BASE 15159f8, carlos-ctl, sonnet implementer)
- Task A6: implementer DONE (67413e4); reviewer dispatched (sonnet)
- Task A6: minor (deferred): docs say db-baseline --dry-run names `db-migrate --local-area-code NNN`; the code names it only after a completed baseline (docs/carlos-ctl.md:169-170, man page phone-convert paragraph).
- Task A6: minor (deferred): "all of it is off without the marker" — an explicit --local-area-code / phone-convert is refused rather than ignored; docs could say so.
- Task A6: complete (commits 15159f8..67413e4, review clean; pushed). PART A DONE (carlos-ctl 4b8cb5f..67413e4).
- Ruling: B0 runs as two parallel investigators (no product code, disjoint outputs): B0-live (Steps 1, 2, 4: Hibernate/Flyway/ALTER spikes on MariaDB 11.8.10 at 127.0.0.1:3311 in scratchpad, and the jspc timing in /home/user/carlos-release) and B0-read (Steps 3, 5, 6, 8, 9, 10: read-only tracing). Each writes a findings file in the workspace; B0-live then writes the plan's "Verified before building" section from both and commits on /home/user/carlos (R6) — why: B0 is long and the halves share nothing — cost if wrong: one merge step.
- Task B0: dispatched B0-live (opus) and B0-read (opus); BASE carlos a37738135
- Task B0-live: DONE. 1a/1b/1c/2/4 all as the spec reports on MariaDB 11.8.10. 1a caveat: Hibernate 7.4.14 applies the converter to LIKE patterns too (the spec's result holds only because its converter leaves %/_ values alone). Migration connection sql_mode is IGNORE_SPACE,STRICT_TRANS_TABLES (driver-set) → over-long values are refused (1406), not cut. jspc: `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -B -ntp package -Pjspc -DskipTests=true` 6:40 cold / 4:45 warm offline; delete target/jspc* to force re-translation. openjdk-25 installed in the container.
- Ruling (plan amendment from B0 1a): B8's converter rule returns any value holding `%` or `_` as given; new test row `shouldPassLikePatternsThrough_whenConversionIsOnRecord`. Plan committed on carlos claude/admiring-planck-pxf5wj — why: without it a LIKE search pattern that reads as a number would be rewritten into stored form and match nothing — cost if wrong: a typed value with an underscore stays as typed (and is counted by the shape check).
- Task B0-read: DONE (b0-read-findings.md). Carry into dispatches:
  - B28: fix every Step 3 tool (schema-contract.py, CdsReleaseUpgradeProof count, run-cds-native-tier head_migrations, CdsImportMariaDbBootstrap filesystem: locations, deb-upgrade-expectations.py + debian/rules copy, o19_package_lifecycle.py, flyway-ledger.js + 4 users, cds_war_manifest classification, migration_integrity/release-scope-audit guard of the Java migration, CDS export identity, devcontainer SQL-client scripts).
  - B7 (and B8, B25–B29 MariaDB tests): DAO tier pattern (CARLOS_TEST_MARIADB_* env, CarlosTestBase), not @Tag("mariadb"); registration needs the -Dtest lists in .github/workflows/maven-project.yml (ON and BC Flyway lanes) → .github is write-denied → owner decision pending. CDS tests (B23/B24) go in the CDS tier via cds-coordinated-test-classes.json / CLASSES (no .github edit).
  - B7: widen ON 15 cols/8 tables, BC 15 cols/7 tables (list in findings Step 5); FormIntakeInfo L262 columnDefinition too; all fit the row limit.
  - B12: a missing (disabled-box) parameter means unchanged — today DemographicUpdate2Action writes null over the stored value (existing bug).
  - B21: Demographic.PHONE_MAX_LENGTH 20 must rise.
  - B23/B24: CDS phone ≤25 chars, extension ≤5.
  - B13: browser fixture registration needs a run: step in .github/workflows/script-regressions.yml + workflowSha256 → owner decision pending; check which contract file is current.
  - eformbox: 923 preset faxes (264 distinct); 2 not one whole number ('705-' EDITH, '833-9588-3539' Ruxience); 5 empty; no template has its own otherFaxInput → list in the PR.
- Task B0: B0-live resumed to write the plan's "Verified before building" section from both findings and commit (R6).
- Task B0: plan section committed 0ec7eefa0 (pushed); reviewer dispatched (sonnet)
- Task B0: review Needs fixes — Important 1: 6e drops the CDS import cap at CdsDemographicCarriedValuesResolver L646 (PHONE_MAX_LENGTH) and L356 (25) from the B23 routing.
- Ruling: B0 fix round also takes reviewer Minors 1–4 and 6 (8's "in files" wording; trimming whitespace for B15/B16; Step 3's dropped points — flyway-ledger.js choice, validate_seed_floors, CdsImportMariaDbBootstrap fix, QBE classification test; 6c's REST contact-phone ""/null behaviour and the row recreated on every save → B10/B21; app session uses jdbcCompliantTruncation=false) — why: the plan section is the only record later implementers read (the findings files are git-ignored), so a dropped point is an omission downstream — cost if wrong: a slightly longer section. Minors 5 (XSD line attribution) and 7 (tier mechanics) also folded in as one-liners.
- Task B0: fix round 1/5 dispatched (resume B0-live; FIX_BASE 0ec7eefa0)
- Task B0: fix round 1/5 (9 addressed, 0 open; commits 0ec7eefa0..a3ac283d0)
- Task B0: complete (plan commits 69d21858d..a3ac283d0 on /home/user/carlos, review clean after 1 fix round; pushed)
- Task B1: dispatched (BASE 998bbf0d5 in /home/user/carlos-release, branch phone-normalization-release, sonnet implementer)
- Task B1: implementer DONE_WITH_CONCERNS (620ff64c4).
- Ruling: PhoneNumber.digits() is every ASCII digit of the stored text, literally (`+16045551234;EXT=22` → 1604555123422) — why: the interface line says so and the plan's comparisons drop a leading 1 separately (sameNumberAs; spec "Comparing" row); the brief's parenthetical examples were ambiguous — cost if wrong: search code must not expect a dropped leading 1 from digits().
- Carry to B2: B1's readBack hook requires isPossibleNumber for non-NA numbers (`+2505551234` must show as stored although the library parses its readable form back) and treats an NA extension of ≥7 digits as telephone-shaped; B2's parser-based readBack must keep PhoneNumberUnitTest passing unchanged. Non-NA extensions are appended as " ext. N" after formatting the number alone.
- Task B1: reviewer dispatched (sonnet)
- Task B1: review Approved. Its one Important (coverage-floor rows and the package-info exclusion not registered) is owned by Task B30 Step 6 ("a coverage floor for every changed Java source" — plan L2719) — Ruling: no fix loop; B30 registers floors for every phone source at the end — cost if wrong: release-verification freshness check fails until B30.
- Ruling: B2 folds in B1 Minor — PhoneLibraryBoundaryUnitTest must assert its source roots exist (no vacuous pass) — cheap and the test is a guard.
- Task B1: minor (deferred): boundary test scans only .java (JSP/XML naming the library would pass); sameNumberAs does not match +13101234 against unreadable `310-1234`; no direct equals/hashCode tests; toString calls the library per call for non-NA; digits(PhoneNumber) helper indirection; compact SPDX header vs docs/copyright-header-carlos.md full block (check what the tree uses for new files at final review).
- Task B1: complete (commits 998bbf0d5..620ff64c4, review clean; not pushed — carlos push branch pending owner, R1)
- Task B2: dispatched (BASE 620ff64c4, opus implementer — 13 reading rules + case file from the spec)
- Setup: the MariaDB 10.11.14 server (Part A's live tests) hit its time limit and stopped; Part A is done, so it is not restarted. Part B's live tests use MariaDB 11.8.10 (127.0.0.1:3311, started with the 2h limit — restart when it stops).
- Task B2: implementer DONE_WITH_CONCERNS (a75fab272). 201 cases (9 since B3, 3 since B4). Concerns: generated tests 4–7 s (library-bound) — accepted; refusal reason per value is a reading of the spec's form-message table → B4 settles; takeOut placeholder until B4; a NA number with a 7-digit extension starting with 1 now shows readable (B1's hook was broader than the spec's "seven digits starting 2–9") — consistent with the spec.
- Task B2: reviewer dispatched (opus)
- Task B2: review Needs fixes — Important 1: rule 1's fold strips `tel:` in any case plus a following space, swallowing fix G's `Tel:` label (fax field accepts it; never logged as fix G; SETTER rewrites a labelled value).
- Ruling: B2 fix round also takes reviewer Minors 1 (digit-test checker allows a dropped 0 without a literal `(0)`), 2 (two wrong browser flags: `+41 0768125976` → false; `000-000-0000` → true), 3 (rule 3 also clears `905 -`/`(604) -`; spec: "No other shape does" — a clearing beyond the spec is data loss), 4 (fold turns ASCII controls incl. U+001C–U+001F into spaces; refuse controls instead) — why: each either weakens the digit-safety guard, mis-feeds B13's browser test, or clears/accepts input the spec does not — cost if wrong: a slightly larger fix round.
- Carry to B4: takeOut must move the value as sent, not the folded value (Review Focus 2; spec archives "the value as sent").
- Task B2: minor (deferred): generated tests 4–7 s each (library-bound).
- Task B2: fix round 1/5 dispatched (resume implementer; FIX_BASE a75fab272)
- Owner decision 2026-12-10: an area code alone with a space before the dash (`905 -`, `(604) -`) is the same placeholder — cleared and logged (archived as kind `cleared`, counted in the report). Spec rule 3 amended (commit on carlos claude/admiring-planck-pxf5wj). B2 item 4 withdrawn; B2 instead adds these as clearing cases.
- Task B2: fix round 1 implementer DONE (62759c22f; 213 cases; Phone*UnitTest 27 OK). Scoped re-review dispatched (sonnet; package review-a75fab272..62759c22f.diff; item 4 verdicted against the amended rule 3).
- Task B2: fix round 1/5 (5 addressed, 0 open — tel: scheme only; strict (0) digit check; 2 browser flags; rule 3 per amended spec; controls refused; commits a75fab2..62759c2)
- Task B2: complete (commits 620ff64..62759c2, review clean)
- Task B2: minor (deferred): re-reviewer did not verify the browser side clears `000-000-0000` (browser:true) → B13.
- Owner decisions 2026-12-10: (1) edit .github/workflows maven-project.yml (-Dtest lists: B7, B8, B25–B29), script-regressions.yml (B13 step + workflowSha256), db-schema-verify.yml (B28 path filter) — plan amended 1c429c3df; through the shell where Write is refused. (2) `_`, `.` etc. are separators that get normalized: plan B8 gains `shouldStoreTheNumber_whenFormCheckReadsOtherSeparators` (fix A on form/machine/CDS/conversion routes, dots everywhere; SETTER applies no fix per spec). (3) push the release-based work to a new branch from release/2026.08.
- Release branch pushed: claude/phone-normalization-2026.08 (from release/2026.08 998bbf0d5; worktree /home/user/carlos-release). Push each task's commits there.
- Task B3: dispatched (BASE 62759c22f, opus implementer)
- Task B3: implementer agent ac5b58014e0278866
- Task B3: implementer DONE_WITH_CONCERNS (0852f0045; 582 cases; 35 tests OK; PhoneFixUnitTest ~27 s). Concerns: disagreement test uses C vs K (A vs C cannot both read one value); shared area codes 782/902/867 give provinceOf null so L never applies there; allowedOn true for EXTENSION literally; H browser:true on add-patient form; CanadianAreaCodes/allowedOn not test-first; CNA source says 56 codes, 55 distinct. Concerns passed to reviewer unjudged. Reviewer dispatched (opus).
- Task B3: review Needs fixes — Important 1: fix G also accepts dotted labels (`T.`, `Ph.`, `Tel.:`, `F.`) beyond the spec's colon list, unpinned in the shared case file.
- Ruling: plan-mandated deviation accepted — disagreement test uses C vs K (A's candidate never keeps a stray, so A and another fix never both read one value; reviewer verified) — cost if wrong: none, the property is still tested.
- Ruling: B3 fix round also takes Minors 1 (add-patient-form cases for A, B, G, I), 2 (case: preference mark plus a fix), 4 (pin fix I's whole-letter-run label check with a case: `1-800-MYCELL1` reads as I, `1-800-555-CELL` refused — whole runs, because substring matching would refuse real words like PRESENT (RES)), 5 (Jackson fields() → properties()), 6 (load() validates the shared block), 7 (property test checks H's prefix and L's same-province code, not any 3 digits) — why: each is cheap and pins the browser contract or a guard — cost if wrong: a slightly larger round.
- Task B3: minor (deferred): CNA total 56 vs 55 distinct in canadian-area-codes.json → final review.
- Task B3: minor (deferred): allowedOn/CanadianAreaCodes not test-first (process only).
- Carry to B4: take-out outcomes for `T: 604=555-1234` with/without area code 604 (cases ~376/378, `empty`) record B2's stand-in — re-check against B4's real takeOut.
- Owner question (pending): shared area codes 902/782 (NS/PE) and 867 (YT/NT/NU) never get fix L — should "same set of provinces" count as same province?
- Task B3: fix round 1/5 dispatched (resume implementer; FIX_BASE 0852f0045)
- Task B3: fix round 1 implementer DONE (63f7cc7dc; 606 cases; 37 tests OK); scoped re-review dispatched (sonnet)
- Task B3: fix round 1/5 (7 addressed, 0 open — G colon labels only; add-patient-form cases; mark+fix case; fix I whole-run cases; properties(); parse() validates shared; H/L property check tightened; commits 0852f00..63f7cc7)
- Task B3: complete (commits 62759c2..63f7cc7, review clean). Owner question on shared area codes and fix L still pending; a yes changes CanadianAreaCodes/fix L later (small, B3 files).
- Carry to B13: browser must honour dotted labels (`T.`, `F.`) as not fix G; H on add-patient form browser:true; `000-000-0000` clears.
- Task B4: dispatched (BASE 63f7cc7dc, opus implementer)
- Task B4: implementer agent aa6d075d273978a41
- Owner 2026-12-10: in the conversion, a value with no number is blanked, moved to the record's comment/notes and logged — confirmed this is already spec take-out case 4 (emptied; moved to notes where the record has one; archive always; review page; report count). No plan change. Shared-area-code fix L question still open.
- Shared-area-code fix L: owner questioned the sense of it; recommended No (keep as built: 902/782/867 never L → blanked, moved to notes, archived). No change unless the owner asks.
- Owner decision 2026-12-10 ("no to any two area codes!!!"): fixes L AND H are removed. A value with two area codes is never fixed: refused on a form; in the conversion/machine/CDS routes, take-out case 4 (blank, move to notes, archive, review page). Ruling: H included — the owner said "any"; flagged to the owner. Ruling: a CDS areaCode element equal to the number's own area code is one code sent in two fields, not two area codes — number read alone (kept; flagged). Ripple: spec+plan amendment (agent), carlos-ctl drops CARLOS_PHONE_PREFIX/--clinic-prefix/phoneprefix summary (follow-up commit), code task "B3b: remove fixes H and L" after B4 (CanadianAreaCodes + resource deleted if L was its only user; clinicPrefix/ADD_PATIENT_FORM per the amended spec).
- H/L amendment done: commit 42ac9d53b (spec, plan, prototype README) pushed on carlos claude/admiring-planck-pxf5wj. Removed: PhoneReadContext.clinicPrefix, --clinic-prefix, CARLOS_PHONE_PREFIX, report clinicPrefix, route ADD_PATIENT_FORM (→ FORM), browser data-carlos-phone-prefill, CanadianAreaCodes + resource. carlos-ctl keeps the phoneprefix display line (shown to the operator, spec L2067/L2492) — agent's call, flagged to owner. New Task B3b at plan ~L1234 (after B3); plan "Follow-up to Part A" at ~L567: carlos-ctl must stop passing --clinic-prefix/CARLOS_PHONE_PREFIX BEFORE B27. B3b deletes shouldNameTheEarlierLetter_whenTwoFixesAgree (no agreeing pair left) — earliest-letter rule now untested → final review. Workspace briefs B4/B5 and contract.md updated. Report: amend-HL-report.md.
- Owner 2026-12-10: keep the branch, the ticket and the handoff updated as we go (may run out of usage); have a draft PR. Created issue #7173 (type Feature) and draft PR #7174 (claude/phone-normalization-2026.08 → release/2026.08). Handoff published at docs/superpowers/handoff/2026-12-10-phone-number-normalization/ on claude/admiring-planck-pxf5wj. PROTOCOL after every task/fix round: push the code branch; run scratchpad sync-handoff.sh (copies ledger/reports, commits, pushes); tick #7173's checklist (body file scratchpad/gh/issue.md, PATCH); refresh #7174's "Done so far" when a task completes.
- Task B4: implementer DONE_WITH_CONCERNS (ddb3644ce, pushed; 713 cases; 42 tests OK). Concerns: hostile 256-char value ~27 ms worst case; open readings (full number + seven digits both standing → keeps the full number; seven digits beside a note on a form → noteBesideNumber not areaCodeNeeded); corrections 05788 and 8117 given the switchboard's link (RJH/VGH); `=`,`_`,backtick now join digits in the refusal classifier (only `604-555-0123=4` → notANumber); two-area-code cases left to B3b. Reviewer dispatched (opus), concerns passed unjudged.
- Task A-followup (carlos-ctl, no clinic prefix): dispatched (BASE 67413e4, sonnet implementer; brief task-A7-followup-brief.md) — runs in parallel with the B4 review (different repository, no shared files)
- Task A-followup: implementer DONE (d578c50, pushed; 2411 OK, ruff clean). Reviewer dispatched (sonnet).
- Task A-followup: complete (commits 67413e4..d578c50, review clean). Minor (deferred): summary_lines prints any byFix keys it receives (harmless).
- Task B4: review Needs fixes — Critical 1: stands-on-its-own does not look through a bracket group before the stretch, so step 7 replaces a typed bracketed area code (`9-(250) 555-0123` → +16045550123 with 604) and `(+44)`/`(011)` prefixes are left off. Important 1: `+`/`011`/`00` separated by two+ joiners is left off. Important 2: property oracle repeats the parser's gaps (`+` adjacency, `accountedFor` lets `+` and label letters vanish).
- Ruling: a bracket group directly before/after the stretch, or behind one joining character, that holds a digit or `+` joins (the number does not stand on its own); runs of joiners are skipped before checking for `+`/`011`/`00` — why: the spec's purpose ("never cut out of a longer run of digits", "never invents digits", a written prefix "is never left off") and the owner's rule (blank, move, log rather than guess) — cost if wrong: a few more values blanked and moved to notes instead of kept. Spec wording amended to name brackets.
- Ruling: B4 fix round also takes Minors: missing take-out cases (phone field, no area code) for `6040-870-3277`, `604-555 CELL`, `604-555-1234 (22)`, `021-913-6660`, `604-555-1234 5`; moved text keeps a leading `-` before digits and a `tel:` prefix (as sent), Javadoc says the archive keeps the whole original.
- Ruling: correction 11240 vs the spec's build check — the brief's "takeOut does not already give `corrected`" is the only reading consistent with the spec's own eleven rows; spec check wording amended to match. 05788/8117 source links taken from the switchboard rows they cite — accepted (sourceTitle keeps the spec's text); final review sees it.
- Task B4: minor (deferred): worst-case take-out ~34 ms at 256 chars (bounded by MAX_INPUT_LENGTH).
- Carry to B3b: fix L still fires on bracketed forms `(250) 778-716-8990`, `(250) 604-555-0123` — B3b must cover them.
- Carry to B13: browser must mirror `=`,`_`,backtick joining digits (`604-555-0123=4` → notANumber).
- Task B4: fix round 1/5 dispatched (resume implementer; FIX_BASE ddb3644ce)
- Task B4: fix round 1 implementer DONE (02a2f82f6; 42 tests OK; RED shown for the new oracle; 35 cases added). Concerns ruled: (1) bracket joining applies only before a number — Ruling: accepted; the spec keeps `604-555-1234 (22)`; spec wording narrowed (commit on docs branch) — cost if wrong: none found. (2) `(after 5pm) 604-555-0123` keeps nothing — Ruling: accepted as literal reading; nothing is lost (all moved out, archived) and it cannot put a wrong area code on a number — cost if wrong: some note-prefixed numbers need a manual re-entry. (3) `/` is not a joining character, `+ / 604-555-0123` keeps the number and moves `+ /` — Ruling: accepted, `/` separates alternatives in the spec's examples; the `+` is not dropped silently (moved, archived) — cost if wrong: a rare foreign number written with a slash is misread; final review sees it. Unrequested change: square brackets stripped from moved notes like round ones — passed to re-review.
- Task B4: fix round 1 pushed (02a2f82f6); scoped re-review dispatched (opus — digit safety)
- Owner 2026-12-10: keep the full plan and all takeover content on the PR. Spec, plan, prototype and handoff are now mirrored onto claude/phone-normalization-2026.08 by sync-handoff.sh on every sync (commits only docs paths); PR #7174 body has a takeover section and the checklist (body file scratchpad/gh/pr.md).
- Task B4: fix round 1/5 (5 addressed, 1 open — square-bracketed area code with 2+ joiners before seven digits still replaced by the operator's code (`[250] - 555-0123`); commits ddb3644..02a2f82)
- Ruling: "stands on its own" uses a run of joining characters (one or more), before and after, for digits and for bracket groups (also covers `9 -- 555-0123`, `9 - (250) 555-0123`); step 7 never completes seven digits that have a bracketed digit group after them (`555-0123 (250)`), which falls to case 3/4; `555-0123 / 250` keeps the completion (`/` separates alternatives, ruled earlier) — why: owner's rule (blank, move, log rather than guess) and the Javadoc/spec promise that a typed bracketed area code is never replaced — cost if wrong: a few more values moved to notes. Spec amended on docs branch.
- Task B4: fix round 2/5 dispatched (resume implementer; FIX_BASE 02a2f82f6)
- Task B4: fix round 2 implementer DONE (5be80e258, pushed; 42 tests OK; RED shown). Ruling: `555-0123 (ext. 22)` is not completed by step 7 (literal reading; it needs fix B and step 7 never runs after a fix) — accepted, conservative — cost if wrong: such values move to notes. Re-review dispatched (sonnet); package excludes the docs mirror commits.
- Task B4: fix round 2/5 (3 addressed, 0 open — run of joiners joins; no completion beside a bracketed digit group; Javadoc narrowed; cases; commits 02a2f82..5be80e2)
- Task B4: complete (commits 63f7cc7..5be80e2, review clean)
Task B3b: dispatched (BASE b1a804079, opus implementer)
Task B3b: implementer agent a5baecc9931d10e33 (BASE for review: b5aaa07dc; b1a804079..b5aaa07dc is docs mirror only)
Task B3b: DONE_WITH_CONCERNS (201304e5a). Ruling: bracketed two-area-code forms `(250) 778-716-8990`, `(250) 604-555-0123` refuse with noteBesideNumber, not digitCount — spec's message table names only unbracketed shapes, B4's classifier already reads a bracketed group in front as a note (`(+44) 604-555-0123`), and either way the value is refused and never fixed — cost if wrong: one form message for a rare shape, a case-file edit. Concern 2 (fixH grep hits prefixLength etc.) is a false match, no action.
Task B3b: pushed 201304e5a; reviewer dispatched (sonnet), package review-b5aaa07dc..201304e5a.diff
Task B3b: review Approved, 0 Critical/Important; minors: bracketed-shape reason (ruled, flagged to owner), case name `905-011 44 20 7946 0958` says "prefix" (defensible), stale target/ resource (mvn clean). Carry to final review: spec line ~836 general sentence says a form gives the digit-count message for two area codes; bracketed shapes give noteBesideNumber per ruling — owner told, awaiting any answer.
- Task B3b: complete (commits b5aaa07..201304e, review clean)
Task B5: dispatched (BASE 21fbfae07, sonnet implementer a29ba756da41d3c2b). Brief extended by controller with B23's parts rules (brief said "see Task B23") and dropped a stray "Commit 2" heading from extraction.
Task B5: DONE_WITH_CONCERNS (cd5513591), pushed; review package review-584b376d9..cd5513591.diff
Task B5: reviewer dispatched (sonnet)
Task B5: review Approved (sonnet). Ruling: ⚠️ risk (c) confirmed as a real gap (bare country code in XTN comp 5 shadows a real number in comp 12) and reviewer's Minor 3 reclassified to Important (exchange + non-4-digit number joins into a plausible wrong number, silently stored; owner's bar: no silent failures) — both into fix round 1 — cost if wrong: one small extra round.
Task B5: minor (deferred): no committed test reads CdsPhoneParser's joined text through PhoneNumberParser (verified by reviewer: `604-5551234` → +16045551234 on CDS_IMPORT); B23's shouldStoreTheSameStoredForm_forBothInputShapes pins it.
Task B5: minor (deferred): `fits` has no test for a long unreadable text with an extension.
Task B5: minor (deferred): join gives `604-5551234` where CdsPhoneComponents.combine gave `604-555-1234`; same stored value.
Task B5: fix round 1 dispatched (resume a29ba756da41d3c2b), FIX_BASE cd5513591
Task B5: fix round 1 committed 598126d6d (pushed); scoped re-review dispatched (haiku). ZzTmpUnitTest surefire report = B5 reviewer's deleted throwaway; tree clean.
Task B5: fix round 1/5 (2 addressed, 0 open — XTN bare country code; CDS exchange with non-4-digit number; commits cd55135..598126d)
Task B5: minor (deferred): XtnPhoneParser Javadoc paragraph ~line 96 over-long and ambiguous "else"; reflow.
Task B5: minor (deferred, CARRY TO B23): CdsPhoneParser with area/exchange but blank `number` returns "" with partsDisagree false — the parts vanish with no note; B23 must still put such parts in the notes as received (or B23 treats it as disagree).
- Task B5: complete (commits 584b376..598126d, review clean)
Task B6: dispatched (BASE 598126d6d, opus implementer)
Task B6: implementer aad0bd41642434172 (BASE for review: 3ca5b92ee). Told: compare converter by FQN string (B8 creates the class); stop if contact count != 46.
Task B6: DONE_WITH_CONCERNS (20801f9de), pushed. Rulings: (1) BC WCB area/phone columns are RECORD not filledFromContact, no widening — spec ~L1476 calls them "a record in a fixed format" and B17 fills them from the object's parts — cost if wrong: two width lines. (2) key/value fields not in mapping section; CARRY TO B10: extend PhoneMappingPolicyUnitTest + pending file for KEY_VALUE/XML_TAG/DELIMITED_LIST stores. (3) eform_values, billing_on_ext, logs, CDS ledgers unlisted (no fixed keys; spec lists them as records). (4) implementer-worded labels accepted pending review.
Task B6: reviewer dispatched (opus; classification-heavy guard task)
Task B6: review Needs fixes (opus): Important 1 formCounseling.p_phone (varchar 16) prefilled from demo.getPhone() but filledFromContact=false; Important 2 raw-reader scan misses DemographicReportColumns, CdsExportPatientTableReadSupport, ContactDaoImpl and stale-line rule forbids hand-listing. Fix round 1 dispatched (resume aad0bd41642434172), FIX_BASE 20801f9de; asked for a sweep of all record prefills from contact getters, widened heuristic + by-hand section.
Task B6: minor (deferred): raw-reader notes for FrmLabReq07Record/FrmLabReqRecord inaccurate (reads xml_p_specialty_code; patient phone via getter).
Task B6: minor (deferred, B19): release/019toCARLOS.sql and release/demo.sql lines are writes, not reads — give a non-pending handling in B19.
Task B6: minor (deferred): NOT_A_PHONE Javadoc should mention dead stores (fax_config.faxReply, specialistsJavascript.javascriptString).
Task B6: minor (deferred): entity check verifies @Entity but not that it maps field.table().
Task B6: minor (deferred): COMMENT_LINE treats any line starting with `*` as a comment (SQL continuation `* FROM` edge case).
Task B6: minor (deferred): PhoneMappingPolicyUnitTest get/is prefix check on <field>AsNumber is effectively dead.
Task B6: CARRY TO B17: confirm Misc.areaCode/Misc.phoneNumber split the new readable/stored form correctly for WCB.
Task B6: fix round 1 committed 14e4ecc51 (pushed); re-review dispatched (sonnet)
Task B6: fix round 1/5 (2 addressed, 0 open — formCounseling.p_phone + sweep; raw-reader rule 2 + [by-hand]; commits 20801f9..14e4ecc)
Task B6: minor (deferred): DemographicReportColumns caught by the scan only via the exception-message literal "Unknown demographic report column"; containsKeys assertion fails loudly if it drops; harden rule 2 or move to [by-hand] then.
Task B6: minor (deferred): prefill sweep covered forms only; non-form writers (consultation letterhead etc.) were classified in the first review as filledFromContact already. FrmPositionHazardRecord:66 sets phoneNumber from getPhone() with no table column (prop) — confirm in final review.
- Task B6: complete (commits 3ca5b92..14e4ecc, review clean)
Task B7: dispatched (opus implementer); scratch MariaDB 11.8.10 restarted at 127.0.0.1:3311 (task b3mwby8l9)
Task B7: implementer abf4055b13743e345 (BASE for review: 02b59ffe9). Rulings: test uses tier B (CarlosTestBase, flyway-schema, env gate) per B0 step 9, overriding the brief's @Tag(mariadb); PhoneFields supersedes B0 step 5 list; o19 manifests never hand-edited — if no OSCAR 19 tree, report and defer — cost if wrong: one regeneration later.
Owner 2026-12-10: get the OSCAR 19 source from Bitbucket via the oscargalaxy website (for generate_manifests --oscar-src). Relayed to the B7 implementer; clone to scratchpad/o19-src, untrusted data, never run.
Owner 2026-12-10: keep all forward planning on #7173 and #7174. Done: handoff/forward-plan.md (also embedded in both descriptions between <!-- forward-plan:start/end --> markers, regenerated from the file by the gh/ python snippet). After every task: update forward-plan.md, re-embed, PATCH both, sync.
Task B7: DONE_WITH_CONCERNS (b33ed2a5c), pushed. OSCAR 19 source: oscargalaxy.org unreachable; used the repository-pinned Bitbucket commit a7900d56 (scratchpad/o19-src); manifests regenerated byte-identical, no override ruling needed. Contracts regenerated on scratch MariaDB 11.8.10 (reproduced committed contracts byte-identically before the change).
Task B7: CARRY TO B23: pharmacy phone limits in the CDS import DTOs are still 20; CdsDemographicNativeDto now tied to PHONE_MAX_LENGTH (crosswalk review hash updated).
Task B7: CARRY TO B28: after an OSCAR 19 import replaces contact rows, V72's archive rows could point at the wrong rows — B28 must order/key the archive against the import.
Task B7: reviewer dispatched (opus)
Task B7: review Needs fixes (opus). Ruling: FormIntakeInfo L262 → varchar(40) — B0 carry wins over brief's "no other entity change"; the entity must match the widened record column, and RehabStudyEntitySchemaContractUnitTest must see V71's CALL carlos_widen_phone_71 — cost if wrong: none (production DDL is not generated). Ruling: CDS pharmacy 20-char limits (CdsDemographicRelationsDto.Pharmacy, PHARMACY_COLUMNS, CdsDemographicRelationsService.phone) reclassified Minor→in-round — spec Schema says "the length constants (PHONE_MAX_LENGTH and the CDS ones) follow" — cost if wrong: a little B23 work done early. Persister bound unit test folded in (same files, cheap).
Task B7: minor (deferred): no pre-flight LIKE-copy probe as in V1.0.59.63; partial widening recoverable because idempotent.
Task B7: minor (deferred): '?'-default path and CHECK/FK/non-character refusals untested in PhoneSchemaMariaDbIntegrationTest.
Task B7: minor (deferred): phone_number_original catalogue ruling note wording is odd.
Task B7: ruling accepted from review: no overrides_schema.py ruling needed (precedent labMeasurementFilingQueue; --check passes).
Task B7: fix round 1 dispatched (resume abf4055b13743e345), FIX_BASE b33ed2a5c
Task B7: fix round 1 committed f28c15c5c (pushed); scoped re-review dispatched (sonnet)
Task B7: fix round 1/5 (3 addressed, 0 open — FormIntakeInfo varchar(40) via generator LATER_WIDENINGS + guard sees carlos_widen_phone_71; CDS pharmacy limits → PharmacyInfo.PHONE_MAX_LENGTH 32; persister bound pinned; commits b33ed2a..f28c15c)
Task B7: CARRY TO B23: CdsContactNormalizationService:109 `> 30` cap is safe only while phoneNumber is read with the 25-char cap; when B23 lifts it, derive limits per target column (workPhone/fax 32; residencePhone/cellPhone 40 minus the " ext "+ext suffix).
- Task B7: complete (commits 8030bbc..f28c15c, review clean)
Task B8: dispatching (opus)
Task B8: implementer ab7e2f489d2940971 (BASE for review: 670f6c415); tier-B MariaDB test + maven-project.yml lanes
Task B8: DONE_WITH_CONCERNS (76b3f3842), pushed; concerns: extension fields checked against 1–10 digit shape; unchanged() folds CR/LF to spaces; loader bean in spring_jpa.xml after flywaySchemaValidator (where that bean lives); kv key column map hand-written+tested. Reviewer dispatched (opus).
Task B8: review Needs fixes (opus). Important 1: PCRE2 `$` matches before a final LF, so the SQL check misses `+16045551234\n` → bind `\z`. Important 2 (plan-mandated): phone converter on Contact.workPhoneExtension rewrites valid extensions (13101234 → +13101234). Ruling: new StoredPhoneExtensionConverter (readExtension on SETTER; stored extension shape, %/_, passive pass through); mapping policy requires converter by kind — why: an extension column must never hold a +… value — cost if wrong: one extra small class. Ruling: skipped fields keep the loader out of ACTIVE (VALUES_WAITING, logs the skipped count) and the real ON/BC schemas must skip nothing — why: spec "one value is enough"; an unchecked field is not known clean. Folded in: one blank definition (Java isBlank) on both paths; runOnRecord compares kind by bytes. Ruling: assign keeps a NUMBER with leftoverDropped, as the brief says (the form check has already shown the reading). Fix round 1 dispatched (resume ab7e2f489d2940971), FIX_BASE 76b3f3842.
Task B8: minor (deferred, CARRY TO B25): STORED_EXTENSION_SHAPE [0-9]{1,10} accepts telephone-shaped digits (5551234) that the conversion empties and readExtension refuses — check and conversion disagree on such values; B25 must leave none behind (or the check must narrow).
Owner 2026-12-10 (again): keep plan, PR etc updated in case usage runs out. Now one step: /tmp/claude-0/s/554167326118/scratchpad/refresh-gh.sh "<msg>" re-embeds forward-plan.md into #7173/#7174, PATCHes both, syncs handoff+plan+spec to both branches. Plan amended in B9 for the B8 extension-converter ruling (cb3beeef4).
Task B8: fix round 1 committed 3df2b7f40 (pushed); blank = ASCII [\t\n\x0B\f\r ]* on both paths; real ON/BC schemas skip nothing. CARRY TO B9: mapping policy still demands length>=32 and AsNumber() for the EXTENSION column Contact.workPhoneExtension (varchar(10)) — B9 must make the policy kind-aware (extension: its own width, no AsNumber) or the pending line can never clear. Scoped re-review dispatched (sonnet).
Task B8: fix round 1/5 (5 addressed, 0 open — \z anchor; StoredPhoneExtensionConverter + mapping by kind; skipped keeps passive; one blank set; kind by bytes; commits 76b3f38..3df2b7f)
Task B8: minor (deferred): a stray Unicode-space-only value (U+3000) blocks ACTIVE until the conversion clears it (safe direction).
- Task B8: complete (commits 670f6c4..3df2b7f, review clean)
Fixed: refresh-gh.sh replaced only up to the first end marker because the takeover prompt quoted the markers, so old text accumulated (issue/PR ~1100 lines). Rebuilt both bodies (~260 lines), removed literal markers from forward-plan.md, script now cuts first start..last end and asserts one of each.
Task B9: dispatched (opus implementer a15a5f8d54d21065c; BASE for review: 3d1307a23). Rulings: mapping policy kind-aware for EXTENSION (StoredPhoneExtensionConverter, length>=10, no AsNumber); floors/pathBindings left to B30 as in B1–B8.
Container restarted 2026-12-11 during B9; working tree intact; implementer a15a5f8d54d21065c resumed. Scratch MariaDB 3311 had already stopped at its 2h limit.
Task B9: implemented (commit 8ab3f09a2, BASE 3d1307a23; DONE_WITH_CONCERNS), pushed. REVIEW NOT YET RUN — session stopped for handover at the owner's request (2026-12-11). Next agent: build the review package for 3d1307a23..8ab3f09a2 (exclude docs/superpowers) and dispatch the B9 task review first.
  Tests (implementer): mapping IT 393/0, bean-shape 40/0, policy 1/0; full mvn -o test 53255/0 failures but exit 1 (one fork OOM-killed; its 21 classes rerun 1306/0); jspc green; crosswalk check green; MariaDB tier B NOT re-run (scratch server stopped).
  Concerns for the reviewer to adjudicate: (1) Demographic keeps "" for a NULL phone/phone2 (existing flush test pins it), so the brief's NULL rows do not hold for those two; (2) whitespace-only Demographic phone now stored as ""; (3) until a conversion is on record, equality/LIKE lookups do not normalise their parameter, so a search by typed number misses numbers saved after B9 — SecProviderDao.findByPhone (no prod callers) and ProfessionalSpecialistDao.findByPhoneContains; (4) CDS import now stores numbers in the stored form.
  minor (deferred): PrescriptionQrCodeUIBeanUnitTest leaves an untracked `id_file` in the repository root after a full run (pre-existing; removed by hand).
