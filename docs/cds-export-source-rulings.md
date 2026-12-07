# Reviewed nonclinical source rulings

The catalogue pins every physical table and column. Presence is not itself evidence
of a patient clinical occurrence. These rulings were reviewed against the ON/BC
physical contracts and owning models/DAOs. Patient payloads and relationships still
require capture, independent inventory and explicit review when unsupported.

| Tables | Owning evidence and disposition |
| --- | --- |
| `quickListUser`, `encounterWindow`, `view` | `QuickListUser`, `EncounterWindow`, `View`: provider UI names, sizes, view filters and last-use metadata. `REFERENCE`. |
| `custom_filter_assignees`, `custom_filter_providers` | `CustomFilter`, `CustomFilterDaoImpl`: provider/assignee sets for a saved tickler search. Actual patient ticklers retain their separate scope. `REFERENCE`. |
| `provider_default_program` | `ProviderDefaultProgram`: provider preferred program and sign-note default; no patient admission or note. `REFERENCE`. |
| `groupMembers_tbl`, `MyGroupAccessRestriction` | `GroupMembers`, `GroupMembersDaoImpl`, `MyGroupAccessRestriction`: provider group routing/access configuration. Current patient/program/provider rights remain independently checked. `REFERENCE`. |
| `waitingListName` | `WaitingListName`: list name, provider/group, creation and archive flag. Actual patient membership remains a separately scoped source. `REFERENCE`. |
| `dashboard`, `indicatorTemplate` | `Dashboard`, `IndicatorTemplate` and their DAOs: dashboard definitions and metric/query templates, not patient measurement values or generated reports. `REFERENCE`. |
| `reportByExamples`, `reportByExamplesFavorite`, `reportConfig`, `reportFilter`, `reportItem`, `reportTableFieldCaption`, `reportTemplates` | Corresponding models/DAOs and `ReportConfigurationService`: saved queries, inputs, captions and templates. Export never executes definition SQL or exempts generated report output. Document reports retain independent attachment capture. `REFERENCE`. |
| `professionalSpecialists`, `serviceSpecialists` | `ProfessionalSpecialist`, `ProfessionalSpecialistDaoImpl`, `ServiceSpecialists`: referral directories. Patient referrals, consultations and clinical authors retain capture or explicit review. `REFERENCE`. |
| `default_issue` | `DefaultIssue`, `DefaultIssueDaoImpl`: provider issue-selection defaults. Patient issue assignments remain independently inventoried. `REFERENCE`. |
| `messengerMembershipLock` | `GroupMembersDaoImpl.lockMembership`: singleton for serializing group membership updates, without message content. `OPERATIONAL`. |
| `demographicExtArchive`, `demographiccustArchive` | `DemographicExtArchive`, `DemographicCustArchive`: superseded extension and custom (alert, care-team, patient-note) values. `DemographicAddRecord2Action` and `DemographicUpdate2Action` write an extension archive row per edited key on every save, keyed by the same `demographicArchive` id; `DemographicManagerImpl` archives the previous custom row when a value changes. Migration guide 18.2 transfers the current snapshot (`demographicExt`, `demographiccust`). Like the non-roster columns of `demographicArchive`, superseded values stay in the approved patient audit arrangement (operator guide step 6) and are not exported. `OPERATIONAL`. |
| `user_ds_message_prefs` | `UserDSMessagePrefs`: provider/resource read/display preferences and lifecycle clocks. Message bodies, patient associations and attachments remain separately gated. `OPERATIONAL`. |
| `clinical_saved_summary`, `clinical_saved_summary_opt_out` | `SavedDocumentSummary`, `SavedDocumentSummaryDao`, `SavedDocumentSummaryService`: an AI summary of one document, with the clinician-reviewed text, kept so it can be shown again without running the model again; and the per-chart opt-out, a setting of this installation's AI feature. The summary is a derived reading copy, encrypted at rest and deleted when the document is deleted or moved or the patient opts out; the summarised document exports from its own tables. The consequence: the clinician-reviewed summary text exists only in `clinical_saved_summary` and is **not** in a CDS export. `OPERATIONAL`. |

These rows are not serialized into patient packages. Their schema remains pinned,
and unknown columns/tables require review. Saved queries/preferences may contain
sensitive text; the ruling does not authorize reading, publishing or executing it.

The native database regression populates provider defaults, quick-list preferences,
report definitions and a messenger lock, then executes the actual source gate.
Separate clinical-source cases still refuse selected unsupported rows, dangling
parents and unresolved ownership.
