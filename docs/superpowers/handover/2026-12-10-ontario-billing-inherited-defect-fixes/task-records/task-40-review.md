# Task 40 review: Ontario bonus indicator template SQL (#7154 D8)

Range reviewed: 8553337247..b0eb6a9001 (one commit, b0eb6a9001). HEAD confirmed at b0eb6a90019f. Read-only review; no test re-run.

### Spec Compliance
- ✅ Spec compliant. Every file and line item in the brief has a matching hunk:
  - Childhood BILL subquery: `childhood_immunization_bonus.xml:332-335`. The join is `ON (boc2.id = boi.ch1_id)`, the WHERE repeats both filters and `GROUP BY boc2.demographic_no` follows. The inner `boc2` block is byte-identical to the base (compared with `git show 8553337247:…`). The drill-down `<version>` (:167) is `12-10-2026`. The indicator `<version>` (:15) stays `11-24-2016` because that section did not change, which is correct.
  - Breast: `breast_cancer_bonus.xml:62` (`IF(dxr.dxresearch_code IS NULL, 0, 1) AS dxexclusion`), :154 and :192 (`OR dxr.dxresearch_code IS NOT NULL`), `<version>` :15 and :113.
  - Cervical: `cervical_cancer_bonus.xml:64`, :155, :192, `<version>` :15 and :113.
  - Colorectal: `colorectal_cancer_bonus.xml:67` (trailing comma kept); the three parameters in both sections (ids, names and values match the brief verbatim); joins :74 and :350; status :250 and :338; Sept 30 colonoscopy :218 and :300; `<version>` :15 and :162.
  - Release note: `docs/release-notes-2026.08.md:1272-1276` repeats the brief's text verbatim and sits under "Reports, charts and local customizations".
  - Test: `ShippedBonusIndicatorTemplateSqlUnitTest` has the four brief tests with the brief's names, `@Tag("unit") @Tag("dashboard")`, extends `CarlosUnitTestBase`, registers both mocks, and loads with `disallow-doctype-decl` and `setProviderNo("999998")`.
- Keep lines hold:
  - No `value=` attribute of an existing parameter changed in any of the four files (checked in the diff). The colorectal codes `555%`, `556%` and `V1005` are the shipped codes, split into three LIKE parameters as D8-1 directs.
  - The status `CASE` order is unchanged in all six status blocks.
  - No `deleted`/`status` filter was added to dxresearch or billing.
- Commit: conventional subject with `#7154 D8`, the exact three-line trailer block, no `-s`, no model name outside the trailer (grep of the changed files).
- Extra, within the "Additional tests" ruling: `ShippedBonusIndicatorBillSubqueryIntegrationTest` (isolated H2, `@Tag("integration")`, not a `*Dao*IntegrationTest`, no skip) and four more unit cases.
- ⚠️ Cannot verify from the diff:
  - The ONLY_FULL_GROUP_BY claim for the childhood drill-down rests on a manual MariaDB 10.11 run with a probe test that was deleted. By inspection, the new BILL table (`childhood_immunization_bonus.xml:322-335`) selects only its group key plus `MAX(...)`, and the inner block does the same, so it is valid under ONLY_FULL_GROUP_BY. The outer drill-down has no GROUP BY, and the other derived tables are aggregated. I agree with the claim, but no automated test enforces it (see Minor 3).
  - The maintainer's dev-database dashboard check is still owed (Task 52).
  - Task 48's D8 row expects the drill-downs to list the V4571 and `5551` patients as "Ineligible". Under the kept status order (D8-2), a dx-excluded patient reads "No Test" with no test (`breast_cancer_bonus.xml:143-144`, `colorectal_cancer_bonus.xml:236-237`) and "Eligible" when screened within the window. Only a non-refused test outside the window reaches "Ineligible". Task 48's fixture must give those patients such a test, or its expected text must change. The controller should check this before Task 48.

### Strengths
- The childhood fix matches the brief and is proven against real data. The H2 test (`ShippedBonusIndicatorBillSubqueryIntegrationTest.java:120-151`) cuts the BILL table out of the actual `DrilldownQueryHandler.buildBoundQuery` output and binds the real parameter slice. It pins four cases:
  - the latest bill wins over an older bill with a higher code;
  - a bill after the cutoff is ignored;
  - a non-immunization line on the same bill (A007A) is never picked;
  - a deleted latest bill is still counted, which is the Keep line.
  RED was shown on the old join (`{102="G840A"}`).
- The colorectal LIKE fix is checked on the bound query in both sections (`ShippedBonusIndicatorTemplateSqlUnitTest.java:117-148`), including that no `${` is left. This proves what JDBC receives, not just the file text. The values are bound, not concatenated.
- The Sept 30 test (`ShippedBonusIndicatorTemplateSqlUnitTest.java:152-160`) counts all three branches in both sections, and the nested-DATE_ADD guard scans every shipped template.
- The Keep pins for every dx and exclusion code in both sections (`:162-181`) caught a real test-side quoting fault during RED, and the report says so openly.
- The implementer's MariaDB before/after table is clear. It names the pre-existing ONLY_FULL_GROUP_BY failures instead of hiding them.
- ONLY_FULL_GROUP_BY for breast, cervical and colorectal is **not made worse**, checked by inspection:
  - Each change swaps one non-aggregated expression over `dxr.dxresearch_code` for another over the same column, in the same SELECT, under the same `GROUP BY d.demographic_no` (breast :62/:108, cervical :64/:108, colorectal :67/:156; drill-downs :154/:192 vs :256, and :250/:338 vs :443).
  - The colorectal join change touches only the `ON` predicate.
  - The Sept 30 change only removes a nested expression.
  - No GROUP BY clause and no select-list membership changed, so the set of columns that ONLY_FULL_GROUP_BY rejects is the same before and after. The implementer's MariaDB run, which fails first on `TRACK.service_code` and `d.last_name` both before and after, agrees.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
