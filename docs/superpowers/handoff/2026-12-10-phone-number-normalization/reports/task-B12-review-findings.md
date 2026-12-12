## B12 independent review of d87b7a5c783..1d79a1a2872

Spec compliance: issues found. Task quality: needs fixes. No Critical issues.

1. **Clearing the inherited User Preferences fax reports success but restores the old fax on reload.** The shipped configuration supplies a nonempty `pref.fax`. When a provider has no override and clears the field, validation correctly records a change. The save then skips creating the empty override. Persist an explicit clear of an inherited value and test it through save and reload. See `src/main/resources/pref.defaults:1`, `UserPreferences.jsp:217`, `UserPreference2Action.java:139`, `UserPreference2Action.java:195` and `ProviderPhoneProperties.java:108`.
2. **The specialist editor silently loses an extension submitted against an empty work number.** The server accepts the extension digits, removes the separate extension change, and replaces the combined value with an empty string. The action can then commit other changes and report success. Refuse a newly entered extension that the joined column cannot represent, retain the posted controls, and keep accepting a blank number when its extension is also blank. See `addEditProfessionalContact.jsp:369`, `DemographicContactCreator.java:331` and `PhoneColumnForm.java:113`.
3. **Linking a professional contact logs the patient identifier at INFO.** The ordinary successful save writes `demographic_no` into the log. Sanitization leaves the identifier readable. Remove the identifier from this event and cover the successful link path with a log assertion. See `Contact2Action.java:914` and `Contact2Action.java:920`.
4. **The interactive specialist persister lacks its required successful-save and unchanged-field tests.** Its integration test covers refusal, while the existing successful address edit uses the overload without an HTTP request. Add the usual-style and native legacy/NULL cases through the request-bearing overload, then check the committed row. See `task-B12-brief.md:34`, `SpecialistContactEditPersister.java:45`, `SpecialistContactEditPersisterIntegrationTest.java:180` and `SpecialistContactEditPersisterIntegrationTest.java:194`.

Minor (deferred): The final Maven log includes warnings about unrecognized Checkstyle options and conflicting Ant properties. The lifecycle passed. See /workspace/work/b12-final-writer-run/maven.log:11 and :17.

The selected authenticated refusal checks and all 1,924 tests support the remaining reviewed contracts. The acceptance plan assigns the exhaustive script-blocked browser matrix to B30 at line 2798.

## Encoding cross-check acceptance

Fix `6ade6d51215` passed the full-template policy and 51 targeted tests covering encoded and authorized retries, plus Jasper compilation for four affected JSPs. Independent review approved both findings and the generator’s strict two-count reduction. An optional include-order test improvement remains in the final review ledger. The inherited-fax browser retest passed on the provider fix with scripts blocked.
