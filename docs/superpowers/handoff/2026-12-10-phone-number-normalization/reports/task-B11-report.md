# B11 form validation and archive writer

## Scope

Commit cd2b7901896, “feat: check posted phone values before any is saved”, adds the three form types, the archive row, JDBC writer and transaction-bound DAO, one bean in applicationContext.xml, the thirteen messages in all five bundles, and two test suites. It started from 1171fbb5ab0. The intervening cb7eda8681a records controller decisions only.

The form validator checks the entire request before exposing any setter values, preference change or archive records. It compares against what was shown and uses the existing number and extension readers. Errors identify the submitted controls, with the digit count or caller-supplied notes label as appropriate. The result retains input order. A server typo fix captures the exact posted field and the value for that physical field after an inline extension has been handled. A fix to the separate Ext box records that field independently. Formatting alone produces no archive row.

The JDBC writer uses bound parameters and the caller's connection. Its run marker uses the generated primary key, the contract's three wildcard fields and a database timestamp. Finishing a run updates only a run marker. The DAO requires an enclosing transaction and unwraps its persistence-context EntityManager to Hibernate's Session. It propagates a failed insert, including from a later row in a batch, without including a driver's potentially sensitive diagnostic. The application records table, field and fix only after a successful commit.

## Verification

All Maven commands ran from /workspace/carlos with JDK 25 after sourcing /workspace/.onboarding/activate.sh. Offline dependencies used the workspace Maven cache.

```sh
source /workspace/.onboarding/activate.sh
mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false -Dtest=PhoneFormValidatorUnitTest,PhoneOriginalWriterIntegrationTest test
```

RED before introducing the interfaces into the checkout. Maven failed in test compilation with missing PhoneFormValue, PhoneFormResult, PhoneFormValidator and archive types. No tests executed. Log in /workspace/work/b11-red.log.

GREEN with the same focused command. 28 validator invocations and 4 H2 integration tests passed with zero failures, errors and skips. The integration tests create the archive table using the table definition in V1.0.59.71. They check every value field, generated ids, run detail, missing caller transaction, shared-transaction visibility, caller rollback, a later insert failure, preservation of an explicit physical row key, and a single metadata-only log on commit. The rest of the unit suite covers the message examples including both forms of two area codes, missing number/Ext boxes, the separate Ext spelling fix, unchanged legacy data, explicit creation prefill context, preference conflicts and all-or-nothing refusal. Log in /workspace/work/b11-focused.log.

```sh
read -r b11_suites < /workspace/work/b11-regression-tests
mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false "-Dtest=$b11_suites" test
java /workspace/work/PhoneFormBundleCheck.java
/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check
git diff --cached --check
```

The 34-class run passed all 830 tests with zero failures, errors or skips in 5:24. The Maven log is /workspace/work/b11-regressions.log. Surefire produced a class report for each selection. The selection includes the existing parser, case corpus, fix, take-out, mapping, registry, policy, adapter and key/value suites, plus related contact, demographic and DAO regressions. The suite list is in /workspace/work/b11-regression-tests. The Java bundle check read the brief's exact English strings, loaded each properties bundle and verified MessageFormat substitution in the target locale. All 65 messages passed. The CDS crosswalk passed for 407 fields. The staged whitespace check passed.

## Integration for B12 and B20

- Ordinary writers call PhoneFormValidator.check with FORM. DemographicAddRecord2Action calls checkNewPatient(values, notesBoxLabel) with the clinic prefill as the home field's shown value. The ordinary entry point preserves identical text on an existing chart. Both use the record's actual shown source, including legacy fallback keys. Compare and check all controls before any save, use only result.toStore, and keep the submitted values available to draw a refusal. History still needs the stored values for unchanged fields.
- Number presence and Ext presence are independent. Pass a null extensionPosted for an omitted Ext, an empty string when it was submitted empty, and the actual extensionShown even for an omitted box. A matching omitted extension stays in that field, a conflicting one refuses the request, and a new inline extension stays with the number if the omitted companion is empty. A submitted extension may change even when the number was disabled.
- A single typed preference mark wins over ticks. Two marks, or multiple ticks with no mark, are ambiguous. Emptying a checked number clears the preference. An entirely present, unticked patient group clears it. A partial group with no explicit choice yields no preference update. B12/B20 should compare the actual persisted preference under their existing edit lock, skip a redundant write, and clear a persisted preference when its chosen number is emptied.
- Pass a physical primary key to PhoneOriginalDao.save. A patient key/value extra has its own primary key; one parent id cannot identify every archive target on a mixed form. Either group pending rows by physical key or supply an explicit rowKey on each PhoneOriginalRow. The DAO uses its fallback only for a pending row without a key. Save accepted changes and their archive rows in the same enclosing JPA transaction.
- For provider comments XML and clinic list entries, the B11 result describes a fixed fragment. Its physical column, form input name and (for XML) tag identify it. B12 owns the full column at save time. It must coalesce all of that column's fixes into a single PhoneOriginalRow, with full before/after column values and per-tag or per-entry detail. Construct the full posted original from the posted fragments and preserved surrounding column, and use the actual final column for the after value. When a legacy setter preserves an equivalent stored representation, use what the caller actually persists for the physical archive value. For one-column split controls, B12 must assemble the joined value used for comparison and persistence. Each form-owned fix row remains off the database until the caller has both the accepted change and the physical row key. Send-time fax handling in B15 uses the parser directly.
- The existing handoff assigns bulk coverage floor and release path binding generation to B30. No generated files or workflow changes belong to this commit.

## Self-review

Checked the 15 committed paths against the task brief and inspected the transaction, error and extension-splitting paths, archive metadata and locale arguments. Verified that no changes to the migration, generated material or external tracking were included. No outstanding B11 implementation failures. The integration work above remains assigned to the later tasks.
