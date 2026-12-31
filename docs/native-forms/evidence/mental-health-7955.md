<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# F40 · Mental Health referral, assessment and outcome

[Issue 7955](https://github.com/carlos-emr/carlos/issues/7955) retires the original pages and writer together.
A clinic using this record must approve and install the package before upgrading. Keep the writing releases
available for reprints. The site inventory must cover the existing table and its access rule.
The rehearsal uses synthetic records and temporary grants. Clinical, rights and site approval remain with the
package reviewers and the clinic. Mental Health Act Forms 1, 14 and 42 are independent.

## What was exercised

The external input was [mental-health 3.0.1](https://github.com/carlos-emr/carlos-forms/tree/c9ded8d1cd87e517c494130d3d02c31d00889353/authoring/mental-health)
with manifest SHA-256 `b05440349e200c2a3a1a849739374ec3beeedb33df3e19cf20bfa40e3c566f50`.
The Ubuntu 26.04 run used Java 25 and MariaDB 11.8 with the common and provincial migrations through
1.0.59.134. A second run with the writer protection from #7963 and migrations through 1.0.59.135 (ON)
and 1.0.59.136 (BC) gave the same results. Each cell below gives the saved row or revision reopened from chart history and printed.
The test reads each rendered PDF with PDFBox and repeats the print after restoring the generation.

| Province | Storage | Referral | Assessment | Outcome |
| --- | --- | --- | --- | --- |
| ON | Existing table | 3 | 4 | 5 |
| ON | Generic revisions | 1 | 2 | 3 |
| BC | Existing table | 3 | 4 | 5 |
| BC | Generic revisions | 1 | 2 | 3 |

* The Java rehearsal uses the installed catalog, router, storage, lifecycle, history and PDF renderer with
  a simulated user and chart facts. It enables the provincial seed address in the test registry and checks
  the shortcut, saved links, patient lockout, role exclusion, referring provider and saving author. The first mapped record opens Assessment from `assessment/ /`. A change on Outcome
  keeps the blank, 30, 31, 49, 99, nonnumeric answer and Other text on Referral. Generic storage leaves
  the original table empty and has no last-page column. Stage addresses explicitly select their page.
* Each subsequent save supplies only the current stage's fields. All 39 slots and 13 Other texts survive.
  The referring provider retains punctuation in all three PDFs and their reprints. The reports include the assessment and termination dates, specialists and visit count (COR-50).
  The two duplicate labels print with different numbers. Unknown numbers including 99 print with an
  explanation and the rest of the page (COR-215).
* With the folder absent, package removed, invalid CURRENT, or a package present without policy approval,
  the chart retains history with unavailable actions and offers no original writer. A stale original POST
  is covered separately by `Frm2ActionMethodGuardUnitTest` and `RemovedFormsUnitTest`. See also #7947.
  `LegacyPageRedirectFilterUnitTest` checks that all seven original JSP bookmarks carry the patient
  and revision to the extensionless action even when the site has no usable package.
* Headless Chromium uses the real browser runtime with the synthetic HTTP harness. ON and BC each showed
  the warning for TE and cleared it for RO. Mouse and keyboard selected 30 and 31. Three confirmed saves
  retained the comments and provider punctuation on reopen. The print links requested `page1`, `page2`
  and `page3` for the saved record. No page errors occurred (W03). This browser run and the Java exercise
  are separate checks, without a deployed clinic or live patient data.

## Repeat the exercise

From the CARLOS root, point `FORMS` at an absolute checkout of carlos-forms at the commit linked above.
Use a **disposable local MariaDB** with four fresh, empty migrated databases named as below.
The test fixture creates and removes synthetic data and leaves the mapped rows in those databases.
Use a test-only account with rights limited to these databases. Use the repository build prerequisites,
Playwright Chromium and a new temporary directory outside both repositories.

```bash
work=$(mktemp -d)
python3 "$FORMS/conversion/tools/assemble.py" "$FORMS" . "$work/assembled" mental-health --review-grants
python3 scripts/native-forms/acceptance/f40-sites.py "$work/assembled" "$work/sites"
mvn test-compile dependency:build-classpath -Dmdep.outputFile="$work/cp"
for province in on bc; do
    for mode in mapped generic; do
        db="f40_${province}_${mode}"
        java "-Dnative.forms.store.test.url=jdbc:mariadb://127.0.0.1:3306/$db?user=test" \
            -cp "target/test-classes:target/classes:$(cat "$work/cp")" \
            io.github.carlos_emr.carlos.form.engine.lifecycle.F40Rehearsal "${province^^}" "$mode" "$work/sites" || exit 1
    done
done
node scripts/native-forms/acceptance/f40-browser.js "$FORMS/authoring/mental-health"
```

The invalid CURRENT case deliberately logs a generation name error. The local Cloud build used a
temporary Maven configuration excluding unavailable OpenSAML transitive artifacts. The release POM is unchanged.
Run `python3 scripts/ci/check_service_war.py target/carlos-*.war` on the packaged application.

## Reproduce the original list and paper comparison

Use a historical CARLOS tree and [OSCAR 19 at b425be0](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/)
outside this checkout. Set `OSCAR` to the absolute path to that tree. The upstream conversion tests read
OSCAR's original JSPs and compare both sets of numbered files. No current CARLOS resource directory is needed.

```bash
mkdir "$work/prior" "$work/comparison"
git archive 3baad377503818206112c0963c19d6ae5e6ac288 src/main/resources/oscar/form/dataFiles \
    src/main/resources/oscarResources_en.properties src/main/webapp/WEB-INF/jsp/form | tar -xf - -C "$work/prior"
cp -R "$FORMS/conversion/tests" "$work/comparison/"
ln -s "$FORMS/authoring" "$work/comparison/forms"
node - "$work" "$OSCAR" "$PWD" <<'JS'
const [work, oscar, runtime] = process.argv.slice(2);
const originals = work + '/prior';
const originalPages = [originals + '/src/main/webapp/WEB-INF/jsp/form', oscar + '/src/main/webapp/form'];
require('node:fs').writeFileSync(work + '/comparison/local.json', JSON.stringify({originals, originalPages, runtime}));
JS
LABS_BROWSER=1 NODE_PATH="$PWD/node_modules" node --test "$work/comparison/tests/mental-health.test.js"
```

All 200 codes matched in order across the 13 lists. 191 labels matched exactly and nine had only
the documented COR-78 corrections. The comparison of all 39 boxes and the paper checks passed.
The full external suite passed 19 of 21 tests. Two expectations differ from this package and runtime.
A single space counts as an empty slot when choosing a line. The package specifies `overflow: blank`
for an overlong home phone, while the test expects truncation at 40. The Java rehearsal checks that the
overlong phone stays blank. These differences remain for package review.
