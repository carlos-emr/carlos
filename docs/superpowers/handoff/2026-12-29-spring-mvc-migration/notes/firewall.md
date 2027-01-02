# Firewall: every new address gets the verdict of the old one

The packages put nginx with ModSecurity and the OWASP core rules in front of the application. About 210 exclusion rules in
`debian/assets/modsecurity/` name an address exactly, so that the text of a note or a form is not taken for an attack. An
operation that gets a new address and is missing in its rule answers 403, on packaged servers only, and the text is lost.
No unit test of the page shows that. The tool for it is `tools/waf/` (its `README.txt` tells how to set it up and use it).

## State

- **The merged branch is right.** The state of 29 December, 18:53 UTC, against the Struts version: 38 operations, 211 requests
  through the real engine, no difference that matters. The firewall column of `moved-operations.tsv`: 37 rows, all fit the rules.
- **The portions that were not merged yet** (state of the same evening): the rules fit for integration (61 rows), demographic
  (47), rx (36), on-billing (18), bc-commn (44), admin (50). Admin took the old preference page away with its rule 1328, but
  `page-routes.tsv` still lists `/provider/UserPreference`: the run shows it RED until the route table is written again. In the
  unfinished commits of documents and chart the rules are ahead of the table: `moved-operations.tsv` has no rows yet for
  `/email/emailSendAction` (now `/email/SendEmail` ...), `/encounter/MeasurementData` (now `MeasurementDataSave`) and the
  specialists of the consultation directory (`UpdateSpecialist`). The run shows them RED as "not moved" until they are there.
- **The plan is checked too.** 763 planned operations: with the rules of today 262 would be treated differently at their new
  address, 163 of them send text or a password (403). `tools/waf/<module>.md` has the exact lines that each module needs. With
  these lines no operation of any module is treated differently in a field that it sends.
- **Repaired, a defect of the old version as well:** a chart opened from an appointment came without its notes when the reason
  of the visit read like a command to the firewall ("DM2; start insulin"). Rule 1189 is new, 1143 and 1071 name
  `encounter/chartspace`. Of 42 usual reasons 21 were refused before, none now. Tests: `check-clinical-policy.py` 4580 of
  4580 (39 cases are new, 13 of them fail with the old rules), `ClinicalProseWafExclusionRegressionTest` 122 of 122,
  `waf-exclusion-routes.test.js` 14 of 14.
- **Also a defect of the old version:** 23 fields at 12 addresses below `/carlosrx/` got 403 where `/rx/` lets ordinary text
  through. Decision: every rule for `/rx/` names both directories, `(?:rx|carlosrx)/...`. The operations that have moved have
  it; the others get it with their new address. Two do not move and need it all the same: `/carlosrx/ViewAddRxComment` (1111)
  and `/carlosrx/WriteToEncounter` (1149).

## Not finished

- **Three small patches for the tests of the repository**, `tools/waf/ci/`, independent of each other; all fit on the state
  of 18:53 UTC. They extend tests that are there; no second tool is meant to go into the repository.
  - `ci-methods.patch` (`scripts/waf-exclusion-routes.test.js`): a rule for POST needs a page that answers POST at this
    address. Today it is enough that the page is still shown there. 14 of 14 pass on part 1.
  - `ci-buttons.patch` (same file): a button with `formaction` sends the whole form, so every address of a form needs the same
    fields in its rules. With both patches 15 of 15 pass.
  - `ci-moved.patch` (`MovedOperationsUnitTest`): a rule number in the firewall column must be a rule that names the new
    address, and `same` counts only while somebody answers at the old one (without an old address there is nothing to compare).
    Compiled and run on four states of rules and table: the right one passes; a rule without the new name, a search address
    taken from its rule, and `same` for an address that is gone fail. The present test lets all three mistakes pass.
  `check-clinical-policy.py` needs no extension: it makes its cases from the rules, so it cannot see that a name is missing.
- **Fields that no rule names, before and after** (not made worse by the move, 403 for some texts on packaged servers): `text`
  of `writeScriptNewDrug`, `propertyValue` of `writeScriptUpdateProperty`, `term` of `writeScriptSuggestInstructions`, the
  search word of the issue search in the chart.
