# Provider billing defaults and eligibility

> **Clean-room functional specification** · Juno · J and B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-claims.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Scope

An administrator sets defaults per provider. Staff check coverage or open
ClinicAid for a patient. The boundaries under test are the provider editor,
reference lists, eligibility response and external handoff. No Alberta claim
format, fee calculation, adjudication or remittance cycle is specified here.

## 2. Configuration and external inputs

Distinguish the province of the installation, the billing system, the region
shown in the editor, the default card province and the issuer on an individual
patient's card. They have different effects even when all display AB.

For successful GET requests relative to the REST base, the JSON response body
contains a list. No sort order is assumed.

| Path | Fields on each item |
| --- | --- |
| `/billing/alberta/facilities` | `code` (integer), `description`, `endDate`, `startDate`, `type` |
| `/billing/alberta/functional_centers` | `code` (text), `description` |
| `/billing/alberta/skillCodes` | `description`, `skillCode` (text) |

## 3. Requirements

### Billing setup

- **FR-BI-1** Use the configured billing region for the editor. With ClinicAid,
  use the instance province. Allow a super-administrator to select another
  region when selection is enabled. Entering AB shall request the Alberta
  choices independently of the current patient.
- **FR-BI-2** On save and reopen, retain the provider billing number and
  Alberta business arrangement, facility, functional centre, location (home
  or other), skill, source and time/role modifier. The new editor starts
  source at `ab` and requests a two-character limit. Enforcement remains
  unverified. Show code and description for
  facility, functional centre and skill, retaining the code. The modifier
  list includes anaesthesia, assistance and second-surgeon roles.
- **FR-BI-3** Return all configured skills and functional centres. Include a
  facility only when both dates exist and the business date is strictly
  later than its start and strictly earlier than its end. The facility
  selector has a four-character search threshold. The time/role selector
  supports browsing without typing. In the shared ClinicAid autocomplete,
  Alberta location and default time/role also accept an empty search.

### Coverage check

- **FR-BI-4** Compare the card issuer with the instance province ignoring
  case. A mismatch shall return unavailable without a remote check.
  A matching province with an unsupported billing system also returns
  unavailable. For Alberta on ClinicAid send `health_number` and `birth_date`
  to patient eligibility. Residence and an Ontario version code play no
  part in this choice.
- **FR-BI-5** Preserve the distinction between check completion and coverage.
  A completed request can carry an error. Distinguish no reply, a remote
  error, a current positive or negative response and a prior result returned
  on timeout. For the last case retain the eligibility value alongside the
  timeout indication and previous check date.

### External billing

- **FR-BI-6** For a new invoice select the first resolvable provider in this
  order — appointment provider, patient's provider, signed-in user. Pass the
  patient, coverage, provider, referral and service context to the external
  billing workflow. Send address province in `province` and card issuer in `hc_province`.
  J sends the trimmed patient sex value. B sends a blank for a supplied
  value other than M or F, compared without case sensitivity.
- **FR-BI-7** A reports request with a patient reference shall open that
  patient's reports across statuses. Without a patient, open general
  reports. Failure to start the external session establishes no invoice
  creation or claim submission.

### Referral number

- **FR-BI-8** With the system's default card province set to AB, show a
  length warning for a nonempty specialist referral number other than nine
  characters. Saving requires consultation write access. Accept blank or
  four through nine digits, subject to uniqueness across other specialists.
  Retaining one's own number shall pass the uniqueness check.

## 4. Verification

Use fictitious catalogs, two providers and a simulated billing partner.

| Case | Input | Expected result |
| --- | --- | --- |
| V-BI-1 | Same AB card at AB and BC ClinicAid installations, then authorized override to AB | Alberta choices load at the first and after override at the second. |
| V-BI-2 | Select distinct defaults for each provider, save and reopen both. | Initial source is `ab`. Each provider retains their own codes and billing number. |
| V-BI-3 | On day 15 supply intervals 14–16, 15–16, 14–15 and 14–unknown. Try zero, three and four search characters. | Only 14–16 is eligible. Facility search begins at four. Time/role can be browsed at zero. Catalogs of skills and centres remain complete. |
| V-BI-4 | AB installation, BC address and `ab` card, then BC card. Repeat AB card with unsupported billing. | Only the first calls ClinicAid with number and date of birth. Both other checks are unavailable. |
| V-BI-5 | Simulate no response, a remote error, fresh denial and timeout with a prior positive. | Four distinguishable outcomes. Only the fresh denial confirms current ineligibility. The stale positive includes its date and timeout. |
| V-BI-6 | Use three different providers and remove them in priority order. Send sex value X. | Selection follows the priority. J hands off X and B hands off blank. |
| V-BI-7 | Open reports with and without a patient. Simulate failure to start a session. | Patient filter present only in the first view. No confirmation of submission on failure. |
| V-BI-8 | Try eight unused digits, nine characters including a letter, a duplicate and an unchanged number. Repeat without write access. | First warns but can save. Second fails save despite its length. Duplicate fails. Unchanged passes. Unauthorized changes fail. |

## 5. Unresolved for deployment

Verify current code lists, boundary dates and any need to retain leading zeros
in numeric facility and business arrangement values. Catalog failure and an
empty list should be distinguishable to the operator. Confirm current partner
requirements for sex values and timeout display. The selection rules describe
historical interfaces and confer no billing authority.
