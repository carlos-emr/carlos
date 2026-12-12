# Phone normalization recovery and verification

This record supersedes the historical progress summaries for the local candidate. Keep the pull request open until the release checks below are resolved. [Proposed PR text](proposed-pull-request.md) includes the behavior changes, exceptions and test updates.

## Starting point

The published head reviewed was `500fd3e2297e5d8f36d06c08195672eb86664aba` with merge base `df757244f`. Some of the work described in the handoff existed only as references to commits or artifacts unavailable from that head. This candidate reconstructs those paths and retests them. Historical WAR checksums, previous VM results and previously reported browser timings do not certify this build.

The application changes are on `codex/7174-integration`. The final runtime code is at `601403ccf`. The supplemental tests and bindings end at `a4d48f7e1`. The coverage import is `750b08ddf`. The Podman implementation is a separate change in `carlos-podman` on `codex/7174-podman`, commit `53ba9ec88995cffe6d237cb616489991d6e4b735`, based on `21d73b7`. The Debian source candidate for `carlos-ctl` is `81998cd6234a80f2d8e46dca479c5eb5e4dddce9`.

## What was rebuilt or corrected

| Plan area | Main changes |
| --- | --- |
| Entry and forms | Browser and Java parser alignment, preference and extension handling, preservation of omitted values, retries, clinic identity and provider tag handling |
| B15–B17 | Typed fax destinations, configured accounts, sender selection, queued destinations including Canadian 310 retries, BC correction and Teleplan output |
| B18–B20 | Search of normalized and legacy numbers, clinical display, report and eForm reads, separate preferences and exact extension keys |
| B21–B24 | Machine intake, REST, SOAP, HL7 and FHIR contact handling, structured CDS import and export with evidence and reconciled retained data |
| B25–B28 | Transactional conversion and archive, adopted schemas, migration and CLI entry points, guarded updates and physical readback, rerun and import recovery, deployment configuration |
| B29 | Administration review lists, chart-aware display, per-list acknowledgments and managed record links |
| B30 | Operator and developer guidance, test bindings, browser scenarios, synthetic load tooling, measurements and a proposed PR description |
| C1 | Separate image command, SQL migration notice, operator instructions, tests and an image integration harness |

## Rerun evidence

All database and browser tests here used synthetic data. A focused run may repeat cases from another run. The counts below are separate executions and should not be added as distinct test cases.

| Check | Result |
| --- | --- |
| Clean build | JDK 25, Maven 3.9.11, 1,005 JSPs and 8 dispatched fragments. All 8,213 packaged application class files matched the final fax and supplemental test build byte for byte. |
| Primary Java suite, JDK 25 | 4,084 passed on `5b11731fe` after the merge search and clinic regression fixes |
| Fax, transport, JSP and related regression suite | 752 passed on `601403ccf` after fixing queued prefixes and cover-page precompilation |
| Additional client, report, export and billing tests | 472 passed on `03e8dbe5a`, including 11 new client phone tests and a WCB claim comparison |
| Encounter contact panel | Complete number with ten-digit extension verified in the visible title and tooltip on `a4d48f7e1` |
| Native MariaDB 11.8.9 | 31 passed in Ontario and 31 in BC. The native run preceded the final search and fax adjustments. Schema, review and conversion source was unchanged. |
| Fresh database migrations and physical schema | Ontario 109 and BC 107 migrations verified. Both province contracts matched. |
| CDS | Crosswalk verified 407 fields, 130 choice arms and 514 source table rulings. Clinical qualification remains independent. |
| Browser-facing checks | 8,925 Node tests across 625 files. A subsequent set of 210 fax and phone cases also passed. The JSP directive check found no issues. The raw-output baseline regenerated identically. |
| Browser with Tomcat | All 12 phone steps passed in Chromium. Scenarios included signed-in navigation, the Master Record, pharmacy AJAX, personal contacts, server corrections without the script, and the Administration lists. |
| Import and rerun | Disposable OSCAR 19 import and phase verification, lost checkpoint retry, rejected changed note and consistent results across the five tested CLI routes. Tests used local runner and WAR code. |
| Podman companion | 1,005 unit and 412 shell cases passed. A local simulation used the WAR converter and MariaDB with container transport stubbed. |

The local clean WAR SHA-256 was `ccfa95ba924a2dbc866f8b1242ff5ee4b6baee418a8fef3cad8ac9eeb3dc5930`. The packaging run skipped test execution, Javadoc and Checkstyle. Tests ran separately. This checksum identifies this local package only.

### Coverage

The five selected Java and native runs account for 5,371 test executions with no failures, errors or skips. A separate 463-case run including the extended CDS fingerprint mapping checks also passed. The import used only successful runs and verified class bytes. Per source it uses one measured row for all metrics. It covers 7,912 of 9,985 selected changed executable lines (79.24%). It added 37 floors, refreshed evidence for 94 existing floors and accounted for two documentation-only package declarations. All measured sources with executable lines had coverage.

Source freshness passed. The selected runs were below the pre-existing thresholds for one or more metrics on 59 files. Those thresholds remain in place. The 53 unreviewed zero floors in the release inventory are outside the refreshed set. A full release coverage run must establish whether the combined suite meets every threshold.

### Data checks

- The full application database contained 10,000 synthetic patients. Conversion took 36.164 seconds. The startup loader took 231 ms. The signed-in review page loaded from the Administration menu in 1.293 seconds, then 495 ms and 348 ms. All 14 tabs loaded. Following the browser workflow and fixture cleanup, the CLI found zero unconverted values and zero skipped fields. A separate scan of 27,257 nonempty cells across 46 fields found zero stars.
- A second fixture created by `scripts/phone-synthetic-load.py` used 10,000 synthetic patients and 20 tables. Dry run and write both counted 32,000 physical changes including 2,000 added notes. There were 1,000 new preference rows. The post-write check reported zero remaining and zero skipped fields. A second conversion changed zero values.
- A randomized 50,000-value MariaDB stress run including long and mixed-script strings had zero residual values and changed zero on its second pass. The loader and JPA mapping handled no run, pending values, then active mapping using temporary database tables.
- The BC comparison used 16,132 ordinary directory values. SRFax dial digits were unchanged. Newly submitted middleware numbers lost an optional leading 1 in 236 cases. Unchanged queued and retried jobs preserve that prefix, including seven-digit 310 numbers. The middleware XML check used a local mock transport.

## Checks still required for release

1. Confirm the intended middleware dialing policy with the release owner and affected installations. The external eForm preset figures in the proposed PR text come from the earlier handoff. No live fax was sent.
2. The package workflow and Debian floor use the reviewed 1.5.0 source candidate. Have the release maintainer verify and publish the matching tag and package. Run the privileged Debian fresh-install, upgrade, adoption, resume and package verification jobs with the published artifact.
3. Run the migration and conversion integration scripts against the real application image on a disposable Podman host. The local host lacked Podman and the required root context.
4. Run the complete release test matrix, including the full login suite, remaining individual pages and send-time surfaces, shared browser/API dataset, cold restarts and previous-version comparison. The focused suites and temporary-table loader checks do not establish all of those results.
5. All 342 changed runtime paths had verification bindings. The fixed release inventory still reported 3,670 inherited unowned paths, none changed in this PR. Resolve that release-wide issue under #6336. The complete release coverage job remains necessary.
6. The starting branch contained 132 non-merge commits without a Signed-off-by trailer out of 157. Preserve contributor history and resolve those attestations through the maintainers. The recovery commits carry sign-off trailers.
