# Task A5 report: the import's verification is told what the phone step did

Status: DONE_WITH_CONCERNS. The concerns are interface additions and one rule the contract does not state. The R5 fallback was not needed.
Commit 15159f8 `feat: verify the import's phone conversion against its archive`, on branch claude/admiring-planck-pxf5wj in /home/user/carlos-ctl. Not pushed.

## What was implemented

- **Pair form of `post_copy`** (`o19etl.post_copy_expr`, type `PostCopy`). A replacement can be a bare expression, which keeps the table's condition as before, or a `(condition, expr)` pair, whose own condition decides that column. `copy_value_mismatch_sql` uses the helper. The `document` use is unchanged: it is still a bare expression, and the SQL produced is identical.
- **Merge class.** `merge_content_parity(..., post_copy=None)` passes each table's entry to `_merge_table_parity`. That passes it to `merge_seed_change_sql` (expected `p.col`), `merge_appended_mismatch_sql` and `clinic_wins_mismatch_sql` (both expect `written_expr`). The ok lines say "…, or its documented post-copy change" / "apart from the documented post-copy changes". `property` is checked against the archive and is not excused. **R5 fallback not used.**
- **`o19etl.value_check_entry`.** The entry preparation that `copy_content_parity` and `merge_content_parity` each held a copy of is now one function. The phone originals check uses the same function, so all three model the same write. Behaviour is unchanged.
- **Rows.**
  - `APPENDED_ROW_KEYS["demographicExt"] = ["id"]`.
  - New `appended_twinless_predicate`.
  - `appended_row_count_sql(..., unless=)` replaces A4's `keys=`. The SQL for the roles tables is byte-identical.
  - `row_parity(..., appended_where={table: (step, predicate on d)})`. Every twinless row must satisfy the predicate. The ledger-mismatch message names the step ("phone conversion ledger"); the roles message is unchanged.
- **`phones.py`** (new: SQL builders and checks; no value is ever read into Python or reported):
  - `table_fields` merges the marker's sections per table. It refuses (`ValueError`) a key/value table carlos-ctl has no columns for, and refuses the value column being named twice.
  - `post_copy(section, run_id, arch_table, *, dst_schema, dst_keys, dst_info)` builds one pair per contact, whole and notes column, plus one pair on the value column of a key/value table. That pair matches `field_name` to the row's own key, restricted to the keys the marker names. The archive row is read by `run_id`, `table_name`, `field_name` and `row_key`, compared first under the archive's collation (so the `(run_id, table_name, field_name, row_key)` index is used) and then byte for byte. The replacement is `value_after` under an explicit `utf8mb4_bin` collation, so a `CASE` that mixes it with latin1 staging or another collation never raises an illegal-mix error.
  - `archived_original_mismatch_sql(table, entry, src_schema, dst_schema, run_id, *, section, key, src_cols, dst_cols, repaired, archive_schema)` counts the run's rows whose `value_before` is not exactly the expected value (`BINARY CONVERT … <=>`, so a trailing space counts):
    - copy class: the expected value is `written_expr` over the staged row with that key, and for a key/value table the staged row must also hold the archive row's key;
    - `property`: the pre-merge snapshot's value for a seed row, and the merge's expression over the staging row the id map pairs it with for an appended row;
    - a row with no staged counterpart expects NULL, which is right for a `note-added` row of a newly created comment.
  - `archived_original_parity` runs the originals check over every marker table and also checks "one row per column value per run". A table whose run rows cannot be compared (not staged, not copied or merged) is a mismatch.
  - `added_row_predicates`: an added row's `key_val` must be in `added_row_keys`, compared byte for byte; a NULL key is refused.
  - `added_note_parity`: the twinless `phoneComment` rows must pair one for one (by `row_key`) with the run's `note-added` rows whose `value_before` is NULL. The finding gives both counts.
  - Removed A4's `phones.ADDED_ROW_KEYS`.
- **`o19import`:**
  - `_phone_verification(ctx, phase)` returns nothing unless the phase is P7 and the ledger records `phones` done.
  - When the ledger records the step done but the marker is gone, or the ledger is malformed, verification fails with a "phone conversion" line. It does not quietly fall back to today's checks.
  - `_row_parity` adds the phones `appended` to the roles count and passes `appended_where`.
  - `_phone_value_checks` adds the phone `post_copy` (refusing a table that already has one), runs the originals and added-notes checks as structural findings (not waivable through `--accept content-migration`), and passes `post_copy` to the merge check.
  - `run_phones` now counts with `appended_row_count_sql(table, STAGING_SCHEMA, target)`, the same count P7 makes.
- **Unchanged without a done step.** An import without the marker, or without a done `phones` phase, gets: P4 `post_copy` `{}` (or `document` only), merge `post_copy=None`, the roles `appended` only, and `appended_where=None`. This is pinned by the wiring tests.

## APPENDED_ROW_KEYS reconciliation

There is now one source of truth: `o19etl.APPENDED_ROW_KEYS["demographicExt"] = ["id"]`. The A4 ledger count (`run_phones`) and P7's `row_parity` both call `appended_row_count_sql` without keys, so the two cannot disagree. A4's `keys=` parameter and `phones.ADDED_ROW_KEYS` are removed.

Why `id` and not A4's `(demographic_no, key_val)`: `demographicExt` keeps older rows of a key (plan B26, "the latest row decides"). A natural key could therefore find a staging "twin" for a row the step added, and the count would come out short. A fresh AUTO_INCREMENT id never has a twin in an id-intact copy.

The rule A4's natural key expressed (added rows carry only phone keys) is now explicit in `appended_where`. Pins updated:
- `tests/test_roles.py`: the set now includes `demographicExt`, and only the roles tables must be in `ROLES_STEP_TABLES`.
- `tests/test_phones_import.py`: the call has no `keys=`, and the count SQL is exact and by id.

