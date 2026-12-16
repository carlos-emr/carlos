# Task A2 report: carlos-ctl phone-convert

Status: DONE. Commit 9b5f0f7 `feat: add the phone-convert verb` (carlos-ctl, branch claude/admiring-planck-pxf5wj, not pushed).

Implemented: `phones.cmd_phone_convert` (hand-parsed --dry-run, --local-area-code NNN / =NNN, -h; order: help, parse, need_root, marker, area code, service check (skipped on --dry-run), `run_flyway("validate")`, backup warning, launch route operator-command with deployed_prefix, counts-only summary). Registered in cli._VERBS + _USAGE block. CONVERT_VERB removed; warning text byte-identical. Follow-ups: byField/notStored malformed -> die; feature() silent on FileNotFoundError, warns (no detail) on other OSError; tests for missing WEB-INF/lib, blank prefix, version != 1, non-dict section.

TDD: tests were added after the implementation was drafted; RED shown by stashing carlos_ctl/ and running `python3 -m unittest tests.test_phones`: FAILED (failures=3, errors=11) (cmd_phone_convert missing, no malformed die). GREEN with source restored: Ran 30 tests OK. Full suite: 2315 tests OK (skipped=247); ruff clean (two F541 fixed).

Files: carlos_ctl/phones.py, carlos_ctl/cli.py, tests/test_phones.py.
Concerns: tests/test_cli_arguments.py not changed (verb takes arguments; no no-arg list entry needed). Service-running refusal text appends "; stop CARLOS before converting (carlos-ctl stop)".
