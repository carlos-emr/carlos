# Design: One stored form for phone and fax numbers, backed by libphonenumber

**Date:** 2026-12-10
**Status:** Draft for review. Nothing is built. Four decisions are open (next section);
the target branch is settled.
Revised the same day for an owner requirement: the original of every value the conversion
changes is archived and kept (see "Originals"). Revised again after an independent reviewer
read the first draft as its builder (see "How this was checked").
**Target:** `release/2026.08` (owner's decision, 2026-12-10). The forward merge to `develop`
is not part of this work; checking it is tracked in #7153.

## Summary

CARLOS has no shared rule for phone and fax numbers. Each screen and interface saves what was
typed, and at least twenty separate pieces of hand-written code clean numbers up for their own
purpose. OSCAR 19 data arrives in every format people have typed over 19 years.

The proposal:

1. **One stored form.** Every contact field holds either nothing or one number written one way:
   `604-555-1234` for North American numbers and `+442079460958` for all others, with ` x123`
   for an extension where the field has no separate extension box. This is the E.164 number
   written in national style; either converts to the other without loss.
2. **One library, one class.** Google's libphonenumber reads every number, behind a single
   `PhoneNumbers` class with strict rules on top (the library alone is unsafe on legacy data;
   see "What the library does to legacy values").
3. **A one-time conversion** of existing data that rewrites what it can prove is the same number,
   archives the original of every value it changes, leaves everything else exactly as it is,
   and lists what it left.
4. **Nothing silent.** A value that is not in the stored form is always visible on a review page
   and counted at start-up, whichever route it arrived by.

It fits one issue and one pull request in `carlos`, provided the application runs the
conversion itself (decision 3). A small pull request in `carlos-ctl` is optional and only adds
the conversion's counts to the import report.

## Decisions for you

| # | Decision | Recommended | Alternative | Why it matters |
|---|---|---|---|---|
| 1 | What is physically stored | `604-555-1234` (national style; E.164 derived on demand) | `+16045551234` (E.164 text in the column) | The database is read directly by 1,579 eForm templates, report templates and billing code. See "Approaches". |
| 2 | Target branch | **Settled: `release/2026.08`** | — | The topic branch is cut from `release/2026.08` and the PR goes back to it. `develop` has SMS and patient-portal phone code that this work does not touch; #7153 tracks checking it after the forward merge. |
| 3 | What starts the conversion | The application, in the background each time it starts, until nothing is left to convert. One PR, no operator step, every route covered | Operator-run only: a step in `carlos-ctl db-migrate` and `import-o19`, plus matching steps in `carlos-podman` and the devcontainer script. Three repositories, and a banner until someone runs it | `docs/database-schema-management.md` says production schema changes never happen on app boot. This is a data change with different risks, but it is your rule to extend or not. |
| 4 | Text typed beside a patient's number, e.g. `604-555-1234 (mom)` | Convert the number and move the text to that patient's phone comment as `Home phone: (mom)` | Leave the value as it is and list it for review | Decides whether the review list is short or holds every annotated number. |
| 5 | Seven-digit numbers, e.g. `555-1234` | Leave as they are and list them for review | Add the clinic's `phoneprefix` area code | Adding an area code is a guess; overlay regions make it wrong for some patients. |

Calls I made that you can overrule are listed under "Calls made in this design".

## How this was checked

- **Four read-only sweeps** of the checked-out repositories: every phone-like column in the
  current Flyway schema; every place code parses, checks, formats, searches or sends a number;
  the `carlos-ctl` import pipeline; and the sibling repositories.
- **The library was run** (Java 9.0.45 and the Python port 9.0.45) on 49 legacy-style values.
  The two gave identical results.
- **Prototype conversion rules were run** over CARLOS's own BC reference data
  (`bc/V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql`): 41,036 non-empty phone
  and fax values in `billingreferral`, `pharmacyInfo` and `professionalSpecialists`.
- **A builder's read.** An independent reviewer read the first draft against the code as the
  person who would have to build from it. It confirmed the column widths, the `preferredPhone`
  defect, the named helpers and writers, and that the OSCAR 19 import's pristine check and
  verification are not disturbed. It found four gaps, each now closed in this document: the
  first trigger design did not reach the devcontainer; the `*` marker was missing from the
  rules; nothing said what a save does with the add-patient form's prefilled `905-` or with
  an inline extension; and the CDS import's receipts were not considered.

Limits: the sweeps read `main`, not `develop`. The prototype rules are rough (they mishandle
some extension spellings), so its "left for review" count is an upper bound. No clinic data was
available; patient data will have more free text than reference directories. Two mechanisms
are designed but not run: the background conversion at start, and restoring from the archive
of originals.

## What exists today

**Storage.** About 45 contact fields in 15 tables hold numbers as typed. In three of those
tables the number sits inside a key/value row or an XML text column (`demographicExt`,
`property`, `provider.comments`). There is no check constraint, no validation annotation and
no shared helper. Widths run from
`varchar(10)` to `varchar(255)`. Extensions are stored three ways: a separate field (patient
home and work, `Contact.workPhoneExtension`), inline as ` ext 123`, and inline as `x123`.

**Format in practice.** In the BC reference data, 75.7% of values are already `NNN-NNN-NNNN`,
23.4% are the same numbers in another style, and under 1% are something else (two numbers,
missing digits, `N/A`, a truncated extension). `NNN-NNN-NNNN` is also what the Master Record's
on-blur script writes, what the CDS import writes, and what the provider phone and fax pages
require.

**Hand-written rules.** Each of these has its own idea of a valid number:

| Area | Code | Rule today |
|---|---|---|
| Fax sending | `SRFaxProviderClient.toCallerId10`, `normalizeDestinationNumber`; `FaxDestination.forQueue`; `ConfigureFax2Action.normalizeFaxNumber`; `FaxManagerImpl.validateFaxNumber`; `FaxRecipient.setFax`; `FaxImporter.sameFaxLine` | digits only, North American, several slightly different length rules |
| Consultation and Rx fax | `EctConsultationFaxForm`, `EctConsultationFormRequestUtil`, `FrmCustomedPDFServlet`, `ViewScript2.jsp` | strip non-digits |
| BC billing | `Misc.areaCode`, `Misc.phoneNumber`, `Misc.cleanNumber` (WCB, Teleplan) | first three digits are the area code |
| CDS | `CdsPhoneComponents.combine`, `CdsContactPersister.phoneWithExtension`, legacy `Util.onlyNum` | builds `AAA-EEE-NNNN`, appends ` ext ` |
| Provider preferences | `ProEditPhoneNum2Action`, `providerPhone.jsp`, `providerFax.jsp` | two different patterns; a refused fax shows a database error (#7148) |
| Browser | `formatPhoneNum` (two copies), `checkPhone`, `isFaxNumberCorrect`, appointment search, fax resend, pharmacy filter | six unrelated patterns |

**Reading.** Search is `LIKE '%typed%'` on the stored text, so `6045551234` does not find
`604-555-1234`. Print surfaces, eForm variables, REST, SOAP, HL7 and FHIR output the stored
text unchanged.

**A convention that is easy to miss.** A `*` typed inside a patient's number marks it as the
preferred number. The eForm variable `preferredPhone` (`apconfig.xml:339`) depends on it. The
library silently drops the `*`.

**Sibling repositories.** `eformbox`: 1,579 templates print stored phone and fax values into
fixed-width boxes, and 687 preset fax numbers in mixed formats that the fax path receives as
typed. `carlos-portal`: sends E.164 strings to CARLOS in contact reviews (received by code
that is on `develop` only) and receives no phone from it. `mycarlos`, `drugref2026`, `carlos-podman`: no dependency on the stored form.

## What the library does to legacy values

Measured, default region `CA`. This is why the library sits behind strict rules of our own.

| Typed value | Library result | Problem |
|---|---|---|
| `604-555 CELL` | `+16045552355`, valid | Letters are read as keypad digits. A note becomes a real-looking number. |
| `604-555-1234 (mom)` | `+16045551234666` | Same cause. Flagged as too long only by luck of length. |
| `555-1234` | `+15551234`, "possible" | Seven digits pass `isPossibleNumber`. |
| `604-555-1234*` | `+16045551234` | The preferred-number marker is dropped without notice. |
| `604-682-2344 ext` | `+16046822344398` | A bare `ext` is read as digits. |
| `604-555-1234 poste 12` | too long | French extension label not understood. |
| `257-555-1234`, `942-200-1234` | valid in 9.0.45 | Area codes added in 2025. An older library calls them invalid, so "valid" cannot be a reason to refuse. |
| `604-555-1234 / 604-555-9999` | parse error | Correctly refused. |

## Goals

- Every contact field holds nothing, one number in the stored form, or a legacy value that is
  listed for review. No fourth state.
- One class reads numbers for every purpose: saving, faxing, texting, HL7, CDS, billing, search.
- Legacy data is converted once, by the same class, on every route data can arrive by.
- A value that cannot be proven to be the same number is never changed.
- The original of every value the conversion changes is kept, so any later validation can
  compare against what the clinic's data actually said, and the conversion can be undone.
- No number, extension, note or preference is lost.
- What users and outside systems see for an ordinary number does not change.

## Non-goals

- Faster phone search (#3153). Search becomes format-independent, not indexed.
- Click-to-dial links (#852). This makes them a one-line follow-up.
- Changing the phone rules inside `carlos-portal`, or the eForms in `eformbox`.
- Rewriting copies of a number that are part of a record (see "Scope").
- Bulk tools on the review page.

## Anti-goals

- Guessing: adding an area code, choosing one of two numbers, reading letters as digits.
- Refusing a save because of a phone value the user did not touch.
- Refusing a number only because the library's data does not know its area code yet.
- Showing `+16045551234` on a printed form, label or eForm.
- A conversion that passes while leaving values it could have converted.
- Overwriting a stored value whose original has not been archived first.

## Scope: which fields

Three kinds of place hold a number. Only the first is converted.

**Contact fields** — the current number someone would dial or fax. Converted and enforced.

| Table or store | Fields |
|---|---|
| `demographic` | `phone`, `phone2` |
| `demographicExt` | `demo_cell` (number); `hPhoneExt`, `wPhoneExt` (extension digits); `phone_preference` |
| `provider` | `phone`, `work_phone`; inside `comments` XML: `xml_p_pager`, `xml_p_cell`, `xml_p_phone2`, `xml_p_fax` |
| `property` | `rxPhone`, `faxnumber`, `appointmentCardPhone`, `appointmentCardFax`, `APPT_CARD_PHONE`, `APPT_CARD_FAX`, `pref.fax` |
| `clinic` | `clinic_phone`, `clinic_fax`; `clinic_delim_phone`, `clinic_delim_fax` (each `\|`-separated entry) |
| `site` | `phone`, `fax` |
| `Contact` | `residencePhone`, `cellPhone`, `workPhone`, `fax`; `workPhoneExtension` (extension digits) |
| `professionalSpecialists` | `phone`, `fax`, `privatePhoneNumber`, `cellPhoneNumber`, `pagerNumber` |
| `pharmacyInfo` | `phone1`, `phone2`, `fax` |
| `billingreferral` | `phone`, `fax` |
| `billing_on_3rdPartyAddress` | `telephone`, `fax` |
| `Institution` | `phone`, `fax` |
| `Facility`, `program`, `dataExport` | `contactPhone`; `phone`, `fax`, `emergencyNumber`; `contactPhone` |

**Records** — a copy of a number as it was at a moment. Never rewritten; shown as stored.
`demographicArchive`, `demographicExtArchive`, `providerArchive`, `consultationRequestsArchive`;
letterhead phone and fax on consultation requests and responses; `faxes`; every `form*` table,
`formBCAR2020Data`, `wcb`, `formWCB`; received lab and HL7 tables (`labPatientPhysicianInfo`,
`mdsPID`, `hl7_*`); `eform_values`; `billing_on_ext`; logs; CDS import ledgers.

**Protocol values** — a number in the exact form a provider's API requires. Checked with the
shared class, stored as the provider requires. `fax_config.faxNumber` (ten digits, SRFax caller
ID and the key matched against `faxes.faxline`).

Settings in `carlos.properties` (`clinicPhone`, `clinicSatellitePhone`, `phoneprefix`, …) are
not data and are not converted.

## Approaches

**A. E.164 text in the column (`+16045551234`), formatted wherever it is shown.** The textbook
layout. It suits a system where every read goes through application code. CARLOS is not that
system: eForm variables are SQL over the column, and so are report templates, Query by Example
and label templates, and clinics bring their own of each from OSCAR 19. Under A, each of those
prints `+16045551234` or needs new formatting code at its boundary; a clinic report that
filters `phone LIKE '604%'` returns nothing without any error; `Misc.areaCode` would send
`160` as a WCB area code. It also changes the CDS import and export contracts, which today
write and expect `AAA-EEE-NNNN`. Largest change, and the one with silent failure modes.

**B. National style in the column (`604-555-1234`), E.164 derived by the shared class.**
The same number, losslessly, in the form three quarters of the data and most of the code
already use. Nothing that reads the database changes. Code that needs E.164 (SMS, the portal,
`tel:` links) asks the shared class. Cost: the column text is a house form, not E.164, so a
future integrator reading the database must know the rule; non-North-American numbers are
stored as E.164, so the column has two shapes. Smallest change; no silent failure mode found.

**C. B plus database-generated E.164 columns** (`phone_e164` computed by MariaDB from the
stored form, indexable). Gives integrators E.164 in the database and gives #3153 an index.
More schema, and it cannot cover the key/value stores. Can be added later without touching B.

**Recommended: B**, with C left as a follow-up. Dropped earlier: keeping the typed value and
adding a second normalized column beside it (storage stays unnormalized and the two drift);
normalizing in SQL during the import (cannot use the library); normalizing in Python inside
`carlos-ctl` (a second implementation of the rules, a new dependency, and the import copies
rows on the database server, never through Python).

## Design

### The stored form

```
North American:   NNN-NNN-NNNN            604-555-1234
Other countries:  +<country><number>      +442079460958
Extension:        <number> x<1-10 digits> 604-555-1234 x123
```

- North American numbers never carry a leading `1`. Area code and exchange each start 2–9.
- The extension suffix is used only in fields with no separate extension field. Patient home
  and work extensions stay in `hPhoneExt` and `wPhoneExt`; `Contact` keeps `workPhoneExtension`.
- The form is defined by this grammar, not by the library's formatter, so a library upgrade
  cannot change what counts as stored form.
- Longest value: 28 characters.

### One class

`PhoneNumbers`: a static class with no dependencies except libphonenumber
(`com.googlecode.libphonenumber:libphonenumber`, Apache-2.0, 360 KB, no dependencies of its
own). Everything else in CARLOS is forbidden from importing the library; a unit test enforces
it.

It reads a value and answers one of: empty, a number (stored form, E.164, extension, and
whether the library recognises the range), or refused with a reason. Rules, in order:

1. Trim. A placeholder reads as empty: a word on a fixed list (`N/A`, `none`, `-`, …), an
   area code with nothing after it (`905-`, `(604)`), or the clinic's configured
   `phoneprefix`. A short service code such as `911` is neither a placeholder nor a number: it
   is refused and never cleared. Unusual digits, dashes and spaces are folded by the library.
2. Refuse if any character is present other than digits, spaces and `+ - . ( ) /`, except a
   recognised extension label (`x`, `ext`, `ext.`, `poste`, `#`) followed by digits. A
   dangling label with no digits is dropped. This is what stops letters being read as digits
   and stops a `*` being dropped unnoticed; the patient form and the conversion take the `*`
   off themselves, as the preferred-number marker, before the value is read.
3. Parse with region `CA`. Require a full-length number; seven digits are refused.
4. For country code 1, require the area code and exchange to start 2–9.
5. The digits of the result must equal the digits of the input, allowing only a leading `1`,
   or `011` plus country code. Otherwise refuse. This is the guard against any library
   behaviour not foreseen here.
6. Whether the library recognises the range is reported, never used to refuse.

It also answers: is this text in stored form (pure pattern check); the E.164 form; the dial
digits a fax provider needs; whether two values are the same number; the `tel:` address.

For a patient's home, work and cell values it also splits what was typed into its parts: the
number, an inline extension, the `*` marker, and any text that holds no digits. The conversion
and every save path use this one split, so they cannot disagree about the same value.

A shared case file, `scripts/fixtures/phone/phone-number-cases.json`, lists inputs and the
expected answer. The Java test and the browser-script test both run from it, as
`data-uri-carrier-cases.json` does for eForm signatures. Every value in "What the library does
to legacy values" is in it.

### Saving

| Route | Behaviour |
|---|---|
| Interactive forms (patient, provider, preferences, clinic, site, pharmacy, specialist, contact, program, facility, institution, referral doctor, third-party address, fax settings) | A changed value must read as a number or as empty. If not, the form returns with the typed value kept and a message showing accepted examples. A placeholder is saved as empty, so the add-patient form's prefilled `905-` (`add-form-personal.jsp:703`) does not block a registration. On the patient form an inline extension goes to the extension box when that is empty or equal and is refused when it differs; a trailing `*` sets the preferred number; text beside a number is refused with a pointer to the phone comment box. An unchanged value is never checked, so a legacy value cannot block an unrelated edit. Fixes #7148. |
| Machine interfaces (REST, SOAP, CDS import, HL7 patient create and update) | Never refuse on a phone value. A number is stored in the stored form and a placeholder as empty. For a patient value with an extension, marker or text beside the number, a route that can write the patient's extension rows applies the same split as the conversion; a route that cannot stores the value as sent, and the next conversion run splits it (text as decision 4 settles) and archives what was sent. Anything else is stored as sent and appears on the review page. The CDS import is stricter: see "CDS import and export". |
| A write path that skips these checks | It stores what it was given. Nothing rewrites it on the way in. The conversion's next run converts it and archives what was stored, like any legacy value. Only the conversion ever rewrites a value that is already stored, so there is exactly one place where originals have to be archived. |
| Key/value stores and `provider.comments` | Handled at their writers, which are few and listed in the sweep (`DemographicAddRecord2Action`, `DemographicEditVersion`, `CdsDemographicPersister`, `ProviderPropertyAction`, `ProEditPhoneNum2Action`, `ProEditFaxNum2Action`, `ProviderManager2`, `ProviderProperty2Action`, `UserPreference2Action`, the two provider admin JSPs). |

The server decides. The browser keeps one small shared script that tidies an entry of ten or
eleven digits and ordinary punctuation on blur, replacing the two copies and the five other
patterns. Unlike today's script it leaves a value alone when it holds an extension, a `*` or
any other text, so the server sees what was typed. No phone library is shipped to the browser.

### Using a number

Each hand-written rule in "What exists today" is replaced by a call to `PhoneNumbers`, keeping
its output contract:

- **Fax:** the queue value, the SRFax dial form and the ten-digit caller ID stay exactly as
  they are; only the reading is shared. The existing fax tests must pass unchanged. Any input
  whose result changes is listed in the PR.
- **BC billing:** area code and local number come from the parsed number, not from character
  positions.
- **CDS:** `CdsPhoneComponents` keeps its contract. The inline extension spelling changes from
  ` ext ` to ` x`; `docs/cds-clinical-import-contract.md` and the 20-character rules are updated
  with it. The import's own writers change too: see "CDS import and export".
- **Search:** the typed term is reduced to digits and matched against the stored text with
  punctuation ignored, and also matched as typed so legacy values are still found.

Print surfaces, eForm variables, REST, SOAP, HL7 and FHIR output need no change: they already
output the stored text.

### CDS import and export

Checked in the code after the reviewer raised it:

- The CDS import writes a source phone that arrives as one text value exactly as it was sent
  (`CdsDemographicPersister`, `CdsContactPersister`, `CdsDemographicRelationsService`). Only a
  number sent as separate parts is built as `AAA-EEE-NNNN`.
- The import keeps a receipt of each row it wrote. A resumed import checks those receipts and
  treats a difference as drift that needs reconciliation (`docs/cds-import-ledger.md`).
- The CDS export compares a patient's phone rows with those receipts. A changed row is
  exported as a CARLOS edit that replaces the source's phones
  (`CdsExportDemographicRetainedPhonesReconciler`).

A conversion that restyled a value the import wrote would therefore make a paused import fail
its check, and make an untouched imported chart export as edited. Two things prevent it:

1. **The import writes the stored form itself.** Its three phone writers read each value
   through `PhoneNumbers`, with the same patient split, before the row and its receipt are
   written. The import report gets a notice, as `CDS_PHONE_COMPONENTS_COMBINED` and
   `CDS_CANADIAN_PROVINCE_NORMALIZED` give today. The source value stays in the import's
   retained source, as now. Nothing the import writes is then a value the conversion would
   change.
2. **The conversion keeps out of the import's way.** It does not run while a CDS import holds
   the maintenance state or has an unfinished run, and it checks again before each batch.

Charts imported through the CDS import before this version are treated like any other stored
data: converted, with the original archived. A later CDS export of such a chart reports its
phone as edited in CARLOS and sends the current number, and an import left unfinished across
the upgrade needs the documented reconciliation. CARLOS is not in clinical use and import
admission is off by default, so this should reach test systems only. It is listed under
"Calls made".

`CLAUDE.md` requires a change to the import's persisters to follow the clinical and
legacy-reader contracts and to be qualified on the fresh ON and BC MariaDB tier with the
packaged WAR. That qualification is part of this pull request.

### Preferred number

The `*` marker moves out of the number into the existing, currently unused,
`phone_preference` key (`H`, `W` or `C`). The Master Record shows which number is preferred
and lets staff choose it. A trailing `*`, typed or sent, is read the same way on every route
and sets the preference. (Today the Master Record's on-blur script removes a typed `*` from a
ten- or eleven-digit number, so in CARLOS the marker survives only in imported data.) The
`preferredPhone` eForm variable reads the key and prints the number without the `*`. This also
fixes that variable returning the home number when the work number is marked.

### The one-time conversion

One class in the application. It walks the contact fields table by table in primary-key
batches. For each value:

| Value | Example | Action |
|---|---|---|
| Already in stored form | `604-555-1234` | None |
| Same number, other style | `(604) 555-1234`, `6045551234`, `1-604-555-1234`, `604.555.1234 ext` | Rewrite |
| Extension inline, field has a separate extension | patient `phone` = `604-555-1234 x22` | Rewrite the number; put `22` in `hPhoneExt` if that is empty or equal. If it holds a different extension, leave both and list for review |
| Preferred marker | patient `phone` = `604-555-1234*` | Rewrite the number; set `phone_preference` |
| One number plus text with no digits, patient fields only (decision 4) | `604-555-1234 (mom)` | Rewrite the number; append `Home phone: (mom)` to the phone comment |
| Placeholder with no number | `905-`, `(604)`, `N/A`, `none`, `-` (rule 1; fixed list in the case file) | Clear |
| Anything else | `555-1234`, `604-555-1234 or 778-555-0000`, `604-555-123`, `unlisted`, `911` | Leave exactly as it is |

Properties:

- **Proof before write.** A rewrite happens only when rule 5 holds. Nothing else is changed.
- **Safe to repeat.** Each update applies only if the value is still what was read. A second
  run finds nothing to do. An interrupted run continues.
- **Originals archived.** See the next section.
- **Report.** Counts per table, field and outcome. No numbers, no patient identifiers.
- **Switch.** A property turns the conversion off if it has to be stopped in the field.

Measured on the BC reference data with the rough prototype: 99.1% of 41,036 values were
already in stored form or converted; 0.9% (about 380) were left. Better extension handling
will lower that. A fresh BC install will therefore start with some reference-directory entries
on the review page. They are real directory data with real defects (for example
`604-875-4714,604-875-5848` in one specialist's phone), and this design does not hand-edit
them.

### Originals

Every value the conversion changes has its original archived first, in a new table,
`phone_number_original`: which table, which field or key, which row, the value before, the
value after, what was done (restyled, extension moved, text moved, preference moved,
placeholder cleared), which run, and when. This applies to a plain restyle as much as to
anything else, and to every field the conversion writes, including the ones it moves things
into (`hPhoneExt`, `wPhoneExt`, `phone_preference`, the phone comment).

- **Same transaction.** The archive row and the change commit together. There is never a
  changed value without its original.
- **Kept.** The application never deletes or edits these rows. Removing them would take a
  deliberate later migration. They are in the application's own database, so they are in every
  backup and exist on every route, not only after an `import-o19`. (The import's staging copy
  is dropped by `--cleanup`, and its `o19_archive` schema exists only for imports.)
- **Restorable.** Writing the archived originals back reproduces the contact fields exactly as
  they were. A test proves this on a database with every kind of legacy value.
- **Usable for validation.** A validator gets the clinic's original value for any contact
  field as "the archived original if there is one, otherwise the current value".
  `docs/phone-numbers.md` gives the query. The conversion's own check is a query over this
  table: every restyle row must satisfy the digits rule.
- **Protected.** The table holds patient phone numbers. It is `restricted` in
  `carlos_report_grants.sql`, so Query by Example and Report by Template cannot read it.

Size: about a quarter of the BC reference values needed a change. A clinic with 100,000
patients should expect on the order of 100,000 to 200,000 rows.

Values the conversion leaves alone need no archive: they are still in place, unchanged.
Records (completed forms, archive tables, logs, received labs) are never touched at all.

### When the conversion runs

Data reaches a CARLOS database by five routes, and no existing step is common to all of them:

| Route | How migrations are applied | Sees the clinic's rows? |
|---|---|---|
| Packaged install or upgrade | Flyway, from `carlos-ctl db-migrate` | Yes |
| OSCAR 19 import (`import-o19`) | Flyway runs first, on the empty database; the data is copied in afterwards | No |
| In-place adoption (`db-baseline`) | Flyway forward migrations over the clinic's data | Yes |
| Devcontainer | `populate_db.sh` pipes the SQL files through the `mariadb` client; no Flyway | n/a |
| `carlos-podman` | pipes the SQL files through its own `carlos-ctl db`; no Flyway | n/a |

A Flyway migration or hook therefore cannot be the trigger: it misses imports, the
devcontainer and Podman. The one thing every route ends with is the application starting.

**Recommended (decision 3): the application converts.** Shortly after start, and once a day
after that, a background task checks the contact fields. If any value could be converted and
has not been, it runs the conversion. It takes a database lock (`GET_LOCK`, as `CdsImportMaintenanceService` does) so
only one server works at a time, does not delay start-up, and is safe while staff work because
each update applies only if the value is unchanged. When nothing is left it does nothing. It
records each run's status and counts. A property, `carlos.phone.conversion = auto | off`,
turns it off; `off` still counts and reports.

A failure never stops the application from starting or serving. A row whose update fails is
skipped and counted, the rest of the run continues, and the run is recorded as incomplete and
tried again at the next one. If the lock is held, another server is converting and this one
does nothing. Rows loaded while the application is running (`carlos-ctl demo-data`, a load by
hand) are converted at the next daily run or start, or at once from "Run now" on the review
page.

After the first complete run, a later run that finds something to convert means some write
path is not using the shared rule. The run still converts and archives it, and records a
warning naming the table and field, which the review page shows.

This covers a fresh install, an upgrade, an import (the first start after `import-o19`
converts the clinic's rows, after the import's own verification has finished), an adoption, a
restored old backup, rows loaded by hand, the devcontainer and Podman, with no step for anyone
to forget.

It departs from the written rule that production schema changes never happen on app boot.
The reasons that rule exists do not apply in the same way: schema changes are not
transactional and can leave a half-changed schema, while this is row by row, provable (rule
5), repeatable and recorded. It is still a change to patient contact data that no operator
typed a command for, which is why it is a decision and not a call.

**Alternative: operator-run only.** The conversion is exposed as a Flyway after-migrate
callback registered by `FlywayRunner`, so `carlos-ctl db-migrate` runs it. `import-o19` gains
a step after its verification phase (a `carlos-ctl` PR), `carlos-podman` gains one (a third
PR), and `populate_db.sh` gains one. The application only counts and shows a banner until it
has been run. Nothing is silent, but it is three repositories and it depends on each tool
being updated. It also raises questions the recommended route does not. The package's
post-install step runs `carlos-ctl db-migrate` and leaves the service stopped when it fails,
so a conversion failure would have to be reported without failing the migrate. `FlywayRunner`
is given only `FLYWAY_*` settings, so the off switch could not be a `carlos.properties`
value. And `db-migrate` does not check whether the application is running or a CDS import is
unfinished.

Either way, the application's own check is what detects unconverted values; it never relies
on a flag that says the conversion was run.

### Review page

Administration → "Phone numbers to review". A live query over the contact fields for values
not in stored form, so there is no second table to fall out of step. Each row: where it is,
the value, the reason, a suggestion where one exists (for example the single number found in
the text), and a link to the record. The list is read-only; fixing is done on the record's
own form.
Viewing is logged. A second filter lists stored-form numbers whose range the library does not
recognise, as a prompt to check for typing errors. The page also shows the conversion's state:
finished and when, running, failed, or switched off with the number of values waiting.
Administrators see a banner while it is failed or switched off with values waiting. An
administrator with write access can start a run from the page ("Run now"). The page also
shows, by table and field, any values converted after the first complete run.

### Schema

Forward Flyway migrations only:

- Widen to `VARCHAR(32)` each contact column that carries an inline extension and is narrower
  than 28: `pharmacyInfo` (3), `clinic.clinic_fax`, `provider.phone`, `billingreferral` (2),
  `billing_on_3rdPartyAddress` (2), `Institution` (2). Widen only; never narrow.
- New table `phone_number_original` (see "Originals"), listed as `restricted` in
  `carlos_report_grants.sql` and in `QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES`.
- Regenerate the physical schema contract and the OSCAR 19 import manifests with their tools.
  The manifest format does not change.

### Guards against omission

- **Field list.** One Java list names every phone-like column and key and its kind: contact
  field, record, protocol value, or not a phone. A test reads the physical schema contract
  and fails the build when a column whose name looks like a phone is not on the list. A future
  migration cannot add a phone column without classifying it. The conversion, the review page
  and the start-up check all read this list, so they cannot disagree.
- **Library boundary.** A test fails if any class other than `PhoneNumbers` imports the
  library, and if a removed helper (`Misc.cleanNumber` and the others) reappears.
- **Shared case file** for the Java and browser rules.

## Calls made in this design

- Interactive forms refuse a bad value; machine interfaces never do. A REST client that sends
  free text today keeps working, and the value is listed for review.
- Archives are not rewritten. The Master Record's phone history compares values as numbers,
  so the first save after conversion does not show a change that did not happen.
- No phone library in the browser; the server is the authority.
- Placeholders are cleared, not listed. Each cleared value is archived like any other.
- There is no rewrite-on-save safety net in the entities. It would change stored values
  without archiving them. The daily conversion run does that job instead.
- Originals are archived for values that were already stored when the conversion reached
  them. A value typed or sent afterwards is saved in the stored form as it arrives and its
  typed spelling is not kept, as the Master Record's on-blur script and the CDS import already
  behave today. The CDS import keeps its own record of source values, which this design does
  not change. If validation also needs the as-sent spelling of new values from REST, SOAP or
  HL7, the same archive can take a row at save; say so and it is added.
- The preferred-number marker becomes a stored preference with a small Master Record control.
- Reference-directory defects shipped in CARLOS's seed data are listed, not hand-corrected.
- `fax_config.faxNumber` stays ten digits because SRFax and the inbound match require it.
- The CDS import stores the stored form and reports a notice. Charts it imported before this
  version are converted like other data and afterwards export as edited (see "CDS import and
  export"). If you have such systems to protect, say so.
- A placeholder typed in a form is saved as empty, not refused.
- On the patient form, text typed beside a number is refused, because the user is there to
  move it. From a machine interface it is stored and handled by the conversion (decision 4).
- Short service codes such as `911` are left as they are and listed, never cleared.
- The review page has a "Run now" button.

## What users will notice

1. A number typed in any usual style is saved as `604-555-1234`.
2. A changed phone or fax value that is not a full number is refused with a message that says
   what is accepted.
3. A leading `1-` is no longer kept.
4. Extensions read ` x123` everywhere; today they vary by screen.
5. The preferred number is chosen with a control; forms print it without `*`.
6. Searching by phone works whatever punctuation is typed.
7. A pharmacy fax saved with a switchboard prefix (`9-604-…`) is listed for review. It cannot
   be dialled through SRFax today either.

## One issue, one pull request

**Issue.** Title: "Phone and fax numbers: one stored form, one library, one-time conversion of
legacy data". Type: Feature. It carries this design's goals, the field table, the "what users
will notice" list and the acceptance criteria below as its checklist. It closes #7148 and
refers to #852 and #3153 as follow-ups and to #7153 for the forward merge. Defects found on the way that are not about format are
filed separately (see the end).

**Pull request in `carlos`.** One PR, built as commits that each pass CI, so it can be
reviewed in order:

1. Library, `PhoneNumbers`, case file, tests. No behaviour change.
2. Field list and its build test. No behaviour change.
3. Migrations, grant list, regenerated contract and manifests.
4. The conversion and its tests. Not yet triggered.
5. Saving: form checks, key/value writers, shared browser script.
6. Using: fax, billing, CDS (import writers, contract documents, qualification), search; old
   helpers removed.
7. Preferred number.
8. Review page, conversion status, banner, "Run now".
9. The background task at start. This is the commit that turns it on.
10. Documentation: a new `docs/phone-numbers.md`, a `CLAUDE.md` section, release notes, the
    import runbook, the CDS contract; browser checks.

The topic branch is cut from `release/2026.08`, as `docs/release-process.md` requires, and
the PR goes back to that branch. Its migrations take the next free numbers in the release
line's `V1.0.59.NN` sequence. Maintainers forward-merge the release branch into `develop`
afterwards; `develop` has SMS and patient-portal phone code and columns that this work does
not cover, and #7153 lists what to check there. The field-list and library-boundary tests
will fail the build on `develop` until those are dealt with, so the gap cannot be merged
unnoticed.

Size: an estimate from the sweep lists is 150–200 files. That is large for one review. The
order above and the build-failing tests are what make it reviewable; splitting it would mean
a period where some screens save the new form and others do not, which is the state this work
exists to end.

**Optional pull request in `carlos-ctl`.** Not needed for correctness under the recommended
trigger. It would make `import-o19` say in `report.txt` that phone numbers are converted at
first start, and `carlos-ctl check` report the conversion's state. If decision 3 goes the
other way, this PR becomes required and larger: see "When the conversion runs".

## Acceptance criteria

- [ ] Every phone-like column in the physical schema contract is on the field list; the build
      fails when one is not.
- [ ] No class but `PhoneNumbers` imports libphonenumber; the hand-written helpers are gone.
- [ ] Every case in the shared case file passes in Java and in the browser-script test.
- [ ] For every accepted input, reading the stored form again returns the same stored form.
- [ ] On fresh ON and BC MariaDB databases, after migrate: no contact value remains that the
      conversion could convert; a second run changes nothing; an interrupted run completes.
- [ ] A value edited between read and write is not overwritten by the conversion.
- [ ] Every value the conversion changed has its original in `phone_number_original`, written
      in the same transaction; the number of changed values equals the number of archive rows.
- [ ] Writing the archived originals back over a converted database reproduces the contact
      fields exactly as they were before the conversion.
- [ ] No code other than the conversion updates a contact field that already holds a value
      without that value being typed or sent in the same request.
- [ ] `phone_number_original` cannot be read through Query by Example or Report by Template.
- [ ] Each interactive form: accepted styles save as stored form; a bad changed value returns
      with the value kept and the message; an unchanged legacy value does not block the save.
- [ ] The add-patient form saved with the home phone left at its prefilled `phoneprefix`
      stores an empty phone and is not refused.
- [ ] REST, SOAP, CDS import and HL7 patient updates never fail on a phone value.
- [ ] After a CDS import of fixtures holding phones in every legacy style, a conversion run
      changes nothing; a resumed import passes its receipt check with a conversion run in
      between; the CDS export of an imported, unedited chart is identical before and after a
      conversion run.
- [ ] The conversion does not start, and stops between batches, while a CDS import holds the
      maintenance state or has an unfinished run.
- [ ] After the browser and API checks have exercised every write path, a conversion run
      changes nothing.
- [ ] No short service code is cleared or rewritten.
- [ ] The existing fax, CDS and WCB tests pass unchanged, or each changed expectation is
      listed with its reason.
- [ ] An eForm that prints `phone`, `cell`, `clinic_fax` and `preferredPhone` shows the same
      text as before for a number that was already `NNN-NNN-NNNN`.
- [ ] Phone search finds a patient from `6045551234`, `604-555-1234` and `(604) 555-1234`.
- [ ] The review page lists exactly the contact values not in stored form.
- [ ] Starting the application over unconverted data converts it in the background; with two
      servers on one database only one converts; with the property `off` nothing changes and
      the banner shows the count.
- [ ] A failed run is logged, shown on the review page, and retried at the next run. A
      failure does not prevent start-up or any request; failing rows are counted and the run
      is shown as incomplete.
- [ ] The install test (`scripts/deb-upgrade-verify.sh`) and an `import-o19` run over a fixture
      dump with mixed phone formats both end, after first start, with converted data; the
      import's verification result is unchanged.
- [ ] The devcontainer's demo data converts at first start.
- [ ] Conversion time is measured on a synthetic 250,000-patient database and recorded in the
      PR.

## Risks

| Risk | Handling |
|---|---|
| The conversion changes a number | Rule 5: digits must match or nothing is written. Tested against the case file and by generated inputs. |
| A write path is missed | The value is stored as given, shows on the review page, and is converted and archived by the next daily run. |
| The conversion disturbs a CDS import or export | The import writes the stored form before it takes its receipts; the conversion waits for an import; three acceptance tests. |
| Library data goes stale | Range recognition never refuses. The stored form does not depend on the library's formatter. |
| The PR is too large to review well | Ordered commits; the field-list and boundary tests fail the build on an omission. |
| Something goes wrong in the field | Property switch; every change can be undone from `phone_number_original`; the import also takes its own backup before any clinic data is loaded, and `carlos-ctl db-migrate` tells the operator to back up before an upgrade. |
| A second copy of patient phone numbers exists | `phone_number_original` is restricted from the reporting account and holds nothing that the pre-conversion database did not. |
| Conversion runs with no operator command | Decision 3. Background, locked to one server, repeatable, switchable off. |
| The forward merge meets phone code this work never saw | #7153. The field-list test fails on `develop` until its extra phone columns are classified. |

## Left to the builder

Package and class names beyond `PhoneNumbers`; the exact API shape; batch size; where the
run status is kept; the columns and keys of `phone_number_original`; the banner's wording;
privilege for the review page (`_admin` read is the starting point); migration numbers for
the target branch.

To verify first, because the design rests on them: that no `import-o19` or `carlos-ctl check`
flow compares copied data again after the application has started; that the import's
"pristine database" check still passes on a host whose application has already started and
converted the seed rows (it counts rows today, which conversion does not change); that the
new table and the run status do not trip that check, and that the import does not expect
`phone_number_original` to be empty or try to copy over it; how the conversion best detects
a CDS import's maintenance state and an unfinished run; that the CDS clinical contract lets
the import's writers store the stored form with a notice; and whether
`program.emergencyNumber` or any other contact field is used for short codes.

## Defects found on the way

Fixed here because this work rewrites the code: `preferredPhone` returns the wrong number;
`demographicsearchresults.jsp:496` shows a ten-character phone as `NNN-NNNNNNN`; `checkPhone`
has an extension branch that can never match; #7148.

To file separately: SOAP `DemographicTransfer.phone2` overwrites `phone`; FHIR
`FhirUtils.getContactPointBySystem` returns the last telecom of any type; WCB correction reads
the work phone where the WCB view reads the home phone; `CLAUDE.md` places the BC specialist
and pharmacy catalogues in `V1.0.2` when they are in `V1.0.6`.