## Tests and results

New `tests/test_phones_mariadb.py`:
- `PhoneVerificationMariadbTest`, 13 live tests. They use uuid schemas, register the DROP before the CREATE, use latin1 staging and a utf8mb4_unicode_ci target with a utf8mb4_general_ci key column, and play the step by SQL.
  - It has all 8 brief rows.
  - It also has 5 extra tests: only this run's rows are read; `left` is expected unchanged; a key/value original must name its own key; added comments pair with the archive's new notes; a converted seed `property` row is checked.
- `PhoneVerificationWiringTest`, 7 tests: P4 and P7 wiring, no done phase, no marker, marker gone while the step is done, malformed ledger, roles plus phones appended.
- `PhoneVerificationSqlTest`, 10 tests: builder contract and refusals.

Other new cases:
- `tests/test_etl_sql.py::TestPostCopyPairs`: 6 tests on the pair form.
- `tests/test_merge_content_parity.py::TestPostCopyInTheMerge`: 4 tests.

Full suite runs:
- without the socket: Ran 2411, OK (skipped=265);
- with `CARLOS_TEST_MARIADB_SOCKET`: Ran 2411, OK (skipped=117);
- `ruff check carlos_ctl tests`: All checks passed;
- with `CARLOS_SRC=/home/user/carlos-release`: only the two known failures, `test_manifest_loader` and `test_sql_escape_contract`.

No `phones_verify_*` schemas were left on the server.

## TDD evidence

- **RED.** I wrote the live test file first. `CARLOS_TEST_MARIADB_SOCKET=/tmp/claude-0/s/554167326118/scratchpad/mariadb/run/mysqld.sock python3 -m unittest tests.test_phones_mariadb -v` gave `Ran 19 tests … FAILED (errors=19)`. The errors were AttributeErrors: `phones.post_copy` (15), `o19etl.value_check_entry` (2), `phones.added_note_parity` (1), `phones.added_row_predicates` (1). This is the expected failure: the interfaces did not exist yet, and the fixture set-up (schemas, copy, archive, played step) built cleanly on the live server. The output is saved at `/tmp/claude-0/s/554167326118/scratchpad/a5-red.txt`.
- **GREEN.** The same command gave `Ran 19 tests … OK`, saved at `/tmp/claude-0/s/554167326118/scratchpad/a5-green.txt`.
  - On the first GREEN run, one wiring test failed because of the test's own stub: it returned shared lists that `_row_parity` extends. I fixed the stub.
  - I later added the collation-mix column and the non-live builder tests; the file now has 30 tests, all OK.
- **Index check.** EXPLAIN on the generated SQL shows the archive lookups using `run_field` (ref const,const,const,func) and the staging lookups using `eq_ref PRIMARY`.

## Files changed

- /home/user/carlos-ctl/carlos_ctl/o19etl.py
- /home/user/carlos-ctl/carlos_ctl/o19import.py
- /home/user/carlos-ctl/carlos_ctl/phones.py
- /home/user/carlos-ctl/tests/test_phones_mariadb.py (new)
- /home/user/carlos-ctl/tests/test_etl_sql.py
- /home/user/carlos-ctl/tests/test_merge_content_parity.py
- /home/user/carlos-ctl/tests/test_phones_import.py
- /home/user/carlos-ctl/tests/test_roles.py

## Self-review findings and concerns

1. **Interface additions beyond the brief's signatures.**
   - `phones.post_copy` takes required keyword-only `dst_schema`, `dst_keys` and `dst_info`: the archive table has to be schema-qualified, the primary key has to come from introspection, and the archive's collation is needed to match without an illegal-mix error.
   - `archived_original_mismatch_sql` takes keyword-only `section`, `key`, `src_cols`, `dst_cols`, `repaired` and `archive_schema`.
   - Also new: `row_parity(appended_where=)`, `value_check_entry`, `appended_twinless_predicate`, `phones.archived_original_parity`, `phones.added_row_predicates`, `phones.added_note_parity`.
2. **Conditions read the live row `d.<pk>`, not `s.<pk>` as the brief writes it.** The archive names the target row. In the copy class `d` is the id-intact twin of `s`, so the result is the same. In the merge class `s.id` is not the live id (the merge renumbers the clinic's rows), and the seed check has no `s` at all. This is what lets `property` be checked rather than excused.
3. **Kinds `left` and `noted` give no "after" expectation.** The spec's kinds table says their value is not changed, so the check keeps expecting the copy's own value, whatever `value_after` holds. The contract does not define `value_after` for these kinds. If B25/B27 writes `value_after = value_before` for them, the result is the same either way. This is pinned by `test_a_left_value_is_expected_unchanged`. B27's step 4 should run these live tests against the real CLI, as planned.
4. **Strict originals.** An archive row of the run whose target row has no staged counterpart must have a NULL `value_before`. This is true today: the break-glass admin row has no contact values, and added comments archive a NULL "before". An archive row for an unstaged or unmanifested table fails verification. A conversion that archives seed rows of a table the import never touched would therefore fail P7 loudly. The migration converts the seed before the import, so this should not happen.
5. **`APPENDED_ROW_KEYS` now includes `demographicExt`.** This also widens the keyless-multiset path (`copy_multiset_parity(allow_appended=True)`) for `demographicExt`. That path runs only if the target table has no primary key, and CARLOS's table has `id`. Without the marker, `row_parity` behaves exactly as before, because `appended` holds no `demographicExt` count.
6. **Size of `phones.py`** (+445 lines, most of it docstrings). The growth in `o19etl` is small, and the duplicated entry preparation is now a single function.
