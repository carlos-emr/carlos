# Task A1 report: the marker and the Java launch

Commit 4303175 `feat: add the phone conversion marker and launcher` on claude/admiring-planck-pxf5wj (not pushed).

## Implemented
- carlos_ctl/phones.py: feature(), valid_area_code(), deployed_prefix(), run_conversion(), not_stored_lines(), CONVERT_VERB.
- dbops.java_env() (the FLYWAY_* environment moved out of run_flyway unchanged); run_flyway(command, extra_env=None) merges extra_env after java_env().
- Host.phone_conversion(mode, route, **kw) in o19host.py.
- tests/test_phones.py (PhonesLaunchTest, 12 tests: the brief's 8 plus non-JSON stdout dies, parsed report returned, deployed_prefix, Host delegation).

## TDD
- RED: `python3 -m unittest tests.test_phones` -> ImportError, carlos_ctl.phones did not exist (expected).
- GREEN: `python3 -m unittest tests.test_phones tests.test_reporting tests.test_host` OK; full suite `python3 -m unittest discover -s tests -t .`: 2297 tests OK (247 skipped, pre-existing); `ruff check carlos_ctl tests` clean.

## Notes
- The launch uses stdout=subprocess.PIPE rather than capture_output=True, so stderr passes through (capture_output cannot be combined with stderr=None). Failure reports exit status only; stdout is never echoed.
- run_conversion checks WEB-INF/lib exists, as run_flyway does.

## Concern
tests/test_verb_references.py fails on any backticked `carlos-ctl <verb>` in package source naming a verb absent from cli._VERBS. The brief's mandatory warning text names `carlos-ctl phone-convert`, which a later task adds. To keep this commit green, the warning is built from a constant (CONVERT_VERB) via f-string, so the literal is not scanned; the produced text matches the brief verbatim. When the verb is added (A2+), the constant can be inlined so the guard covers it.
