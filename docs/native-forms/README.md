# Configurable native forms in CARLOS

**Engineering review. No clinical cutover.** The [migration matrix](matrix.md) tracks 61 native destinations. Three rehabilitation forms have a CARLOS read and append path. The other 58 still require host integration. Every form, including the three, requires further evidence before removing its previous implementation. eForms are outside this change.

Read the [verification report](verification.md) for results and limits of the current build.

## Scope and inputs

| Input | Purpose |
|---|---|
| [CARLOS d09ece3](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c) | Unmodified baseline, ON and BC migrations, billing and native form services |
| [carlos-forms 4e00e95](https://github.com/carlos-emr/carlos-forms/tree/4e00e951b3712d00ce6b10ed2c6e3e5ab09222bb) | 56 non-Rourke package directories |
| [carlos-forms-rourke 2f09e0c](https://github.com/carlos-emr/carlos-forms-rourke/tree/2f09e0cfa71f7a78ac92e3b96ad7081c494d6f3b) | Five separately licensed Rourke packages |
| OSCAR EMR 19 builds 5036 and 5040 | Original 5036 web application, packaged source resources, ON 5036 and ON/BC 5040 database restores |

The two provincial registries have 150 entries before grouping. There are 55 destinations with a native target and one unresolved BC ECARES registration. The 55 laboratory presets share existing destinations. Add the six direct workflows Internet Access, Satisfaction Scale, Invoice, Counseling, Self Assessment and Rh Immune Globulin. Include suppressed entries when checking a clinic's saved records. Resolve site-defined shortcuts and unmatched registrations during preflight. Keep a historical reader for any local removed form still in use.

Preserve the original **Rourke** chart label, class key, table and links. The 2000 suffix is a directory identifier. The [2006 introduction](../../src/main/webapp/WEB-INF/jsp/form/formRourke2006intro.html) identifies the previous three-guide edition. Its numeric pages and p-prefixed pages have 419 and 400 distinct bindings respectively. Select by verified source and stored page convention. The 2006, 2009, 2017 and 2020 releases each have independent histories. Preserve the different 2009 OSCAR page III background. The installed OSCAR 5036 application has no native 2020 route.

Public distribution of a package grants no additional rights to use its clinical material. Keep applicable notices, clinical terms and version obligations with the data. The project owner confirms authorized historical access and new records for 2017. Verify other edition-specific obligations before any clinical release. Keep the new engine under AGPL-3.0-only with CARLOS Contributors attribution. Preserve copyright and licences on inherited code and dependencies. Complete the combined-distribution and corresponding-source review before merge.

## Runtime and compatibility contract

Use the existing session and the [CARLOS MVC standard](../architecture/mvc.md), [typed persistence migration](../form-persistence-migration.md), [submission guard](../form-submission-guard.md) and [layout guidance](../oscar-to-carlos-bootstrap-conversion.md). There is no second service, cross-application session, activation code or clinician configuration screen.

1. Keep the chart URI, existing launch parameters, eligibility, item order, quick links, appointment context and window dimensions. Resolve both the initial gated GET and the post-save forward. Retain the normal chart-refresh interstitial. Recheck the authenticated actor, provider, patient, access to the requested version and operation on the server.
2. The registry maps a host-owned route to an approved version and definition digest. Read a local absolute root from `carlos.forms.root` or the `structured_forms_root` CARLOS property. Install one directory per selected package. With neither the root nor a supported package present, an existing route continues through its previous handler. Bad installed files produce an explicit error. A package that disappears after successful resolution in that JVM is an error. On restart preflight must independently compare the intended deployment and historical inventory to the installed set.
3. The loader rejects extra files, unsafe paths, symlinks, oversized content, unknown schema properties, duplicate keys, bad hashes and unresolved references. A manifest proves file consistency. Verify release provenance independently. Only the currently pinned layouts may enter the mounted writer. Storage, route and workflow sidecars are engineering inventories. They do not supply executable classes, queries or permission decisions. Add typed readers and explicit capability validation before using them at runtime.
4. The service loads a new-record prefill or the exact historical version. Its assembler creates an immutable page model. The JSP uses shared Bootstrap and Font Awesome, escaped data attributes and integrity-pinned same-origin JavaScript. Keep shared chrome outside the legacy sheet. Implement exact original keyboard order, spacing, colour, print geometry and accessible labels for each form. No migration badge, licence prompt, extra button or alternate menu path should appear.
5. The application revalidates submitted fields, patient scope, immutable metadata, lengths, formats, action and the opening fingerprint. The current rehabilitation writer issues a bounded single-use editor ticket in the existing session. Under a patient lock it detects intervening saves and appends through the existing typed DAO. Legacy values retain NULLs, conflicting selections and unrecognized flags unless explicitly replaced. Reread on commit failure or conflict. Never display success after partial work.
6. The current ticket is a replay guard. For durable recovery after a lost response, add a transactional receipt tied to the actor, request, form, patient and digest. Reuse the result on exact retry and reject changed input. Attach site, program and encounter where applicable. Keep independent author drafts private. Queue external effects from committed events and retry delivery independently of form saves. Complete these checks before clinical use.

## Execution order

| Batch | Work and required checks |
|---|---|
| 1. Three mounted workflows | Walk, Internet Access and Treatment Preference. Validate both entry points, retained Study ID, exclusive groups, decimal fields, confirmation, view mode and browser printing. Pin any verified historical presentation by source. Prevent unrecognized inputs from entering the legacy writer. |
| 2. Remaining 15 rehabilitation forms | Review data-backed scoring and ranges per form. Add validated calculations, helper images, per-page navigation and action-specific prompts. Preserve historical score precision and missing markers. Avoid adding questionnaire-specific logic to JSPs. |
| 3. Five Rourke editions | Connect approved table and flag adapters. Reconcile every historical row and bound note. Test age and gestational calculations, units, visit dates, notes, vaccination state, graph links, measurements and selected-page reports. Verify each output slot with distinct test marks, including blanks, text overflow and Unicode. |
| 4. Other 38 native workflows | Use the matrix to assign typed read, append, update, print and side-effect adapters. Cover pregnancy and newborn subpages, lab presets, legal forms, direct workflows, medication reconciliation, referral and billing context. Exercise records for each variant, locale and source schema. No generic SQL assembled from package fields. |
| 5. Per-form retirement | Rehearse deployment, history and rollback with all earlier steps green. Remove the replaced implementation only after coverage is complete. Repeat tests with its old entry code absent. |

The 38 original layout extractions support inspection and exit. Conditional blocks, dynamic lookups, aliases and print actions require individual review. For example, the WCB injury selector uses BC lookup data and the 2010 lab letterhead uses the authorized provider and program list. Never populate these from another patient or a static example. Rourke and the remaining study definitions have additional controls in the renderer. Their mere presence cannot make a screen a safe writer.

## Confirmed issues and open decisions

- Walk previously lost the part of an entered comment after a double quote on display and print. Preserve the entire value in HTML attributes, SQL and PDF. Keep checkbox selection semantics separate from text escaping.
- Preserve 107 explicit blank checklist choices. Avoid selecting the first clinical status for a blank row. Verify the 20 and 42 repeated growth rows and all 20 INR rows.
- Map the CHF emergency visit and challenge controls to their actual historical column spellings. Three medication choices in both original systems show a different string from their underlying value. Keep both strings for clinical review and suspend promotion of that picker. Do not infer a dose or modify past records.
- Verify actual Jasper page selection. Reject unknown or mixed editions. Distinguish a report error from a completed save. The 2017 route now uses the tested CARLOS report helper. Its correction addresses resource lookup and propagated failures. Complete PDF coordinate comparisons and action tracing for all editions.
- Fixes shared with OSCAR must have an original failing fixture, a corrected reference, explicit rationale and a test for every unaffected value. An unreviewed difference in clinical meaning blocks that form.

## OSCAR 19 and carlos-ctl

1. Add an exact, read-only inventory of table names, columns, character sets, widths, primary keys, actual contents and relation counts by province and version. Check history-only tables, XML archives, flags, measurements, attachment links and clinic overrides. Compare against the reviewed packages. Report missing parents, orphan children, duplicate keys, unknown editions and transfer conflicts without logging patient data. Archive-only handling does not satisfy live access.
2. In CARLOS, extend the generated migration classifications and matching preflight profile. In carlos-ctl, consume the matching profile during staging. Require `formRourke2017` and the matching `form_boolean_value` records together whenever present. Preserve unrelated flag owners. Validate the BCAR 2020 parent, Data and Text set together. The current CARLOS Ontario fixture lacks those three tables. Do not create an unverified replacement for the missing invoice table.
3. Retain original IDs, patient ownership, provider, dates, nulls, flag identities, zeros, blank values and edited order. Existing rows remain in their original storage. Profile comparison found 288 BC Rourke 2009 source-only columns and 557 possibly narrowing text mappings across five tables. Compare actual values without truncation. Retain every unmapped value and require a tested live reader for it. Never collapse conflicting flags into an arbitrary choice. Confirm a transactional strategy for MyISAM and Aria before multi-table writes.
4. Add verified resumable copy checkpoints with count and keyed value checks at every boundary. Stop on missing or extra rows and non-preserving coercions. Simulate interruption between a parent and its related data. Retry from a consistent snapshot and verify unchanged prior versions, no duplicates, correct next IDs and no orphan flags. Compare decoded values as well as bytes where encoding differs.
5. Run a complete P0–P7 clinic rehearsal on synthetic copies. Verify both chart and report access post-import, then append one changed field and compare all untouched data. Restore backup to a clean system and repeat. Check intended package inventory, exact releases and history readability during upgrade and health checks. There is no licence activation command. This branch contains the design and test evidence. It does not change the installed importer.

The [five-profile storage test](storage/README.md) exercises cloned MariaDB tables and common columns. See [results](storage/results.json) for exclusions. It cannot establish CARLOS importer success. [Form v2](v2/README.md) is a separately tested design for new instances. Keep existing instances in legacy mode permanently unless a later, explicit and reversible migration is approved.

## Verification and retirement gate

Build with the repository's Java 25 and Maven environment. In the following example `FORMS` and `ROURKE` are clean checkouts at the pinned revisions and `STAGE` is a new throwaway directory. Use the complete stage only for offline qualification. Keep review data away from production.

```sh
set -eu
STAGE=$(mktemp -d)
for root in "$FORMS" "$ROURKE"; do
    for dir in "$root"/*/; do
        test -f "$dir/manifest.json"
        test ! -e "$STAGE/$(basename "$dir")"
        cp -R "$dir" "$STAGE/"
    done
done
# The matrix fixes the expected names independently of the staged content.
ids=$(sed -nE 's@^\| \[.*\]\(https://github.com/carlos-emr/[^/]+/tree/[a-f0-9]+/([^/)]+)\).*@\1@p' docs/native-forms/matrix.md)
test "$(printf '%s\n' "$ids" | wc -l)" -eq 61
lib=$(echo target/carlos-*/WEB-INF/lib)
java -cp "target/classes:$lib/*" scripts/VerifyNativeForms.java "$STAGE" $ids
node --test scripts/native-form-integrity.test.cjs
npm run test:structured-forms-playwright
node scripts/native-form-packages-playwright-checks.cjs "$FORMS" "$ROURKE"
bash scripts/native-rourke-roundtrip.sh "$ROURKE"
```

For the mounted candidate test, stage just `2minwalk`, `internet-access` and `treatment-preference` in an isolated read-only directory outside the application. Point the test JVM to it. Use `-Dcarlos.forms.test.root` for the mounted JUnit checks, independently of the running application's `-Dcarlos.forms.root`. No settings on a working clinic need to be changed for these tests.

For each row, collect original and corrected screenshots at matching dimensions, keyboard traces, permission and stale-tab results, create/save/exit/view histories, source-specific print outputs, SQL before and after, action and audit counts, interrupted-save evidence, restart and recovery results. Test new and historical charts side by side with two patients and two providers. Include missing, unreadable, corrupted and wrong-edition packages. Require clinical review of every intentional difference.

When a row passes, trace all consumers of its Java writer, JSPs, translations, assets and report templates. Remove only superseded files after tests prove the same launch paths and storage contract with those files absent. Keep the compatibility routes and the previous corrected build, package hashes and database backup. Drain in-flight writes, reconcile receipts and test opening records from both sides of the switch on rollback. A writer known to discard data is never a rollback target.
