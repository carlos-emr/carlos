# Design: One stored form for phone and fax numbers, backed by libphonenumber

**Date:** 2026-12-10
**Status:** Draft for review. Nothing is built. Six decisions are open (next section); the
target branch is settled.
**Target:** `release/2026.08` (owner's decision, 2026-12-10). The forward merge to `develop`
is not part of this work; checking it is tracked in #7153.
**Revisions, all the same day:** (1) first draft; (2) originals are archived, an owner
requirement; (3) an independent builder's read; (4) target set to `release/2026.08`;
(5) a five-pass double check against the release tree, which changed the design in several
places. "How this was checked" lists what the double check found.

## Summary

CARLOS has no shared rule for phone and fax numbers. Each screen and interface saves what was
typed, and at least twenty separate pieces of hand-written code clean numbers up for their own
purpose. OSCAR 19 data arrives in every format people have typed over 19 years.

The proposal:

1. **One stored form.** Every contact field holds either nothing or one number written one
   way: `604-555-1234` for North American numbers and `+442079460958` for all others, with
   ` x123` for an extension. This is the E.164 number written in national style; either
   converts to the other without loss.
2. **One library, one class.** Google's libphonenumber reads every number, behind a single
   `PhoneNumbers` class with strict rules on top. The library alone is unsafe on legacy data
   (see "What the library does to legacy values").
3. **A one-time conversion that only restyles.** It rewrites a value when it can prove the
   result is the same number, and clears a small fixed set of placeholders. It never moves
   anything from one field to another and never guesses. Everything else stays exactly as it
   is and is listed for review.
4. **Originals kept.** Every value that was not already in the stored form when the conversion
   first met it is archived as it was, whether the conversion then changed it or left it.
5. **Nothing silent.** A value that is not in the stored form is always visible on a review
   page, whichever route it arrived by.

It fits one issue and one pull request in `carlos`. Nothing has to change in `carlos-ctl`.

## Decisions for you

| # | Decision | Recommended | Alternative | Why it matters |
|---|---|---|---|---|
| 1 | What is physically stored | `604-555-1234` (national style; E.164 derived on demand) | `+16045551234` (E.164 text in the column) | The database is read directly by about 1,580 eForm templates, report templates and billing code. See "Approaches". |
| 2 | Target branch | **Settled: `release/2026.08`** | — | `docs/release-process.md` reserves release branches for high-priority bug and security fixes. This is a feature going there by your decision, so the PR records it as an owner exception, as the HTML-to-PDF consolidation did. |
| 3 | What starts the conversion | The application, in the background after it starts and once a day, until nothing is left to convert. One PR, no operator step, every route covered | Operator-run only: a step in `carlos-ctl db-migrate` and `import-o19`, plus matching steps in `carlos-podman` and the devcontainer script. Three repositories, and a banner until someone runs it | It changes patient contact data with no operator command. CARLOS already writes data at start-up in a few places, but none of them touches patient rows. |
| 4 | Text typed beside a number, e.g. `604-555-1234 (mom)` | Leave the value exactly as it is and list it for review. **This reverses my earlier recommendation.** | Convert the number and move the text to the patient's phone comment | The phone comment is shown only on the Master Record. Of the eForm templates in `eformbox`, 1,219 print the home phone and none prints the comment, so a moved note disappears from every printout. |
| 5 | Seven-digit numbers, e.g. `555-1234` | Leave as they are and list them for review | Add the clinic's `phoneprefix` area code | Adding an area code is a guess; overlay regions make it wrong for some patients. |
| 6 | The `*` that marks a patient's preferred number | Keep it where it is, as part of the stored form: `604-555-1234*`. Nothing printed changes | Move it to a stored preference with a Master Record control. The `*` disappears from every printout, and the REST and eForm readers of the marker have to change | Staff may rely on seeing the `*` on printed forms and labels. |
| 7 | Data written by the CDS import | Do not convert rows a CDS import wrote, and leave the CDS import and export code untouched in this PR. A follow-up issue brings CDS in | Bring the CDS import writers, the export's reconcilers, the ruleset fingerprint, the contract and a fresh qualification into this PR | The CDS export rebuilds what the import must have written and stops with an error when a stored value differs. See "CDS import and export". |

Calls I made that you can overrule are listed under "Calls made in this design".

## How this was checked

- **Four read-only sweeps** of the checked-out repositories: every phone-like column in the
  schema; every place code parses, checks, formats, searches or sends a number; the
  `carlos-ctl` import pipeline; and the sibling repositories.
- **The library was run** (Java 9.0.45 and the Python port 9.0.45) on 49 legacy-style values.
  The two gave identical results.
- **A builder's read** of the first draft against the code. Its gaps were closed in
  revision 3.
- **A five-pass double check against `release/2026.08`**, each pass by an independent
  reviewer who was given the plan and the release tree and asked to find what is wrong:
  1. every factual statement in the plan, checked one by one (about 75 confirmed, 12 wrong);
  2. every place that writes a contact field;
  3. every place whose behaviour depends on how a number is written;
  4. the five routes data arrives by, `carlos-ctl`, and the CDS import and export;
  5. an adversarial review of the design itself.
- **The rules in this revision were prototyped and run** on adversarial cases and on
  CARLOS's own BC reference data (41,036 non-empty phone and fax values in `billingreferral`,
  `pharmacyInfo` and `professionalSpecialists`): 75.69% already in the stored form, 23.92%
  restyled, 0.07% cleared (28 values), 0.32% left for review (133 values).

What the double check changed:

| Found | Change |
|---|---|
| On a packaged install the application starts before the OSCAR 19 import runs. Originals archived at that point would later sit beside the clinic's imported rows, which reuse the same row numbers | The conversion writes nothing while the database holds no patient. See "When the conversion runs". |
| Sender fax accounts are picked by comparing text with `fax_config.faxNumber` in six places. A restyled number would silently pick the wrong account | Those comparisons become "same number" comparisons. |
| The CDS export rebuilds what the import wrote and fails if the stored value differs | Decision 7. |
| Comparing digits alone accepts a wrong reading: `682-2344 201` reads as `682-234-4201`; `+604-555-1234` reads as a Malaysian number | Two more rules: grouping and ambiguity. |
| Moving an extension or a note out of a number hides it from every printout, and the move was not atomic | The conversion never moves anything. Decision 4 reversed. |
| A value the conversion left was destroyed when staff later corrected it | Left values are archived too. |
| The placeholder rule cleared bare digits such as `204` and `988` | Only fixed words, and an area code with punctuation and nothing else, are placeholders. |
| `providerArchive.phone` is narrower than the widened `provider.phone` | Widened with it. |
| "Unfinished CDS run" was undefined and could last for ever | The conversion defers exactly when the CDS import blocks clinical access. |
| Eight writers and seven readers were missing from the lists; three statements about today's behaviour were wrong | Lists completed and facts corrected throughout. |

