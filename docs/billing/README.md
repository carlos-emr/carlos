# Ontario billing references

CARLOS uses the Ontario Ministry of Health’s [Interface to Health Care Systems manual, version 6.2](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf)
(effective April 1, 2023) as the reference for OHIP claim and report layouts.
Check field positions, lengths and permitted values against the Ministry PDF.
For a new billing change, check the effective dates of the relevant publications.

## Find the implementation

The [Ontario billing module guide](../billing-ontario-module.md) describes the
[service layer](https://github.com/carlos-emr/carlos/tree/release/2026.08/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/)
and [record types](https://github.com/carlos-emr/carlos/tree/release/2026.08/src/main/java/io/github/carlos_emr/carlos/billings/ca/on/dto/).
Section numbers below refer to version 6.2.

| Task | Manual | CARLOS starting points |
| --- | --- | --- |
| Build a claim batch | §4.7, p. 17 | `OhipClaimExtractService`, `OhipClaimFileService`, `BillingDiskCreationService`, [outgoing file checks](../testing/ohip-outgoing.md) |
| Import and settle a remittance advice (RA) | §5.6, p. 89 | `BillingOnRaService`, `OnRaImportService`, `OnRaSettlementService` |
| Review and correct a rejected claim | §§6.3–6.4 | `BillingClaimsErrorReportParser`, `BillingReviewLoader`, `BillingCorrectionRecordService` |

## Claim and report codes

The Ministry’s [claims submission guide](https://www.ontario.ca/document/resources-for-physicians/claims-submission)
lists the following PDFs.

- **Claim headers and items** use [specialty codes](https://ontario.ca/files/2026-04/moh-specialty-codes-en-2026-04-22.pdf)
  (§4.8), [diagnostic codes](https://www.ontario.ca/files/2026-03/moh-diagnostic-codes-en-2026-03-13.pdf)
  (§4.9) and [province and territory codes](https://files.ontario.ca/moh_1/moh-province-and-territory-codes-2022-09-en-2023-05-15.pdf) (§4.15).
- **Remittance advice** uses [RA explanatory codes](https://ontario.ca/files/2026-11/moh-remittance-advice-explanatory-codes-en-2026-11-04.pdf) (§5.8).
- **Error reports** use [explanatory codes](https://www.ontario.ca/files/2026-04/moh-error-report-explanatory-codes-en-2026-04-07.pdf)
  (§6.3) and [rejection conditions](https://files.ontario.ca/moh_1/moh-error-report-rejection-conditions-2022-12-en-2023-05-15.pdf) (§6.4).

## Web services and reports

For service specifications and conformance testing, start with the
[OHIP publications index](https://www.ontario.ca/page/ohip-publications-medical-claims-and-health-card-validation).
The former technical FAQ is historical. The index covers the same services.

- For the shared SOAP interface, see [Electronic Business Services](https://www.ontario.ca/files/2025-10/moh-tech-spec-electronic-business-services-en-2025-10-07.pdf)
  and the [CARLOS SOAP comparison](../soap-metro-comparison.md).
- For claim files, see [Medical Claims Electronic Data Transfer (MCEDT)](https://www.ontario.ca/page/medical-claims-electronic-data-transfer-mcedt)
  and the [MCEDT service specification](https://www.ontario.ca/files/2025-10/moh-tech-spec-medical-claims-electronic-data-transfer-en-2025-10-08.pdf).
- For health cards, see the [validation reference manual](https://www.ontario.ca/files/2024-10/moh-health-card-validation-reference-manual-en-2024-10-10.pdf)
  and the [validation service specification](https://www.ontario.ca/files/2025-10/moh-ohip-technical-specification-health-card-validation-service-via-electronic-business-services-en-2025-10-08.pdf).
- For outside use, see the [Outside Use Report specification](https://ontario.ca/files/2026-08/moh-tech-spec-outside-use-report-en-2026-08-20.pdf).

## Physician and facility resources

See [Resources for Physicians](https://www.ontario.ca/document/resources-for-physicians),
the [OHIP Schedule of Benefits and fees](https://www.ontario.ca/page/ohip-schedule-benefits-and-fees)
and the [Master Numbering System](https://www.ontario.ca/page/ministry-reports-master-numbering-system).
CARLOS documents [uninsured fee defaults](oma-uninsured-fees-2026.md) separately.

## Ontario inpatient shortcuts

A fresh Ontario installation includes General Practice (`MFP`). For hospital
(`02`) and nursing-home (`04`) visits, CARLOS selects `MIP` only if it has
active shortcut assignments. Otherwise it keeps the usual installed form,
falling back to `MFP` if the usual form is missing and `MFP` is active.
Private and RN overrides still apply. Staff can type service codes directly.

Use these steps to provision an optional clinic layout.

1. Have the billing lead check the proposed codes, eligibility rules and
   effective dates against the [OHIP Schedule of Benefits](https://www.ontario.ca/page/ohip-schedule-benefits-and-fees)
   and the clinic's installed fee schedule.
2. In **Manage Billing Form**, check for an existing `MIP` layout before adding
   one. Keep existing assignments unless the clinic approves changes. For a new
   form, use **Adding New Form**, enter `MIP` as the **Service Type ID**, name
   the form and its three groups, and check the default bill type.
3. Configure the groups during a maintenance window. Adding a form immediately
   creates active `A007A` entries in all three groups and a diagnostic entry
   of `000`. Review and replace the placeholders before staff use the form.
   An active assignment can select the form even if date or patient filters
   hide the code.
4. With a test patient, open billing for visits `01`, `02` and `04`. Verify
   the normal outpatient form, the inpatient label and shortcuts, and manual
   code entry through review and back. Do not submit a claim.

## Historical test references

The [Ontario billing checks](../ui-tests/ontario-7277.md) used the version 6.2
manual and the September 2021 diagnostic codes. The [paired comparison](../ui-tests/beta11-paired-7293.md)
checked 224 distinct codes from the December 2022 RA list. The links above
point to newer editions of both code lists. Replacing the historical inputs
changes what those checks measure.

For the two PDF-based checks, install Poppler’s `pdftotext` and set
`OHIP_REFERENCE_DIR` to a directory outside the checkout containing authorized
copies with these filenames. The scripts check the SHA-256 before extracting
text and never download a file.

| Local filename | Edition | Used by |
| --- | --- | --- |
| `moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf` | v6.2, April 2023 | `ohip-catalog.js`, `ohip-required-fields.js` |
| `diagnostic_codes.pdf` | September 2021 | `ohip-catalog.js` |

The [reference loader](https://github.com/carlos-emr/carlos/blob/release/2026.08/scripts/exploratory/ontario-reference.js) records
the expected hashes. The paired dictionary check uses only case IDs from the
[original comparison results](../ui-tests/issue-7277/paired/results.csv).
It requires no Ministry files.
