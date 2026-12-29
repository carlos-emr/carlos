# Patch `filter-out.patch`: the filter that guesses writes from words goes

`HttpMethodGuardFilter` guessed from words in the address and from parameter names whether a GET would write, and
answered 405. Every page handler declares its HTTP methods now, so the page servlet can say it exactly. The patch takes
the filter out. **It goes in last, after all module patches.** The drafts named below lie beside these notes in
`drafts/filter-out/`.

## State

`filter-out.patch` applies to the last pushed state (`git apply --check`). In a trial after the other patches of this
handover it did not fit in two files, to be done by hand: `web.xml` (take out `HttpMethodGuardFilter`, its mapping and its
name in two comments) and a comment in `scripts/get-reject-consult-directory-playwright-checks.js`. Six files that go as a
whole are not in the patch, because the modules go on changing them. Both steps belong together:

```bash
git apply --3way filter-out.patch
git rm src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java \
  src/test/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilterUnitTest.java \
  src/test/java/io/github/carlos_emr/carlos/app/EncodedPathGuardIntegrationTest.java \
  src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java \
  scripts/lib/mutator-routes.js \
  scripts/coverage/floors/src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java.json
```

The patch is complete, but untested. It changes 55 files: the mapping in `web.xml`; `WriteAddressUnitTest` in place of the
contract test, which had 2,391 lines; the live browser check `mutator-get-rejection-live`, which takes its addresses from the route table; ten
tests, lists of the CI, comments of browser checks and thirteen documents that named the filter.

Checked on the last pushed state: main classes and tests compile (0 errors); the Node tests `mutator-get-rejection-live`,
`page-routes`, `get-reject-probe`, `billing-bc-province-guard`, `deb-server-log-audit` and `deb-server-log-phi-scan` (125 passed)
and `playwright-suite-manifest` (74 passed); `scripts/ci/test_select_cds_tests.py` and `test_release_plan_5700.py` (24 passed).
**No JUnit test and no browser check has ever run with this patch, `WriteAddressUnitTest` included:** the runs were stopped
while they waited for a place. Treat the patch as untested until step 3 is green.

**The proof.** The real filter and the real mapping got the same 4,227 requests, each with GET and with HEAD (never a
difference between the two): every address, with every `method` value its class reads and every parameter the filter
knows; also JSP names, files and the other servlets. The filter refused 1,265 of them. The owner gets the table with
all rows separately.

| Requests that the filter refuses | Without the filter |
|---|---|
| 431 | The mapping refuses them as well: 405 |
| 286 | The handler refuses them itself; the modules replace this by addresses that take only POST |
| 92 on 30 addresses | They only read. The refusal was a mistake, and they answer |
| 2 | They would write, see below |
| 2 | They end something that only the session holds (`/mcedt/kaiautodl`, `/mcedt/kaichpass`, `method=cancel`) |
| 440 | JSP names. No JSP can be asked for, so 404 |
| 6 | No such address: 404, or the sign-in page |
| 6 | Below `/fhir/r4/`, where another filter answers before: no change |

The mapping refuses 445 further requests that the filter let through. Two operations are refused for GET only by this
filter and get a POST-only address first:

- `/provider/CppPreferences?method=save` becomes `/provider/CppPreferencesSave` (module admin);
- `/CaseManagementEntry?method=cancel` becomes `/CaseManagementEntryDiscardDraft` (module chart).

**What people notice** (for the list of differences in `docs/spring-mvc-migration.md`; not entered yet):

1. A GET without a session to an address that takes only POST: the sign-in page, or 401 for a script. Before 405, if the
   filter knew one of the words. With a session it is 405 as before.
2. The 30 reading addresses answer as they do for POST (`/mcedt/download?method=cancel`, a dead operation, with 500, and
   `/Pregnancy` with 400). No page sends such a request.
