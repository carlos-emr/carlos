# Master Record

This change targets `release/2026.08`. The design keeps the [OSCAR 19 Master Record](https://bitbucket.org/oscaremr/oscar/src/a7900d569d3faf741993e5e1da8c14021bbefede/src/main/webapp/demographic/demographiceditdemographic.jsp) reading order. The first MVC change covers the patient banner and linked charts. The existing update transaction, database, and external URLs stay in place.

![Master Record with synthetic patient details](images/master-record/oscar19-view.png)

| Width | Master Record | Add | Edit |
| --- | --- | --- | --- |
| Desktop | [View](images/master-record/oscar19-view.png) | [Registration form](images/master-record/oscar19-add.png) | [Update form](images/master-record/oscar19-edit.png) |
| Phone | [View](images/master-record/oscar19-narrow.png) | [Registration form](images/master-record/oscar19-add-narrow.png) | [Update form](images/master-record/oscar19-edit-narrow.png) |

[Expanded PDF / Labels on desktop](images/master-record/oscar19-pdf.png) · [Expanded PDF / Labels on a phone](images/master-record/oscar19-pdf-narrow.png) · [Before the change](images/master-record/before.png)

[Edit contact information](images/master-record/oscar19-edit-contact.png) · [Address search on desktop](images/master-record/oscar19-address.png) · [Address search on a phone](images/master-record/oscar19-address-narrow.png)

The examples show a fictional patient in a synthetic Ontario fixture. Chromium rendered the JSPs with mocked data services, a stand-in search form, inert CSRF tokens and stand-ins for the care-team includes. The exact sections and actions depend on configuration and access.

## How the screen works

- Check the patient in the sticky banner. The name, age, date of birth, health number when available and next appointment stay together. A failed appointment query shows an unavailable state, distinct from an empty schedule.
- When the clinic enables quick booking and a provider has time available, select a date to open the list of times. Press Enter on a time to open the appointment form, or Escape to return to the date.
- Use the left column for appointments, billing, clinical modules and resources. At phone widths, Shortcuts expands this list. On the right, the Master Record number and authorized source charts sit beside Search Patient, Show all fields and Edit. Search stays collapsed until requested. A merged source stays read-only.
- A saved patient alert appears in a full-width red bar immediately below the identity strip. The heading and warning icon identify it without relying on color. Long alerts wrap and scroll with the record. A blank alert takes no space. Edit shows the alert field instead of repeating the saved text.
- Read demographic, contact, roster, paper chart, consent and custom details down the first column. Contact information, insurance, provider schedules, clinic assignments, notes and programs stay in the second. Below 961 CSS pixels they stack in that order. Text wraps. Field visibility changes the summary only. History controls stay reachable when a current value is blank.
- Use the existing Bootstrap and Font Awesome assets. Keep OSCAR 19's compact rows and two-pixel section gaps. All three screens use light blue section headers (`#B9E5FA`), light gray panels (`#F3F3F3`) and a dark blue banner (`#005B89`). Desktop text scales from 15 to 17 pixels at the default browser setting. The toolbar uses solid CARLOS blue buttons with white text. Both rows wrap when space runs out. The PDF / Labels disclosure groups envelopes, patient labels, address and chart labels, print settings, lab labels and the optional public health label. Enter or Space expands it in place. Tab moves to the first action. The Edit footer retains its Print / Labels menu.
- Use the same heading icons on Add and Edit. Field order and form names stay in place. Group related fields under visible headings, keep date components and phone extensions distinguishable, and preserve the configured custom labels. Add and Edit stack fields in narrow windows.
- Navigate by landmark, heading, link or form control. Icons are decorative. Tab to a History control and press Enter or Space to read its dated values. Escape closes the dialog and returns focus to the control. Empty, loading and unavailable states are distinct. The existing hover preview remains available. The Show all fields button reports its expanded state. Search focuses the keyword field. Clearing the view filter does not enable disabled fields.
- Keep the full form, keyboard order, save controls, print and export actions. The existing mobile-optimized session path is distinct from the responsive desktop view.

### Choosing controls for a dense record

| Need | Current choice | When to reconsider |
| --- | --- | --- |
| Frequently used actions | Bootstrap 5.3 small buttons in wrapping flex rows. Keep visible text with the icon and use the shared record CSS variables. | If vertical space becomes a problem, test wrapping and keyboard order at 400% zoom before moving an action into a menu. Keep Save, Cancel and Edit visible. |
| Dates, phones and history | Keep the shared Flatpickr and phone controls, and the native history dialog. Preserve typed dates, extensions, validation on the server and focus return. | Replace a widget only if the new control can round-trip existing values and provides the same keyboard path. |
| Assigned providers and referral doctors | Use native selects. The selected option carries the identifier. Two doctors can have identical display names. | For a directory where finding a provider is measurably slow, trial a searchable combobox alongside the native control. Compare time and selection errors on a representative synthetic list. |

For a search pilot, evaluate [accessible-autocomplete](https://github.com/alphagov/accessible-autocomplete) against the [ARIA combobox pattern](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/). A typed label alone must never select a provider. Test duplicate names, inactive assignments, clearing, disabled fields, a failed lookup, stale responses, validation redisplay and the posted IDs. Verify result announcements, Escape, Tab, focus return and mobile zoom with keyboard and screen reader users. Check maintenance, licensing, localization and the linked-script policy before adopting a dependency. No patient or provider directory is sent to a third party.

### Address entry and the limits of validation

Add and Edit share the same Canadian postal syntax check, name check and birth date helper. A changed Canadian postal code accepts compact or spaced input. Unrelated edits preserve an unchanged legacy postal value. Registration checks for duplicates before it submits the optional intake form. A failed or malformed duplicate response leaves the draft on screen for retry. The server independently checks phone values, lengths, consent and duplicate health numbers. Browser checks alone cannot establish identity or insurance coverage.

Choose **Search** beside the mailing or residential street field. Enter a full Canadian postal code, or select a province and search by civic number and street prefix. For example, use `42 Example, Ottawa` to narrow by city, or `K1A 0A1, 42` to narrow a postal search by number. The dialog shows at most 12 suggestions. Review the unit and select a result to update the four fields together. Check the address with the patient before saving. Escape or Close leaves the draft alone.

- The national index ships inside `carlos-emr`. There is no separate package, install-time import, API key, activation setting or network request to a geocoder. The [Debian build instructions](../debian/README.source) cover the pinned source, rebuild, attribution, and WAR-only deployments.
- The [National Address Register](https://www150.statcan.gc.ca/n1/pub/46-26-0002/462600022022001-eng.htm) is a snapshot. A match cannot verify mail delivery. Addresses lacking a usable civic number, street, municipality, province or postal code are excluded. Rural routes, boxes, international addresses, spelling variants and recent changes can require manual entry. The unit field carries over a leading `unit-number` prefix, for example the `7` in `7-42 Example St`. Enter other unit formats explicitly.
- The native dialog keeps search inputs outside the patient form. Buttons support Tab, Enter and Space, a live region reports status, and the selected street receives focus. The existing jQuery client sends a same-origin POST. A changed query clears prior results and cancels pending work. An unavailable index or malformed reply leaves manual entry available.
- `MasterRecordAddress2Action` checks the session and demographic write access. It accepts only a search term and region for the lookup. The response uses `no-store`. `MasterRecordAddressDirectory` opens one application-scoped read-only ZIP and streams a single partition per search. Its immutable address DTO carries street, city, province and postal code. No patient, unit, contact, coordinates, directory identifiers or query results go into a shared cache. Never log search terms or link this directory to records to identify people.
- Adapted from Statistics Canada, National Address Register, June 2026. This does not constitute an endorsement by Statistics Canada of this product. Contains information licensed under the Open Government Licence – Yukon. [Data terms and attribution](../debian/copyright).

## Implementation and migration plan

Follow the [CARLOS MVC script contract](architecture/mvc.md#linked-scripts-and-content-security-policy) across the record, registration, edit and their shared fragments.

Use [Ontario billing](billing-ontario-module.md), [layer names](architecture/layer-names.md), [JSP guidance](JSP-REFACTORING-GUIDE.md) and the [proposed ChartSpace MVC guidance](https://github.com/carlos-emr/carlos/blob/d8792191f5a5747f453214086eeec45c68da2faa/docs/architecture/mvc.md). This page does not require the ChartSpace branch. Keep Struts as the HTTP entry point, Spring as the application and transaction boundary, and JSP as the view.

### 1. Patient context and navigation, delivered here

`struts-demographic.xml` resolves `demographic/DemographicEdit` to a Spring prototype. `DemographicEdit2Action` validates the session, canonical `demographic_no`, demographic read rights and patient access before loading the patient. Keep refusal and read auditing. `MasterRecordViewModelAssembler` projects display values, calendar availability, the document-browser preference and filtered links into the immutable `masterRecord` request attribute. `DemographicMergeResolver` shares cycle-safe traversal with the old merge API. Determine edit eligibility from the real head before filtering IDs. Share the same write privilege and primary-chart check across Edit, Update and both card-swipe controls. The POST action retains its own authorization and locking.

The summary and editor share one decision about program-specific privacy consent. The configured program and provider membership determine which fields appear. For the separate patient consent module, both POST actions parse choices for active types before the first write. An omitted choice stays untouched. Edit supports Clear, and selecting an option after Clear takes precedence. Only a single 0 or 1 is accepted per posted flag. Invalid or repeated values return HTTP 400 with a localized correction message. Registration keeps the original submission token usable, and Edit rolls back the transaction. If the consent manager reports a failed write, the patient and consent changes roll back together on both paths. The remaining registration steps still run after the patient commit.

| Condition | Result |
| --- | --- |
| The primary chart cannot be identified because an active chain has a cycle, an invalid target or conflicting parents | A direct open returns HTTP 409 without presenting an editable chart. Review the merge data before opening the chart again. The old merge API keeps its existing behavior for other callers. |
| An update has committed and the primary chart cannot be resolved before the ordinary redirect | Use the existing Struts success result to confirm that the update was saved. Show a localized warning against resubmission and a link for reopening. Normal saves still redirect and the waiting-list confirmation keeps its own result. |
| A different chart cannot be verified | Omit that link. An ordinary lookup failure logs a warning without revealing the chart number. Preserve explicit patient directives. |
| A document preference cannot be read | Keep the patient visible and log a warning. Omit the optional document browser link. |
| Appointment storage is unavailable | Show the unavailable state and log a warning. Keep the empty state for a successful read with no appointment. |

The banner and linked-chart list use EL, JSTL and context encoding. Their JSP no longer parses dates, loads appointments or traverses merges. The deferred page script handles the toolbar. The rest of the page is transitional. The action still builds legacy attributes, and the included JSPs still have scriptlets and service lookups.

### Shared form data and script delivery

The views consume immutable `MasterRecordViewModel`, `CareTeamProviderOptions.Option`, `MasterRecordCountries.Option` and `MasterRecordScriptOptions` values. The request carries the provider preference, validation switches, default province and optional clinic script digest. Only the country reference list is shared. Previously both actions queried the whole directory and the read view queried the selected country again. Now a cold render reads the list once and repeated renders reuse the immutable snapshot for up to five minutes. A failed read propagates and can be retried. See the [MVC cache rules](architecture/mvc.md#choose-what-can-be-reused).

The record, registration, contact editors, swipe and result views use linked scripts. The enforcing policy permits same-origin scripts and forbids event attributes. Run `node scripts/sync-master-record-integrity.js --write` after changing assets. Verify with `node scripts/sync-master-record-integrity.js` and ship the JSPs, filter and linked scripts together. SHA-384 covers the actual file bytes, including the shared head, Flatpickr, calendar translations, phone controls and linked logout listener. CSRFGuard returns a per-session script from the same origin. It has no stable build digest. The optional `demographicExtJScript` setting accepts JavaScript or a single script wrapper. Its authenticated response is hashed at render time. Clinic hooks must also comply with the policy. The old navigation JavaScript URL remains available to legacy callers.

### 2. Finish the read view in small, reversible changes

1. Capture the route and field contract from `edit.jsp`, `edit-view.jsp`, both form fragments and `demographiceditdemographic.js.jsp`. Keep `apptProvider`, `appointment`, labels, popup targets, opener callbacks, merged-chart navigation, provider settings and clinic switches. Compare posted form entries and rendered values for the same fixture before and after each step.
2. Extract identity and contacts, status and insurance, then providers and scheduling. Follow with consent, programs, alerts, notes, custom fields, and history. Give each cohesive slice a loader only where it helps. Reuse managers and DAOs. Project immutable lists, dates and display values, preserve unknown codes, and keep field values separate from formatted labels. Preserve inactive assigned providers and both clinical and administrative contacts.
3. Move waiting-list, print, export and chart links into typed navigation data. Check module and patient scope before each protected read. A denied slice exposes no data. Distinguish disabled, absent and unavailable. Fail the page on an unknown identity or ambiguous authorization. Show a localized, retryable state for an optional read failure. Keep the existing audit context and omit patient data from diagnostics.
4. Build the form from typed options and original values. Keep `updatedelete`, the field names, hidden originals, disabled-field rules, `demographicVersion`, province fallbacks and configured selects. Ignore late responses after a patient or country change. Preserve the independently compiled JSP includes to avoid the JVM method size limit. Delete each DAO request attribute only after its last consumer is gone.

### 3. Isolate writes separately

Keep POST `demographic/DemographicUpdate`, CSRF handling, session identity and write checks. Parse once into a typed command. Separate pure field, duplicate, roster and waiting-list validation from persistence. Treat a missing parameter differently from an intentional clear. Inventory legacy callers without a version before changing their contract.

Move the existing `TransactionTemplate` body into one public, proxied transactional service. Lock with `findForUpdate`, compare the version under lock and preserve differences for stale-form recovery. Preserve the archive of original values, extension IDs and history, identifiers, custom fields and core update as a unit. Propagate failures to roll back. Do not retry ambiguous saves automatically.

Keep the normal redirect, saved confirmation, waiting-list confirmation, duplicate, validation, conflict and 405 paths. Characterize missing-row and error results with the real Struts mappings before changing them. Account explicitly for post-commit name/age refresh, prevention invalidation, audit and waiting-list work. If a follow-up fails after a committed save, report which step is incomplete and retry only that step. Never tell the user to repeat a committed save.

## Acceptance and rollback

| Boundary | Required evidence before retiring legacy code |
| --- | --- |
| Entry and privacy | Schedule, search, waiting list, report, popup and direct entry. Missing session, invalid ID, missing patient, read-only user, patient restriction, merged head, nested and restricted sources, cycle, audit count and no patient writes on open. |
| Read and edit | Real Tomcat JSP compilation. Long and encoded text, dates, partial data, inactive providers, empty fields, history, keyboard navigation, printing, zoom, narrow displays, mobile sessions, ON and BC, all five resource bundles, and feature switches on and off. |
| Save | Compare unchanged posts, successful changes, validation and duplicate responses, concurrent updates, missing row, stale recovery and failed writes. Verify stored values, archives and side effects against H2 and MariaDB. Exercise two open patients and lost responses. |
| Release | Spring construction, unit and integration tests, browser console and request failures, release Playwright inventory, source-bound JaCoCo evidence, WAR and package checks. Treat skipped or unavailable lanes separately from passing evidence. |

Use `MasterRecordViewModelAssemblerUnitTest`, `DemographicEdit2ActionTest`, `DemographicMergedUnitTest` and `MasterRecordEditPageJspIntegrationTest` as starting points. The installed browser suite includes `test:demographic-add-playwright`, `test:master-record-tabs-playwright`, `test:demographic-edit-update-playwright`, `test:concurrency-demographic-edit-playwright` and `test:demographic-open-writes-nothing-playwright`. Run against synthetic data only.

Ship each additional read slice with its corresponding view and tests. Revert that slice as a unit if any permission, navigation, field or save contract differs. This first step has no migration or stored preference change. Rolling back means redeploying the previous application and its matching assets.