Limits. No clinic data was available; patient data will hold more free text than reference
directories. Nothing here has been built or run inside CARLOS: the rules were run as a
prototype outside it. The pull request's own tests are what prove the conversion, the
archive and the restore.

## What exists today

**Storage.** About 45 contact fields in 15 tables hold numbers as typed. In three of those
tables the number sits inside a key/value row or an XML text column (`demographicExt`,
`property`, `provider.comments`). There is no check constraint, no validation annotation and
no shared helper. Column widths run from 15 to 255 characters. The database runs with
`sql_mode=""`, so a value longer than its column is cut off without an error. Extensions are
stored three ways: a separate field (patient home and work, `Contact.workPhoneExtension`),
inline as ` ext 123`, and inline as `x123`.

**Format in practice.** In the BC reference data, 75.7% of values are already `NNN-NNN-NNNN`,
23.9% are the same numbers in another style, and 0.4% are something else (two numbers,
missing digits, `N/A`, a truncated extension). The Master Record's on-blur script writes
`NNN-NNN-NNNN` for ten digits and `1-NNN-NNN-NNNN` for eleven, and leaves anything starting
with `+` alone. The CDS import stores a phone sent as one text value exactly as sent, builds
`AAA-EEE-NNNN` only from separately sent parts, and appends ` ext N` for contacts.

**Hand-written rules.** Each of these has its own idea of a valid number:

