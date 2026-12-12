# Task A4 report: phone conversion step of import-o19

Status: DONE_WITH_CONCERNS. Commit a973f7e "feat: convert phone numbers as a step of import-o19" (branch claude/admiring-planck-pxf5wj, not pushed).

## Implemented
- o19import.py: `--local-area-code` (import mode); gate in `_cmd_import_o19` before any phase: marker absent -> die "the installed CARLOS has no phone conversion..."; bad code -> die via `valid_area_code`. `run_phones(ctx)` between run_p6 and run_p7 (phase key `phones`); `run_phones_dry_run(ctx)` after the props report in dry-run; ctx gains `local_area_code`.
- run_phones: silent no-op without marker; skip when phase done; launches `convert`/`import` with area_code, clinic_prefix (bundle `phoneprefix`, else 905-), stale_tables; reads run_id with `SELECT MAX(id) FROM <target>.phone_number_original WHERE kind='run' AND route='import'` and appended counts via `o19etl.appended_row_count_sql`; dies when no run row; ledger `{status, run_id, appended, report}` only after both queries succeed; report section "Phone numbers" holds counts only.
- Dry run: one launch `("dry-run","import", schema=o19_import, clinic_prefix, area_code)`; section "Phone numbers (dry run)"; with a dev target a one-line "not run".
- phones.py: `bundle_prefix`, `stale_tables` (non-merge tables of the three sections, skipping tables unknown to the manifest), `summary_lines` (print_summary refactored onto it, same output), `ADDED_ROW_KEYS`.
- o19etl.appended_row_count_sql gained an optional `keys=` parameter (default behaviour unchanged).

## Tests
tests/test_phones_import.py (23 tests). RED: `python3 -m unittest tests.test_phones_import` -> FAILED (failures=1, errors=22): run_phones/run_phones_dry_run/stale_tables/bundle_prefix/--local-area-code missing. GREEN after implementation: Ran 23, OK.
Full suite: Ran 2363 OK (skipped=252); ruff clean. With CARLOS_SRC=/home/user/carlos-release: only the two known failures (test_manifest_loader, test_sql_escape_contract).
Decision 3: test_db_ownership_lock and test_import_ownership_lock reach the phase list, so they now patch `phones.feature` to None. I also ran the whole suite with `phones.feature` forced to a marker section: nothing but the test_phones feature tests themselves (expected) failed.

## Concerns
1. appended_row_count_sql("demographicExt") returns None with APPENDED_ROW_KEYS (a guard test pins that table roles-only), so I added the `keys=` parameter and pass `phones.ADDED_ROW_KEYS` (demographic_no, key_val) rather than editing APPENDED_ROW_KEYS.
2. P7 verify takes `appended` only from the roles ledger. The rows the phone step adds to demographicExt (and the converted values in copy-class tables) are not yet taken into account by verify's copy parity; the ledger records `phones.appended` for that, but wiring verify to it is not in this brief. Needs a follow-up task or verification will flag demographicExt after a marked import.
3. A --dev-target import with the marker is not converted (the Java class uses the deployed database): it warns and writes a report line, with no ledger entry. The brief did not specify this.
4. The man page / docs live in the carlos repo; --local-area-code is not documented there from this commit. No new RUN_FILES entry was needed (no new file).

## Fix round 1
1. Run id now `SELECT MIN(id) ... kind='run' AND route='import'`. The repeat test's fake database records one run row per launch (ends [7, 8]) and the ledger must end with 7; the fake rejects any query not using MIN(id).
2. `--local-area-code` with `--dev-target` (or `--mariadb-arg`, which implies it) dies before any phase. With the marker and a dev target the warning and report line say the numbers stay in their legacy form and no carlos-ctl command converts a development target (the wrong `phone-convert` remedy is gone).
3. The area code is saved as `phone_area_code` in the import state when a real (non dry-run) import starts, and removed when none is given. `--resume` without the option uses the recorded code; a different one dies ("differs from the 604 recorded") before any phase. State holding no phase is not a run, so a fresh start takes its own code; a dry run records nothing.
Tests added in tests/test_phones_import.py (VerbOrderTest: dev-target refusal, recording, resume uses recorded, same code, conflict, fresh start; RunPhonesTest updated). The harness now patches geteuid instead of passing --mariadb-arg.
Command: `python3 -m unittest discover -s tests -t .` -> Ran 2363+ OK; `ruff check carlos_ctl tests` -> All checks passed.
Note: the first fix commit left 18 stub-context test errors; corrected in the follow-up commit (record only when an area code is involved). Final: Ran 2371 OK (skipped=252), ruff clean.
