# Chart facts and clinical operations

A package names a fact or an operation from this list and binds questions to it. The list, its privileges, its patient scope and its effect class are defined by CARLOS. Nothing here belongs to one form: a new entry needs two unrelated uses.

Effect classes: **read** (patient data of the open chart), **lookup** (directories, no patient data), **write** (only as a `behaviour.effects` entry or an explicitly confirmed `invoke`, always with a request receipt). Every call is bound to the patient, the user and the editor. The host checks the listed privilege in addition to `_form` and `_demographic`. If it is missing, the operation reports `denied` and returns no data; the form stays usable.

## Facts

| Fact | Type | Notes |
|---|---|---|
| `today` | date | Clinic calendar day |
| `now.time` | text | `HH:MM` |
| `patient.lastName`, `.firstName`, `.middleNames`, `.preferredName`, `.pronoun`, `.title`, `.formattedName`, `.aliases` | text | As in the chart |
| `patient.birthDate`, `.birthYear`, `.birthMonth`, `.birthDay` | date, text | Parts are available for an incomplete date |
| `patient.sex`, `.gender` | text | Stored code |
| `patient.hin`, `.hinVersion`, `.hinType`, `.hinProvince`, `.chartNo`, `.rosterStatus`, `.patientStatus`, `.language` | text | |
| `patient.address`, `.city`, `.province`, `.postal`, `.phone`, `.phoneExtension`, `.phoneWork`, `.phoneCell`, `.email` | text | |
| `patient.extension.<key>` | text | Demographic extension value |
| `patient.familyDoctor.name`, `.lastName`, `.firstName`, `.number` | text | Referring family doctor of the chart |
| `provider.lastName`, `.firstName`, `.formattedName`, `.number`, `.ohipNumber`, `.practitionerNumber`, `.specialtyCode`, `.billingNumber`, `.title`, `.phone`, `.fax`, `.signature` | text | Person who opened the form |
| `mrp.*` | text | Same names, most responsible provider of the chart |
| `clinic.name`, `.address`, `.city`, `.province`, `.postal`, `.phone`, `.fax`, `.code` | text | `clinic.phones`, `clinic.faxes` give the site's delimited lists as list |
| `appointment.number`, `.date`, `.reason`, `.location` | text, date | Of the launch, if any |
| `site.province` | text | Billing region |
| `site.setting.<key>` | text | Only keys that the host has published for forms |
| `enrolment.studyId` | text | Lowest enrolment number of the patient |

## Read operations

Results are rows with the listed fields unless stated otherwise. All give `state`: `ok`, `denied`, `failed`.

| Operation | Input | Rows | Privilege |
|---|---|---|---|
| `measurement.latest@1` | `types` (list), `onOrBefore?` | type, value, date, comments, unit, id | `_measurement` r |
| `measurement.history@1` | `types`, `limit?`, `order?` | same | `_measurement` r |
| `lab.results@1` | `codes` (test identifiers), `since?`, `until?`, `status?` = final, `onePerDay?` | code, value, unit, date, abnormal, labId, issue | `_lab` r |
| `medication.list@1` | `scope` = `current`, `longTerm`, `all` | id, name, instructions, startDate, endDate, longTerm, prn, atc, provider, version | `_rx` r |
| `allergy.list@1` | `active?` | description, reaction, severity, startDate | `_allergy` r |
| `issue.list@1` | `codes?`, `resolved?` | code, description, date, resolved | `_eChart` r |
| `note.byIssue@1` | `issue` | text, date, provider | `_eChart` r |
| `prevention.list@1` | `types?` | id, type, date, refused, ineligible, provider, nextDate, and `extension.<key>` | `_prevention` r |
| `form.earlier@1` | `source`, `distinctBy?`, `fields` | earlier saved records of a granted source | access of that form |
| `episode.current@1` | `type` | id, state, startDate, dueDate | `_form` r |
| `document.linked@1` | `kind` | id, date, linked | `_lab` r |
| `billing.employers@1`, `billing.claims@1` | — | earlier claim numbers and employers | `_billing` r |

## Lookup operations

| Operation | Input | Rows |
|---|---|---|
| `directory.provider@1` | `query?`, `active?` | number, lastName, firstName, formattedName, phone, fax, type |
| `directory.specialist@1` | `query`, `number?` | number, lastName, firstName, formattedName, title, address, phone, fax, specialty |
| `directory.letterhead@1` | — | code, name, address, phone, fax |
| `code.search@1` | `system` = `icd9`, `fee`, `bodyPart`, `natureOfInjury`; `query` | code, description |
| `preset.answers@1` | `name` | question, value: a preset kept by the clinic |
| `setting.choices@1` | `key` | value: a published site setting that holds a list |

## Write operations

| Operation | Input | Output | Privilege |
|---|---|---|---|
| `measurement.append@1` | type, value, date, comments?, instruction? | id | `_measurement` w. Validated by the clinic's own rule for the type |
| `prevention.append@1` | type, date, refused?, provider?, extension{…} | id | `_prevention` w |
| `prevention.retire@1` | id, reason | id | `_prevention` w |
| `episode.advance@1` | type, id?, state, dueDate?, closed? | id | `_form` w. One open episode per type; a closed or superseded one is refused |
| `encounter.append@1` | text | — | `_eChart` w. Offered to the open note, never written into a signed note |
| `medication.review@1` | reviewed version, reported rows | snapshot id | `_rx` r. Refuses if the list changed since it was reviewed |
| `requisition.link@1` | report id | — | `_lab` w |
| `billing.claimReport@1` | the claim report's own field names | report id, next address | `_billing` w. The billing module keeps its own rules |

`requires.operations` of the manifest lists exactly the operations that the package uses; the compiler refuses one too many or too few. A write in `behaviour.operations` needs `"load": "demand"`, and the command that invokes it needs a `confirm` step before it.

A write is executed inside the transaction that saves the revision and is recorded in the same receipt, so a repeated request returns the first result and never writes twice. A write that belongs to another system is queued in the delivery table and shown as pending until it is confirmed.

## Links

`behaviour.links.<name>.to` is one of: `encounter`, `consultation.new`, `measurement.history`, `medication.list`, `prevention.list`, `form` (another form, by alias name), `form.history`, `planner.annual`, `lab.results`, `provider.lookup`, `specialist.lookup`, `careTeam`, `billing.new`, `asset` (a PDF or image of the package), `reference` (a site setting that holds an https address, named by the host's published list). An address in a package is never followed.