| Area | Code | Rule today |
|---|---|---|
| Fax sending | `SRFaxProviderClient.toCallerId10`, `normalizeDestinationNumber`; `FaxDestination.forQueue`; `ConfigureFax2Action.normalizeFaxNumber`; `FaxManagerImpl.validateFaxNumber`; `FaxRecipient.setFax`; `FaxImporter.sameFaxLine` | digits only; North American, or `+<country>` sent as `011…`; several slightly different length rules |
| Consultation and Rx fax | `EctConsultationFaxForm`, `EctConsultationFormRequestUtil`, `FrmCustomedPDFServlet`, `ViewScript2.jsp` | strip non-digits |
| BC billing | `Misc.areaCode`, `Misc.phoneNumber`, `Misc.cleanNumber` (WCB, Teleplan) | first three digits are the area code |
| CDS | `CdsPhoneComponents.combine`, `CdsContactPersister.phoneWithExtension`, legacy `Util.onlyNum` | builds `AAA-EEE-NNNN`, appends ` ext ` |
| Provider preferences | `ProEditPhoneNum2Action`, `ProEditFaxNum2Action`, `providerPhone.jsp`, `providerFax.jsp` | three different patterns. On the release branch a refused fax shows "An error occurred while attempting to update database", and a fax cannot be cleared (#7148) |
| Composing an extension | `DemographicContactCreator`, `ProfessionalSpecialist.workPhone` write ` ext N`; `DemographicManagerImpl`, `Demographic2Action` write `xN` | two spellings |
| Browser | `formatPhoneNum` (two copies), `checkPhone`, `isFaxNumberCorrect`, appointment search, fax resend, pharmacy filter | six unrelated patterns |

**Reading.** Search is `LIKE` on the stored text, so `6045551234` does not find
`604-555-1234`. Print surfaces, eForm variables, REST, SOAP, HL7 and FHIR output the stored
text unchanged. Three readers depend on the exact text and are easy to miss:

- The sender fax account is chosen by comparing the chosen number, as text, with
  `fax_config.faxNumber` (ten bare digits): `CoverPage.jsp`, `ConsultationFormRequest.jsp`
  (two places), `FaxDestination.selectSenderNumber`, `FrmCustomedPDFServlet`,
  `FaxManagerImpl` through `FaxConfigDaoImpl`.
- A specialist's fax is matched to the fax log by comparing digits
  (`EctConsultationFormRequestUtil`). The log holds eleven digits, so today only a stored
  `1-NNN-NNN-NNNN` matches.
- The Master Record and Specialist forms refuse a save when the record changed after the
  form was opened. The check covers the phone fields.

**A convention that is easy to miss.** A `*` in a patient's number marks it as the preferred
number. The eForm variable `preferredPhone` (`apconfig.xml:339`) and the REST converter
`DemographicContactFewConverter` read it. The library silently drops the `*`.

**Sibling repositories.** `eformbox`: about 1,580 templates print stored phone and fax values
into fixed-width boxes (1,219 the home phone, 404 the work phone, none an extension), and 687
preset fax numbers in mixed formats that the fax path receives as typed. `carlos-portal`
exchanges no phone number with the release branch. `mycarlos`, `drugref2026` and
`carlos-podman` do not depend on the stored form.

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
| `682-2344 201` | `+16822344201`, valid | A seven-digit number and an extension are read as one ten-digit number. The digits match. |
| `+604-555-1234` | `+6045551234` (Malaysia) | A stray `+` turns a BC number into an international one. The digits match. |
| `257-555-1234`, `942-200-1234` | valid in 9.0.45 | Area codes added in 2025. An older library calls them invalid, so "valid" cannot be a reason to refuse. |
| `604-555-1234 / 604-555-9999` | parse error | Correctly refused. |

## Goals

- Every contact field holds nothing, one number in the stored form, or a legacy value that is
  listed for review. No fourth state.
- One class reads numbers for every purpose: saving, faxing, HL7, billing, search.
- Legacy data is converted once, by the same class, on every route data can arrive by.
- A value that cannot be proven to be the same number is never changed.
- The original of every value that was not in the stored form is kept, so later validation
  can compare against what the clinic's data said, and the conversion can be undone.
- No number, extension, note or preference is lost, moved or hidden.
- What users and outside systems see for an ordinary number does not change.

## Non-goals

- Faster phone search (#3153). Search becomes format-independent, not indexed.
- Click-to-dial links (#852). This makes them a small follow-up.
- Changing the eForms in `eformbox` or anything in `carlos-portal`.
- Rewriting copies of a number that are part of a record (see "Scope").
- Tidying free text that mentions a number.
- Bulk editing on the review page.

## Anti-goals

- Guessing: adding an area code, choosing one of two numbers, reading letters as digits.
- Refusing a save because of a phone value the user did not touch.
- Refusing a number only because the library's data does not know its area code yet.
- Showing `+16045551234` on a printed form, label or eForm.
- A conversion that passes while leaving values it could have converted.
- Overwriting a stored value whose original has not been archived first.
- Cutting a value off because its column is too short.

## Scope: which fields

Four kinds of place hold a number. Only the first is converted.

**Contact fields** — the current number someone would dial or fax. Converted and enforced.

| Table or store | Fields |
|---|---|
| `demographic` | `phone`, `phone2` |
| `demographicExt` | `demo_cell` (number); `hPhoneExt`, `wPhoneExt` (extension digits) |
| `provider` | `phone`, `work_phone`; inside `comments` XML: `xml_p_pager`, `xml_p_cell`, `xml_p_phone2`, `xml_p_fax` |
| `property` | `rxPhone`, `faxnumber`, `appointmentCardPhone`, `appointmentCardFax`, `pref.fax`; `APPT_CARD_PHONE`, `APPT_CARD_FAX` (older keys, still read as a fallback) |
| `clinic` | `clinic_phone`, `clinic_fax`; `clinic_delim_phone`, `clinic_delim_fax` (each `\|`-separated entry) |
| `site` | `phone`, `fax` |
| `Contact` | `residencePhone`, `cellPhone`, `workPhone`, `fax`; `workPhoneExtension` (extension digits) |
| `professionalSpecialists` | `phone`, `fax`, `privatePhoneNumber`, `cellPhoneNumber`, `pagerNumber` |
| `pharmacyInfo` | `phone1`, `phone2`, `fax` |
| `billingreferral` | `phone`, `fax` |
| `billing_on_3rdPartyAddress` | `telephone`, `fax` |
| `Institution` | `phone`, `fax` |
| `Facility`, `program` | `contactPhone`; `phone`, `fax` |

**Records** — a copy of a number as it was at a moment. Never rewritten; shown as stored.
`demographicArchive`, `demographicExtArchive`, `providerArchive`, `consultationRequestsArchive`;
letterhead phone and fax on consultation requests and responses; `faxes` (including
`destination`); `dataExport.contactPhone` (a log of export runs); every `form*` table,
`formBCAR2020Data`, `wcb`, `formWCB`; received lab and HL7 tables (`labPatientPhysicianInfo`,
`mdsPID`, `hl7_*`); `eform_values`; `billing_on_ext`; logs; CDS import ledgers.

**Free text that may mention a number** — not converted and not checked.
`demographicExt` key `phoneComment` and any key a clinic defined itself;
`program.emergencyNumber` (holds values such as `911` or an instruction);
`property` `invoice_payee_info`; `SystemPreferences` `invoice_custom_clinic_info`; preset
numbers inside eForm HTML.

**Protocol values** — a number in the exact form a provider's API requires. Checked with the
shared class, stored as the provider requires. `fax_config.faxNumber` (ten digits: the SRFax
caller ID and the key matched against `faxes.faxline`).

Settings in `carlos.properties` (`clinicPhone`, `clinicSatellitePhone`, `phoneprefix`, …) are
not data and are not converted. Two stores are dead and stay untouched:
`fax_config.faxReply` and `specialistsJavascript.javascriptString`.

## Approaches

**A. E.164 text in the column (`+16045551234`), formatted wherever it is shown.** The textbook
layout. It suits a system where every read goes through application code. CARLOS is not that
system: eForm variables are SQL over the column, and so are report templates, Query by Example
and label templates, and clinics bring their own of each from OSCAR 19. Under A, each of those
prints `+16045551234` or needs new formatting code at its boundary; a clinic report that
filters `phone LIKE '604%'` returns nothing without any error; `Misc.areaCode` would send
`160` as a WCB area code. Largest change, and the one with silent failure modes.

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
North American:    NNN-NNN-NNNN                604-555-1234
Other countries:   +<country><number>          +442079460958
Extension:         <number> x<1-10 digits>     604-555-1234 x123
Preferred marker:  <number>[ x<digits>]*       604-555-1234*
Extension field:   <1-10 digits>               123
```

- North American numbers never carry a leading `1`. Area code and exchange each start 2–9.
- Other countries: `+`, then 8 to 15 digits, the first not `0` or `1`.
- An extension is never part of a fax number.
- The `*` is allowed only at the end of a patient's home, work or cell number (decision 6).
- The form is defined by this grammar, not by the library's formatter, so a library upgrade
  cannot change what counts as the stored form.
- Longest value: 29 characters. A value must fit its column: a result that does not fit is
  refused on a form and left by the conversion, never cut off.

### One class

`PhoneNumbers`: a static class with no dependencies except libphonenumber
(`com.googlecode.libphonenumber:libphonenumber` 9.0.45, Apache-2.0, 360 KB, no dependencies of
its own). Nothing else in CARLOS may import the library; a unit test enforces it.

It reads a value for a field of a given kind (phone, fax, patient phone) and answers one of:
empty, a number (stored form, E.164, extension, marker, and whether the library recognises
the range), or refused with a reason. Rules, in order:

1. **Already stored form.** Text that matches the grammar for the field's kind is accepted as
   it is. Reading a stored value is therefore stable whatever the library does later.
2. **Fold.** Unicode compatibility forms become plain characters, every kind of dash becomes
   `-`, invisible marks are removed, runs of white space become one space, and the ends are
   trimmed. This happens before any other test.
3. **Marker.** For a patient's home, work or cell number, one `*` at the end is taken off,
   remembered and put back on the result. A `*` anywhere else, or in any other field, is
   refused.
4. **Placeholder.** A value on a fixed word list (`n/a`, `na`, `none`, `nil`, `unknown`, `-`,
   `--`, `.`) or an area code with punctuation and nothing after it (`905-`, `(604)`,
   `(604) -`) reads as empty. Bare digits are never a placeholder: `204`, `911` and `988` are
   refused, not cleared. The rule does not depend on any clinic setting.
5. **Extension.** A label at the end (`x`, `ext`, `ext.`, `ext:`, `extension`, `poste`, `#`)
   that is not the tail of a longer word, followed by 1 to 10 digits, is the extension. A label with no digits after
   it is dropped. A fax number with an extension is refused.
6. **Characters.** What remains may hold only digits, spaces and `+ - . ( ) /`. Anything else
   is refused. This is what stops letters being read as digits.
7. **Parse** with region `CA`. The result must be a full-length number; seven digits are
   refused.
8. **North American shape.** For country code 1, area code and exchange start 2–9.
9. **Same digits.** The digits of the result must equal the digits typed, allowing only a
   leading `1`, `011` plus a country code, and a `(0)` after a country code.
10. **Explicit country.** A number outside North America is accepted only when typed with `+`
    or `011`.
11. **Grouping.** For a North American result, the places where the typed digits were
    separated must fall on the 3-3-4 boundaries. `682-2344 201` is refused.
12. **Ambiguity.** `+` or `011` followed by ten digits that are grouped 3-3-4 and would also
    read as a North American number is refused. `+604-555-1234` is refused.
13. **Self-check.** The result must match the grammar. Otherwise refuse.
14. Whether the library recognises the range is reported, never used to refuse.

It also answers: is this text in the stored form (a pure pattern check, usable in SQL as a
coarse filter and in Java exactly); the E.164 form; the dial digits a fax provider needs;
whether two values are the same number; the number with a separately stored extension added;
the `tel:` address.

A shared case file, `scripts/fixtures/phone/phone-number-cases.json`, lists inputs and the
expected answer. The Java test and the browser-script test both run from it, as
`data-uri-carrier-cases.json` does for eForm signatures. Every value in "What the library
does to legacy values" and every adversarial case from the double check is in it.

### Saving

| Route | Behaviour |
|---|---|
| Interactive forms | A changed value must read as a number or as empty. If not, the form returns with the typed value kept and a message showing accepted examples. A placeholder is saved as empty, so the add-patient form's prefilled `905-` does not block a registration. Where the form has an extension box, an extension typed inside the number is refused with a pointer to the box. An unchanged value is never checked, so a legacy value cannot block an unrelated edit. Fixes #7148, including clearing a fax. |
| Machine interfaces (REST, HL7 patient and staff updates) | Never refuse because of format. A value that reads as a number is stored in the stored form; a placeholder is stored as empty; anything else is stored as sent and appears on the review page. Existing limits stay: REST still answers 400 for a patient phone over 20 characters. |
| CDS import | Unchanged under decision 7. |
| A write path that skips these checks | It stores what it was given. Nothing rewrites it on the way in. The conversion's next run archives and restyles it like any legacy value. Only the conversion ever rewrites a value that is already stored. |

"Unchanged" means: equal, after trimming both, to the value stored in the row when the save
runs. The server reads the stored row to decide; it does not trust a posted "old value"
field. (`ProgramManager2Action` uses posted `old_*` fields today, and the pharmacy update
loads no earlier value; both change.)

A cleared value is written as an empty string, never as NULL, and a stored NULL is never
turned into an empty string by an unrelated save.

Every writer of a contact field calls the shared class. The complete list, from the double
check:

| Area | Writers |
|---|---|
| Patient | `DemographicAddRecord2Action`, `DemographicUpdate2Action`, `DemographicExtService2Action` (any ext key by AJAX), REST `DemographicManagerImpl`, `PhsStarHandler` (HL7 ADT create and update), `RourkeExport2Action` |
| Provider | `provideraddarecord.jsp`, `providerupdate.jsp`, `ProEditPhoneNum2Action`, `ProEditFaxNum2Action`, `ProviderFaxUpdater`, `ProviderPropertyAction`, `ProviderProperty2Action`, `UserPreference2Action`, `ProviderManager2`, REST `PersonaService.updatePreference` (any property key), `PhsStarHandler` staff master (MFN^M02) |
| Contacts and specialists | `Contact2Action` (personal and professional contacts), `SpecialistContactEditPersister`, `DemographicContactCreator`, `EctConAddSpecialist2Action`, `EctConEditSpecialists2Action`, `ProfessionalSpecialistsManager`, the REST specialist converter, `PhsStarHandler` staff master |
| Pharmacy | `RxManagePharmacy2Action` with `RxPharmacyData`, REST `PharmacyService` (writes through the DAO directly) |
| Clinic, site, facility, program, institution | `ClinicManage2Action`, `SitesManage2Action`, the two `FacilityManager2Action` classes, `ProgramManager2Action`, `EctConAddInstitution2Action` |
| Referral doctor, third-party address | their billing admin actions (the builder names them when the writer list is built) |
| Fax settings | `ConfigureFax2Action` |

No SOAP operation writes a contact field on the release branch, and no native SQL statement
writes one. The builder confirms both, and the writer guard below keeps it true.

The server decides. The browser keeps one small shared script that tidies an entry of ten or
eleven digits and ordinary punctuation on blur, replacing the two copies and the five other
patterns. It changes a value only when the server would accept the result, and leaves
anything else alone so the server sees what was typed. No phone library is shipped to the
browser.

### Using a number

Each hand-written rule in "What exists today" is replaced by a call to `PhoneNumbers`, keeping
its output contract. The PR lists every input whose result changes.

- **Fax sending.** The queue value, the SRFax dial form and the ten-digit caller ID stay
  exactly as they are, including `+<country>` sent as `011…`. Only the reading is shared.
  The existing fax tests must pass unchanged.
- **Sender account.** The six places that choose the sending account compare numbers, not
  text.
- **Specialist fax and the fax log** are compared as numbers. This also makes the match work
  for numbers stored without a leading `1`, which it does not today.
- **Identical fax rows.** `ProviderDaoImpl` offers a provider only when all of that
  provider's `faxnumber` rows hold identical text. The conversion gives rows holding the same
  number the same text, so some providers are offered who were not before. Listed in the PR.
- **BC billing (WCB, Teleplan).** Area code and local number come from the parsed number, not
  from character positions. For every stored-form North American number the output must be
  identical to today's. A number outside North America has no area code in these formats; the
  builder confirms what the formats require and tests it. `Misc.cleanNumber` also formats WCB
  dates, so it stays; only its phone callers move.
- **Composing an extension.** The four places that join a number and a separately stored
  extension use the shared class, so the result is ` x22` everywhere and never doubled.
- **Search.** The typed term is reduced to digits and matched against the stored text with
  punctuation ignored, and also matched as typed so legacy values are still found. Entry
  points: patient search in `DemographicDaoImpl` (seven queries, one a native regular
  expression for REST), `SearchDemographicAutoComplete2Action`,
  `ProfessionalSpecialistDaoImpl`, the prefix searches in `ContactDaoImpl`,
  `ProfessionalContactDaoImpl` and `Billing3rdPartyAddressDaoImpl`, and the in-page filters
  in `SelectPharmacy2.jsp` and `ConsultationFormRequest.jsp`. The appointment screen's rule
  for "this search term is a phone number" is replaced too.
- **Small readers.** `EctDisplayContacts2Action` cuts a number off at 14 characters; it shows
  the whole number. `AppointmentMailer` fails on a NULL phone; it is given a guard. The
  dashboards that test `LENGTH(phone) < 12` keep their meaning: a ten-digit number typed
  without punctuation stops being reported as incomplete.
- **`preferredPhone`** eForm variable: fixed so that it returns the work number when the work
  number is the one marked.

Checked and needing no change, because they output the stored text: Jasper reports, the
other eForm variables, the eForms shipped with CARLOS, HL7 XTN output, FHIR output, inbound
fax-line matching, and the legacy CDS 4 export (it reads digits only, and restyling does not
change digits).

### CDS import and export

Checked in the release tree:

- The import stores a one-text phone as sent and keeps a receipt (a digest) of every row it
  wrote. A resumed import treats a row that no longer matches its receipt as drift.
- The export goes further than comparing. `CdsExportContactFieldReconciler` and
  `CdsExportRetainedPharmacyBinding` rebuild what the import must have written from the
  retained source and stop with `PREPARED_NATIVE_CONTACT_PROJECTION_NOT_PROVEN` or
  `CDS_EXPORT_PHARMACY_SOURCE_PREPARATION_DIFFERS` when the stored row differs.
  `CdsExportDemographicRetainedPhonesReconciler` exports a changed patient phone as a CARLOS
  edit.
- `CdsRulesetFingerprint` hashes a fixed list of classes; changing an import writer changes
  the fingerprint. A CARLOS-to-CARLOS transfer restores the sender's stored values exactly.

So a conversion that restyled a row the import wrote would break the export of that chart,
and changing the import to write the stored form means changing the export's rebuild logic,
the fingerprint, the contract and the qualification together, while keeping the old logic for
charts already imported.

**Recommended (decision 7): leave CDS alone in this PR.**

- The conversion never touches a row that a CDS import wrote. It knows them from the import's
  own records: `cds_import_patient.target_demographic_no` for patient rows, and the row list
  in each receipt (`cds_import_unit.target_references`, which names every row by table and
  id) for contacts and pharmacies.
- No class under `demographic/cds`, `demographic/cdsimport` or `demographic/cdsexport`
  changes. A shared class they call keeps its output for them. The CDS test suites pass
  unchanged and the ruleset fingerprint is unchanged; both are acceptance criteria.
- Such values are shown on the review page under their own heading, as a count, not mixed
  with the values staff are asked to fix.
- Staff can still edit them on the normal forms. That is a CARLOS edit and exports as one,
  as it does today.
- A follow-up issue covers bringing CDS import, export and transfer to the stored form.

**The conversion keeps out of an import's way.** It starts no batch while the CDS import
blocks clinical access (`CdsImportMaintenanceService.isClinicalAccessBlocked()`: maintenance
is active or a patient is held). An update that the import's guard refuses (SQLSTATE 45000)
counts as deferred, not failed. Each batch is its own short transaction, far inside the 30
seconds the import waits for other work to drain.

**Alternative: bring CDS in.** The three import writers store the stored form and report a
notice; the export's two rebuilders and the phone reconciler accept both the old and the new
projection, chosen by the run's ruleset; the fingerprint list, the clinical contract (the
line about competing phones compares raw values) and the 20-character rules are updated; the
change is qualified on the fresh ON and BC MariaDB tier with the packaged WAR. I estimate
this adds a third to the size of the PR and puts its riskiest part on the release branch.

### Preferred number

Recommended (decision 6): the `*` stays in the number. It is part of the stored form for a
patient's home, work and cell numbers, always last: `604-555-1234*`, `604-555-1234 x22*`.
The conversion keeps it. Every reader that uses the number to dial, fax, search or compare
ignores it through the shared class. The REST converter and the `preferredPhone` variable
keep working as they are, apart from the fix above. If more than one of a patient's numbers
carries a `*`, nothing is changed and the patient is listed for review.

Alternative: move the marker to the existing, unused `phone_preference` key with a Master
Record control. Printed forms then show no `*`, and the REST converter, the eForm variable
and the import of OSCAR 19 data all need a rule for the move.

### The one-time conversion

One class in the application. It walks the contact fields table by table in primary-key
batches. For each value:

| Value | Example | Action |
|---|---|---|
| Already in the stored form | `604-555-1234`, `604-555-1234 x22`, `+442079460958` | None. Not archived. |
| Same number, other style | `(604) 555-1234`, `6045551234`, `1-604-555-1234`, `604.555.1234 ext 22`, `604-555-1234 ext` | Archive, then rewrite |
| Placeholder | `905-`, `(604)`, `N/A`, `none`, `-` | Archive, then clear to an empty string |
| Extension field holding only digits and a label | `hPhoneExt` = `x22` | Archive, then rewrite as `22` |
| Anything else | `555-1234`, `604-555-1234 (mom)`, `604-555-1234 or 778-555-0000`, `604-555-123`, `unlisted`, `911`, a fax with an extension, a result too long for its column | Archive, and leave exactly as it is |
| A row a CDS import wrote (decision 7) | any | None. Counted separately. |

Properties:

- **Proof before write.** A rewrite happens only when every rule in "One class" holds.
- **Only the value changes.** The conversion changes the contact value and nothing else in
  the row, with one exception below. Columns that the database stamps on every update keep
  their value (`pharmacyInfo.addDate`, `Contact.updateDate`; the CDS export reads both).
- **Patient and provider rows are edits by the system.** They have a history: the row is
  copied to `demographicArchive` or `providerArchive` first, as the edit forms do, and the
  row's `lastUpdateUser` is set to the system provider (`-1`) and `lastUpdateDate` to now.
  The Master Record's history then shows who changed the number and when, instead of
  crediting it to whoever saved the record last.
- **Safe to repeat.** Each update applies only if the value is still what was read. A second
  run finds nothing to do. An interrupted run continues.
- **Same text for the same number.** Several rows that hold one setting (a provider's
  `faxnumber` rows) are converted by the same rule and so end up identical.
- **Inactive rows too.** Deleted and inactive rows are converted like any other, so the
  stored form holds everywhere. The review list leaves them out by default.
- **Report.** Counts per table, field and outcome, and one audit log entry per run. No
  numbers, no patient identifiers.
- **Switches.** A pause switch in the database stops every server; a property stops one
  server. See "When the conversion runs".

Measured on the BC reference data with the prototype of these rules: 99.6% of 41,036 values
were already in the stored form or were restyled; 28 placeholders were cleared; 133 values
(0.32%) were left. A fresh BC install will therefore show some reference-directory entries
on the review page once it has patients. They are real directory data with real defects (for
example `604-875-4714,604-875-5848` in one specialist's phone), and this design does not
hand-edit them.

### Originals

A new table, `phone_number_original`, keeps the original of every value that was not in the
stored form when the conversion first met it. Each row records: the table; the field or key;
for a value inside a larger one (an XML tag in `provider.comments`, one entry of a
`|`-separated list) which part; the row; the state before (no such row or part, NULL, or the
text); the value after; what was done (restyled, cleared, left) and, for a left value, why;
the run; and when.

- **Changed and left alike.** A value the conversion left is archived too. If staff later
  correct it on a form, the original is still on file.
- **Same transaction.** The archive row and the change commit together. There is never a
  changed value without its original.
- **Kept.** The application never deletes or edits these rows, except to mark one as
  restored. They are in the application's own database, so they are in every backup and
  exist on every route. They are kept as long as the record they describe.
- **Current or stale.** An archive row describes the live value only while the live value
  still equals the "after" it recorded. Validation and restore use only such rows. This is
  what keeps the archive honest when rows are replaced underneath it (`carlos-ctl demo-data`
  reloads three directory tables with the same row numbers).
- **Restorable.** An administrator can undo a run from the review page. Undo writes each
  original back only where the live value still equals what the conversion wrote, reports
  how many values it restored and how many it skipped because they have changed since, and
  pauses the conversion so the next run does not convert them again. A test proves that
  converting and then undoing reproduces the contact fields exactly, on a database holding
  every kind of legacy value.
- **Usable for validation.** A validator gets the original value for any contact field as
  "the earliest archived original if there is one, otherwise the current value".
  `docs/phone-numbers.md` gives the query. The conversion's own check is a query over this
  table: every restyled row must satisfy the same-digits rule.
- **Access.** The table holds the same kind of data as `demographic.phone`. It is classified
  `reportable`, like `demographic`, so validation can read it through the read-only reporting
  account. See "Calls made".

Size: about a quarter of the BC reference values needed a row. A clinic with 100,000
patients should expect on the order of 100,000 to 200,000 rows.

Values already in the stored form need no archive: they are in place, unchanged. Records
(completed forms, archive tables, logs, received labs) are never touched at all.

### When the conversion runs

Data reaches a CARLOS database by five routes, and no existing step is common to all of them:

| Route | How migrations are applied | Order of events |
|---|---|---|
| Packaged install or upgrade | Flyway, from `carlos-ctl db-migrate` | Migrate, then the service starts |
| OSCAR 19 import (`import-o19`) | Flyway first, on the empty database | The service has already started once on the empty database. The operator stops it, imports, and starts it again |
| In-place adoption (`db-baseline`) | Flyway forward migrations over the clinic's data | Migrate, then the service starts |
| Devcontainer | `populate_db.sh` pipes the SQL files through the `mariadb` client; no Flyway | Load, then start |
| `carlos-podman` | pipes the SQL files through its own `carlos-ctl db`; no Flyway | Load, then start |

A Flyway migration or hook cannot be the trigger: it misses imports, the devcontainer and
Podman. The one thing every route ends with is the application starting.

**Recommended (decision 3): the application converts.** After start, and once a day after
that, a background task checks the contact fields and converts what it can.

- **No patients, no conversion.** While the `demographic` table is empty the task does
  nothing at all and writes nothing, not even a status row. This is what makes the import
  safe. `import-o19` deletes the seed rows of three BC directory tables and copies the
  clinic's rows in with their own row numbers; an original archived before the import would
  then sit beside a different row. The import refuses to run on a database that already
  holds a patient (its pristine check requires `demographic` to be empty), so a database
  that can still be imported into has no archive rows. No change to `carlos-ctl` is needed.
- **Start-up is not delayed,** and a failure never stops the application from starting or
  serving. The task is started through `ClinicalStartupCoordinator`, as the existing
  start-up data writers are, and scheduled daily beside the existing scheduled tasks.
- **One server at a time.** A named database lock, taken and checked the way
  `AuditLogPurgeService` does. Correctness does not depend on the lock: every update is
  conditional and archiving is idempotent, so two servers working at once produce the same
  result. The lock only avoids duplicate work.
- **Small batches,** each its own short transaction, with a pause between them.
- **It defers to a CDS import** (see "CDS import and export").
- **It checks the schema is there.** Outside the Debian package the application can start on
  a database that has not been migrated. If the archive table is missing the task does
  nothing and logs one line.
- **Two switches.** A pause switch stored in the database, set from the review page, stops
  every server and survives restarts. A property, `carlos.phone.conversion = auto | off`,
  stops one server. Paused or off, the task still counts and reports.
- **Failures.** A row whose update fails is skipped and counted, the run continues, the run
  is recorded as incomplete and the rows are tried again next time.
- **Later arrivals.** Rows loaded while the application is running (`carlos-ctl demo-data`,
  a load by hand, a write path that skips the checks) are converted at the next daily run or
  from "Run now" on the review page. The page shows each run's counts by table and field,
  which is how an unexpected source of unconverted values is noticed.

This covers a fresh install, an upgrade, an import (the first start after `import-o19`
converts the clinic's rows, after the import's own verification has finished), an adoption,
a restored old backup, rows loaded by hand, the devcontainer and Podman, with no step for
anyone to forget.

`docs/database-schema-management.md` says production schema changes never happen on app
boot. That rule is about Flyway; this changes no schema. CARLOS already writes data at
start-up (`ContextStartupListener`). What is new is that patient rows are among the rows
written, with no operator command, which is why it is your decision and not my call.

**Alternative: operator-run only.** The conversion is exposed as a Flyway after-migrate
callback registered by `FlywayRunner`, so `carlos-ctl db-migrate` runs it. `import-o19` gains
a step after its verification phase (a `carlos-ctl` PR), `carlos-podman` gains one (a third
PR), and `populate_db.sh` gains one. The application only counts and shows a banner until it
has been run. Nothing is silent, but it is three repositories and it depends on each tool
being updated. It also raises questions the recommended route does not: the package's
post-install step runs `carlos-ctl db-migrate` and leaves the service stopped when it fails,
so a conversion failure would have to be reported without failing the migrate; `FlywayRunner`
is given only `FLYWAY_*` settings; and `db-migrate` does not check whether the application
is running or a CDS import is under way.

Either way, the application's own check is what detects unconverted values; it never relies
on a flag that says the conversion was run.

### Review page

Administration → "Phone numbers to review".

- **To review.** Contact values that are not in the stored form, on active rows. Each row:
  where it is, the value, the reason, and a link to the record. Read-only; fixing is done on
  the record's own form. The list is found by a coarse SQL filter that can only select too
  much, then tested exactly in Java by the shared class, so the page and the conversion
  cannot disagree. Counts are cached and refreshed by each run; the list is paged.
- **Imported through CDS** (decision 7): a count by table and field.
- **Worth a look.** Stored-form numbers whose range the library does not recognise, and
  `+` numbers whose digits would also read as a North American number.
- **Runs.** Each run's time, state and counts by table and field; whether the conversion is
  running, paused, switched off, or waiting because there are no patients yet.
- **Actions,** for an administrator with write access: "Run now", "Pause"/"Resume", and
  "Undo this run" with a confirmation.

Opening the page needs administrator read access; seeing patient values on it also needs
read access to patient records. Viewing is logged. Administrators see a banner while a run
has failed, or while the conversion is paused or off with values waiting.

### Schema

Forward Flyway migrations only, in the release line's sequence, from `V1.0.59.71`
(`V1.0.59.68` is reserved by PR #6291 and `V1.0.59.66` is an unused gap that stays unused).

- Widen to `VARCHAR(32)`, keeping every other attribute of the column: `pharmacyInfo.phone1`,
  `phone2`, `fax`; `clinic.clinic_fax`; `provider.phone` and its history twin
  `providerArchive.phone`; `billingreferral.phone`, `fax`; `billing_on_3rdPartyAddress`
  `telephone`, `fax`; `Institution.phone`, `fax`. Widen only; never narrow. The forms'
  `maxlength` values follow.
- The patient's `demographic.phone` and `phone2` stay at 20 characters. That limit is part of
  the REST interface and the CDS rules. A patient number whose stored form is longer than 20
  (an international number with an extension, or an extension over five digits with a `*`)
  is refused on the form and left by the conversion.
- New tables: `phone_number_original` and one for run status and the pause switch. Both are
  added to `carlos_report_grants.sql` as `reportable`, with the two lists that must agree
  with it.
- Regenerate, with their tools: the physical schema contract (`on.json`, `bc.json`), the
  OSCAR 19 import manifests, and `o19-pre-copy-transitions.json`, which must hold exactly one
  transition to the new contract. The manifest format does not change.
- `pom.xml` gains the library; `make lock` updates the dependency lock file.

### Guards against omission

- **Field list.** One Java list names every phone-like column and key and its kind: contact
  field (phone, fax, patient phone, extension), record, free text, protocol value, or not a
  phone. A test reads the physical schema contract and fails the build when a column whose
  name looks like a phone is not on the list. The pattern is wide (`phone`, `fax`, `tel`,
  `cell`, `pager`, `mobile`, `number`, `area`), and the columns it cannot catch by name are
  listed by hand. The conversion, the review page and the checks all read this list.
- **Writer list.** A test scans the Java and JSP sources for every call that sets a contact
  field (the setters of the listed entities, and the listed ext and property keys) and fails
  the build when the calling file is not on a reviewed list. A new writer cannot appear
  without someone deciding how it saves.
- **Library boundary.** A test fails if any class other than `PhoneNumbers` imports the
  library, or if a removed helper reappears.
- **Shared case file** for the Java and browser rules.
- **End to end.** After the browser and API checks have exercised every write path, a
  conversion run must change nothing.

## Calls made in this design

- Interactive forms refuse a bad value; machine interfaces never refuse because of format.
- The conversion never moves a value, or part of one, to another field.
- Values already in the stored form are not archived. The alternative is a full snapshot of
  every contact value at the first run; say so and it is added.
- A value typed or sent after the conversion is saved in the stored form as it arrives, and
  its typed spelling is not kept, as the Master Record's on-blur script already behaves.
- Between a start and the end of the first pass, a legacy value that staff replace by hand
  is not in `phone_number_original` (patient and provider rows still have their own
  history). The first pass takes minutes and normally ends before a clinic goes live.
  Closing this fully means every save path archives before it replaces, about twenty
  writers; say so and it is added.
- `phone_number_original` is readable by the reporting account, like `demographic`. If you
  would rather it were closed to Query by Example, it becomes `restricted`, and validation
  then needs a database account.
- Archived originals are kept as long as the record they describe; there is no purge.
- Converted patient and provider rows get a history snapshot and the system provider as
  last editor. Outside systems that ask "which patients changed since…" will see each
  converted patient once.
- Placeholders are cleared, not listed. Each is archived first.
- A placeholder typed in a form is saved as empty, not refused.
- Short codes such as `911` are left and listed, never cleared. `program.emergencyNumber`
  is treated as free text.
- No phone library in the browser; the server is the authority.
- Reference-directory defects shipped in CARLOS's seed data are listed, not hand-corrected.
- `fax_config.faxNumber` stays ten digits because SRFax and the inbound match require it.
- Deleted and inactive rows are converted but not listed for review.
- The review page can start, pause and undo a run.
- The patient phone columns stay at 20 characters.

## What users will notice

1. A number typed in any usual style is saved as `604-555-1234`.
2. A changed phone or fax value that is not a full number is refused with a message that says
   what is accepted.
3. A leading `1-` is no longer kept.
4. Extensions read ` x123` everywhere; today they vary by screen.
5. Searching by phone works whatever punctuation is typed.
6. A fax field no longer accepts an extension. Today the extension's digits are dialled as
   part of the number, or the fax is refused.
7. A number typed with a switchboard prefix (`9-604-…`) is refused. It cannot be dialled
   through SRFax today either.
8. Someone who has a patient or specialist record open while the conversion changes that
   record is told the record has changed and must reopen it before saving. This can happen
   once per record, during the first pass.

## What outside systems will notice

- A client that sends `(604) 555-1234` reads back `604-555-1234`.
- A change feed (SOAP "updated since", REST) reports each converted patient once.
- CDS import and export behave exactly as before (decision 7).
- Fax, HL7 and FHIR output for a number already written `NNN-NNN-NNNN` does not change.

## One issue, one pull request

**Issue.** Title: "Phone and fax numbers: one stored form, one library, one-time conversion of
legacy data". Type: Feature. It carries this design's goals, the field table, the two "will
notice" lists and the acceptance criteria below as its checklist. It closes #7148 and refers
to #852 and #3153 as follow-ups, to #7153 for the forward merge, and to the CDS follow-up.
Defects found on the way that are not about format are filed separately (see the end).

**Pull request in `carlos`.** One PR, built as commits that each pass CI, so it can be
reviewed in order:

1. Library, `PhoneNumbers`, case file, tests, lock file. No behaviour change.
2. Field list, writer list and their build tests. No behaviour change.
3. Migrations, grant lists, regenerated contract, manifests and transition file.
4. The conversion, the archive and undo, with their tests. Not yet triggered.
5. Saving: form checks, every listed writer, shared browser script.
6. Using: fax, sender account, billing, search, extension composing, small readers; old
   helpers removed.
7. Review page, run status, banner, actions.
8. The background task. This is the commit that turns it on.
9. Documentation: a new `docs/phone-numbers.md`, a `CLAUDE.md` section, release notes, the
   import runbook; browser checks, including the existing ones that type seven-digit numbers.

The topic branch is cut from `release/2026.08` and the PR goes back to it. (The branch this
document sits on was cut from `main`; the work does not continue on it.) The PR description
records the owner exception. Release-line chores that go with it: the release scope audit
(`scripts/ci/release-scope-audit.py`), and the server log baseline
(`scripts/lib/server-log-baseline.tsv`) for any new warning the background task can log.

Maintainers forward-merge the release branch into `develop` afterwards. `develop` has SMS
and patient-portal phone code and columns that this work does not cover, and a `develop`
database that has already passed `V1.0.60` will not run a migration numbered `V1.0.59.71`.
#7153 lists what to check. The field-list and library-boundary tests fail the build on
`develop` until its extra phone columns are classified, so the gap cannot be merged
unnoticed.

Size: an estimate from the sweep lists is 150–200 files. That is large for one review. The
order above and the build-failing tests are what make it reviewable; splitting it would mean
a period where some screens save the new form and others do not, which is the state this work
exists to end.

## Acceptance criteria

Rules and lists

- [ ] Every phone-like column in the physical schema contract is on the field list; the build
      fails when one is not.
- [ ] Every source file that sets a contact field is on the reviewed writer list; the build
      fails when one is not.
- [ ] No class but `PhoneNumbers` imports libphonenumber; the hand-written phone helpers are
      gone or reduced to a call to it.
- [ ] Every case in the shared case file passes in Java and in the browser-script test.
- [ ] For every accepted input, reading the result again returns the same text.
- [ ] No accepted input produces a result whose digits differ from the digits typed, beyond
      the three allowances; tested by generated inputs as well as the case file.

Conversion and archive

- [ ] On fresh ON and BC MariaDB databases with patients: after a run, no contact value
      remains that the conversion could convert; a second run changes nothing; an interrupted
      run completes.
- [ ] On a database with no patient the task writes nothing, and `import-o19` then passes its
      pristine and schema checks.
- [ ] A value edited between read and write is not overwritten.
- [ ] Every value not in the stored form has its original in `phone_number_original`, written
      in the same transaction as any change; the counts agree.
- [ ] Converting and then undoing reproduces the contact fields exactly, including NULL
      against empty and a missing key against an empty one. Undo skips, and reports, values
      changed since.
- [ ] No column other than the contact value changes in a converted row, except the history
      snapshot and last-editor columns of patient and provider rows.
- [ ] No value is cut off: a result that does not fit its column is left and listed.
- [ ] No short code is cleared or rewritten; no bare-digit value is treated as a placeholder.
- [ ] With two servers on one database, with and without the lock, the result is the same and
      no original is archived twice.
- [ ] The conversion starts no batch while a CDS import blocks clinical access, and a
      statement refused by the import's guard is counted as deferred.
- [ ] A failed run is logged, shown on the review page and retried. A failure does not
      prevent start-up or any request.
- [ ] With the pause switch set, or the property `off`, nothing changes and the banner shows
      the count.

Saving and using

- [ ] Each interactive form: accepted styles save as the stored form; a bad changed value
      returns with the value kept and the message; an unchanged legacy value does not block
      the save; a fax can be cleared.
- [ ] The add-patient form saved with the home phone left at its prefilled value stores an
      empty phone and is not refused.
- [ ] REST and HL7 updates never fail because of a phone's format.
- [ ] A fax sent from a consultation, a prescription and an eForm uses the same sender
      account before and after the conversion, for a sender number stored in each legacy
      style.
- [ ] The existing fax and WCB tests pass unchanged, or each changed expectation is listed
      with its reason. International fax numbers are still sent as `011…`.
- [ ] An eForm that prints `phone`, `cell`, `clinic_fax` and `preferredPhone` shows the same
      text as before for a number that was already `NNN-NNN-NNNN`, with and without a `*`.
- [ ] Phone search finds a patient from `6045551234`, `604-555-1234` and `(604) 555-1234`,
      at every listed entry point.
- [ ] After the browser and API checks have exercised every write path, a conversion run
      changes nothing.

CDS (decision 7 as recommended)

- [ ] No class under `demographic/cds*` changes; the CDS test suites pass unchanged; the
      ruleset fingerprint is unchanged.
- [ ] After a CDS import of fixtures holding phones in every legacy style, a conversion run
      changes none of the rows the import wrote; a resumed import passes its receipt check
      with a conversion run in between; the CDS export of an imported chart is identical
      before and after a conversion run.

Routes

- [ ] The install test (`scripts/deb-upgrade-verify.sh`) and an `import-o19` run over a
      fixture dump with mixed phone formats both end, after the first start with patients,
      with converted data and archived originals; the import's verification result is
      unchanged.
- [ ] The devcontainer's demo data converts at first start.
- [ ] Reloading demo data after a conversion leaves no archive row that claims to describe a
      row it does not.
- [ ] The review page lists exactly the active contact values not in the stored form, and its
      counts equal the conversion's.
- [ ] Conversion time and review-page load time are measured on a synthetic 250,000-patient
      database and recorded in the PR.

## Risks

| Risk | Handling |
|---|---|
| The conversion changes a number | Fourteen rules; digits, grouping and ambiguity must all hold or nothing is written. Tested by the case file and generated inputs. Undo exists. |
| A write path is missed | The writer list fails the build. A value that slips through is stored as given, listed, and archived and restyled by the next run. |
| A reader that depends on the text is missed | The double check listed them; the PR lists every changed output. The riskiest (sender account) has its own acceptance test. |
| The conversion disturbs a CDS import or export | CDS rows are never converted; the conversion defers to a running import; CDS code is untouched. |
| Originals attach to the wrong rows after an import or reload | No conversion before the first patient; an archive row counts only while the live value matches it. |
| Library data goes stale | Range recognition never refuses. The stored form does not depend on the library's formatter. |
| The PR is too large to review well | Ordered commits; build-failing lists. |
| Something goes wrong in the field | Pause switch for all servers; undo per run; the import takes its own backup before any clinic data is loaded. |
| A second copy of patient phone numbers exists | It holds nothing the database did not already hold, and is governed like `demographic`. |
| Conversion runs with no operator command | Decision 3. Background, one server at a time, repeatable, pausable, undoable. |
| A feature lands on a release branch | Decision 2, recorded as an owner exception. No published migration is edited. |
| The forward merge meets phone code this work never saw | #7153. |

## Left to the builder

Package and class names beyond `PhoneNumbers`; the exact API shape; batch size and pause;
the columns and keys of the two new tables, including the key that makes archiving
idempotent; how the list of CDS-written rows is read efficiently; the banner's and messages'
wording; the privilege objects for the review page (`_admin` read and `_demographic` read are
the starting point); how the writer-list test scans sources (`PatientLetterArchitectureUnitTest`
is a model).

To verify first, because the design rests on them:

- that `import-o19` and `carlos-ctl check` are not disturbed by two new, empty, CARLOS-only
  tables, and that nothing compares copied data again after the application has started;
- which `DemographicContactCreator` and `ProfessionalSpecialist` methods the CDS export
  calls, so that their output for it stays exactly as it is;
- what the WCB and Teleplan formats require for a number outside North America;
- that the receipts name every contact and pharmacy row a CDS import writes;
- whether any clinic-facing report or dashboard shipped with CARLOS depends on a phone's
  length or position beyond those listed under "Using a number";
- whether `APPT_CARD_PHONE`, `APPT_CARD_FAX` and `pref.fax` can simply be converted in
  place, given that one is only read and the other only written.

## Defects found on the way

Fixed here because this work rewrites the code: `preferredPhone` returns the wrong number;
`demographicsearchresults.jsp:496` shows a ten-character phone as `NNN-NNNNNNN`; `checkPhone`
has an extension branch that can never match; #7148; `EctDisplayContacts2Action` cuts
numbers off; `AppointmentMailer` fails on a NULL phone; the specialist fax match works only
for numbers stored with a leading `1`.

To file separately: SOAP `DemographicTransfer.phone2` overwrites `phone`; FHIR
`FhirUtils.getContactPointBySystem` returns the last telecom of any type; WCB correction reads
the work phone where the WCB view reads the home phone; `DemographicAddRecord2Action` saves
the patient row and its ext rows in separate transactions, and its history rows take the raw
request values; `CLAUDE.md` places the BC specialist and pharmacy catalogues in `V1.0.2` when
they are in `V1.0.6`.
