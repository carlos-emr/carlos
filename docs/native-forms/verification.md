# Native form verification

**Keep the current handlers available.** Twelve forms have candidate implementations. No form is approved for removal. See [revision 4 results](qualification.md) for the new build, [per-form gaps](capabilities.md) and [the migration matrix](matrix.md). All clinical examples use synthetic records.

The remainder of this document records the earlier three-form baseline at commit 5495c88187f600a7d9f08472fb6f9ea557ca5253. Package IDs and older test counts here refer to that baseline.

## What ran in the three-form baseline

| Test | Result | Boundary |
|---|---|---|
| Java 25 Maven package | 157 selected tests passed. After follow-up fixes, a 50-test subset passed, including the new apostrophe case. Both builds completed. | The sets overlap. This was a targeted regression run, with checkstyle and Javadoc skipped. |
| Package verification | All 61 package directories passed Java verification. Chromium read back synthetic controls on 63 layouts, 150 pages and 14,942 layout bindings. | Includes historical alternatives. Layout fields can repeat across pages. This is independent of database writes. |
| Native source pages | 61 CARLOS and 60 OSCAR workflows reached HTTP 200 with alternate regional or dependency fixtures. Both applications returned 200 and identical named control counts and types for all 55 lab presets. | OSCAR 19 build 5036 lacks the Rourke 2020 page. A successful GET can still include missing controls or script errors. See per-package qualification records. |
| Rourke | Seven synthetic save and historical reopen cases passed. The 2017 and 2020 PDF delegation tests passed after the 2017 lookup correction. Tests cover page subsets, malformed requests and output failures. | These use the Java projection and report paths. Full installed Rourke chart writes and clinical print fidelity remain unverified. |
| Schema inventory | Five database restores, 555 synthetic rows and 77,274 values on clones. Another 311 rows and 41,012 values were checked across matching columns. | See [excluded columns and tables](storage/results.json). These SQL probes bypass the end-to-end importer. |
| Form v2 | Isolated MariaDB proof verified two competing first saves, drafts, stale publication, 19 expected SQL rejections, rollback and restore of all seven tables. | Proposal only. No v2 installer or production writer. |

## Browser and database evidence

[Sanitized results](browser-results.json) record the test WAR digest, the final JSP and stylesheet overlay digests, tested package digests, request outcomes and regression counts. The test WAR was built from a Maven package with updated classes and resources. The final print rule and matching integrity pin were also tested on that running application. The Maven WAR was repackaged after verification. Browser tests used the deployed candidate plus those changes. They did not exercise a fresh installation from the last repackaged archive.

The browser harness ran actual create, reload, append, read-only history and print actions against isolated OSCAR 19 and CARLOS installations. It checked stored field values and ownership after each POST. On the revised CARLOS application it first used an empty external directory, then installed the three directories on that running host. Each supported route picked up its configuration without a restart or activation. The test used synthetic data and a 768 × 768 Chromium viewport.

| Mounted workflow | Controls | Successful saves | Changed pixels on blank / entered / reopened screens vs stock CARLOS | Printed checked boxes |
|---|---:|---:|---|---:|
| 2 Minute Walk | 16 | 2 | 0 / 0 / 164 | 2 of 10 |
| Internet Access | 12 | 2 | 0 / 0 / 159 | 5 of 9 |
| Treatment Preference | 3 | 2 | 0 / 0 / 0 | 1 of 3 |

The reopened Walk and Internet Access records display the complete quoted or apostrophe-containing answer. Both stock applications cut off that text in the screen and PDF despite preserving it in SQL. The corrected applications retain it. The installed treatment screen matched all three reference captures. No additional navigation was required. These results do not cover arbitrary window sizes, other browsers, every translation or paper printer.

Each mounted save carried the CSRF token, inserted exactly one version and left the previous rows intact. Each original edit returned to the new view through the usual redirect. History had zero editable answer controls. Print produced one page per mounted form with all tested text. Visual inspection found the original disabled checkmarks too faint. A high-contrast filter then erased them. The final version draws boxes and checks with borders, and its standalone print test checks rendered pixels for blank and marked answers in both modes.

A separate synthetic OSCAR Walk import retained its source values. Two tabs opened the same version. After the first save the only changed columns were ID, edit time and the edited comment. Seven NULLs survived. The other tab received HTTP 409 and changed no rows. Invalid and empty distances were rejected. Comments in place of missing times triggered confirmation. Declining the separate Save and Exit confirmations left the database untouched.

## Reading the evidence

- The `complete` flag means a scripted case ran to completion. Check `projectionLosses`, `historyEditable`, `pdf.missing`, `errors`, `inserts` and `failure` separately. Original application defects are retained for comparison.
- `oscar` denotes OSCAR 19 build 5036. `stock` denotes unmodified CARLOS d09ece3. `fallback` denotes the changed CARLOS branch with no installed package. `mvc` denotes its mounted configuration. The fallback JSPs still allow typing on historical screens even though their save buttons are absent. The mounted forms disable editing.
- Interrupted operations, durable receipts, all alternate print and save-and-exit paths, site-specific privileges, other chart consumers and the complete P0–P7 import and rollback rehearsal remain release gates. The current conflict page is generic. Add specific reopen guidance before rollout.
- The report excludes raw patient-like fixture values, account details, authentication material, WARs, browser snapshots and copies of clinical instruments. Restore the isolated fixtures from the published source versions for another run.
