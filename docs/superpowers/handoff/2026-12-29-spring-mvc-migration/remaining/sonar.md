<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# SonarCloud: what is repaired, what is wrong, what is left

The owner, 31 December: "we need to keep clearing sonarcloud unless it is wrong". The first verdict on this pull request (commit cd744848d34) failed on one point, reliability C on new code. Security, maintainability, duplication and hotspots passed. It listed 7,763 findings, 9,232 before the first joins.

## Repaired: the 15 that held the gate

- Ten labels without a field and one table without headings in the MCEDT mailbox pages.
- One value in the session that cannot be stored with it (`ActionUtils`). It is a small record now.
- Three "null pointer" findings in `AutomaticDownloadController` and `AutomaticUploadController`.

## Wrong: for the owner to mark as false positives, if SonarCloud still names them

- **`S2259` in `AutomaticDownloadController` and `AutomaticUploadController`** (three places). Each caller asks for a current file under the same lock before the step starts, so the value cannot be null. The checked file is handed to the step now, which reads more clearly; no user could meet the fault.

## Left, in this order

1. Read the verdict on the head after the joins (`python3 tools/sonar.py fetch`, then `list`; the script is in `patches.tar.xz`). Several modules are joined that SonarCloud has never seen.
2. Bugs first (reliability), then vulnerabilities, then the long list of maintainability by rule. The 37 findings marked "fault" in the entry of chart notes come with its conversion ([chart.md](chart.md)).
3. `sonar-billing-pages.patch` repairs labels and headings of nine Ontario billing pages. It applies to 0086953a549 and needs two texts in five languages, `billing.billingON3rdPayments.entryTypeOf` and `billing.billingON3rdPayments.amountOf`. Not tested.
4. `UpdateController.java:88` keeps a similar value in the session under a `NOSONAR` that is older than this work.
5. Most findings in pages go with the rewriting of the pages ([pages.md](pages.md)); repairing them twice is a waste.

## SpotBugs, at 69e44e51a7c

The check passes. GitHub shows 28 new alerts; all were read, none needs a change of the code:

- `BackupFileLoader` lines 86 and 111, `ServerLogLoader` lines 81 and 83 (`PATH_TRAVERSAL_IN`, medium): the directory comes from the server's settings, and the name from the request goes through `PathValidationUtils` first.
- 14 `STRUTS2_ENDPOINT` on `admin/gate/View*Controller`: notices for classes in the old form (a method `execute` that gives back a `String`). They go away with step 5 of the [README](README.md).
- 10 `IMPROPER_UNICODE` and `SERVLET_HEADER` notices in filters and in `app/mvc`: comparisons of media types and header names without regard to upper and lower case. The rule of the project is a `@SuppressFBWarnings` with a reason and a comment beside it, once somebody is at work in the class.