1. **Plan-mandated (the brief keeps the `fin.dxexclusion > 0` count terms unchanged).** Files: `breast_cancer_bonus.xml:46-54`, `cervical_cancer_bonus.xml:46-54`, `colorectal_cancer_bonus.xml:51-59`.
   - **The defect.** Now that dx exclusions match, the unchanged count formulas give wrong dashboard numbers for the most common excluded patient: one with no screening test (a V4571 mastectomy patient with no mammogram, a V4577 hysterectomy patient with no Pap). The formulas are:
     - "% Eligible" (shared label "Screening up to date") = `SUM(IF(screened,1,0)) - SUM(IF(excluded,1,0))`
     - "% Ineligible" ("Screening overdue") = `SUM(IF(NOT screened,1,0)) + SUM(IF(excluded,1,0))`
     
     The exclusion term is not conditioned on the patient having been screened.
   - **What this does to an excluded patient with no test:**
     - "up to date" drops by 1, taking another, screened patient's credit;
     - "overdue" rises by 2;
     - "up to date" goes negative when unscreened excluded patients outnumber screened ones.
   - **Worked example.** 10 patients, 6 screened, 1 V4577 patient never screened. Before the fix: 6 up to date, 4 overdue. After: 5 and 5. The correct split is 6 of 9, with the excluded patient left out.
   - **Why it matters.** Before this task the same patient counted once, as "overdue". The fix corrects the excluded-and-screened case but makes the excluded-and-unscreened case worse. That breaks the user's rules ("no errors", "no breaking changes"), and the release note now tells clinics that "diagnosis exclusions now apply".
   - **Pre-existing part.** The same arithmetic already applied to the Q14xA billing-exclusion patients; this task extends it to the dx population.
   - **The report's evidence cannot tell the cases apart.** In its MariaDB table, breast `2/1 → 1/2` gives the same totals whether or not the V4571 patient had a mammogram.
   - **Fix (needs a controller ruling, because it also changes billing-exclusion counting):** count exclusion once and only against the screened count:
     - "% Eligible" = `SUM(IF(screened AND NOT excluded,1,0))`
     - "% Ineligible" = `SUM(IF(NOT screened OR excluded,1,0))`
     
     Or drop excluded patients from both counts. Then add a test that runs the `fin` aggregate on H2 with an excluded patient who has no test.

#### Minor (Nice to Have)
1. **Weak assertion.** `ShippedBonusIndicatorTemplateSqlUnitTest.java:98` uses `contains("ORdxr.dxresearch_codeISNOTNULL")`, which passes if only one of each file's two status blocks (display column and drill-down select) was fixed. Assert a count of 2 with the existing `count` helper, as the Sept 30 test does.
2. **Release note omits a fix.** `docs/release-notes-2026.08.md:1272-1276` (brief-verbatim) does not mention the colorectal "Sept 30" correction, which clinics will see change from 0. Add a clause, for example "and the colorectal Sept 30 column counts colonoscopies".
3. **No automated ONLY_FULL_GROUP_BY guard** for the childhood drill-down. The only evidence is the manual MariaDB run, and H2 accepts non-grouped selects (the test's Javadoc says so, `ShippedBonusIndicatorBillSubqueryIntegrationTest.java:62-66`). This is acceptable under the no-MariaDB-only-test constraint. A cheap text guard would help: in the extracted BILL table, the select list holds only the group key and `MAX(...)`.
4. **Pre-existing failures not yet tracked.** The breast, cervical and colorectal indicator and drill-down queries fail under ONLY_FULL_GROUP_BY (`GROUP BY d.demographic_no` with non-aggregated `TRACK.*`, `d.last_name` and so on; for example `breast_cancer_bonus.xml:108` and `:256`). This task did not cause it, but it is not in the plan's "Out of scope" list (`docs/superpowers/plans/2026-12-10-ontario-billing-inherited-defect-fixes.md:179-190`). Add it to the PR's out-of-scope list and open an issue, since MySQL 8 enables the mode by default.
5. **Unpinned Keep codes.** The Keep pins cover the childhood `serviceCode` and `trackingCode` (`ShippedBonusIndicatorTemplateSqlUnitTest.java:183-191`), but not the breast, cervical and colorectal `serviceCode` and `trackingCode` parameters. The diff leaves them untouched, so there is no risk now; a pin would complete the "all service and tracking codes" Keep line.

### Assessment
**Task quality:** Needs fixes
**Reasoning:** The SQL changes match the brief exactly, keep every clinical code and Keep line, and are well tested, including real bound-query and H2 evidence for the childhood fix. They do not make the existing ONLY_FULL_GROUP_BY failures worse. But with dx exclusions now matching, the brief's unchanged count formulas understate "Screening up to date" and double-count "Screening overdue" for every excluded patient with no test. That is a plan-mandated Important issue, and the controller needs to rule on it before this task can be trusted.
