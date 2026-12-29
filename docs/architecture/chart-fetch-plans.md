# Chart fetch plans for #7554

The audit started at `75114ad4de6` on `release/2026.08`, including #7541 and #7545. The remaining inventory in #7622 is separate. No schema or session-lifetime change is needed.

## Encounter forms

The Forms sidebar and note timeline make independent HTTP requests. Both now use `FormHistory.chart`. The sidebar no longer loops through `getShortcutLatestPatientForm`. A request attribute alone would still run the historical table queries twice.

Each layout gives the initial Forms and timeline requests the same random identifier. The browser consumes each copy once. `ChartOpening` shares a single `RecordDirectory.chartRecords` result between opposite panels, including concurrent requests, on the same application instance. Matching requires the same session, provider, layout, requested chart, source chart and list of readable source definitions. The second panel removes the entry. A hidden panel can leave an entry for up to 15 seconds, with at most 128 pending entries. A miss or an unpaired refresh reads storage normally.

Permissions, merged chart resolution, engine revisions, problem reporting and presentation are evaluated independently. No form answers or rendered pages are cached. Historical rows still pass through the form engine's source-specific handling, latest-revision rules and edit-time ordering with descending IDs for ties. Single-form and print reads stay independent. `ChartHistoryUnitTest` counts directory scans in both arrival orders and exercises access changes, chart and session isolation, legacy `form` and `formGrowth0_36`. The two JavaScript request tests verify that refreshes omit the identifier.

## Detached ORM reads

The 11 ordinary associations use lazy mappings. Hibernate eagerly resolves a to-one annotated with `@NotFound(IGNORE)` even when declared lazy. The three read-only provider associations instead keep the writable number and expose a transient display provider populated by designated queries. Missing directory rows must leave the clinical row and recorded number intact. Plain entity reads that need only IDs must use the recorded number.

### Demographics

- Full chart reads by ID and batch use a left join for the provider and a fetch join for active merged numbers. This covers MRP resolution, FHIR practitioner lookup, BC-AR population, the incoming documents JSP, merged search labels and appointment REST snapshots. The update manager retains existing merge links inside the transaction. The active REST page projects the provider without joining the collection. Consultation snapshots load merge links after paging. CDS selection and receipt reads use explicit columns.
- `DemographicDaoIntegrationTest` checks cold scalar loads, detached detail and a single statement for multiple charts including a missing provider and a deleted merge. The existing header DTO still selects the sex-description formula and omits phone and alias. The list DTO omits provider names and merge links. Neither supplies a complete chart, merged search label or embedded snapshot. Keep the four demographic formulas and the case note formulas under separate projection work.

### Tickler comments

- `ticklerEdit.jsp` and `ticklerDemoMain.jsp` use detail and patient-list queries. Their managed comments receive optional authors in batches of up to 500 comments without selecting the message again. The list DTO already projects names by left join. `TicklerConverter` expands provider numbers in bulk. Writes and history retain the raw number. `TicklerDaoFindIntegrationTest` checks both detached JSP paths with present, stale, blank and null IDs. `TicklerUpdate` belongs to #7622.

### Consultations

- `ConsultationRequest.professionalSpecialist` and `demographicContact` are lazy for ownership checks, signatures, eReferral updates and row locks. The edit version and archive read IDs from proxy metadata. `getConsultation` left-fetches both for the authorized Struts editor, PDF and fax letter assembler, and REST request converter. Legacy entity list methods also fetch both. Chart and list DTOs continue to project scalar values. The CDS letter composer resolves its own references from export rows.
- `ConsultationServices.specialists` stays unloaded for the JSP service selector, configuration, billing and paged search. REST request setup, referrals and the referring-doctor list use full rosters. A named lookup chooses one active service before fetching its collection. Jackson receives transfer objects.
- Request and response searches left-join the optional patient provider and batch-load sub-records after paging. `ConsultationFetchPlanDaoIntegrationTest` clears the persistence context before rendering. It checks one statement per detail or roster query and two per two-patient page, including a missing provider and multiple merged records.

### Case notes and issues

- `DefaultNoteService` calls `getNotes(List)` for local and group timeline bodies. It filters group access before loading visible issue links through `getTimelineIssues`. `NoteDisplayLocal` reuses those links for descriptions in ChartNotesAjax, ChartSpace and REST. Neither the issue set nor the extensions need loading on the body. The 21-note fixture now expects three statements for bodies, editors and links.
- `CaseManagementNote.provider` is a transient display value. Hibernate resolves `@NotFound(IGNORE)` eagerly. Display queries left join the directory by the recorded number and `getNote` uses a keyed lookup. Blanks and deleted authors keep their original number and UNKNOWN or DELETED display. Locking, decision-support and raw CDS reads do not need authors.
- `CaseManagementEntry2Action`, `NotesService`, chart printing and demographic exports traverse `issues` and `CaseManagementIssue.issue` after loading notes. Detail reads initialize both levels. Display lists fetch the definitions with the links, separately from limits and issue filters so all links survive. CPP panels in `CaseManagementView2Action` and `viewNotes.jsp` also need `extend`. Their root query fetches extensions, then loads issues and authors in batches of 500. The issue DAOs fetch definitions for role checks, summaries and detached conversion. CDS marker matching needs only the identifiers.
- `TimelineNoteDaoIntegrationTest` clears the persistence context before access, checks missing authors, detached audit text, REST issue snapshots, page limits and CPP extensions, and enforces cold query counts on H2 and MariaDB.

### HRM reports

- `HRMDocument.accompanyingSubClasses` supplies imaging labels in `HrmDisplayNameResolver` and event hints in `HrmENotificationClassifier`. The authorized `HRMUtil` chart and single-report readers and `HrmReportDisplay2Action` use `findByIds` or `findById` with a subclass left fetch join. JSPs receive maps and view models. Plain metadata, version, repair and lock reads need none of the three collections.
- `HrmInboxListAndCategory2Action` checks access against `matchedDemographics`, reads `matchedProviders` for routing and uses subclasses for eNotification filters and JSON. `HRMDocumentDao.query` pages root IDs, loads each set with its own left fetch join per 500 IDs and restores inbox order. The existing fallback checks for empty links remain. `HrmDataLayerIntegrationTest` checks detached classification, empty and multiple links, ordering and four DAO statements for one page. `InboxBatchDaosIntegrationTest` checks chart batches without routing loads.

### Preventions

- `PreventionData` chart/type checks and updates use scalar `find`. Its single-record display reads a separate extension projection. Clinical and merged history queries join `preventionExts` for rule evaluation, chart rendering, print and imported date precision. CDS exports use native projections. The inverse `PreventionExt.prevention` mapping belongs to #7622.
- `PreventionManagerImpl.getPrevention` uses `findWithExtensions` for detached FHIR, REST and SOAP conversion. Native latest-per-type results and limited sync pages initialize extensions in batches of 50 after selecting roots. `PreventionDaoDetachedExtensionsIntegrationTest` checks detail, list, latest and sync reads outside transactions, including provenance and lot information. `ImmunizationReportOriginIntegrationTest` serializes FHIR JSON after clearing the persistence context.
