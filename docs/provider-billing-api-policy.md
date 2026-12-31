# Provider billing identifiers in API responses

The `ohipNo`, `billingNo`, `rmaNo` and `hsoNo` properties are nullable strings in
the REST DTOs and the published SOAP contracts. A response includes their stored
values **whenever it includes the provider's record**; no billing permission is
consulted. Existing clients read these identifiers (for claims, referrals and
provider matching) with accounts that do not hold `_billing r`, and an unmodified
client does not need a new permission to keep receiving them. The OAuth status route
and a patient's record do not include the provider's record: see
[Answers that only name a provider](#answers-that-only-name-a-provider).

This is the published behaviour (as at 2026.08.0-beta6), restored after the
release-hardening change #6098, which no tagged build contains, required
`_billing r`. The right that each SOAP method requires is in
[soap-rbac-hardening.md](soap-rbac-hardening.md#privilege-map). What the SOAP provider list
holds beside these identifiers depends on the account: see
[The SOAP provider list](#the-soap-provider-list).

| Response | Billing identifiers |
| --- | --- |
| SOAP `getLoggedInProviderTransfer` | Present |
| SOAP `getProviders`, `getProviders2` | Present, in the whole record and in the short form (below) |
| SOAP `login2` (the logged-in provider) | Present |
| REST `providerService/provider/{id}`, `provider/me`, `providerjson/{id}`, `providers`, `providers_json`, `providers/search` | Present in a whole record; absent from a summary (below) |
| REST `oauth/info` (the provider who approved the token) | Absent |
| A patient's `provider`, `doctors`, `nurses` and `midwives` in REST responses | Absent (the property is there, without a value) |
| `ProviderTo1` nested in other REST responses (for example the reviewer of a document) | Present |
| Provider embedded in appointment and consultation responses | Present |

The existing REST provider visibility policy still applies and is the only
boundary there: a provider's whole record goes to that provider and to holders of
`_admin r`; every other caller receives the summary (number, names, specialty,
status, team and type), which has never contained billing, contact, licence or
personal details. Holding `_billing r` does not turn a summary into a whole
record, and lacking it does not remove anything from a whole record.

## The SOAP provider list

Every account that can sign in to SOAP may call `getProviders` and `getProviders2`
(owner decision, 31 December 2026). An outside program matches providers with this
list and usually signs in with the account of a doctor or a receptionist.

- An account with `_admin r` receives the whole record of each provider.
- Every other account receives each provider in the short form: `providerNo`,
  `firstName`, `lastName`, `specialty`, `status`, `team`, `providerType`, `billingNo`,
  `ohipNo`, `hsoNo` and `rmaNo`. The other fields have no value: birth date, sex,
  address, telephone numbers, e-mail, title, activity, licence number and its type,
  and the date of the confidentiality statement.
- `comments` has no value for any account.

The WSDL, the names of the fields, the filter for active or inactive providers and the
order of the providers are the same for every account. The caller's own whole record comes
from `getLoggedInProviderTransfer`, which requires `_pref r`.

## Answers that only name a provider

`GET /ws/services/oauth/info` needs no scope: any valid token may call it to confirm
that it works. Its `providers` object holds `providerNo`, `firstName`, `lastName`,
`fullName`, `formattedName` and `providerType`, and no other property.

A patient's record, wherever `DemographicTo1` is returned, names its providers by
number, name and type, with the `enabled` flag. A scope or right to read patients is
not a right to the billing, contact and personal details of their providers. A
client that needs the billing identifiers reads the provider from
`providerService`, under that route's scope and visibility policy. The appointment
and consultation search responses embed another type and are not affected.

## Conversion

Converters leave the persisted provider unchanged. `ProviderTransfer.toTransfer`
and `ProviderConverter.getAsTransferObject` copy the four identifiers for any caller;
deciding which providers are converted is the calling service's job. `ProviderTransfer.toShortForm`
makes the short form of the SOAP provider list. Inbound `ProviderTo1`
conversion retains its existing fields; nothing here creates a billing write
permission.

The separate `billingDetail` gating on appointment history is unaffected: patient
billing lines there still require global and patient-specific billing read. See
[rest-embedded-record-snapshots.md](rest-embedded-record-snapshots.md).

`OAuthStatusServiceUnitTest`, `DemographicConverterUnitTest` and
`DemographicServiceUnitTest` cover the answers that only name a provider.
`ProviderBillingDisclosureUnitTest`, real-SOAP `ProviderWsEndpointTest`,
`LoginWsTokenUnitTest`, real-CXF `ProviderServiceRecordVisibilityEndpointTest`
and `EmbeddedRecordSnapshotsUnitTest` run with `_billing r` denied and require
all four identifiers; the visibility test also requires that `_billing r` adds
nothing to a summary.
