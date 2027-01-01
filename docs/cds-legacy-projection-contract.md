# Legacy projections of imported CDS records

The import preserves complete logical source fields in `cds_import_field`; restricted typed
laboratory results can exist solely in `cds_laboratory_result`. Existing native-only exports do
not serialize those representations. A released, clinically complete imported chart therefore
still requires a disclosure boundary: an empty native list must not be presented as a complete
export while structured or restricted data was silently omitted.

`CdsLegacyProjectionService` performs existence-only checks after the caller's existing patient
authorization. It refuses a complete chart projection when any imported source field or typed
laboratory result exists. Category projections refuse when that category has source fields;
laboratory projections also independently check typed result rows, including when source-field
rows are missing. No protected values, patient identifiers or restriction details appear in the
refusal. Ordinary non-imported records keep their existing projection.

The finite core entry points covered are:

| Consumer | Boundary |
| --- | --- |
| Full EChart PDF | 409 plain-text refusal before PDF/output stream creation |
| Selected encounter PDF | 409 for requested clinical categories (the history categories whenever notes print) before PDF rendering; each printed section first needs the patient-scoped read its chart panel needs (403): medications `_rx`, labs `_lab`, preventions `_prevention`, allergies `_allergy`, PDF documents `_edoc` (CDS category `Reports`), Ontario hospital reports `_hrm` (separate from CDS) |
| REST chart print (`/ws/rs/recordUX/{id}/print`) | Same categories and section-read rule as the selected encounter PDF for shared sections. Documents and HRM are interactive only. 403 or 409 before the PDF stream starts |
| REST prevention/immunization, including precision endpoints | 409 before native transfer conversion |
| REST HL7 laboratory list | 409 before native transfer conversion |
| REST allergy and medication list consumers | 409 at the category authorization boundary |
| SOAP allergy, prevention and care measurement reads/feeds | Explicit client fault, including empty native lists and unscoped feeds |
| REST care measurements | 409 before native entity serialization |
| Demographic REST `GET /demographics/{id}` optional allergies, measurements, medications and CPP notes | Existing patient/category authorization runs first; only requested imported categories are refused before their DAO reads/conversion |
| FHIR patient/search and immunization list/single resource | Explicit unsupported FHIR response before resource construction |

The existing authorized, category-local clinical source view remains available and applies its
own chart, category, sensitive-laboratory, maintenance and hold checks. These boundaries do not
implement a new exporter and do not turn a source-view privilege into disclosure authorization.
An imported chart is exported with the CDS 5.2 exporter, which reads the preserved source fields
and typed laboratory results under its own export authorization
([export operator guide](cds-export-operator-guide.md)).
They do not disable ordinary chart editing/viewing simply because source fields exist.

The demographic optional-includes path applies the same category contract as the dedicated endpoints. Before any patient or provenance read, every requested clinical category requires its patient-scoped read permission: `_allergy`, `_measurement`, `_rx`, or `_casemgmt.notes` for CPP notes, followed by the patient-record restriction check. A denial returns the same empty HTTP 403 for native and imported records. CPP notes cover PersonalHistory, FamilyHistory, PastHealth, RiskFactors and AlertsAndSpecialNeeds; the pre-existing exclusion of ProblemList concerns and non-CPP ClinicalNotes remains intact. Unrequested categories, contacts and basic demographics keep their existing behavior. This closes the alternate native-only measurement/Date projection without introducing a new DTO or disclosure role.

Native allergy rows retain their legacy date payloads, including stored partial-date
anchors. Imported allergy disclosure is guarded at each authorized REST/SOAP entry point
before conversion, using the imported category's source provenance. The shared native
converters do not treat ordinary native partial dates as evidence of a CDS import.

Installed portals, additional SOAP/third-party integrations, arbitrary custom reports, direct SQL, bulk
extracts, alternate PDF renderers, and cached/indexed copies need runtime catalogue verification.
Maintenance and held charts are independently blocked by the physical SQL/HTTP gate; this
projection service additionally addresses *completed and released* records. Unsupported enabled
consumers must retain an explicit refusal/operational exclusion until their representation and
restriction contract is proved. This finite list is not a claim that all installed egress is safe.
