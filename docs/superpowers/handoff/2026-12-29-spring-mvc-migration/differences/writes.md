# writes: what page controllers store

Form of `differences.md`. "Before" is the version before this change; the Struts version did the same.

- writes-1 The list of providers that a report shows (`DbManageProvider`, page `oscarReport/manageProvider.jsp`). Before, the old list was deleted row by row and the new one added row by row, each in a transaction of its own:
  a failure in between left the report with a part of the list, and two lists saved at the same time could mix. Now the list is replaced in one transaction. If an entry cannot be stored, the report keeps the list that it had.
  The answer to such a failure is 500 as before, now with the incident number of the general error page.
  Tests: `ReportProviderListDaoTransactionIntegrationTest` (on H2 and with two connections on MariaDB), `DbManageProviderControllerUnitTest`. Recordings: none of them has a failed save.
- writes-2 The same page. Before, each checkbox had a name with its number (`provider0`, `provider1`, …), and the hidden fields `submit` and `count` were sent as well. Now all checkboxes are called `provider`,
  `submit` and `count` are gone, and a hidden empty `provider` says that the list was sent although nothing is ticked. The old names are not read any more: the address exists only since 8 April 2026, and no caller outside
  CARLOS is known. New are two refusals with 400 that leave the list as it is: a request without any field `provider` (before, it emptied the list), and an entry without the number of a provider or without `|` (before, `|A` was
  stored with an empty number, and an entry without `|` was left out). The page sends neither.
  Tests: `DbManageProviderControllerUnitTest`, `ReportProviderPagesIntegrationTest`. Recordings: in the body of `/oscarReport/ViewManageProvider` the names of the checkboxes and the hidden fields differ, nothing else. The step
  `SUBMIT oscarReport/DbManageProvider provider0=999998|Physicians` (`stories/reports.txt`) needs ` ;> SUBMIT oscarReport/DbManageProvider provider=999998|Physicians` at its end: then both versions store the same row in
  `reportprovider`, and the old one need not be recorded again. Without it the new version stores an empty list.
