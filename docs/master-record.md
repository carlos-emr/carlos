# Master Record

This change targets `release/2026.08`. The design keeps the [OSCAR 19 Master Record](https://bitbucket.org/oscaremr/oscar/src/a7900d569d3faf741993e5e1da8c14021bbefede/src/main/webapp/demographic/demographiceditdemographic.jsp) reading order. The first MVC change covers the patient banner and linked charts. The existing update transaction, database, and external URLs stay in place.

![Master Record with synthetic patient details](images/master-record/carlos-blue.png)

[Before the change](images/master-record/before.png) · [Narrow screen](images/master-record/carlos-blue-narrow.png)

The examples show a fictional patient in a synthetic Ontario fixture. Chromium rendered the JSPs with mocked data services, a stand-in search form and stand-ins for the care-team includes. The exact sections and actions depend on configuration and access.

## How the screen works

- Check the patient in the sticky banner. The name, age, date of birth, health number when available and next appointment stay together. A failed appointment query shows an unavailable state, distinct from an empty schedule.
- Use the left column for appointments, billing, clinical modules and resources. At phone widths, Shortcuts expands this list. On the right, the Master Record number and authorized source charts sit beside Search Patient, Show all fields and Edit. Search stays collapsed until requested. A merged source stays read-only.
- Read demographic, contact, roster, alert, paper chart, consent and custom details down the first column. Contact information, insurance, provider schedules, clinic assignments, notes and programs stay in the second. Below 961 CSS pixels they stack in that order. Text wraps. Field visibility changes the summary only. History controls stay reachable when a current value is blank.
- Use the Bootstrap and Font Awesome assets already in `global-head.jspf`. The CARLOS primary blue marks all section headings. Icons are decorative. Two pixels of vertical row padding, six-pixel gutters and alternating row backgrounds leave room for data. Keep alerts recognizable by wording and icon as well as colour.
- Keep the full form, keyboard order, save controls, print and export actions. The existing mobile-optimized session path is distinct from the responsive desktop view.

## Implementation and migration plan

Use [Ontario billing](billing-ontario-module.md), [layer names](architecture/layer-names.md), [JSP guidance](JSP-REFACTORING-GUIDE.md) and the [proposed ChartSpace MVC guidance](https://github.com/carlos-emr/carlos/blob/d8792191f5a5747f453214086eeec45c68da2faa/docs/architecture/mvc.md). This page does not require the ChartSpace branch. Keep Struts as the HTTP entry point, Spring as the application and transaction boundary, and JSP as the view.

### 1. Patient context and navigation, delivered here

`struts-demographic.xml` resolves `demographic/DemographicEdit` to a Spring prototype. `DemographicEdit2Action` validates the session, canonical `demographic_no`, demographic read rights and patient access before loading the patient. Keep refusal and read auditing. `MasterRecordViewModelAssembler` projects display values, calendar availability, the document-browser preference and filtered links into the immutable `masterRecord` request attribute. `DemographicMergeResolver` shares cycle-safe traversal with the old merge API. Determine edit eligibility from the real head before filtering IDs. A cycle cannot produce an editable chart. Keep the write privilege gate on Edit.

The banner and linked-chart list use EL, JSTL and context encoding. Their JSP no longer parses dates, loads appointments or traverses merges. The deferred page script handles the toolbar. The rest of the page is transitional. The action still builds legacy attributes, and the included JSPs still have scriptlets and service lookups.

### 2. Finish the read view in small, reversible changes

1. Capture the route and field contract from `edit.jsp`, `edit-view.jsp`, both form fragments and `demographiceditdemographic.js.jsp`. Keep `apptProvider`, `appointment`, labels, popup targets, opener callbacks, merged-chart navigation, provider settings and clinic switches. Compare posted form entries and rendered values for the same fixture before and after each step.
2. Extract identity and contacts, status and insurance, then providers and scheduling. Follow with consent, programs, alerts, notes, custom fields, and history. Give each cohesive slice a loader only where it helps. Reuse managers and DAOs. Project immutable lists, dates and display values, preserve unknown codes, and keep field values separate from formatted labels. Preserve inactive assigned providers and both clinical and administrative contacts.
3. Move waiting-list, print, export and chart links into typed navigation data. Check module and patient scope before each protected read. A denied slice exposes no data. Distinguish disabled, absent and unavailable. Fail the page on an unknown identity or ambiguous authorization. Show a localized, retryable state for an optional read failure. Keep the existing audit context and omit patient data from diagnostics.
4. Build the form from typed options and original values. Keep `updatedelete`, the field names, hidden originals, disabled-field rules, `demographicVersion`, province fallbacks and configured selects. Move event handlers and generated JavaScript to static modules with encoded inputs. Ignore late responses after a patient or country change. Preserve the independently compiled JSP includes to avoid the JVM method size limit. Delete each DAO request attribute only after its last consumer is gone.

### 3. Isolate writes separately

Keep POST `demographic/DemographicUpdate`, CSRF handling, session identity and write checks. Parse once into a typed command. Separate pure field, duplicate, roster and waiting-list validation from persistence. Treat a missing parameter differently from an intentional clear. Inventory legacy callers without a version before changing their contract.

Move the existing `TransactionTemplate` body into one public, proxied transactional service. Lock with `findForUpdate`, compare the version under lock and preserve differences for stale-form recovery. Preserve the archive of original values, extension IDs and history, identifiers, custom fields and core update as a unit. Propagate failures to roll back. Do not retry ambiguous saves automatically.

Keep the existing successful redirect, waiting-list confirmation, duplicate, validation, conflict and 405 paths. Characterize missing-row and error results with the real Struts mappings before changing them. Account explicitly for post-commit name/age refresh, prevention invalidation, audit and waiting-list work. If a follow-up fails after a committed save, report which step is incomplete and retry only that step. Never tell the user to repeat a committed save.

## Acceptance and rollback

| Boundary | Required evidence before retiring legacy code |
| --- | --- |
| Entry and privacy | Schedule, search, waiting list, report, popup and direct entry. Missing session, invalid ID, missing patient, read-only user, patient restriction, merged head, nested and restricted sources, cycle, audit count and no patient writes on open. |
| Read and edit | Real Tomcat JSP compilation. Long and encoded text, dates, partial data, inactive providers, empty fields, history, keyboard navigation, printing, zoom, narrow displays, mobile sessions, ON and BC, all five resource bundles, and feature switches on and off. |
| Save | Compare unchanged posts, successful changes, validation and duplicate responses, concurrent updates, missing row, stale recovery and failed writes. Verify stored values, archives and side effects against H2 and MariaDB. Exercise two open patients and lost responses. |
| Release | Spring construction, unit and integration tests, browser console and request failures, release Playwright inventory, source-bound JaCoCo evidence, WAR and package checks. Treat skipped or unavailable lanes separately from passing evidence. |

Use `MasterRecordViewModelAssemblerUnitTest`, `DemographicEdit2ActionTest`, `DemographicMergedUnitTest` and `MasterRecordEditPageJspIntegrationTest` as starting points. The installed browser suite includes `test:master-record-tabs-playwright`, `test:demographic-edit-update-playwright`, `test:concurrency-demographic-edit-playwright` and `test:demographic-open-writes-nothing-playwright`. Run against synthetic data only.

Ship each additional read slice with its corresponding view and tests. Revert that slice as a unit if any permission, navigation, field or save contract differs. This first step has no migration or stored preference change. Rolling back means redeploying the previous application and its matching assets.