- Not checked: TLS, cookies, the contents of files. `not-sent.tsv` holds, with the reason, the operations that do not send a
  field that the rule of the old address names. This was read in the pages and scripts; a page that changes makes it wrong.

## Next steps

1. Set up the container (`tools/waf/README.txt`, about five minutes) and run `waf/run.sh <tree>` on the branch: 0 RED.
2. With each portion of addresses, in the same commit as the controller:
   - the rule lines from `tools/waf/<module>.md`. The line numbers there have moved; the rule numbers have not. The tables of
     the plan are newer than these files: where a name differs, the table is right.
   - rule 1099: one flat list of all POST addresses with prose. The new names go in, the old one goes out unless it still
     takes the text. Only names, no groups inside: tests and tool read it name by name.
   - `ClinicalProseWafExclusionRegressionTest`: `exemptedProseRoutes()` and `GET_ROUTES` hold each rule exactly.
   - `scripts/waf-exclusion-routes.test.js` where it names the address, and the lists that the end of `<module>.md` names.
   - the row in `moved-operations.tsv` with its firewall column: `-` (no rule names the old address), `same` (its rules name
     the new one too), the numbers of the rules (`rules 1099 and 1115`), or the reason why it needs none.
3. After each merge: `waf/run.sh <tree>`, then `python3 -I waf/tool/column.py <tree>`, the Node test, and
   `ClinicalProseWafExclusionRegressionTest` with `MovedOperationsUnitTest`. RED means that text of a user is refused, or that
   an exclusion is wider than before; the line below it says which rule named the old address only.
   "nobody answers here any more": a page went away with its rules. Right if that was meant; otherwise a row is missing.
   Before a push that touches the rules: `python3 scripts/waf/check-clinical-policy.py` in the container
   (`waf/tool/shipped.sh <tree>`, about ten minutes on one core). The workflow `waf-policy.yml` runs it too.
4. **Merging two branches always gives a conflict in rule 1099**, because every branch changes its one long line. Leave the merge
   stopped and run `python3 -I waf/tool/merge1099.py <tree>`. It takes the three versions from the index, keeps what each side
   added and drops what one side took out. Other conflicts of the file stay marked. It stages nothing: read `git diff`, solve
   the rest, `git add`, then point 3. Conflicts in `moved-operations.tsv` and in the tables of the tests: keep both sides.
5. Apply the three patches of `ci/` when the next portion is in, `ci-moved.patch` last. From then on a row may say `same` only
   while somebody answers at the old address; `column.py <tree> --write` puts the rule numbers into the rows that need them.

Traps:

- A rule must stand on a line that begins with `SecRule REQUEST_URI "@rx ^/carlos/...(?:[;?]|$)"`, with its `id:` on the next
  one. Never a wildcard at the end: `(?:A|B)`, exact names.
- Free rule numbers: 1191 to 1199. 1189 is the reason of a visit, 1190 (documents) the notes on a report of
  `/lab/CA/BC/SavePathnetReportNotes`.
- 1010 (chart notes) also takes out the rules against script. It names only operations that send the whole note form.
- Where the parameter chose the rule (`&ARGS:method`, `ARGS:method`), the condition goes when the address says it: 1087, 1142,
  1144, 1183. `ClinicalProseWafExclusionRegressionTest` holds these conditions literally.
- 1156 belongs to the admin module, and 1328 goes there with the old preference page. 1189 stays when `/CaseManagementEntry` is split, because `method=edit` keeps the old
  address; 1144 and 1071 follow with the new address of `setUpMainEncounter`.
- A form with several buttons sends all its fields to each of them, also to "Cancel" and "Delete": they need the rule as well.
- An address that stays for installed eForms or outside systems stays in its rules, beside the new one.

## Found, not changed

- `scripts/waf-exclusion-routes.test.js` accepts a rule for POST at an address that only answers GET (see `ci-methods.patch`).
- `MovedOperationsUnitTest` does not check a rule number that a row names (see `ci-moved.patch`).
