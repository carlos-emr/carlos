# Task A6 report
Commit 67413e4 "docs: document the phone conversion commands; release 1.5.0" on claude/admiring-planck-pxf5wj (not pushed).
Files: man/carlos-ctl.8 (db-migrate option, phone-convert, import-o19 --local-area-code), docs/carlos-ctl.md (db-migrate/phone-convert rows, new "Phone and fax numbers" section), README.md (paragraph), carlos_ctl/cli.py (_USAGE import-o19 line), pyproject.toml + carlos_ctl/__init__.py (1.5.0), debian/changelog (1.5.0 entry, 10 Dec 2026).
Checks (develop-tracking CARLOS_SRC default): unittest 2411 tests OK (skipped=265); ruff all passed; groff -man -Tutf8 and with -ww: no output.
Step 5 (CARLOS_SRC=/home/user/carlos-release): 2411 tests, 2 failures = the known pre-existing test_manifest_loader and test_sql_escape_contract; nothing else. Inertness: grep -rl PHONE_CONVERSION over that checkout finds nothing (marker absent) and the run output contains zero occurrences of "phone" (case-insensitive).
Notes: tests/test_adaptation_ledger.py has "1.4.0" as fixture values passing explicit version; left untouched. No phone numbers appear except +16045550123 style example in man/docs (fictional 555-01XX).
