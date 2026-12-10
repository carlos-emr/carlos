# Design: One stored form for phone and fax numbers, backed by libphonenumber

**Date:** 2026-12-10
**Status:** Draft for review. Nothing is built. Eight decisions are open (next section). Two
things are settled: the target branch, and that HL7 and FHIR are followed wherever they say
something and the library allows.
**Target:** `release/2026.08` (owner's decision, 2026-12-10). The forward merge to `develop`
is not part of this work; checking it is tracked in #7153.
**Revisions, all the same day:** (1) first draft; (2) originals are archived, an owner
requirement; (3) an independent builder's read; (4) target set to `release/2026.08`;
(5) a five-pass double check against the release tree; (6) a second full five-pass review
cycle of the revised plan; (7) a focused check of what revision 6 changed; (8) every
recommendation checked against the library, HL7, FHIR and common practice, at the owner's
request. "How this was checked" lists what each check changed.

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
   result is the same number, and clears a small fixed set of placeholders. It changes that
   one value and nothing else in the row, never moves anything from one field to another, and
   never guesses. Everything else stays exactly as it is and is listed for review. An
   administrator starts it, after seeing what it would change.
4. **Originals kept.** Every value that was not already in the stored form is archived as it
   was: in the same step that changes it, or when the conversion decides to leave it.
5. **Nothing silent.** A value that is not in the stored form is visible on a review page,
   whichever route it arrived by.
6. **Saving gets strict; sending does not.** A fax that can be sent today can still be sent,
   with the same digits dialled.
7. **Standards at the edge.** HL7 and FHIR say how a number is exchanged, not how it is
   stored. What CARLOS puts in an HL7 or FHIR number field is the number and nothing else,
   and a preferred number is marked the way the standard marks it.

It fits one issue and one pull request in `carlos`. Nothing has to change in `carlos-ctl`.
There is no change to existing columns: the schema change is two new tables.

## Decisions for you

| # | Decision | Recommended | Alternative | Why it matters |
|---|---|---|---|---|
| 1 | What is physically stored | `604-555-1234` (national style; E.164 derived on demand) | `+16045551234` (E.164 text in the column) | The database is read directly by eForm templates (about 950 in `eformbox` alone), report templates and billing code. See "Approaches". Neither HL7 nor FHIR says how to store a number, and Ontario's eReferral FHIR guide writes one exactly this way when the country code is left out. |
| 2 | Target branch | **Settled: `release/2026.08`** | — | `docs/release-process.md` reserves release branches for high-priority bug and security fixes. This is a feature going there by your decision, so the PR records it as an owner exception, as the HTML-to-PDF consolidation did (#5442, #5444). |
| 3 | What starts the conversion | **Changed by the last check.** The application does the work, and an administrator starts it. Until then the background task only examines the data and shows what it would change. Pressing Start on the review page begins the conversion, which from then on also picks up later arrivals. One PR, every route covered. A property lets a site start without asking | (a) Start automatically, a few minutes after the application first runs with patients. This was my earlier recommendation. (b) Operator-run only: steps in `carlos-ctl db-migrate` and `import-o19`, in `carlos-podman` and in the devcontainer script. Three repositories | It changes patient contact data. CARLOS's own rule for production database changes is that an operator starts them after a backup, never the application at boot. Starting by hand also lets the import's review compare untouched numbers with OSCAR 19. The cost: a clinic where nobody presses Start keeps its legacy text, with a banner saying so. |
| 4 | Text typed beside a number, e.g. `604-555-1234 (mom)` | Leave the value exactly as it is and list it for review. **This reverses my first recommendation.** | Convert the number and move the text to the patient's phone comment | The phone comment is shown only on the Master Record. In `eformbox` about 670 templates print the home phone and none prints the comment, so a moved note disappears from every printout. |
| 5 | Seven-digit numbers, e.g. `555-1234` | Leave as they are and list them for review | Add the clinic's `phoneprefix` area code | Adding an area code is a guess; overlay regions make it wrong for some patients. |
| 6 | The `*` that marks a patient's preferred number | **Narrowed by the last check.** Keep it in the column as CARLOS's own mark, always last: `604-555-1234*`. Printed forms and labels keep showing it. It is no longer sent inside an HL7 or FHIR number: FHIR output marks the preferred number with `rank`, and HL7 output carries the number alone (decision 9) | Move it out of the number to a stored preference with a Master Record control. That is the storage the standards would draw. The `*` disappears from every printout, and the REST and eForm readers of the marker have to change | FHIR (`ContactPoint.rank`) and current HL7 (XTN.18) carry a preference beside the number, never in it, and the library drops a `*` without notice. But about 670 `eformbox` templates print the home phone straight from the column, and the `*` is how staff see which number to call. |
| 7 | Data written by the CDS import | Do not convert rows a CDS import wrote, and change no CDS class in this PR. A follow-up issue brings CDS in | Bring the CDS import writers, the export's phone logic, the contract and a fresh qualification into this PR | The CDS export treats a changed phone on an imported chart as an edit made in CARLOS and drops the chart's other source numbers of that type. See "CDS import and export". |
| 8 | Fax numbers at a clinic set up for the legacy fax relay. The administration page creates SRFax accounts only and the import does not carry OSCAR 19's fax accounts over, so a relay account exists only where someone set one up directly in the database | While such an account is active, fax-number fields stay as they are today: saved as typed, not converted, and the review page says so. The next run after the clinic moves to SRFax converts them | Normalize fax fields everywhere. The relay is then handed ten digits where a number was stored or typed with a leading `1`, and a dial-out prefix such as `9` can no longer be stored | The relay is handed the digits as stored. Whether a given relay needs the `1` or a prefix cannot be known from the code, and the stored form cannot hold either. SRFax adds the `1` itself and is unaffected. It protects few sites, at the price of one test. |
| 9 | How a number is written in HL7 and FHIR output. The direction is yours: follow the standards where they say something and the library allows. This row is how far that goes in this PR | The number field holds the number and nothing else. No `*`: FHIR marks the preferred number with `rank` 1. An extension stored with the number is written `ext. 22` in FHIR. The number stays in the national form `604-555-1234`, which is what these interfaces receive today for a well-kept number. The prescription HL7 message keeps its one text component. Incoming HL7 patient and staff updates also read the structured number parts | Also send the country code: FHIR as `+1 604-555-1234` (the library's international form) or `+1-604-555-1234` (Ontario's eReferral form), and the prescription message as separate country, area, local and extension components | Base FHIR asks for ITU-T E.123 and accepts legacy text. Ontario's eReferral guide prescribes hyphens and lets the country code be left out. The guide for the system CARLOS actually sends to, Ontario's immunization repository, could not be read from here. Adding `+1` changes what a live receiver gets, on a guess. It is a one-line change per interface once that guide has been read. |

Calls I made that you can overrule are listed under "Calls made in this design". Four of them
are larger than the rest and are marked there. The evidence behind each recommendation is in
the next section.

## The recommendations, checked

At your request each recommendation was checked against the library, against HL7, FHIR and
the telephone standards they point to, and against common practice. Quotes are from the pages
listed at the end of this section.

**Is libphonenumber an active and appropriate library?** Yes to both, with the rules this
design puts around it.

- **Active.** It is Google's, under Apache-2.0, and not archived. Maven Central lists 316
  releases. The latest, 9.0.45, reached it on 2 December 2026, and the five most recent
  releases came 10 to 19 days apart. The project says "we release fortnightly". Each of those
  releases "contains mostly metadata changes": the numbering data is what is being kept up,
  which is what CARLOS needs from it.
- **Light.** The published artifact declares no dependencies and targets Java 8. CARLOS ships
  nothing else that reads phone numbers: none is in `pom.xml` or the lock file, and HAPI FHIR
  and HAPI HL7 v2, which CARLOS uses, carry a number as text without reading it.
- **Appropriate, but not alone.** It is where the standard forms come from: E.164, RFC 3966,
  and national and international forms that are "consistent with the definition in ITU-T
  Recommendation E.123", with the note "we follow local conventions such as using '-' instead
  of whitespace as separators". It is also lenient by design, as "What the library does to
  legacy values" measures, and its own guidance says what to do about that: "Unless a piece
  of user-supplied data has actually been verified to be a phone number, it should be stored
  as-is as entered by the user." This design follows that rule for everything it cannot
  prove.
- **Two things to keep in mind.** The Java library is Google's own. The Python port used for
  the prototypes is a third party's, so the builder runs the whole case file in Java (the 49
  values compared so far agreed). And Maven dependencies are not updated automatically in
  this repository (Dependabot is set up for GitHub Actions only), so raising the library's
  version has to be someone's named chore. A stale copy costs wrong "area code not
  recognised" notes, never a refused number.

| # | Recommendation | What the check found | Result |
|---|---|---|---|
| 1 | Store `604-555-1234` | No standard says how to store a number. HL7 and FHIR define exchange; E.164 defines the number itself. The library advises a neutral form for storage ("you are highly advised to use the PhoneNumber class"), which is alternative A. What decides it here is that hundreds of templates print the column directly. The stored form is the library's own grouping for a North American number and is Ontario's eReferral FHIR format with the country code left out. | Stands |
| 3 | What starts the conversion | `docs/database-schema-management.md` has production database changes started by an operator after `carlos-ctl db-backup`, "Never on app boot". Elsewhere, large data changes are run as this design runs them, by the application in small, repeatable, pausable batches, and are begun on purpose. | **Changed:** an administrator starts it |
| 4 | Text beside a number: leave and list | FHIR expects such values: "Additional text data such as phone extension numbers, or notes about use of the contact are sometimes included in the value", and "Need to support legacy numbers that are not in a tightly controlled format." HL7 has one component for such text (XTN.9) and one for a number that cannot be parsed (XTN.12). The library would drop the text or read its letters as digits. | Stands |
| 5 | Seven digits: leave and list | The library: such numbers "are not valid, because without the rest of the number it is impossible for the library to canonicalize this." RFC 3966: a local number's context "does NOT indicate a prefix that turns the local number into a global (E.164) number". Ten-digit dialling has been required across Canada since 2023 (CRTC 2022-234, with small exceptions), so a seven-digit number can no longer be dialled as written, and overlays make the missing area code a guess. | Stands |
| 6 | The `*` | FHIR has `rank`: "ContactPoints with lower rank values are more preferred". Current HL7 has XTN.18, "Preference Order". Neither puts a mark in the number, and the library drops one silently. | **Narrowed:** kept in the column, never sent inside an HL7 or FHIR number |
| 7 | CDS-written rows: do not convert | The standard that governs there is Ontario's CDS schema, not HL7 or FHIR: one text of up to 25 characters or separate area code, number and exchange, an extension of up to five characters, and a type. It is its own tested contract, which is the reason to give it its own change. | Stands |
| 8 | Fax on the legacy relay | SRFax's interface takes eleven digits for the destination and ten for the caller ID. That is what CARLOS sends it today, and the stored form changes neither. A relay account exists only where someone set one up directly in the database. | Stands; its description is corrected |
| 9 | HL7 and FHIR output | New. See "HL7 and FHIR". | New |

Not checked, or checked only at second hand:

- The guide for Ontario's immunization repository, the one system CARLOS's FHIR code sends
  to. Its server refused an automated read. It is the first item under "To verify first".
- The Canadian FHIR baseline patient profile (page not found).
- ITU-T E.123 itself. Its rules were read from a summary, not from the ITU's text.
- HL7 v2.6's own chapter on telephone numbers. v2.5's component table and the current
  standard were read.
- The CRTC decision, the Government of Canada style guide and GitLab's migration guide were
  read through search results or summaries, not word for word.
- This revision has not had an independent review. The change to decision 3 and the HL7
  and FHIR section deserve one focused check before the work is planned.

Sources read:
[libphonenumber](https://github.com/google/libphonenumber),
its [FAQ](https://github.com/google/libphonenumber/blob/master/FAQ.md),
[FALSEHOODS](https://github.com/google/libphonenumber/blob/master/FALSEHOODS.md),
[releases](https://github.com/google/libphonenumber/releases) and
[Maven Central listing](https://repo1.maven.org/maven2/com/googlecode/libphonenumber/libphonenumber/maven-metadata.xml);
FHIR ContactPoint in [STU3](https://hl7.org/fhir/STU3/datatypes.html#ContactPoint) and
[R4](https://hl7.org/fhir/R4/datatypes.html#ContactPoint);
HL7 v2 XTN in [v2.5](https://hl7.eu/HL7v2x/v25/hl7v25typXTN.htm) and the
[current standard](https://usnistgov.github.io/v2plusDemo/data-type/XTN.html);
HL7's [mapping from XTN to ContactPoint](https://hl7.org/fhir/uv/v2mappings/ConceptMap-datatype-xtn-to-contactpoint.html);
[E.123](https://en.wikipedia.org/wiki/E.123) and [E.164](https://en.wikipedia.org/wiki/E.164);
[RFC 3966](https://www.rfc-editor.org/rfc/rfc3966.txt);
the [Ontario eReferral FHIR guide](https://simplifier.net/guide/eReferral-Ontario/ConformanceRules);
[CRTC 2022-234](https://www.crtc.gc.ca/eng/archive/2022/2022-234.htm);
the [SRFax Queue_Fax interface](https://www.srfax.com/api-page/queue_fax/);
[GitLab's batched background migrations](https://docs.gitlab.com/development/database/batched_background_migrations/);
the [Canada.ca Content Style Guide](https://design.canada.ca/style-guide/).
Not readable:
the [DHIR point-of-care FHIR guide, v4.0.3](https://ehealthontario.on.ca/files/public/support/Standards/Ontario_DHIR_FHIR_Implementation_Guide_Point_of_Care_v4.0.3_20200219.pdf).

## How this was checked

- **Four read-only sweeps** of the checked-out repositories: every phone-like column in the
  schema; every place code parses, checks, formats, searches or sends a number; the
  `carlos-ctl` import pipeline; and the sibling repositories.
- **The library was run** (Java 9.0.45 and the Python port 9.0.45) on 49 legacy-style values.
  The two gave identical results.
- **A builder's read** of the first draft against the code.
- **Two full review cycles against `release/2026.08`.** In each, five independent reviewers
  were given the plan and the release tree and asked to find what is wrong:
  1. every factual statement in the plan, checked one by one;
  2. every place that writes a contact field;
  3. every place whose behaviour depends on how a number is written;
  4. the routes data arrives by, `carlos-ctl`, and the CDS import and export;
  5. an adversarial review of the design itself.
- **The rules were prototyped and run** on adversarial cases, on 200,000 generated strings
  (no accepted value read back differently), and on CARLOS's own BC reference data: 41,036
  non-empty phone and fax values in `billingreferral`, `pharmacyInfo` and
  `professionalSpecialists`. Result with the rules as written here: 75.69% already in the
  stored form, 23.92% restyled, 28 values cleared, 134 values (0.33%) left for review.
- **A focused check of the last revision.** One more reviewer was given what the second
  cycle changed and asked to break it. It re-ran the rules on 60,000 generated strings and
  compared the rules' text with the prototype. The extension-field rule was then added to
  the prototype and run on 100,000 generated strings.
- **The recommendations were checked against the library and the standards** (previous
  section). CARLOS's own HL7 and FHIR code was read to see what it sends and reads today,
  and the reading rules were run on each standard's own written form of a number.

What the first cycle changed:

| Found | Change |
|---|---|
| On a packaged install the application starts before the OSCAR 19 import runs; originals archived then would later sit beside the clinic's imported rows | The conversion writes nothing while the database holds no patient. |
| Sender fax accounts are picked by comparing text with `fax_config.faxNumber` | Those comparisons become "same number" comparisons. |
| Comparing digits alone accepts a wrong reading (`682-2344 201`, `+604-555-1234`) | Two more rules: grouping and ambiguity. |
| Moving an extension or a note out of a number hides it from every printout | The conversion never moves anything. Decision 4 reversed. |
| A value the conversion left was destroyed when staff later corrected it | Left values are archived too. |
| The placeholder rule cleared bare digits such as `204` and `988` | Bare digits are never a placeholder. |

What the second cycle changed:

| Found | Change |
|---|---|
| Stamping converted patients as edited "now" changes which patients the roster "as of" reports count, and the history popup shows no editor anyway | The conversion changes the value only: no last-editor stamp and no history snapshot. |
| Widening columns breaks the CDS export, which pins column widths, and can cut values on adopted databases | No column is widened. A value that does not fit is refused or left, never cut. |
| The CDS export's "fingerprint unchanged" criterion could not hold, and new tables need a ruling in the export's source catalogue | Criterion reworded; the catalogue ruling is a listed chore. |
| REST and HL7 send whole records, so they would restyle untouched values with no original kept, including on CDS-imported charts | One rule for every route: a value that is the same number as the stored one is not written. |
| Several forms do not show what is stored, so "unchanged" could not be decided (specialist editor, appointment card, add-patient prefill, disabled fields, duplicate property rows) | "Unchanged" is defined to cover each; two existing defects in those forms are fixed here. |
| Strict reading at send time would refuse 15 BC directory fax numbers and 36 preset eForm fax numbers that send today | Sending keeps today's tolerant rule. |
| The start-up hook named runs inside start-up and stops the application when it fails | The task is an ordinary scheduled task with an initial delay. |
| The list of CDS-written rows could go stale during a run | It is checked again in every batch (how, changed again by the focused check). |
| A stray `+` in front of a BC number makes a Malaysian one; a fold step could turn `①` into `1` | Ambiguity rule tightened; only full-width characters are folded. |
| A SQL pattern filter can miss values under the database's case-insensitive collation | No SQL pattern filter: the conversion tests every value in Java. |
| `carlos-ctl demo-data` cannot reload rows under an archive; the developer reset can | Text corrected; the reset empties the new tables. |
| The archive, classed `reportable`, would expose specialist values and provider preferences, which are `restricted` | The archive is `restricted`. |
| About a dozen writers and several readers were missing or misnamed; about ten statements about today's behaviour were wrong or imprecise | Lists and facts corrected throughout. |

What the focused check changed:

| Found | Change |
|---|---|
| A stored placeholder could not be cleared by hand: emptying the box counted as "unchanged" | Emptying a field that holds any text is a change. |
| "A field the request does not carry is left as stored" would have stopped REST and HL7 clients clearing a number | That rule is for HTML forms only. REST and HL7 keep today's meaning of absent, null and empty. |
| A batch that waits for row locks can deadlock with an ordinary save | The conversion never waits for a lock: it skips rows another transaction holds and tries them again. |
| Reading every CDS receipt with every batch does not scale to a large import | Receipts are read once per run at most, only when needed, and the answer is remembered. |
| The review lists were built from "left" rows only, so "Worth a look" and CDS-imported values had no source | Two more kinds of archive row: noted and imported. |
| On the legacy fax relay, restyling `1-604-555-1234` changes the digits dialled | New decision 8. |
| An untouched Master Record save creates empty extension rows, which the CDS export reads as an edit | An empty value for a key with no row creates no row. The CDS criterion is narrowed to what was checked. |
| Entries of a `\|`-separated list are not unique, so undo "by text" could restore the wrong one | The archive holds the whole column. A list entry is restyled in place and never cleared. |
| `ProfessionalSpecialist.workPhone` is private and has a caller that stores its result | The writer stores the stored form; the one display method shared with the CDS export keeps ` ext `. |
| Two release-branch gates (coverage floors, path bindings) were not in the chores | Added. |
| The rules' text and the prototype differed in four small places | The text now says what the prototype does, and the case file decides. |

What the check of the recommendations changed:

| Found | Change |
|---|---|
| CARLOS's own rule has an operator start production database changes, after a backup | Decision 3: an administrator starts the conversion. |
| FHIR and HL7 carry a preference beside the number; the plan sent the `*` inside it | The `*` is no longer sent in an HL7 or FHIR number. FHIR output sets `rank`. |
| FHIR and E.123 write an extension as `ext.` | FHIR output writes it so. The stored form keeps ` x`, which is HL7's own letter and fits the columns. |
| Incoming HL7 patient and staff updates read only the number component HL7 withdrew, so a sender that uses the structured parts clears the stored number | They read the structured parts too. |
| The relay is not where a fax account starts: the administration page makes SRFax accounts only, and the import does not carry OSCAR 19's fax accounts over | Decision 8's description corrected. |
| `HL7CreateFile` and the well-baby FHIR builder have no caller | Dropped from the list of outputs. |
| Maven dependencies are not updated automatically here | Keeping the library current is a named chore. |

Limits. No clinic data was available; patient data will hold more free text than reference
directories. Nothing here has been built or run inside CARLOS: the rules were run as a
prototype outside it, and no MariaDB was available. Items the reviewers could not check are
listed under "To verify first". The pull request's own tests are what prove the conversion,
the archive and the undo.

## What exists today

**Storage.** 46 contact fields in 14 tables hold numbers as typed. In three of those tables
the number sits inside a key/value row or an XML text column (`demographicExt`, `property`,
`provider.comments`). There is no check constraint, no validation annotation and no shared
helper. Number columns run from 15 characters wide upward. The packaged database and
`carlos-podman` run with `sql_mode=""`, so a value longer than its column is cut off without
an error (the devcontainer is strict). Extensions are stored three ways: a separate field
(patient home and work, `Contact.workPhoneExtension`), inline as ` ext 123`, and inline as
`x123`.

**Format in practice.** In the BC reference data, 75.7% of values are already `NNN-NNN-NNNN`,
23.9% are the same numbers in another style, and 0.4% are something else (two numbers,
missing digits, `N/A`, a truncated extension). The Master Record's on-blur script writes
`NNN-NNN-NNNN` for ten digits and `1-NNN-NNN-NNNN` for eleven digits starting with `1`,
leaves anything starting with `+` alone, and in doing so removes a `*` typed after a ten-digit
number. The CDS import stores a phone sent as one text value exactly as sent, builds
`AAA-EEE-NNNN` only from separately sent parts, and appends ` ext N` for contacts.

**Hand-written rules.** Each of these has its own idea of a valid number:

| Area | Code | Rule today |
|---|---|---|
| Fax sending | `SRFaxProviderClient.toCallerId10`, `normalizeDestinationNumber`; `FaxDestination.forQueue`; `ConfigureFax2Action.normalizeFaxNumber`; `FaxManagerImpl.validateFaxNumber`; `FaxRecipient.setFax`; `FaxImporter.sameFaxLine` | digits only; North American, or `+<country>` sent as `011…`; several slightly different length rules |
| Consultation and Rx fax | `EctConsultationFaxForm`, `EctConsultationFormRequestUtil`, `FrmCustomedPDFServlet`, `ViewScript2.jsp` | strip non-digits |
| BC billing | `Misc.areaCode`, `Misc.phoneNumber`, `Misc.cleanNumber` (WCB, Teleplan) | first three digits are the area code |
| CDS | `CdsPhoneComponents.combine`, `CdsContactPersister.phoneWithExtension`, legacy `Util.onlyNum` | builds `AAA-EEE-NNNN`, appends ` ext ` |
| Provider preferences | `ProEditPhoneNum2Action`, `ProEditFaxNum2Action`, `providerPhone.jsp`, `providerFax.jsp` | three different patterns. A refused fax shows "An error occurred while attempting to update database" (#7148), and a fax cannot be cleared |
| Joining a number and its extension | `DemographicContactCreator`, `ProfessionalSpecialist.workPhone` (` ext N`); `DemographicManagerImpl`, `Demographic2Action` (`xN`); `OscarChartPrinter` (` ext:N`); `PreventionReporting.jsp` (` xN`); `edit-view.jsp` (a space) | five spellings |
| Browser | `formatPhoneNum` (two copies), `checkPhone`, `isFaxNumberCorrect`, appointment search, fax resend, pharmacy filter | six unrelated patterns |

**Reading.** Search is `LIKE` on the stored text, so `6045551234` does not find
`604-555-1234`. Print surfaces, eForm variables, REST, SOAP, HL7 and FHIR output the stored
text unchanged, including an extension and a `*`. Readers that depend on the exact text and
are easy to miss:

- The sender fax account is chosen by comparing a number with `fax_config.faxNumber` (ten
  bare digits) in eight places, some on raw text and some after stripping to digits:
  `CoverPage.jsp`; `ConsultationFormRequest.jsp` (three places, two in JavaScript);
  `FaxDestination.selectSenderNumber` and `ViewScript2.jsp`; `FrmCustomedPDFServlet`;
  `FaxManagerImpl` through `FaxConfigDaoImpl`; `EctConsultationFormFax2Action`.
- A specialist's fax is matched to the fax log by comparing digits
  (`EctConsultationFormRequestUtil`). With SRFax the log holds eleven digits, so only a
  stored `1-NNN-NNN-NNNN` matches.
- `provider.comments` is read by position: by `SxmlMisc`, by `RxProviderData`, and by SQL
  in `apconfig.xml` that cuts the text between `<xml_p_fax>` and `</xml_p_fax>`.
- The Master Record and the health-care-team contact editor refuse a save when the record
  changed after the form was opened. The check covers the phone fields.
- The roster "as of" reports (`PreventionReportUtil`) use a patient's `lastUpdateDate` to
  decide whether the current row or a history row answers for a past date.

**A convention that is easy to miss.** A `*` in a patient's number marks it as the preferred
number. The eForm variable `preferredPhone` (`apconfig.xml:339`, which looks for a `*`
anywhere in the value) and the REST converter `DemographicContactFewConverter` read it. The
library silently drops the `*`.

**Sibling repositories.** `eformbox` holds about 950 distinct templates (each stored twice).
About 670 print the home phone and 220 the work phone into fixed-width boxes; none prints an
extension; none was found that cuts or re-formats the number. The template files carry about
700 preset fax numbers in mixed formats, and the fax path receives them as typed.
`carlos-portal` exchanges no phone number with the release branch. `mycarlos`, `drugref2026`
and `carlos-podman` do not depend on the stored form.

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
| `257-555-1234`, `942-200-1234` | valid in 9.0.45 | Area codes added in 2025. "Valid" depends on the library's data, so it cannot be a reason to refuse. |
| `604-555-1234 / 604-555-9999` | parse error | Correctly refused. |

## Goals

- Every contact field holds nothing, one number in the stored form, or a legacy value that is
  listed for review as of the last run. Two stated exceptions, both shown on the review
  page: rows named in a CDS import receipt are listed but not converted (decision 7), and
  fax numbers are left alone while a legacy fax relay is in use (decision 8).
- One class reads numbers for every purpose: saving, faxing, billing, search, comparison.
- Legacy data is converted once, by the same class, on every route data can arrive by.
- A value that cannot be proven to be the same number is never changed.
- The original of every value that was not in the stored form is kept, so later validation
  can compare against what the clinic's data said, and the conversion can be undone.
- No number, extension, note or preference is lost, moved or hidden.
- What CARLOS writes into an HL7 or FHIR number field is a number as those standards
  describe one, and what a standard has its own place for (a preference) goes there.
- What users and outside systems see for an ordinary number does not change, and nothing
  that can be sent today stops being sendable or is dialled with different digits.

## Non-goals

- Faster phone search (#3153). Search becomes format-independent, not indexed.
- Click-to-dial links (#852). This makes them a small follow-up.
- Changing the eForms in `eformbox` or anything in `carlos-portal`.
- Rewriting copies of a number that are part of a record (see "Scope").
- Tidying free text that mentions a number.
- Changing what REST, SOAP and the CDS export send. They hand over the stored text,
  extension and `*` included, as today. HL7 and FHIR output is decision 9.
- Changing how the ten lab handlers read a patient's phone from a received lab message.
- Bulk editing on the review page, and clinic-defined placeholders.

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
| `property` | `rxPhone`, `faxnumber`, `appointmentCardPhone`, `appointmentCardFax`, `pref.fax`; `APPT_CARD_PHONE`, `APPT_CARD_FAX` (older keys, still read as a fallback, never written) |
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
`carlos-ctl` (a second implementation of the rules and a new dependency).

## Design

### The stored form

```
North American:    NNN-NNN-NNNN                604-555-1234
Other countries:   +<country><number>          +442079460958
Extension:         <number> x<1-10 digits>     604-555-1234 x123
Preferred marker:  <number>[ x<digits>]*       604-555-1234*
Extension field:   <1-10 digits>               123
```

- Digits are the ten ASCII digits only.
- North American numbers never carry a leading `1`. Area code and exchange each start 2–9.
- Other countries: `+`, then 8 to 15 digits, the first 2–9.
- An extension is never part of a fax number.
- The `*` is allowed only as the last character of a patient's home, work or cell number
  (decision 6).
- The form is defined by this grammar, not by the library's formatter, so a library upgrade
  cannot change what counts as the stored form.
- It follows the standards where they speak. It is the E.164 number in the national
  grouping the library uses for North America, and ` x` is the letter HL7 v2 itself puts
  before an extension. FHIR and E.123 spell an extension `ext.`, which is longer than some
  columns allow; FHIR output writes it that way (see "HL7 and FHIR").
- A value must fit its column. A result that does not fit is refused on a form, stored as
  sent by a machine interface, and left by the conversion. It is never cut off. No column is
  widened: every phone column holds a North American number with an extension of at least
  five digits, except `billing_on_3rdPartyAddress.telephone` (15 characters), which holds
  one extension digit.

### One class

`PhoneNumbers`: a static class with no dependencies except libphonenumber
(`com.googlecode.libphonenumber:libphonenumber` 9.0.45, Apache-2.0, 360 KB, no dependencies of
its own). Nothing else in CARLOS may import the library; a unit test enforces it.

It reads a value for a field of a given kind (phone, fax, patient phone, extension) and
answers one of: empty, a number (stored form, E.164, extension, marker, and whether the
library recognises the range), or refused with a reason. Rules for a number, in order:

1. **Already stored form.** Text that matches the grammar for the field's kind is accepted as
   it is. Reading a stored value is therefore stable whatever the library does later.
2. **Fold.** The full-width forms of ASCII characters (U+FF01 to U+FF5E) become the plain
   ones; the dashes U+2010 to U+2015 and the minus sign U+2212 become `-`; no-break and
   other Unicode spaces become a space; zero-width and direction marks are removed; runs of
   spaces become one; and the ends are trimmed. Nothing else is changed, so a character such
   as `①`, or any other dash, stays as it is and is refused by rule 6.
3. **Marker.** For a patient's home, work or cell number, one `*` at the start, at the end,
   or between the number and its extension is taken off, remembered, and written last on the
   result. A second `*`, a `*` anywhere else, or a `*` in any other field is refused. So is
   a `*` on a placeholder.
4. **Placeholder.** A value on a fixed word list (`n/a`, `na`, `none`, `nil`, `unknown`, `-`,
   `--`, `.`; any letter case), or an area code followed only by a dash, or in brackets with
   or without a dash after them (`905-`, `(604)`, `(604)-`, `(604) -`; first digit 2–9, not
   ending `11`), reads as empty. No other shape does: `604.` and `(604` are refused. Bare
   digits are never a placeholder: `204`, `911` and `988` are refused, not cleared. The rule
   does not depend on any clinic setting.
5. **Extension.** A label at the end (`x`, `ext`, `extension`, `poste` or `#`, in any letter
   case, with or without a `.` or `:` after it and with or without spaces around it), not
   the tail of a longer word, followed by 1 to 10 digits, is the extension, kept digit for
   digit (`x007` stays `007`). A label with no digits after it is dropped. A fax number with
   an extension is refused.
6. **Characters.** What remains may hold only digits, spaces and `+ - . ( ) /`. Anything else
   is refused. This is what stops letters being read as digits.
7. **Parse** with region `CA`. The result must be a full-length number; seven digits are
   refused.
8. **North American shape.** For country code 1, area code and exchange start 2–9.
9. **Same digits.** The digits of the result must equal the digits typed, allowing only: a
   leading `1` or `+1` for North America; `+` or `011` and the country code for other
   countries; and a `(0)` written after a country code, in countries that drop it.
10. **Explicit country.** A number outside North America is accepted only when typed with `+`
    or `011`.
11. **Grouping.** For a North American result, the places where the typed digits were
    separated must fall on the 3-3-4 boundaries. `682-2344 201` is refused.
12. **Ambiguity.** `+` or `011` followed by exactly ten digits that would also read as a
    North American number is never produced by rewriting: `+604-555-1234`,
    `+60 4 555 1234` and `0116045551234` are refused. Typed exactly as `+6045551234` it is
    already in the grammar and is kept as it stands (rule 1), and listed under "Worth a
    look".
13. **Self-check.** The result must match the grammar. Otherwise refuse.
14. Whether the library recognises the range is reported, never used to refuse.

For an extension field: the same fold; empty and the placeholder words read as empty; 1 to
10 digits, with or without one of the labels in front, read as those digits; anything else,
a bare label included, is refused.

It also answers: is this text in the stored form; the E.164 form; the number's parts
(country code, area code, local number, extension), which BC billing needs and which HL7's
structured components hold; the text for a FHIR value (the number without the marker, an
extension spelled `ext.`); whether two values are the same number (ignoring extension and
marker, or including them, as the caller asks); a number joined with a separately stored
extension (the marker stays last; if the number already carries a different extension both
are shown, as today); the `tel:` address of RFC 3966; and the digits to dial (next
paragraph). The library's international form (`+1 604-555-1234`) is one call away and is
added when an interface needs it (decision 9's alternative).

**Dial digits are tolerant.** For a value in the stored form the dial digits come from the
parsed number and equal today's. For any other text each call site works them out as it
does today, by stripping to digits. Sending is therefore never stricter than it is now.

A shared case file, `scripts/fixtures/phone/phone-number-cases.json`, lists inputs and the
expected answer. The Java test and the browser-script test both run from it, as
`data-uri-carrier-cases.json` does for eForm signatures. Every value in "What the library
does to legacy values" and every adversarial case from the reviews is in it. Where this text
and the case file could be read differently (exactly which characters fold, which label
spellings count, which placeholder shapes), the case file decides.

### Saving

One rule comes first and applies to every route, interactive or not:

> **A value that has not changed is not written.** A posted value is unchanged when, after
> trimming, it equals the stored value; or when both read as the same number with the same
> extension and marker; or when nothing is stored and the posted value reads as empty. The
> stored value then stays exactly as it is. On an HTML form, a field the request does not
> carry at all is also left as stored.

This is what stops a legacy value blocking an unrelated edit, stops a whole-record REST or
HL7 update from restyling numbers nobody touched, and keeps CDS-imported charts untouched by
ordinary saves. It also covers a form opened before the conversion ran, and the browser's
on-blur tidying. Four consequences are stated because they are easy to get wrong:

- **Emptying a field is a change.** If a field holds any text, a placeholder such as `N/A`
  included, and the user empties it, it is cleared. Only "nothing stored, nothing typed"
  counts as unchanged.
- **Nothing stored and nothing typed creates nothing.** An empty posted value for a key that
  has no row (`demo_cell`, `hPhoneExt`, `wPhoneExt`) creates no row. Today the Master Record
  saves an empty row for each on every save.
- **History rows stay complete.** Where a save writes history rows (the Master Record writes
  one for each extension key), a field that was not written is recorded with its stored
  value, so the history popup does not show it as emptied.
- **REST and HL7 keep their meaning of "absent".** They send whole records. A number that is
  missing, null or empty in a REST update, or empty in an HL7 patient or staff update,
  clears the stored number, as it does today.

NULL and the empty string both mean "no value" and count as equal: for this rule, for the
conversion (which never rewrites one as the other) and for undo. This work does not otherwise
change which of the two a writer stores; `Demographic.setPhone`, for one, turns NULL into an
empty string. The conversion clears to an empty string, and to an empty tag pair inside
`provider.comments`.

"Stored value" means:

- for a field the form shows from another place, the value the form showed: the older
  `APPT_CARD_*` key when the newer key is empty, and the add-patient form's prefill (the
  clinic's `phoneprefix`, `905-` by default), which on a new patient is saved as empty;
- for a `property` key held in several rows, the lowest-numbered row; the forms for these
  keys are made to show that row, so what is compared is what was shown;
- for a number and extension that one column holds together (a specialist's office phone on
  the health-care-team editor), the joined value;
- for an XML tag in `provider.comments`, the raw text between the tags;
- for a `|`-separated list, each entry, compared by value.

For a value that has changed:

| Route | Behaviour |
|---|---|
| Interactive forms | It must read as a number or as empty. If not, nothing in the request is saved, and the user gets a message showing accepted examples, with the typed values still in the form. A placeholder is saved as empty. Where a field has its own extension box, an extension typed inside the number is refused with a pointer to the box. Fixes #7148 and lets a fax be cleared. |
| Machine interfaces (REST, HL7 patient and staff updates, the `DemographicExtService` AJAX endpoint) | Never refuse because of format. A value that reads as a number, and whose stored form fits the column, is stored in the stored form; a placeholder is stored as empty; anything else is stored as sent and listed for review at the next run. Existing limits stay: REST still answers 400 for a patient phone over 20 characters. |
| CDS import | Unchanged under decision 7. |
| A write path that skips these checks | It stores what it was given. Nothing rewrites it on the way in. The conversion's next run archives and restyles it like any legacy value. Only the conversion ever rewrites a value that is already stored. |

All contact values in a request are checked before the first write, so a refusal never
leaves half a save. (`UserPreference2Action`, `providerupdatepreference.jsp`,
`providerupdate.jsp` and the add-patient action write in several steps today.) Five writers
answer with a result page or JSON instead of re-rendering the form (`providerupdate.jsp`,
`provideraddarecord.jsp`, `providerupdatepreference.jsp`, the BC third-party address page,
`RxManagePharmacy2Action`); for those the refusal is the message on that page or in the JSON
answer, and a browser check proves the typed values are still there when the user returns.

Writers of a contact field, from both review cycles:

| Area | Writers |
|---|---|
| Patient | `DemographicAddRecord2Action`; `DemographicUpdate2Action`; `DemographicExtService2Action` (any ext key); REST `DemographicService` create and update through `DemographicConverter` and `DemographicManagerImpl`; `integration/hl7/handlers/PhsStarHandler` (ADT create and update); `ClientManagerImpl` and `DemographicExtDaoImpl` (generic ext writers); whole-record re-saves that carry the phone along (`DemographicProviderReassignmentService`, `BillingObecOutputApplyService`, `DemographicPatientStatusRosterStatusHandler`, `CreateAnonymousClientAction`) |
| Provider | `provideraddarecord.jsp`, `providerupdate.jsp` (the row and the whole `comments` XML, through `SxmlMisc`) |
| Provider properties | `providerupdatepreference.jsp` with `ProviderPropertyAction`; `ProviderProperty2Action`; `ProEditPhoneNum2Action`; `ProEditFaxNum2Action` with `ProviderFaxUpdater`; `UserPreference2Action` (any `pref.*` key); REST `ProviderService.saveProviderSettings` with `ProviderManager2.updateProviderSettings`; REST `PersonaService.updatePreference` (any key) |
| Contacts and specialists | `Contact2Action` (personal and professional contacts, including a new specialist); `SpecialistContactEditPersister` and `DemographicContactCreator`; `ProfessionalSpecialist.applyProfessionalContact` (stores the office phone joined with its extension); `EctConAddSpecialist2Action` with `ProfessionalSpecialistsManager`; `PhsStarHandler` staff master (MFN^M02: specialist phone and fax); saving a consultation request, which merges its specialist |
| Pharmacy | `RxManagePharmacy2Action` through `RxPharmacyData` and `PharmacyInfoDaoImpl`; REST `PharmacyService` |
| Clinic, site, facility, program, institution | `ClinicManage2Action`, `SitesManage2Action`, the two `FacilityManager2Action` classes, `ProgramManager2Action`, `EctConAddInstitution2Action` |
| Referral doctor, third-party address | `AddReferralDoc2Action`; `BillingThirdPartyService` from `OnThirdPartyAddressEdit2Action` and the BC `onAddEdit3rdAddr.jsp` |
| Fax settings | `ConfigureFax2Action` |

No SOAP operation writes a contact field on the release branch, and no SQL or JPQL statement
writes one (both confirmed twice). The conversion will be the one class that does.

The server decides. The browser keeps one small shared script that tidies an entry of ten or
eleven digits and ordinary punctuation on blur, replacing the two copies and the five other
patterns. It keeps a `*` and an extension, changes a value only when the server would accept
the result, and leaves anything else alone so the server sees what was typed. This is also
how staff set the preferred number: by typing `*` after it, which today's script removes.
No phone library is shipped to the browser.

### Using a number

Each hand-written rule in "What exists today" is replaced by a call to `PhoneNumbers`, keeping
its output contract. Two stay: the fax call sites' strip-to-digits for text that is not in
the stored form (it is what keeps sending tolerant), and the CDS helpers (decision 7). The
PR lists every input whose result changes.

- **Fax sending.** For SRFax the queue value, the dial form and the ten-digit caller ID stay
  exactly as they are, including `+<country>` sent as `011…` and the tolerant reading of
  text that is not in the stored form; SRFax adds the leading `1` itself. The legacy relay
  is handed the stored digits, which is why fax fields are not converted while one is in use
  (decision 8, below). The existing fax tests must pass unchanged.
- **Sender account.** All eight places compare numbers, not text, ignoring extension and
  marker. `selectSenderNumber` returns the account's own stored text, because a later
  comparison in `ViewScript2.jsp` depends on it. The two JavaScript comparisons are replaced
  by a selection computed on the server. Values that match no account today because of their
  style (`1-604-…`, dotted) will start preselecting one; the PR says so.
- **Specialist fax and the fax log** are compared as numbers. This also makes the match work
  for numbers stored without a leading `1`.
- **Identical fax rows.** `ProviderDaoImpl` offers a provider only when all of that
  provider's `faxnumber` rows hold identical text. After conversion, rows that held one
  number in different styles are identical, so some providers are offered who were not.
- **BC billing (WCB, Teleplan).** Area code and local number come from the parsed number.
  For a stored-form North American number without an extension the output is identical to
  today's. With an inline extension today's output depends on where the database cuts it and
  is wrong in one of the two WCB forms; it becomes the seven-digit local number. A number
  outside North America has no area code in these formats; the builder confirms what they
  require. `Misc.cleanNumber` also formats WCB dates, so it stays; only its phone callers
  move.
- **Joining an extension.** The places that join a number and its extension use the shared
  class, so the result reads ` x22`. That includes
  `ProfessionalSpecialist.applyProfessionalContact`, which stores the joined value as the
  specialist's phone. One exception: `ProfessionalSpecialist.healthCareTeamConsultant` keeps
  today's ` ext 22`. The consultation form and the CDS export's consultation letter both
  call it and must agree, so it changes with the CDS follow-up (decision 7).
- **Search.** The typed term is reduced to digits and matched against the stored text with
  punctuation ignored, and also matched as typed so legacy values are still found. Entry
  points: patient search in `DemographicDaoImpl` (seven queries, one a native regular
  expression for REST), `SearchDemographicAutoComplete2Action`,
  `ProfessionalSpecialistDaoImpl`, the prefix searches in `ContactDaoImpl`,
  `ProfessionalContactDaoImpl` and `Billing3rdPartyAddressDaoImpl`, and the in-page filters
  in `SelectPharmacy2.jsp` and `ConsultationFormRequest.jsp`. The appointment screen's rule
  for "this search term is a phone number" is replaced too.
- **`provider.comments`.** The conversion replaces only the text between a tag's literal
  open and close tags and keeps the pair when it clears. It never re-serialises the XML.
- **History popup.** The Master Record's address and phone history decides "changed" for a
  phone as the saving rule does: two values that are the same number with the same
  extension and marker are equal, extension fields are compared as digits, two values that
  both read as empty are equal, and anything that is not a number is compared as text. So a
  restyle or a cleared placeholder does not appear as a change the next time someone saves
  the record, and a changed marker still does.
- **Caches.** After it changes a provider or facility row the conversion evicts the two
  caches that hold them (5 and 15 minutes).
- **Small readers.** `EctDisplayContacts2Action` cuts a number over 15 characters; it shows
  the whole number. `AppointmentMailer` fails on a NULL clinic phone; it is given a guard.
  The optional dashboards under `release/` that test whether a phone is shorter than
  `###-###-####` keep their meaning: a ten-digit number typed without punctuation stops
  being reported as incomplete.
- **`preferredPhone`** eForm variable: fixed so that it returns the work number when the work
  number is the one marked.

Outputs that change for outside systems are listed under "What outside systems will notice".
Checked and needing no change, because they pass the stored text through: Jasper reports,
the other eForm variables, the eForms shipped with CARLOS, and inbound fax-line matching.
HL7 and FHIR output has its own section below.

### CDS import and export

Checked in the release tree:

- The import stores a one-text phone as sent and keeps a receipt for every unit it writes.
  The receipt (`cds_import_unit.target_references`) names each row by table and id with a
  digest of the row. A resumed import treats a row that no longer matches as drift.
- The import writes `demographic`, `demographicExt` (`demo_cell`, `hPhoneExt`, `wPhoneExt`),
  `Contact`, `DemographicContact`, `pharmacyInfo` and `demographicPharmacy`. It always
  creates new contact and pharmacy rows; it writes no provider, specialist or clinic row.
  Ledger rows are never deleted.
- The export treats a changed current phone on an imported chart as an edit made in CARLOS
  (`CdsExportDemographicRetainedPhonesReconciler`) and then regards the chart's other source
  numbers of that type as replaced. Contacts and pharmacies are compared the same way.
- The export also rebuilds what the import must have written from the retained source and
  raises `PREPARED_NATIVE_CONTACT_PROJECTION_NOT_PROVEN` or
  `CDS_EXPORT_PHARMACY_SOURCE_PREPARATION_DIFFERS` when import and export logic disagree.
  That matters for the alternative below, not for the conversion.

So a conversion that restyled a row the import wrote would make an untouched chart export as
edited, and could drop source numbers from the export.

**Recommended (decision 7): leave CDS alone in this PR.**

- The conversion never touches a row named in a CDS import receipt. That includes the
  patient row of an existing chart an import attached to: the import writes a receipt for
  it, though not for that chart's older extension rows, which are converted.
- Receipts cannot be read with every batch: they are JSON text, a large chart has thousands
  of them, and no index leads from a row to its receipt. So:
  - A run needs the receipts only when it meets a value that is not in the stored form, in a
    table an import can write, and that it has not judged before. It then builds the set of
    receipted rows of those tables in one streaming pass over the ledger and keeps it for
    the run.
  - Every batch checks a cheap ledger marker inside its own transaction, after its row locks
    are taken, and the set is rebuilt first if the marker has moved. A batch's first
    statement on a clinical table takes the import's admission lock in shared mode, so an
    import cannot begin between the check and the write.
  - The answer is remembered. The value is recorded in the archive as "imported", and later
    runs skip a value whose latest archive row is "imported" with the same text without
    reading the ledger. A site where nothing new has arrived reads no receipt.
- No class under `demographic/cds`, `demographic/cdsimport` or `demographic/cdsexport`
  changes, and a shared method they call keeps its output for them. The CDS test suites pass
  unchanged.
- Two CDS resources do change, because any new table requires it: the export's source
  catalogue needs a ruling for each new table and the refreshed contract hash. And the
  import's ruleset fingerprint changes, as it does on any release that touches the patient
  and contact DAOs it hashes. The existing rule applies: finish or abandon a running import
  before upgrading. The package's pre-install step already enforces it.
- Such values are shown on the review page under their own heading.
- Staff can still edit them on the normal forms. That is a CARLOS edit and exports as one,
  as today. This work adds no new way for a save to turn an imported number into an edit: a
  number the user did not change is not written, an empty extension key gets no new row, and
  the on-blur tidy no longer causes a rewrite of the same number. Whether an untouched save
  then exports the chart's phones as unedited is read as yes in the export's code but was
  not run; it is under "To verify first".
- A follow-up issue covers bringing CDS import, export and transfer to the stored form.

**The conversion keeps out of an import's way.** It starts no batch while a CDS import has
maintenance active, holds a patient, or holds its lock. It reads that from the import's own
stored state, as `FaxSchedulerJob` does through `isClinicalAccessBlocked()`, and also directly
where that method reports nothing because this server keeps no admission state; "state
unavailable" counts as "wait". If a statement is refused by the import's guard (SQLSTATE
45000), the task looks again: blocked means deferred, not blocked means a failure to report.
A test passes every statement the conversion, the review page and the new search issue
through the guard's own classifier, because the guard refuses SQL it cannot classify at any
time. Each batch is its own short transaction, far inside the 30 seconds an import waits.

**Alternative: bring CDS in.** The three import writers store the stored form and report a
notice; the export's phone reconciler and its two rebuilders accept both the old and the new
projection, chosen by the run's ruleset; the clinical contract (the line about competing
phones compares raw values), the 20-character rules and the carried-values transfer are
updated; the change is qualified on the fresh ON and BC MariaDB tier with the packaged WAR.
I estimate this adds a third to the size of the PR and puts its riskiest part on the release
branch.

### Preferred number

Recommended (decision 6): the `*` stays in the column, as CARLOS's own mark. It is part of
the stored form for a patient's home, work and cell numbers, always last: `604-555-1234*`,
`604-555-1234 x22*`. Legacy values that carry it first, or before the extension, are
restyled with it last; both readers of the marker look for it anywhere in the value, so they
keep working. Code that dials, faxes, searches or compares reads the number through the
shared class, which sets the marker aside.

The standards keep a preference beside the number, never in it. FHIR has
`ContactPoint.rank` ("ContactPoints with lower rank values are more preferred") and current
HL7 has XTN.18, "Preference Order". So HL7 and FHIR output no longer carries the `*` inside
the number (next section). CARLOS's own interfaces hand over the stored text, `*` included,
as today: REST, SOAP and the CDS export. Printed forms, labels and eForms read the column
and keep showing it. A patient with more than one marked number is shown under "Worth a
look"; nothing is changed for them.

Alternative: move the marker to the existing, unused `phone_preference` key with a Master
Record control. That is the storage the standards would draw: the number in one place and
the preference in another. Printed forms then show no `*`. About 670 `eformbox` templates
print the home phone from the column and would have to change to show a preference again.
The REST converter, the eForm variable and the handling of OSCAR 19 data all need a rule
for the move. It can be done later as its own change.

### HL7 and FHIR

Your direction: follow HL7 and FHIR wherever they say something and the library allows.
What they say, read from the standards themselves:

| Standard | What it says about a telephone number |
|---|---|
| FHIR `ContactPoint`, in STU3 (the version CARLOS sends) and R4, in the same words | "the value should be a properly formatted telephone number according to ITU-T E.123. However, this is frequently not possible due to legacy data and/or clerical practices when recording contact details." Phone values "are not handled as formal URLs". A preference is `rank`. |
| ITU-T E.123 | How to write a number: `+` and spaces internationally, the national custom nationally, an extension after "ext.". |
| ITU-T E.164 | What a number is: the country code first, at most 15 digits, nothing else. |
| HL7 v2 `XTN` | The one formatted string (component 1, with an `X` before an extension) "was deprecated as of v2.3 and the detail was withdrawn and removed from the standard as of v2.6". Since then a number is its country code, area code, local number and extension in components 5 to 8, or the whole number as text in component 12, which is "required when, and allowed only if" the local number and the email address are both absent. A preference is component 18. |
| Ontario eReferral FHIR guide | `+[country code]-[area code]-[first three digits]-[remaining digits] ext.[extension]`, and "if country code is not used, the "+" prefix is skipped". |

None of them says how to store a number. They say what goes on the wire, so that is where
this design follows them, with one rule: **a number field carries a number, and what the
standard has its own place for goes in that place.** The shared class supplies each form
from the library.

| Interface | Today | In this PR |
|---|---|---|
| FHIR `Patient`, `Practitioner` and `Organization`. One caller: the immunization submission to Ontario's repository | The stored text as it is: `*`, extension, legacy text and all | For a stored value that is a number: the number in the stored form, without the `*`. The marked number gets `rank` 1. An extension stored with the number is written `ext. 22`. A value that is not a number is sent as it is, which FHIR allows for. An empty value is sent as today. |
| The prescription HL7 message (v2.6, printed as a QR code; off unless a provider turns it on) | The stored text in component 12, the component for a number sent as text | The same component, holding the number in the stored form without the `*`. |
| Incoming HL7 patient and staff updates (`PhsStarHandler`) | Reads component 1 only. A sender that fills components 5 to 8 or 12 instead, as HL7 has asked since v2.3, is read as sending no number, and the stored number is cleared | When component 1 is empty, the number is put together from components 5 to 8, or taken from component 12. When component 1 is present it is read as today. |
| REST and SOAP | The stored text | Unchanged. These are CARLOS's own interfaces. |
| CDS export | Ontario's CDS schema | Unchanged (decision 7). |
| Lab results received by HL7 | Ten lab handlers show the patient's phone from component 1 only | Not in this PR. These are records of what a lab sent, and each handler needs that lab's sample messages. Filed separately. |

Why the number goes out in national form and not with `+1` (decision 9). Base FHIR points to
E.123, which has a national and an international notation, and the library's national
grouping is the one North America uses. The one Ontario FHIR guide that could be read
prescribes exactly this form when the country code is left out. The guide of the system
CARLOS actually sends to could not be read. And a well-kept number goes out as
`604-555-1234` today. Adding `+1` would change what a live receiver gets on the strength of
a guess. With the shared class it is a one-line change per interface once that guide has
been read (see "To verify first").

`rank` is set only on a marked number, and only if the receiving guide does not exclude the
element (the same check). If it does, the marker is simply not sent. A patient's home and
work extensions are stored in their own fields and are not part of FHIR output today; that
stays so.

The reading rules were run on each standard's own written form. Read as the number they
are: `+1 604 555 1234` and `(604) 555 1234` (E.123), `+16045551234` (E.164),
`+1 604-555-1234 ext. 22` (the library's international form),
`+1-604-555-1234 ext. 123456` (the Ontario guide), `(604)555-1234X22` (HL7's formatted
string) and `+1 604 5551234 X22` (how HL7's own mapping to FHIR writes one). Not read as a
number: RFC 3966's `tel:+1-604-555-1234;ext=22`, because FHIR does not treat a phone value
as a URL and nothing sends CARLOS one. A machine interface stores it as sent; a form
refuses it.

One limit to know about. HL7 v2.5 sizes the extension component at five digits, and so
does Ontario's CDS schema; the stored form allows ten. Nothing in this PR writes either of
those fields, so it is noted for the CDS follow-up.

### Fax numbers while a legacy fax relay is in use

CARLOS has two fax transports. SRFax is the supported one and the only one the
administration page creates; a relay account opened on that page is saved back as SRFax.
The import keeps OSCAR 19's fax accounts aside and does not carry them into CARLOS. So the
older relay ("middleware") is in use only
where someone has set up an account directly in the database, where the column
`fax_config.providerType` still defaults to it. The relay is handed the digits of the stored
number as they are, seven to eleven of them, a leading `1` or a dial-out `9` included:
`1-604-555-1234` reaches it as `16045551234`, and after a restyle would reach it as
`6045551234`. Whether a given relay needs the `1` cannot be known from the code, and the
stored form cannot hold a `1` or a prefix.

Recommended (decision 8): while any active fax account is of the relay type, fax-number
fields are outside this work. A fax field is saved as typed (trimmed, never refused for its
format), the on-blur script is not attached to fax boxes, the conversion counts fax values
but changes and archives none, and the review page says why. Phone fields are unaffected.
When the last relay account is set to SRFax or made inactive, the next run converts the fax
fields like any others. One test in the saving rule and one in the conversion decide this;
nothing else in the design depends on it.

Alternative: normalize fax fields everywhere, and say in the release notes that a relay is
handed ten digits for a North American number and that a prefix can no longer be stored.

### The one-time conversion

One class in the application. It walks every row of every contact field in primary-key
batches and tests each value in Java with the shared class. There is no SQL pattern filter:
under the database's case-insensitive collation one could miss values. For each value:

| Value | Example | Action |
|---|---|---|
| Already in the stored form | `604-555-1234`, `604-555-1234 x22`, `+442079460958` | None. Not archived, unless it is worth a look (see "Review page"); that is recorded as "noted". |
| Same number, other style | `(604) 555-1234`, `6045551234`, `1-604-555-1234`, `604.555.1234 ext 22`, `604-555-1234 ext`, `*604-555-1234` | Archive, then rewrite |
| Placeholder | `905-`, `(604)`, `N/A`, `none`, `-` | Archive, then clear |
| Extension field holding a label and digits | `hPhoneExt` = `x22` | Archive, then rewrite as `22` |
| Anything else | `555-1234`, `604-555-1234 (mom)`, `604-555-1234 or 778-555-0000`, `604-555-123`, `unlisted`, `604`, `911`, a fax with an extension, a result too long for its column | Archive, and leave exactly as it is |
| An entry of a `\|`-separated clinic list | `604-555-1234\|(604) 555-9999` | Each entry is restyled in place. An entry that is a placeholder or cannot be read stays, so the entries and separators never change. The whole column is archived |
| A value not in the stored form, in a row a CDS import receipt names (decision 7) | any | Archive as "imported", and leave exactly as it is |
| A fax field while a legacy fax relay is in use (decision 8) | any | None. Counted. |

How it writes:

- **One short transaction per batch.** The rows are read under a row lock, judged, archived
  and updated, and the transaction commits. Nothing is decided from a value read earlier, so
  a save by a user either happens before (and is seen) or waits a few milliseconds and
  happens after. The locking read is the first statement of the transaction, so what the
  batch reads afterwards (the archive, the ledger marker) is never older than its locks.
  Comparison is done in Java, exactly, never by the database's collation.
- **It never waits for a lock.** The locking read skips any row another transaction holds
  (`FOR UPDATE SKIP LOCKED`; the package requires MariaDB 11.4 and the devcontainer runs
  11.8). The conversion therefore cannot be one half of a deadlock with a user's save,
  whatever order that save locks its rows in. (The Master Record locks the patient and then
  updates its extension rows in the form's key order, not id order; bulk provider
  reassignment updates many patients in one transaction.) A skipped row is counted, tried
  again at the end of the pass, and reported if it is still held; the next run meets it
  again.
- **Only the value changes.** Each change is one statement that sets that one column by
  primary key. Columns the database stamps on every update are held at their value. In the
  shipped schema these are `pharmacyInfo.addDate` and `Contact.updateDate` (the CDS export
  reads both); the conversion takes the list from the database's own catalogue for the
  tables it updates, so an adopted database that has others is covered. No entity is
  loaded and saved, so no other column is rewritten and no save hook runs. In particular the
  conversion does **not** set `lastUpdateUser` or `lastUpdateDate` and writes no
  `demographicArchive` or `providerArchive` row; the reasons are under "Calls made".
- **Proof before write.** A rewrite happens only when every rule in "One class" holds.
- **Safe to repeat.** A second run finds nothing to do. An interrupted run continues.
- **Deleted rows too.** Rows their table marks as deleted or inactive are converted like any
  other. The review page leaves them out unless "Include deleted records" is ticked. The
  field list names the flag for each table that has one.
- **Report.** Counts per table, field and outcome, and one audit log entry per run. No
  numbers, no patient identifiers. Expected states (nothing to do, waiting, deferred) are
  logged at INFO so the packaged log audit stays clean.

Measured on the BC reference data with a prototype of these rules: 99.6% of 41,036 values
were already in the stored form or were restyled; 28 placeholders were cleared; 134 values
(0.33%) were left. A fresh BC install will therefore show some reference-directory entries
on the review page once it has patients. They are real directory data with real defects (for
example `604-875-4714,604-875-5848` in one specialist's phone), and this design does not
hand-edit them.

### Originals

A new table, `phone_number_original`, records what the conversion met. Each row is one
event and is never edited afterwards, except to mark it undone: the table; the field or key;
the row; for a tag inside `provider.comments`, the tag; the value before (NULL or the text);
the value after; what was done and, where the value was not changed, why; the run; and when.
For a `|`-separated list the before and after are the whole column, because its entries are
not unique.

What was done is one of five things:

| Kind | Meaning | Value changed |
|---|---|---|
| restyled | the same number, rewritten in the stored form | yes |
| cleared | a placeholder, now empty | yes |
| left | not in the stored form, and not provably a number | no |
| imported | not in the stored form, in a row a CDS import receipt names (decision 7); the row says what the conversion would otherwise have done | no |
| noted | in the stored form, but worth a look (see "Review page") | no |

- **Changed values:** one row with every change, in the same transaction as the change.
  There is never a changed value without its original.
- **Unchanged values (left, imported, noted):** one row the first time the conversion meets
  that text in that field with that finding, and no further row while it stays the same. If
  staff later correct a left value on a form, the original is still on file.
- **Several rows per field are normal** over time (left, then corrected by hand to another
  legacy style, then restyled). "The original" of a field is the "before" of its earliest
  row. The row that describes the live value is the latest one whose "after" equals it.
- **Kept.** The application never deletes these rows. They are in the application's own
  database, so they are in every backup and exist on every route. Text that staff later
  remove from the chart stays in the archive; that is its purpose.
- **Undo.** An administrator can undo a run from the review page. Undo writes an original
  back only where the restyled or cleared row is the latest for its field and the live value
  still equals what the conversion wrote (NULL and empty counting as equal). It uses the
  same single-column statement as the conversion and holds the same database-stamped
  columns. It reports how many values it restored and how many it skipped because they have
  changed since, marks the rows it restored undone, writes an audit entry, and pauses the
  conversion so the next run does not convert them again. Left, imported and noted rows are
  not affected. Because the conversion changes nothing but the value, undo restores the
  database exactly; a test proves it on a database holding every kind of legacy value.
- **Validation.** `docs/phone-numbers.md` gives the query for "the original value of any
  contact field". The conversion's own check is a query over this table: every restyled row
  must satisfy the same-digits rule.
- **Access.** The table is `restricted`: Query by Example and Report by Template cannot read
  it. It holds copies from tables that are themselves restricted (`professionalSpecialists`,
  `property`), so it cannot be more open than they are. Validation reads it with a database
  account or through the review page.

Size: about a quarter of the BC reference values needed a row. A clinic with 100,000
patients should expect on the order of 100,000 to 200,000 rows, and about as many again as
"imported" rows if its charts came through a CDS import.

Values already in the stored form need no row: they are in place, unchanged. Records
(completed forms, history tables, logs, received labs) are never touched at all.

### When the conversion runs

Data reaches a CARLOS database by five routes, and no existing step is common to all of them:

| Route | How migrations are applied | Order of events |
|---|---|---|
| Packaged install or upgrade | Flyway, from `carlos-ctl db-migrate` | Migrate, then the service starts |
| OSCAR 19 import (`import-o19`) | Flyway first, on the empty database | The service has already started once on the empty database. The operator stops it, imports, and starts it again |
| In-place adoption (`db-baseline`) | Flyway forward migrations over the clinic's data | Migrate, then the service starts |
| Devcontainer | `populate_db.sh` pipes the SQL files through the `mariadb` client; no Flyway | Load, then start |
| `carlos-podman` | the operator loads the SQL files with its own `carlos-ctl`; no Flyway | Start, then load |

A Flyway migration or hook cannot be the trigger: it misses imports, the devcontainer and
Podman. The one thing every route has is the application running.

**Recommended (decision 3): the application does the work, and an administrator starts
it.** A scheduled background task, first run a few minutes after start and then once a day,
walks the contact fields. Until an administrator has pressed Start it only examines them.
After that it converts what it can.

- **An administrator starts it.** Before Start the task changes no contact value. It reads
  every value, fills the review lists, and records what a run would do: how many values it
  would restyle and how many it would clear, by table and field. The review page shows
  those counts, with a sample of values beside what each would become, and administrators
  see a banner saying that phone numbers have not been standardized yet. Start needs
  administrator write access, is recorded with who pressed it and when, applies to the
  database and so to every server, and survives restarts. From then on the task converts,
  and each daily run picks up whatever has arrived since. Nothing else waits for Start:
  forms, search, faxing and the saving rule all work on legacy values.
- **No patients, no conversion.** While the `demographic` table is empty the task does
  nothing at all and writes nothing, not even a status row. This is what makes the import
  safe. `import-o19` deletes the seed rows of three BC directory tables and copies the
  clinic's rows in with their own row numbers; an original archived before the import would
  then sit beside a different row. The import refuses to run on a database that already
  holds a patient (its pristine check requires `demographic` to be empty, and no flag waives
  that on a packaged host), so a database that can still be imported into has no archive
  rows. And once the import has begun copying, the service's start guard keeps the
  application stopped until the import's verification has passed. No change to `carlos-ctl`
  is needed.
- **Start-up is not touched.** The task is registered as a scheduled task in a
  `<task:scheduled-tasks>` element of its own, with an initial delay. Each such element has
  its own single thread, so a long pass cannot hold up the lab-filing recovery or the
  report-expiry tasks registered beside it. It is not part of start-up, cannot delay it, and
  a failure in it cannot stop the application from starting or serving.
- **One server at a time, as a courtesy.** A named database lock held on a connection of its
  own avoids two servers doing the same work. Correctness does not depend on it: batches
  read under row locks, so two servers at once produce the same result.
- **Small batches,** each its own short transaction, with a pause between them.
- **It defers to a CDS import** (see "CDS import and export").
- **It checks the schema is there.** Outside the Debian package the application can start on
  a database that has not been migrated (Podman starts before the SQL is loaded). If the
  archive table is missing the task does nothing and logs one line.
- **Three states and one property.** The state is stored in the database, is set from the
  review page, applies to every server and survives restarts. It is one of: not started,
  running, paused. Not started and paused behave alike: the task still reads every value
  and refreshes the review lists and the counts, including how many values are waiting to
  be converted, and changes no contact value. A property,
  `carlos.phone.conversion = ask | auto | off`, is set per server. `ask`, the default,
  waits for Start. `auto` presses Start itself the first time it finds the state not
  started, and records that the configuration did so; the devcontainer and the test
  configurations set it, and a site that wants no manual step can. `off` stops the task on
  that server altogether; the review page then says the conversion is switched off there
  and shows the last run any server made.
- **Failures.** A batch that fails is rolled back whole, its archive rows with it, and its
  rows are then tried one at a time, so one bad row cannot hold back the others. A row that
  still fails is skipped and counted, the run continues and is recorded as incomplete, and
  the row is tried again next time.
- **Later arrivals.** Rows loaded while the application is running (a load by hand, a write
  path that skips the checks, a value a machine interface stored as sent) are met at the
  next daily run or from "Run now" on the review page. The page shows each run's counts by
  table and field, which is how an unexpected source of unconverted values is noticed.

This covers a fresh install, an upgrade, an import, an adoption, a restored old backup, rows
loaded by hand, the devcontainer and Podman, with one deliberate step: Start. After
`import-o19` nothing is converted until then, so the import's post-import review compares
CARLOS with OSCAR 19 on untouched numbers. The runbook's last step is to open the review
page, read what would change, confirm that a backup exists, and press Start. A clinic where
nobody does keeps its legacy text and its banner; nothing else is affected.

Why it does not start by itself. `docs/database-schema-management.md` has production
database changes started by an operator, after `carlos-ctl db-backup`, and "Never on app
boot". That rule is written about schema, and this changes none, but the reason for it
holds with more force for patient contact data. Elsewhere, large data changes are run the
way this design runs them, by the application in small, repeatable, pausable batches
(GitLab's batched background migrations are an example), and are begun on purpose. The
library's own guidance points the same way: text that has not been verified to be a number
is kept as entered, so someone should see what will be rewritten before it is.

**Alternative (a): start automatically.** The same design with `auto` as the default: the
first run after the application starts with patients converts. No step for anyone to
forget, and no banner. It changes patient contact data with no operator command, and after
`import-o19` the post-import review would see restyled numbers. This was my recommendation
before the check.

**Alternative (b): operator-run only.** The conversion is exposed as a Flyway after-migrate
callback registered by `FlywayRunner`, so `carlos-ctl db-migrate` runs it. `import-o19` gains
a step after its verification phase (a `carlos-ctl` PR), `carlos-podman` gains one (a third
PR), and `populate_db.sh` gains one. The application only counts and shows a banner until it
has been run. Nothing is silent, but it is three repositories and it depends on each tool
being updated. It also raises questions the recommended route does not: the package's
post-install step runs `carlos-ctl db-migrate` and leaves the service stopped when it fails,
so a conversion failure would have to be reported without failing the migrate; `FlywayRunner`
is given only `FLYWAY_*` settings; and `db-migrate` does not check whether the application
is running or a CDS import is under way.

Either way, the application's own walk is what detects unconverted values; it never relies
on a flag that says the conversion was run.

### Review page

Administration → "Phone numbers to review".

Every list comes from the archive, so it is cheap to show and is as fresh as the last run.
A line is checked against the live value when it is shown: if the value has changed since,
or the finding no longer holds, the line is dropped. Before the first run the page says that
nothing has been examined yet. Rows marked deleted are left out unless "Include deleted
records" is ticked.

- **What a run would change.** Shown until the conversion has been started, and while it
  is paused: the counts, by table and field, of the values a run would restyle and clear,
  and a sample of values beside what each would become. The sample is read from a bounded
  number of rows when the page is opened.
- **To review.** Values the conversion left ("left" rows). Each line: where it is, the
  value, the reason, and a link to the record. It can be grouped by value, so a placeholder
  a clinic used a thousand times shows as one line with a count. Read-only; fixing is done
  on the record's own form.
- **Imported through CDS** (decision 7; "imported" rows). Counts by table and field of the
  values the conversion would have restyled or cleared, and the lines for those it could
  not have read, which need attention whatever is decided about CDS.
- **Worth a look.** "Noted" rows: stored-form numbers whose range the library does not
  recognise; `+` numbers whose ten digits would also read as a North American number; and
  patients with more than one marked number. Also, from the restyled rows, values whose
  original filled its column exactly and ended in an extension, which may have been cut off
  long ago.
- **Fax numbers** (decision 8). While a legacy fax relay is in use, a notice that fax fields
  are not being converted, with the count of fax values not in the stored form.
- **Runs.** Each run's time, state and counts by table and field, including rows skipped
  because they were locked; whether the conversion is not started, running, paused,
  switched off, or waiting because there are no patients yet; who started it and when; and,
  while it is not started or paused, how many values are waiting.
- **Actions,** for an administrator with write access: "Start" with a confirmation, once;
  then "Run now", "Pause"/"Resume", and "Undo this run" with a confirmation.

Opening the page needs administrator read access; seeing patient values on it also needs
read access to patient records. Viewing is logged. Administrators see a banner until the
conversion has been started, while a run has failed, while the conversion is paused with
values waiting, or while it is switched off.

### Schema

Forward Flyway migrations only, in the release line's sequence, from `V1.0.59.71`
(`V1.0.59.68` is reserved by PR #6291 and `V1.0.59.66` is an unused gap that stays unused).
Plain SQL, because the devcontainer and Podman load the files directly.

- Two new tables: `phone_number_original`, and one for run status and the conversion's
  state (not started, running or paused, and who started it).
  No existing column changes.
- Both tables are added to `carlos_report_grants.sql`. `phone_number_original` is
  `restricted`, which also means a reason on its row and adding it to
  `QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES` and its test. The run-status table
  holds counts and state, no values, and is `reportable`.
- Regenerated or updated with them:
  - the physical schema contract (`on.json`, `bc.json`), with its tool;
  - the OSCAR 19 import manifests, with their tool (expected to produce no difference);
  - `o19-pre-copy-transitions.json`, by hand: one entry per province from each published
    contract to the new one, checked by `scripts/ci/test_package_lifecycle.py`;
  - the CDS export's source catalogue: a ruling for each new table and the refreshed
    contract hashes (`scripts/verify-cds-export-source-catalogue.py`,
    `docs/cds-export-source-rulings.md`);
  - `scripts/flyway-merge-order.txt` and the list in `database/mysql/migration/README.md`.
- `pom.xml` gains the library; `make lock` updates the dependency lock file.
- The developer reset and `populate_db.sh` empty the two new tables, because they reload
  every other table with the same row numbers.

### Guards against omission

- **Field list.** One Java list names every phone-like column and key and its kind: contact
  field (phone, fax, patient phone, extension), record, free text, protocol value, or not a
  phone. A test reads the physical schema contract and fails the build when a column whose
  name looks like a phone is not on the list. The pattern is wide (`phone`, `fax`, `tel`,
  `cell`, `pager`, `mobile`, `number`, `area`), and the columns it cannot catch by name are
  listed by hand. The conversion, the review page and the checks all read this list.
- **Writer list.** A test scans the Java and JSP sources for the ways a contact field gets
  set and fails the build when the file is not on a reviewed list: setter calls on the
  listed entities (both entity classes where two map one table), their constructors and
  copy constructors, `copyProperties` calls, Struts properties of those entity types, the
  generic key/value endpoints, and any SQL or JPQL that names a contact column. Such a scan
  cannot be complete, which is why the next two guards exist.
- **End to end.** After the browser and API checks have exercised every write path, a
  conversion run must change nothing. The existing checks and fixtures that type or seed
  seven-digit numbers are updated.
- **The daily run** is the backstop in production: whatever slips through is archived,
  restyled if it can be, listed if it cannot, and shows up in the run's counts.
- **Library boundary.** A test fails if any class other than `PhoneNumbers` imports the
  library, or if a removed helper reappears.
- **Shared case file** for the Java and browser rules.

## Calls made in this design

The first four are larger than the rest.

- **The conversion does not mark rows as edited.** No `lastUpdateDate`, no last editor, no
  history snapshot. Stamping would make the roster "as of" reports answer from history rows
  for every converted patient, which changes their result in two cases the reviewers
  constructed; it would also make the SOAP "updated since" feed return every converted
  patient at once. The record of the change is `phone_number_original` and the audit log.
  The cost: an outside system that copies phone text learns of the restyle only when the
  patient is next edited. If you prefer the stamp, the roster reports need a change first.
- **No column is widened.** A longer column would let more long extensions fit, but the CDS
  export pins the width of `pharmacyInfo` and `provider` columns, the CDS transfer assumes 20
  characters for pharmacy numbers, and widening an adopted database safely needs its own
  conditional migration. The cost: a number with a long extension that does not fit is
  refused or left, and the third-party billing address phone has room for a one-digit
  extension. Widening can be a separate change.
- **The archive is `restricted`.** Validation therefore needs a database account or the
  review page. If you want it open to Query by Example, a view limited to patient and other
  reportable tables can be added.
- **Bare digits are never treated as a placeholder.** A clinic whose `phoneprefix` was bare
  digits (`604`) and whose staff left it in the phone box will see those values listed, as
  one grouped line. Clearing them in bulk, or letting a clinic name its own placeholders, is
  a follow-up.
- Interactive forms refuse a bad value; machine interfaces never refuse because of format.
- The conversion never moves a value, or part of one, to another field.
- Sending is never stricter than today; only saving is.
- Values already in the stored form are not archived, except the few recorded as "noted".
  The alternative is a full snapshot of every contact value at the first run; say so and it
  is added.
- Retyping a stored number in another style is not a change, so the stored text stays as it
  was until the conversion restyles it. On a row the conversion does not touch (a CDS
  receipt, decision 7) it stays in its imported style until the number itself is changed.
- Imported values are recorded in the archive although nothing changes them, so that they
  can be listed and later runs need not read the import's ledger.
- Inside a `|`-separated clinic list an entry is restyled in place and never cleared.
- The property `off` stops the task on that server altogether; not started and paused keep
  it reading and listing. `auto` is for the devcontainer, tests and sites that want no
  manual step.
- HL7 and FHIR output sends a number in the national stored form, not with `+1`
  (decision 9), and sets `rank` only on a marked number.
- RFC 3966 text (`tel:…`, `;ext=22`) is not read as a typed number.
- The ten lab handlers that read only HL7's withdrawn number component are not changed
  here.
- A patient's home and work extensions are not added to FHIR output; they are not sent
  today.
- `ProfessionalSpecialist.healthCareTeamConsultant` keeps ` ext ` until the CDS follow-up.
- The Master Record stops saving empty rows for the cell number and the two extensions.
- A value typed or sent after the conversion is saved in the stored form as it arrives, and
  its typed spelling is not kept, as the Master Record's on-blur script already behaves.
- Until the conversion has been started and its first pass has ended, a legacy value that
  staff replace by hand is not in the archive, unless the examining pass had already listed
  it for review. With an administrator starting the conversion, that window lasts until
  someone presses Start, which is one more reason the runbook puts Start before go-live.
  Closing it fully means the examining pass archives every legacy value it meets, not only
  those it will leave; say so and it is added.
- Archived originals are kept for good; there is no purge.
- Placeholders are cleared, not listed. Each is archived first.
- Short codes such as `911` are left and listed, never cleared. `program.emergencyNumber`
  is treated as free text.
- No phone library in the browser; the server is the authority.
- Reference-directory defects shipped in CARLOS's seed data are listed, not hand-corrected.
- `fax_config.faxNumber` stays ten digits because SRFax and the inbound match require it.
- Rows marked deleted are converted, and listed for review only on request.
- The review page can start, pause and undo a run.
- `DemographicExtService` is treated as a machine interface, because clinic eForms post to
  it.

## What users will notice

1. A number typed in any usual style is saved as `604-555-1234`.
2. A changed phone or fax value that is not a full number is refused with a message that says
   what is accepted.
3. A leading `1-` is no longer kept.
4. Extensions read ` x123`; today they vary by screen. One place keeps ` ext 123` for now:
   a health-care-team consultant's phone on a consultation request.
5. Searching by phone works whatever punctuation is typed.
6. A fax field no longer accepts a new extension. Today the extension's digits are dialled
   as part of the number, or the fax is refused.
7. A number newly typed with a switchboard prefix (`9-604-…`) or a stray character is
   refused. Numbers already stored that way are left, and send as they do today.
8. A `*` typed after a patient's number is kept. Today the form removes it.
9. A record whose number was only a placeholder (`905-`, `N/A`) now behaves as having no
   number: a fallback number is used where one exists (the Rx header, the contact list), and
   the record drops out of fax pick-lists.
10. Someone who has a patient or health-care-team contact open while the conversion changes
    it is told the record has changed and must reopen it before saving.
11. Phone sort order changes, and the optional dashboards stop counting ten-digit numbers
    typed without punctuation as incomplete.
12. Retyping a stored number in a different style, or tabbing through it, does not change
    what is stored. The conversion sets the style.
13. At a clinic still on the legacy fax relay, fax boxes behave as they do today until the
    clinic moves to SRFax (decision 8).
14. Until an administrator starts the conversion, stored numbers keep their legacy text and
    administrators see a banner. Numbers typed from then on are saved in the new form
    either way.

## What outside systems will notice

- A client that sends `(604) 555-1234` and later reads the record gets `604-555-1234`.
- The SOAP "updated since" feed does not report a patient because of the conversion.
- The legacy CDS 4 export sends `6045551234` where it sent `16045551234` for a number that
  was stored with a leading `1`, and sends the pharmacy fax in the new style.
- A number that was a placeholder is sent as empty.
- A REST update that omits a number or sends null still clears it, and so does an empty
  field in an HL7 update.
- A legacy fax relay is handed the same digits as today, because fax fields are not
  converted while one is in use (decision 8).
- REST, SOAP and the CDS export send an extension and a `*` wherever they do today.
- CDS import and export of imported charts behave as before (decision 7).
- Fax, HL7 and FHIR output for a number already written `NNN-NNN-NNNN`, with no `*` and no
  extension, does not change.
- FHIR output (the immunization submission) no longer carries a `*` inside a number; the
  marked number has `rank` 1 instead. An extension stored with a provider's or clinic's
  number reads `ext. 22`.
- The prescription HL7 message no longer carries a `*` inside the patient's number.
- An HL7 patient or staff update that gives a number only in the structured components is
  stored. Today it clears the number.
- Nothing stored is restyled, for any outside system, until an administrator has started
  the conversion.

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
3. Migrations, grant lists, regenerated contract, manifests, transition file, CDS source
   catalogue.
4. The conversion, the archive and undo, with their tests. Not yet triggered.
5. Saving: the "unchanged" rule and form checks at every listed writer, shared browser
   script.
6. Using: fax, sender account, billing, search, extension joining, history popup, small
   readers, HL7 and FHIR output and the incoming HL7 reader; old helpers removed.
7. Review page, run status, what a run would change, banner, actions including Start.
8. The background task, waiting for Start. This is the commit that turns it on.
9. Documentation: a new `docs/phone-numbers.md`, a `CLAUDE.md` section, release notes, the
   import runbook; browser checks; the release line's coverage records and path bindings.

The topic branch is cut from `release/2026.08` and the PR goes back to it. (The branch this
document sits on was cut from `main`; the work does not continue on it.) The PR description
records the owner exception. It touches paths that trigger the CDS workflows, so those run.
Release-line chores:

- a coverage floor record for every changed Java source
  (`scripts/coverage/manage-coverage-floors.py`). The freshness check in
  `release-verification.yml` fails a pull request to `release/2026.08` that lacks one;
- a `pathBindings` entry (reason, tests, checks, workstream) in
  `docs/testing/release-2026.08-verification.json` for every changed production path
  (`scripts/ci/release-scope-audit.py`). The pull request only reports missing ones; they
  are required before the release is qualified;
- if the background task can log a warning, a row in `scripts/lib/server-log-baseline.tsv`.

Maintainers forward-merge the release branch into `develop` afterwards. `develop` has SMS
and patient-portal phone code and columns that this work does not cover. A `develop`
database that has already passed `V1.0.60` will not run a migration numbered `V1.0.59.71`,
so there the new forms would be live while the conversion finds no archive table and does
nothing. #7153 lists what to check and must be settled before that merge. The field-list
and library-boundary tests fail the build on `develop` until its extra phone columns are
classified, so the gap cannot be merged unnoticed.

Size: an estimate from the sweep lists is 150–200 files, each needing its coverage record
and path binding. That is large for one review. The
order above and the build-failing tests are what make it reviewable; splitting it would mean
a period where some screens save the new form and others do not, which is the state this work
exists to end.

## Acceptance criteria

Rules and lists

- [ ] Every phone-like column in the physical schema contract is on the field list; the build
      fails when one is not.
- [ ] Every source file found by the writer scan is on the reviewed writer list.
- [ ] No class but `PhoneNumbers` imports libphonenumber; the hand-written phone helpers are
      gone or reduced to a call to it, except the two kept on purpose (the fax strip for
      text not in the stored form, and the CDS helpers).
- [ ] Every case in the shared case file passes in Java and in the browser-script test.
- [ ] For every accepted input, reading the result again returns the same text.
- [ ] No accepted input produces a result whose digits differ from the digits typed, beyond
      the stated allowances; tested by generated inputs as well as the case file.

Conversion and archive

- [ ] On fresh ON and BC MariaDB databases with patients: after a run, no contact value
      remains that the conversion could convert; a second run changes nothing; an interrupted
      run completes.
- [ ] On a database with no patient the task writes nothing, and `import-o19` then passes its
      pristine and schema checks.
- [ ] A save by a user during a run is never lost or overwritten, and never fails or
      deadlocks because of the run. Tested with Master Record saves, a bulk provider
      reassignment and REST updates running against a pass, including a chart whose
      extension rows are not in id order.
- [ ] A row the run skipped because it was locked is counted, retried and, if still held,
      reported; the run does not report the table as done.
- [ ] Every changed value has its original in `phone_number_original`, written in the same
      transaction; every left, imported and noted value has one row; the counts agree.
- [ ] A dump of every contact table taken before a run equals a dump taken after "convert,
      then undo", column for column. Undo skips, and reports, values changed since.
- [ ] After a run, the only differences in a contact table are the contact values. In
      particular `lastUpdateDate`, `lastUpdateUser`, `Contact.updateDate`,
      `pharmacyInfo.addDate` and `demographicExt.date_time` are unchanged, and no history
      row was written.
- [ ] The roster "as of" report returns the same patients before and after a run.
- [ ] No value is cut off: a result that does not fit its column is left and listed, on the
      packaged (non-strict) database.
- [ ] No short code is cleared or rewritten; no bare-digit value is treated as a placeholder.
- [ ] Values that differ only in letter case or trailing space from a stored-form value
      (`604-555-1234 X22`, a trailing newline) are met, archived and restyled.
- [ ] `provider.comments`: after a run, `SxmlMisc`, `RxProviderData` and the `apconfig.xml`
      fax lookup return the converted values, and every other tag is byte-identical.
- [ ] A `|`-separated clinic list keeps its number of entries and its separators; convert
      then undo restores a list that held the same number twice in two styles.
- [ ] With two servers on one database, with and without the lock, the result is the same and
      no change is archived twice.
- [ ] The conversion starts no batch while a CDS import blocks clinical access; a statement
      refused by the import's guard is counted as deferred only while the block holds.
- [ ] Every statement issued by the conversion, the review page and the new search passes
      the CDS guard's classifier.
- [ ] A failed run is logged, shown on the review page and retried. A failure does not
      prevent start-up or any request.
- [ ] Before Start, and while paused, no contact value changes, the lists and counts are
      refreshed, and the banner shows how many values are waiting. With the
      property `off` the task does not run on that server, and the page says so.
- [ ] Start is refused without administrator write access, is recorded with the user and
      the time, and takes effect on a second server without a restart. With `auto` the
      first run converts and the record says the configuration started it.
- [ ] The counts shown before Start equal what the first run after Start does, on a
      database nobody edits in between.

Saving and using

- [ ] Each listed writer: accepted styles save as the stored form; a bad changed value is
      refused with the typed values kept and nothing saved; a fax can be cleared.
- [ ] Each listed writer: saving with every contact field untouched writes none of them,
      whatever legacy text they hold, including a field the form disables, the
      appointment-card fields shown from the older key, a provider with duplicate property
      rows, the health-care-team specialist editor, and `|`-separated clinic lists.
- [ ] Each listed form: emptying a field that holds a placeholder or other legacy text
      clears it, on a row named in a CDS receipt and while the conversion is paused as well.
- [ ] A Master Record save with the cell number and extensions untouched and empty creates
      no row for them, and the history popup shows no change for that save.
- [ ] For a provider with duplicate property rows holding different numbers, the form shows
      the lowest-numbered row, and typing the other row's number saves it.
- [ ] The add-patient form saved with the home phone left at its prefill stores an empty
      phone, for the default prefix and for a bare-digit prefix.
- [ ] A REST read followed by a write of the same record changes no contact value. REST and
      HL7 updates never fail because of a phone's format, and never store a cut value where
      the value sent would have fitted. A REST update that omits a number or sends null, and
      an HL7 update with an empty field, clear it as they do today.
- [ ] A fax sent from a consultation, a prescription and an eForm uses the same sender
      account before and after the conversion, for a sender number stored in each legacy
      style.
- [ ] Every fax destination that produces dial digits today produces the same dial digits,
      checked over the BC directory fax values and the preset numbers in `eformbox`, for an
      SRFax account and for a relay account.
- [ ] With an active relay account (decision 8): every fax writer stores what was typed, a
      run changes and archives no fax value, and the review page says why. After the account
      is set to SRFax the next run converts them.
- [ ] The existing fax and WCB tests pass unchanged, or each changed expectation is listed
      with its reason.
- [ ] An eForm that prints `phone`, `cell`, `clinic_fax` and `preferredPhone` shows the same
      text as before for a number that was already `NNN-NNN-NNNN`, with and without a `*`.
- [ ] On the Master Record a typed `*` survives the on-blur script and the save.
- [ ] FHIR `Patient`, `Practitioner` and `Organization` output: a stored number is sent in
      the stored form with no `*`; the marked number, and only that one, has `rank` 1; an
      extension stored with the number reads `ext. 22`; a value that is not a number is
      sent unchanged; an empty value is sent as today. The existing FHIR tests pass
      unchanged, or each changed expectation is listed with its reason.
- [ ] The prescription HL7 message carries the patient's and the clinic's numbers in
      component 12 without a `*`; a value that is not a number is sent unchanged.
- [ ] An incoming HL7 patient or staff update with the number in components 5 to 8, or in
      component 12, and component 1 empty stores that number. With component 1 present it
      behaves as today. With all of them empty it clears the number as today.
- [ ] Every form the shared class writes for people or for HL7 and FHIR (the stored form,
      E.164, the FHIR text) is read back by it as the same number and extension, and each
      standard's written form listed under "HL7 and FHIR" is in the shared case file with
      the result stated there.
- [ ] Phone search finds a patient from `6045551234`, `604-555-1234` and `(604) 555-1234`,
      at every listed entry point.
- [ ] After the browser and API checks have exercised every write path, a conversion run
      changes nothing.

CDS (decision 7 as recommended)

- [ ] No class under `demographic/cds*` changes and the CDS test suites pass unchanged.
- [ ] After a CDS import of fixtures holding phones in every legacy style, a conversion run
      changes none of the rows the import wrote, including when the import finishes while a
      run is deferred; a resumed import passes its receipt check with a run in between; and
      the phone numbers an export gives for an imported chart, with the outcome it records
      for each, are the same before and after a run.
- [ ] After a Master Record save and a REST read-and-write that change no contact field of
      an imported chart, no contact column and no row of a contact key has been written. If
      "To verify first" confirms it, the export's phone outcomes are also unchanged.
- [ ] A run on a database whose import ledger has not changed since the last run reads no
      receipt. A run after a new import reads the ledger once.
- [ ] A CDS export succeeds on a migrated database (source catalogue and schema checks pass).

Routes

- [ ] The install test (`scripts/deb-upgrade-verify.sh`) and an `import-o19` run over a
      fixture dump with mixed phone formats both end, after the first start with patients,
      with no contact value changed and the review page showing what would change; and,
      after Start, with converted data and archived originals. The import's verification
      result is unchanged and the packaged log audit passes.
- [ ] The devcontainer, which sets `auto`, converts its demo data at first start, and a
      developer reset leaves no archive row behind.
- [ ] On a database without the new tables the application starts, serves, and logs one
      line.
- [ ] The review page lists exactly the values the last run left, noted or found imported,
      and with "Include deleted records" ticked its counts equal the run's. A value
      corrected since the run is not shown. Before any run the page says nothing has been
      examined.
- [ ] First-pass time, the daily no-change run time and review-page load time are measured
      on a synthetic 250,000-patient database, with and without an import ledger of
      matching size, and recorded in the PR.

## Risks

| Risk | Handling |
|---|---|
| The conversion changes a number | Fourteen rules; digits, grouping and ambiguity must all hold or nothing is written. Tested by the case file and generated inputs. Undo restores exactly. |
| A write path is missed | The writer list fails the build for what a scan can see. A value that slips through is stored as given, then archived, restyled or listed by the next run. |
| A reader that depends on the text is missed | Two review cycles listed them; the PR lists every changed output. The riskiest (sender account, `provider.comments`, roster reports) each have an acceptance test. |
| The conversion disturbs a CDS import or export | Rows named in receipts are never converted; untouched values are never written by any route; the conversion defers to a running import and re-checks the ledger in every batch; no CDS class changes. |
| Originals attach to the wrong rows | No conversion before the first patient; the service cannot start during an import; the developer reset empties the archive. |
| Something that sends today stops sending | Dial digits for text not in the stored form are computed as today; fax fields are not converted while a legacy relay is in use; tested over the directory and preset fax numbers for both transports. |
| The conversion and a user's save block each other | The conversion never waits for a row lock. A row it skips is retried and reported. |
| Library data goes stale | Range recognition never refuses. The stored form does not depend on the library's formatter. Raising the version is a named chore, because Maven dependencies are not updated automatically here. |
| The PR is too large to review well | Ordered commits; build-failing lists. |
| Something goes wrong in the field | Pause switch for all servers; undo per run; the import takes its own backup before any clinic data is loaded. |
| A second copy of phone numbers exists | It holds nothing the database did not already hold, and is closed to the reporting account. |
| Nobody starts the conversion | Decision 3. A banner for administrators until it is started; the runbook's last step; nothing else waits for it. `auto` for a site that wants no step. |
| A receiver objects to the changed HL7 or FHIR output | Decision 9. The number itself goes out as it does today for a well-kept value. What changes is that a `*` is no longer inside it and FHIR gains `rank`. The receiving guide is read first. |
| A feature lands on a release branch | Decision 2, recorded as an owner exception. No published migration is edited and no existing column changes. |
| The forward merge meets phone code this work never saw | #7153, to be settled before the merge. |

## Left to the builder

Package and class names beyond `PhoneNumbers`; the exact API shape; batch size and pause;
the columns and indexes of the two new tables; which ledger columns make the marker, and how
the receipts are streamed (they are JSON text, and SQL naming the import's tables is
inspected by its guard, so the set is built in Java); the test for "a legacy fax relay is in
use"; which occurrence to splice if a tag appears twice in `provider.comments` (the first is
the one the readers were seen to use); the banner's and messages' wording; the privilege
objects for the review page (`_admin` read and `_demographic` read are the starting
point); how the
writer-list test scans sources (`PatientLetterArchitectureUnitTest` is a model); how many
rows the review page reads for its sample; how the area code of a number outside North
America is taken from the library for HL7's components; and where the chore of raising the
library's version is written down.

To verify first, because the design rests on them or the reviewers could not check them:

- what the guide for Ontario's immunization repository prescribes for a telephone value,
  and that it does not exclude `rank` (the DHIR point-of-care FHIR guide, v4.0.3: the
  Patient example in section 5.1.4 and its profiles). Its server refused an automated
  read. If it names a format, that interface sends that format;
- what HL7 v2.6's own chapter says of component 12, since the prescription message is
  v2.6 (v2.5's table and the current standard were read);
- that the Java library gives the same answers as the Python port over the whole case
  file (49 values compared so far);
- that MariaDB behaves as assumed: a locking read with `SKIP LOCKED` over a primary-key
  range, reads after a locking read seeing everything committed before the lock was
  granted, and a timestamp column assigned to itself keeping its value (no database was
  available to the reviewers); and that the CDS guard's classifier admits that locking
  clause;
- that a ledger marker exists that moves whenever a receipt is added or changed, and how
  long one pass over a large ledger takes;
- that an untouched Master Record save, once it creates no empty extension row, leaves an
  imported chart's phones exporting as unedited (read in
  `CdsExportDemographicRetainedPhonesReconciler`, not run). If something else in a save
  still marks them edited, the rest belongs to the CDS follow-up;
- whether any reader depends on an empty `demo_cell`, `hPhoneExt` or `wPhoneExt` row
  existing;
- what a legacy fax relay does with ten digits and with eleven, if anyone running one can
  say (it decides nothing under the recommended decision 8, and everything under the
  alternative);
- that regenerating the OSCAR 19 manifests produces no difference, and that neither new
  table trips the manifest generator's rename detector;
- that `carlos-ctl check` and the import's schema comparison accept the two new tables
  (read as yes in the code, not run);
- what the WCB and Teleplan formats require for a number outside North America;
- whether a "requires review" contact outcome holds up a patient's CDS export today;
- whether WCB or Teleplan reject a `*` or an extension that they are already being sent;
- how often fixed-width boxes in `eformbox` templates overflow when `6045551234` becomes
  `604-555-1234` (two characters longer); nothing was rendered;
- that a request really omits a disabled Master Record phone box, which today would wipe the
  number, and that the fix under "Saving" covers it.

## Defects found on the way

Fixed here because this work rewrites the code:

- `preferredPhone` returns the home number when the work number is marked.
- `demographicsearchresults.jsp:496` shows a ten-character phone as `NNN-NNNNNNN`.
- `checkPhone` has an extension branch that can never match.
- #7148, and a provider fax that cannot be cleared (three separate causes).
- `EctDisplayContacts2Action` cuts numbers off; `AppointmentMailer` fails on a NULL phone.
- The specialist fax match works only for numbers stored with a leading `1`.
- The Master Record's on-blur script removes a typed `*`.
- The health-care-team specialist editor shows the office phone in the private-phone box and
  `-` in the cell box, and saves both over the specialist's real values.
- A contact field the form disables is wiped on save, because an absent field is read as
  empty.
- The appointment-card page shows the older key's value and saves it under the newer key
  unasked.
- The Master Record saves an empty row for the cell number and each extension on every
  save, which the CDS export then reads as an edit to an imported chart.
- Incoming HL7 patient and staff updates read only the number component HL7 withdrew, so a
  sender that uses the structured components clears the stored number.

To file separately: SOAP `DemographicTransfer.phone2` overwrites `phone`; FHIR
`FhirUtils.getContactPointBySystem` returns the last telecom of any type, where it should
choose by `use` and `rank`; the ten lab handlers show a patient's phone only from the HL7
component withdrawn in v2.6; `HL7CreateFile` and the well-baby FHIR builder (`BIS`) have no
caller; WCB correction reads
the work phone where the WCB view reads the home phone; `DemographicAddRecord2Action` saves
the patient row and its ext rows in separate transactions, and its history rows take the raw
request values; the provider form escapes `&`, `<` and `>` in `comments` again on every save;
HL7 patient updates and the REST pharmacy service have no length check, so an over-long
value is cut by the database; `EctConAddSpecialist2Action` has no stale-form check;
`CLAUDE.md` places the BC specialist and pharmacy catalogues in `V1.0.2` when they are in
`V1.0.6`.
