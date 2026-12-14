# Task A3 report

Commit a763b7c "feat: check for unconverted phone numbers after db-migrate" (carlos-ctl, not pushed).

## Implemented
- dbops.cmd_db_migrate: hand-parsed `--local-area-code NNN` (also `=` form, -h), unknown option dies. Without the marker: `run_flyway("migrate")` unchanged; area code refused. With it: extra_env CARLOS_PHONE_PREFIX always, CARLOS_PHONE_LOCAL_AREA_CODE when given; after rc 0 runs `check` (operator-command) and warns via not_stored_lines (return 0). A failed check run warns and keeps rc 0. No check after failed migrate. db-migrate removed from _NO_ARGUMENT_VERBS; usage text updated.
- dbops.cmd_demo_data: after the marker table, `run_conversion("convert","demo-data",clinic_prefix=...)` when marked; on failure warns to run phone-convert and re-raises. Early path launches nothing.
- dbadopt.cmd_db_baseline: dry-run conversion counts before any change (both modes); dry run prints shared summary before the final "Nothing was changed." line; real run's closing line names `--local-area-code NNN` when sevenDigit > 0, otherwise unchanged.
- phones: shared `print_summary` (adds skipped, emptied, addedRows, zerosOrX; warns with not_stored_lines on a convert run with notStored > 0), `warn_not_stored`; wording now "seven-digit phone numbers" / "phoneprefix"; feature() warns on ManifestError when the manifest directory exists (silent when missing); phone-convert usage says --dry-run does not need CARLOS stopped; back-up warn order test.

## TDD
RED: `python3 -m unittest tests.test_phones tests.test_dbadopt` with CARLOS_SRC=/home/user/carlos -> 12 failures, 7 errors (no dbadopt.phones, no print_summary, cmd_db_migrate rejected options...), as expected. GREEN: same command OK (117 tests). Full suite: 2340 tests OK (146 skipped); ruff clean.

## Notes
- Decisions: dbops/phones import each other lazily; db-baseline counts are taken before any mutation. A failing check after a good migrate warns instead of failing the migrate.
- The "without the marker is unchanged" baseline test asserts no phone output plus the existing dry-run test; it is not a byte-for-byte fixture compare.
- Files: carlos_ctl/{cli,dbadopt,dbops,phones}.py, tests/{test_phones,test_dbadopt}.py. test_cli_arguments.py needed no edit (it reads the set).

## Fix round 1
1. test_db_baseline_without_the_marker_is_unchanged now pins the whole dry-run and real-run transcript line for line (digits normalised, since counts depend on the checkout's migrations); the misnamed variable is gone.
2. `phones.feature` is patched to None in TestDryRunDrivesTheWholePlan.setUp (covers the :650/:683/:725 callers) and in the mariadb dry-run test. No other existing test reaches feature() via db-migrate/demo-data (those verbs are mocked in test_finish_install_host_conflicts).
3. demo-data: `_demo_seed_document_files()` now runs before the conversion; the failure warning says the data and files are loaded and only `carlos-ctl phone-convert` remains. Tests pin seed-before-convert (still before the two closing logs) and that a failed conversion still seeded files and logged nothing after.
Command: CARLOS_TEST_MARIADB_SOCKET=/tmp/claude-0/s/554167326118/scratchpad/mariadb/run/mysqld.sock CARLOS_SRC=<checkout> python3 -m unittest discover -s tests -t .
Result: CARLOS_SRC=/home/user/carlos: 2340 OK (1 skipped). CARLOS_SRC=/home/user/carlos-release: 2 failures, both manifest-content tests unrelated to this change (test_manifest_loader inlined-block digest differs from the release manifest; test_sql_escape_contract finds 0 adaptive rules in it). ruff clean.
