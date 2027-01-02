# Configurable native forms in CARLOS

**Form-independent generic engine (`io.github.carlos_emr.carlos.form.engine.*`).** See the [engine handoff](engine-handoff.md), [acceptance protocol](engine-acceptance.md), [specification](spec/README.md), and [61-workflow worklist](engine-workflows.md). The generic engine supports JSON-only package installation, generic and mapped/continued storage (`common/V1.0.59.104__native_form_store.sql`), eChart notices for inaccessible history, dedicated read-only FHIR export (`FormLifecycle.export`), and an acyclic subpackage architecture (`contract`, `status`, `plan`, `expression`, `spec`, `compiler`, `store`, `catalog`, `availability`, `history`, `operation`, `lifecycle`, `report`, `web`) with zero Spring `@Lazy` proxies.
**[Release qualification in progress](release-2026.08.md).** The synthetic catalogue contains 60 candidate workflows. The earlier Rourke 2009 Ontario and BC pilot (now retired in favour of the generic engine) ran in a separate copy of CARLOS. See the [49-workflow trial](release-trials.md) for save, reopen and migration results. On `claude/fervent-wozniak-c3t9dk`, the owner overrode the earlier legacy-form parity hold for 99 covered hardcoded JSP forms (see [Legacy JSP form retirement decision](#legacy-jsp-form-retirement-decision-claudefervent-wozniak-c3t9dk) below); the three uncovered clinical forms remain kept. This work excludes eForms.

See the [FHIR definition and required layout](standards.md), [per-form specifications](specifications.md) and [every Rourke 2017 and BC-AR 2020 screen](visual-parity.md). The data repositories contain 61 primary Questionnaires and six alternate presentations. Historically none was cleared for retirement prior to the owner decision recorded below.

For the existing candidate, see the [implementation and acceptance plan](implementation.md), [61-form capability review](capabilities.md), [JavaScript dependency audit](dependencies.md) and [migration matrix](matrix.md). The [2017 visit grid](rourke-2017.md) and [six BC antenatal screens](bc-ar-2020.md) have separate storage and print checks.

The [earlier qualification report](qualification.md) covers the first twelve forms. The [earlier verification report](verification.md) records the initial three-form baseline.

See the [Stable 2026 differences register](stable-2026-differences.md) for confirmed defect corrections, restorations of working behaviour, unresolved differences and the 61-workflow screen inventory.

## Legacy JSP form retirement decision (`claude/fervent-wozniak-c3t9dk`)

On `claude/fervent-wozniak-c3t9dk`, the owner overrode the earlier legacy-form parity hold and retired **99 covered legacy hardcoded form JSPs** (plus their orphaned CSS/JS assets and retired controllers, services, and `Frm*Record` classes) onto `form/engine` with `carlos-forms` and `carlos-forms-rourke` packages installed via `carlos-ctl forms install`.

- **Uninstalled and retired requests (`RemovedForms`):** requests targeting uninstalled package-backed forms or retired legacy form addresses and save/workflow/print POSTs are answered cleanly by `io.github.carlos_emr.carlos.form.engine.web.RemovedForms` with an **HTTP 503** explanation (`FormExplanation.of(...)` / `FormExplanation.notSaved(...)`), recorded via `FormAudit.Event.UNAVAILABLE`. No PHI or raw caller input is reflected; only registered site form labels or inventory source keys are resolved.
- **14 files kept under `WEB-INF/jsp/form/`:**
  - **3 uncovered clinical forms (4 JSPs):** `formDischargeSummary.jsp` and `formDischargeSummaryPrint.jsp`, `formcounsellorassessment.jsp`, and `formreceptionassessment.jsp`.
  - **4 support JSPs:** `formSaved.jsp`, `formselect.jsp`, `formXmlUpload.jsp`, and `formXmlUploadSuccess.jsp`.
  - **6 generic engine templates (`form/engine/**`):** `export-forms.jsp`, `form.jsp`, `handlers.jsp`, `history.jsp`, `printed-end.jspf`, and `unavailable.jsp`.
- **Kept static stylesheet:** `form/bcArStyle.css` remains under `src/main/webapp/form/` because `WEB-INF/jsp/admin/securityupdatesecurity.jsp` still loads `<carlos:stylesheet href="/form/bcArStyle.css"/>` (`arStyle.css`, `form-completion.js`, `formcounsellorassessment.css`, `print.css`, and `VTForm.xml` also remain under `src/main/webapp/form/`).
- **Kept pure-JPA storage classes pending CI test removal:** `BCAR2020FormSaveService`, `Growth0To36FormService`, `Growth0To36FormValues`, `RehabStudyFormService`, `RehabStudyForms`, `RehabStudyFormType`, and `RehabStudyFormValues` remain temporarily until an owner patch removes the three pinned legacy-writer MariaDB tests from `.github/workflows/maven-project.yml` and `scripts/ci/verify-mariadb-dao-reports.py`. `FormBPMHDaoPersistenceIntegrationTest` stays because it tests the kept `FormBPMH` entity and DAO.
- **QA holds unchanged:** Classic Chart (`CaseManagementView.jsp`), Legacy Rx (`rx/*`), Legacy Schedule (`provider/*` / `schedule/*`), BC `billing` table (`Billing`/`BillingDao`), InboxHub plus the 13 shared `oscarMDS/` pages and shared `mds/` infrastructure, and `mcedt/mailbox/` remain kept.

## Scope and inputs

For native-form comparisons, **OSCAR 19** means **OSCAR 19 Stable 2026**, build **5040**, from [stable commit b425be066fa](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) dated 13 June 2026. Record the application build and database profile separately. Earlier 19.5036 runs, including runs on a 5040 schema, provide historical comparisons only. A claim about Stable 2026 requires a matching application build.

| Input | Purpose |
|---|---|
| [CARLOS d09ece3](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c) | Unmodified baseline, ON and BC migrations, billing and native form services |
| [carlos-forms 91456a4](https://github.com/carlos-emr/carlos-forms/tree/91456a4c82d50e72df1510c2b43bac44818415e5) | 56 non-Rourke package directories |
| [carlos-forms-rourke 6eaf92d](https://github.com/carlos-emr/carlos-forms-rourke/tree/6eaf92d4b97bdfc32ecc1fd0df931f6353db48a2) | Five separately licensed Rourke packages |
| OSCAR 19 Stable 2026 | Reference source, native JSPs, report resources and Ontario and BC database profiles |
| OSCAR EMR 19.5036 | Earlier browser captures and imported records retained for regression testing |

The two provincial registries have 150 entries before grouping. There are 55 destinations with a native target and one unresolved BC ECARES registration. The 55 laboratory presets share existing destinations. Add the six direct workflows Internet Access, Satisfaction Scale, Invoice, Counseling, Self Assessment and Rh Immune Globulin. Include suppressed entries when checking a clinic's saved records. Resolve site-defined shortcuts and unmatched registrations during preflight. Keep a historical reader for any local removed form still in use.

Preserve the original **Rourke** chart label, class key, table and links. The 2000 suffix is a directory identifier. The 2006 introduction page identified the previous three-guide edition. Its numeric pages and p-prefixed pages have 419 and 400 distinct bindings respectively. Select by verified source and stored page convention. The 2006, 2009, 2017 and 2020 releases each have independent histories. Preserve the different 2009 OSCAR page III background. Neither OSCAR 19 Stable 2026 nor the earlier 5036 build supplies a native 2020 route.

Public distribution of a package grants no additional rights to use its clinical material. Keep applicable notices, clinical terms and version obligations with the data. The project owner confirms authorized historical access and new records for 2017. Verify other edition-specific obligations before any clinical release. Use AGPL-3.0-or-later for original CARLOS engine code and GPL-3.0-or-later for adaptations of GPL code, with attribution. Preserve copyright and licences on inherited code and dependencies. Complete the combined-distribution and corresponding-source review before merge.

## Runtime and compatibility contract

This section describes the adapter-based candidate. The [new handoff](engine-handoff.md) supersedes the adapter requirement and earlier migration order for the next implementation.

Use the existing session and the [CARLOS MVC standard](../architecture/mvc.md), [typed persistence migration](../form-persistence-migration.md), [submission guard](../form-submission-guard.md) and [layout guidance](../oscar-to-carlos-bootstrap-conversion.md). There is no second service, cross-application session, activation code or clinician configuration screen.

1. Keep the chart URI, existing launch parameters, eligibility, item order, quick links, appointment context and window dimensions. Resolve both the initial gated GET and the post-save forward. Retain the normal chart-refresh interstitial. Recheck the authenticated actor, provider, patient, access to the requested version and operation on the server.
2. Require the [CARLOS v1 Questionnaire profile](standards.md#carlos-specification-v1) (`status` `"draft"` or `"active"`, boolean `experimental`) on every active primary and alternate layout. Host policy (`policy.json`) binds each installed package to a trusted full manifest digest and explicit grants (`operations`, `settings`, `sources`, `addresses`, `names`) outside the package root. A required missing package, mismatched digest, unsupported profile, or missing referenced release fails explicitly. See [specification](spec/README.md) and [installation and preflight](implementation.md#installation-historical-access-and-rollback).
3. Verify the full package inventory, strict schemas, translation keys, bounded layout options and field interactions. The first rule profile uses strict typed JSON Logic expressions for conditional completion. Explicit scoring and approved clinical operations are separate reusable components. A data file cannot install JavaScript, select a Java class or construct a query.
4. The service loads a new-record prefill or the exact historical version. Its assembler creates an immutable page model. The JSP uses shared Bootstrap and Font Awesome, escaped data attributes and integrity-pinned same-origin JavaScript. Keep shared chrome outside the legacy sheet. Implement exact original keyboard order, spacing, colour, print geometry and accessible labels for each form. No migration badge, licence prompt, extra button or alternate menu path should appear.
5. Check every operation, patient, source and editable field again when saving. Pin the reviewed release and opening fingerprint across multiple windows and live package replacement. For sparse inputs distinguish a missing edit from an explicit false flag or cleared text. Preserve untouched source values, including SQL NULL and absent flags.
6. The durable ledger appends the clinical revision, children, extension notes and receipt within a single transaction. An exact replay recovers the saved result. A modified replay or stale editor fails with a conflict. A verified import can add provenance without rewriting the original record. Generic storage for new forms is provided by `common/V1.0.59.104__native_form_store.sql` and `form/engine/store/GenericStore`.

## Execution order

| Batch | Work and required checks |
|---|---|
| 1. Original installation | Walk, Internet Access and Treatment Preference. Verify the OSCAR Walk edition, historical continuations, quotes, Study ID, conflict checks, source wording and print. |
| 2. Three extensibility proofs | Configure Falls History with the same writer. Use Rourke 2017 for sparse flags, visits and supplemental notes. Use BC-AR 2020 for page-specific and global values, large text, repeated visits and chart imports. |
| 3. Six more questionnaires | Risk Assessment, Satisfaction Scale, HOME FAST, SF-36, Caregiver SF-36 and CES-D exercise immutable demographics, sequential navigation, textareas, page prompts and explicit scoring. |
| 4. Additional workflows | Installed 48 more candidates and exercised the remaining Rourke edition in an isolated pilot. Verify all interactions, calculations, historical bindings, report destinations and rollback. |
| 5. Per-form retirement | Rehearse deployment, history and rollback with all earlier steps green. Remove the replaced implementation only after coverage is complete. Repeat tests with its old entry code absent. |

Review-only layouts can support inspection before clinical writes are implemented. Confirm the original handlers, dependencies, hidden controls, conditional blocks and data model of every form individually. Verify all laboratory presets and all six direct workflows even when multiple variants share a writer.

## Confirmed issues and open decisions

- Walk previously lost the part of an entered comment after a double quote on display and print. Preserve the entire value in HTML attributes, SQL and PDF. Keep checkbox selection semantics separate from text escaping.
- Preserve 107 explicit blank checklist choices. Avoid selecting the first clinical status for a blank row. Verify the 20 and 42 repeated growth rows and all 20 INR rows.
- Map the CHF emergency visit and challenge controls to their actual historical column spellings. Three medication choices in both original systems show a different string from their underlying value. Keep both strings for clinical review and suspend promotion of that picker. Do not infer a dose or modify past records.
- Verify actual page selection and refuse unsupported report operations. The installed Rourke 2017 report uses the reviewed edition’s assets and US Letter coordinates. Show a warning when a populated clinical answer has no printed slot. Confirm every mark against the licensed guide before any clinical cutover.
- Fixes shared with OSCAR must have an original failing fixture, a corrected reference, explicit rationale and a test for every unaffected value. An unreviewed difference in clinical meaning blocks that form.

## OSCAR 19 and carlos-ctl

The [Rourke 2017 and BC-AR 2020 history trial](import-validation.md) checked ten CARLOS revisions against 4,897 original cells. The format 8 transfer also included a supplemental Personal Invoice. All 4,918 original cells matched in both provinces. The following checklist also applies to the remaining workflows.

1. Add an exact, read-only inventory of table names, columns, character sets, widths, primary keys, actual contents and relation counts by province and version. Check history-only tables, XML archives, flags, measurements, attachment links and clinic overrides. Compare against the reviewed packages. Report missing parents, orphan children, duplicate keys, unknown editions and transfer conflicts without logging patient data. Archive-only handling does not satisfy live access.
2. In CARLOS, extend the generated migration classifications and matching preflight profile. In carlos-ctl, consume the matching profile during staging. Require `formRourke2017` and the matching `form_boolean_value` records together whenever present. Preserve unrelated flag owners. Validate the BCAR 2020 parent, Data and Text set together. Flyway supplies any missing BC-AR 2020 tables on Ontario and Personal Invoice on both profiles. Verify any existing site schema before import.
3. Retain original IDs, patient ownership, provider, dates, nulls, flag identities, zeros, blank values and edited order. Existing rows remain in their original storage. Profile comparison found 288 BC Rourke 2009 source-only columns and 557 possibly narrowing text mappings across five tables. Compare actual values without truncation. Retain every unmapped value and require a tested live reader for it. Never collapse conflicting flags into an arbitrary choice. Confirm a transactional strategy for MyISAM and Aria before multi-table writes.
4. Add verified resumable copy checkpoints with count and keyed value checks at every boundary. Stop on missing or extra rows and non-preserving coercions. Simulate interruption between a parent and its related data. Retry from a consistent snapshot and verify unchanged prior versions, no duplicates, correct next IDs and no orphan flags. Compare decoded values as well as bytes where encoding differs.
5. Run a complete P0–P7 clinic rehearsal on synthetic copies. Verify both chart and report access post-import, then append one changed field and compare all untouched data. Restore backup to a clean system and repeat. Check intended package inventory, exact releases and history readability during upgrade and health checks. There is no licence activation command. Use the matching CLI and application packages for these three form families.

The [five-profile storage test](storage/README.md) exercises cloned MariaDB tables and common columns. See [results](storage/results.json) for exclusions. It cannot establish CARLOS importer success. Outside the owner-approved retirement of covered legacy JSP forms on `claude/fervent-wozniak-c3t9dk` (above), keep existing instances in legacy mode permanently unless a later, explicit and reversible migration is approved.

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
java -cp "target/classes:$lib/*" io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain check "$STAGE"/*
node --test scripts/native-form-integrity.test.js scripts/native-form-model.test.js scripts/native-form-runtime.test.js
```

For the installed candidate, stage only the approved entries following the [reproduction steps](implementation.md#reproduce-the-qualification-stage). Use independent stock and candidate databases with synthetic records. Do not upload those databases or session artifacts to the package repositories.

For each row, collect original and corrected screenshots at matching dimensions, keyboard traces, permission and stale-tab results, create/save/exit/view histories, source-specific print outputs, SQL before and after, action and audit counts, interrupted-save evidence, restart and recovery results. Test new and historical charts side by side with two patients and two providers. Include missing, unreadable, corrupted and wrong-edition packages. Require clinical review of every intentional difference.

When a row passes, trace all consumers of its Java writer, JSPs, translations, assets and report templates. Remove only superseded files after tests prove the same launch paths and storage contract with those files absent. Keep the compatibility routes and the previous corrected build, package hashes and database backup. Drain in-flight writes, reconcile receipts and test opening records from both sides of the switch on rollback. A writer known to discard data is never a rollback target.
