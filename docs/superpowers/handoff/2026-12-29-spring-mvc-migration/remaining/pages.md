<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Pages that only draw: standard, tools and the portions

Final head: c3544ffb6b0. No patch: nothing is half done.

## What is there
- The standard for a page is `docs/architecture/pages.md`. Read it first, about 15 minutes. It has an example, tables "in the old page / now", and the steps for one page at the end.
- Three pages are finished and can be copied from: `admin/securitysearchresults.jsp` (list), `form/formSF36.jsp` (medical form), `oscarMDS/SelectProvider.jsp` (window and dialog).
- `js/carlosPage.js` binds events (`data-on-click="lab.sign"`), starts parts (`data-start`), sends and gets data, loads parts, cleans HTML that people have written, and talks to the page behind a window.
- `PageSourcePolicyUnitTest` keeps the list `src/test/resources/policy/unfinished-pages.tsv`. It has 1,093 files and only falls, file by file. `JspRenderServer` refuses a drawn page that breaks the policy it declares.
- `scripts/finish-page.js` does the mechanical part. `PageRecording`, `PageComparison` and `scripts/compare-page-look.js` compare a page with the one before.

## What is left: 1,093 files in 123 portions and the shared parts
`page-portions.tsv` beside this note has 1,145 rows, one for each page or part (one page has two). The columns are named in its first line.
1. Take `0-shared-1` first, by one person: 57 parts that pages of several portions include. They must also work in pages that are not finished yet.
2. Then take any portion. One portion is work for one person and one pull request. Twins stay with one person.
3. For each page:
   - Write a page test against the old page and record it (`mvn test -Dtest=XPageTest -Dcarlos.pages.record=<folder>`). `LoginSearchPageTest` is the shortest model.
   - Run `node scripts/finish-page.js <page> --mark "_lab r" --look`. By hand: Java into an `XxxViewModelAssembler` and a record named `page`, scripts into a file, events into `data-on-…`, then `<carlos:scriptPolicy/>`.
   - Record again and compare both folders. Every answer must be `same`, or the pull request says why not.
   - Write the list anew: `mvn test -Dtest=PageSourcePolicyUnitTest -Dcarlos.pages.writeList=true`. It refuses if a count rose.
   - Search `src/test` and `scripts/` for the name of the page, and run what you find.
4. Column "outside callers": installed eForms, form packages and REST answers use these addresses, names and ids. They stay.
5. 18 pages have "no address found" and 10 static pages "no caller found". Prove that nobody uses them, then delete them.
6. 10 pages also become a PDF on the server, among them the Annual forms. Look at the PDF before and after.
7. The visual eForm editor is two portions: `eform-6a` moves its script, `eform-6b` does the rest.

## Not tested, or not to the end
- No browser check ran against a server. Run for the finished pages: `lab-forward-picker`, `detached-delete-forward-favourites`, `legacy-lab-display`, `document-upload`, `inbox-file-forward`, `gap-records-autocomplete-labels`, `document-send-to-mrp`, `document-clinical-followup`, `cml-version-chain`, `rehab-study-forms`, `form-asset-paths`, `form-catalog-smoke`.
- For the list of logins: `security-record-admin`, `admin-security-workflow`, `delegated-admin-boundaries`, `login-mfa`, `admin-password-pin-reset`, `concurrency-security-record`, `phi-in-error-pages`.
- For pages with a small change: `demographic-edit-update`, `contact-external-professional`, `page-health-footer-links`, `about-licence`, `admin-sites-clinic-numbers`, `dashboard-display`, `xss-poison-messenger-consult`, and by hand the configuration of HRM and the editor of messages.
- The three finished pages were compared with the old ones before the last corrections, not after them. SF-36 now encodes three more values and names its `form_class` in the page.
- The last Checkstyle run and the last run of all Node tests that name a changed page were ended early. Up to there nothing had failed (247 Node tests).
- Printing of SF-36, a real screen reader, and compiling all JSPs (`jspc`).
- The corrections after the first review have not been reviewed again.

## Open
- After the idle limit the first request of a script gets 401 in `carlosPage`. A later one has no session any more and gets 403 from CSRFGuard, so the page says "not allowed" until the heartbeat closes it, up to a minute. Solve this with the Spring Security step, where `LoginFilter` can answer scripts itself.
- SonarCloud: old findings stay in pages where only a link or a few lines changed: `MultiPageDocDisplay` 45, `labDisplay` 34, `showDocument` 21, `addEditContact` 45, `ViewMessage` 14, `CreateMessage` 10, `AddPreventionDataDisambiguate` 9, and a few in `documentsInQueues`, `Inboxhub`, `oscarMDS/Index`, `adminHrmConfig`. They belong to the portion of each page.
- `docs/testing/release-2026.08-node-cases.json` keeps fingerprints of the Node tests. Make it anew with `scripts/ci/generate-node-case-inventory.py`: five tests are new, three changed.
- `form/formScripts.js`, which about 20 old forms share, still has English texts. Move them with the last of these forms.
- The entries Dnew-page-1 to -6 in `differences.md` need their final numbers.
- The Administration panel loads its pages with jQuery, which runs their inline scripts. Change it to `carlosPage.load` when its pages are finished.

## Traps
- After a merge conflict in the list take either side and run the command above. If a count rose, the message names the page.
- A medical form keeps `form_class` as a fixed text. The firewall rules are generated from the source of the page: `python3 scripts/waf/generate-form-prose-exclusions.py --check`.
- `edit-view.jsp`, `add-form-clinical.jsp` and `edit-form-clinical.jsp` include a file that a setting names (`EXTRA_DEMO_FIELDS`). The test cannot follow it.
- `data-on-…` runs after the listeners on the element itself, an old `on…` attribute ran before them.
- Pages written along an old page keep its copyright notice in full and GPL-3.0-or-later.