3. An address that does not exist, or in other capital letters: 404 (signed in) instead of 405. The same for JSP names.
4. The log has no line `Blocked GET request on mutator endpoint` any more, and a 405 leaves none.
5. A GET from another web site gets 403, and one to a page of BC billing in Ontario 404. Both come before the 405.

**The rule "GET changes nothing".** Nothing in the patch notices a write that is added to a page opened with GET. Two
ways are prepared, and one of them is enough. Recommended: the second one now, and the first one once as a proof when all
modules are in. It replaces the second one only if it then needs at most about 30 exceptions, each with a reason that a
stranger understands, and about 20 seconds.

1. `ReadOnlyGetUnitTest` with its helper `CallPaths` and the test of the helper (drafts, about 105, 212 and 193 lines; they
   compile, **none has run in this form**). It follows the calls in the compiled classes from each handler that takes GET and
   fails where one can reach the database. Number of findings and time are not known. An earlier version stopped after
   23 handlers with an error, which is corrected; it reported 20 of them, at least 8 wrongly, because a call of `Iterator.next` led
   to every iterator of the application. Now what a library calls counts where the object is created. 13 exceptions are entered.
2. A rule in `PageRouteTableUnitTest`: an address that takes GET and declares a right to write stands on a closed list
   (177 addresses when it was counted).

## Not finished

- **`ReadOnlyGetUnitTest`** can only be green when the modules are in: an address that shows and saves needs two handlers.
  `/oneId/directChallenge`, `/oneId/uaoSelect` and `/billing/CA/ON/ViewGenRA` stood in no table of operations.
- **`CLAUDE.md`** is not changed: only the owner decides about instruction files. The proposed text is `CLAUDE.patch.txt`
  (the section "GET/HEAD Rejection Contract" becomes one bullet). It applies to the last pushed state.

## Next steps

1. Wait for all modules. Check that the two addresses above exist with `@PostMapping`, and that the old parameter gets
   400 or 405 for GET. No test in this patch notices it if one is missing.
2. Apply the patch and delete the six files. Write the route table anew:
   `mvn test -Dtest=PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true`.
3. Run `WriteAddressUnitTest`, `WebXmlSecurityConfigUnitTest`, `WebXmlServletMappingUnitTest`, `ResponseDefaultsFilterUnitTest`,
   `PageServletTomcatIntegrationTest`, `MalformedRequestParametersTomcatIntegrationTest`, `OneIdAnswersWithoutSessionUnitTest`,
   `CarlosCsrfGuardFilterMultipartIntegrationTest`, `CarlosRxFilterUnitTest`, `HrmAdminWebActionsUnitTest`,
   `AuditLogPurgeRemovalUnitTest`, `ClinicalReportsLinksJspRegressionTest`; the Node and Python tests above; the browser
   checks `mutator-get-rejection-live`, `phi-in-error-pages` and `login` (they may expect 405 for a request without a session).
4. Decide about the rule "GET changes nothing", see above.
5. `git grep -n "HttpMethodGuard\|MutatorActionGet"`: clear the rest, 22 files, most of them comments in classes that the
   modules rewrite, also `sitesAdmin.jsp` ("the GET guard") and the header of
   `scripts/measurement-customization-routes-playwright-checks.js`. These stay as records: `docs/ui-tests`, `docs/plans`,
   `docs/superpowers`, `docs/security`, `scripts/ci/cleanroom`, `scripts/coverage/evidence`, `docs/testing/coverage-floor-policy.md`,
   and the entry with the reason in `docs/testing/release-2026.08-verification.json`.
6. Enter the five differences, and write `docs/testing/release-2026.08-node-cases.json` anew with all other changed Node tests.

## Found, not changed

- `/closenreload` (`ViewPublicPageController#closenreload`): the filter refused every GET, no other method is declared,
  and no page asks for it. The handler can go.
- `/mcedt/upload`: GET copies new claim files from the billing folder into the outbox. This is what the page is for.
