# Design: Phone and fax numbers stored as E.164 and read through one object

**Date:** 2026-12-10
**Status:** Every decision is settled by the owner (2026-12-10; see "Decisions"), including
the latest: adopted databases are told to run a conversion, OSCAR 19 numbers get the
fixes learned from the BC data, letters are read in toll-free numbers, fixes J and K (and L, since withdrawn) and
fax use of C and J are added, the CDS import uses what the BC data taught, eleven
directory values are corrected from public sources, and a final review settled how a
number is typed on a form from now on (one shared browser script, with the server applying
the same rules by itself), and that a fax number keeps its extension like any other
number. Nothing is built. Waiting for the owner's approval of this document, after which the next step is
the implementation plan. Amended after approval (owner, 2026-12-10: "no to any two area
codes!!!"): fixes H and L are withdrawn, and a value that carries two area codes is never
fixed into a number.
**Target:** `release/2026.08` (owner's decision, 2026-12-10). The forward merge to `develop`
is not part of this work; checking it is tracked in #7153.
**Revisions, all the same day:** (1) first draft; (2) originals are archived, an owner
requirement; (3) an independent builder's read; (4) target set to `release/2026.08`;
(5) and (6) two full five-pass review cycles against the release tree; (7) a focused check;
(8) every recommendation checked against the library, HL7 and FHIR; **(9) this revision: a
redirect by the owner.** Revisions 1 to 8 stored national-style text and ran the conversion
as a background task. Revision 9 replaces both. The earlier text is in this file's git
history.

## Summary

CARLOS has no shared rule for phone and fax numbers. Each screen and interface saves what was
typed, and at least twenty separate pieces of hand-written code clean numbers up for their own
purpose. OSCAR 19 data arrives in every format people have typed over 19 years. CARLOS is not
in use yet, and every clinic comes in through `carlos-ctl import-o19`, so the import is the
one moment when all of it can be put right.

The proposal:

1. **One stored form, the international standard one.** A contact field holds nothing, or
   one number as E.164 with the extension written as RFC 3966 writes it:
   `+16045551234`, `+16045551234;ext=22`, `+442079460958`. A note written beside a number
   (`604-555-1234 (mom)`) is moved to the record's own notes field, so the number field
   holds only the number. **No field keeps a value in any other form.** Whatever is not
   the number (a note, a second number, text that is not a number at all) leaves the
   field, goes to the record's notes field where it has one, is archived with the original
   in every case, and is listed for review.
2. **One object with methods.** Code never handles the stored text. It gets a `PhoneNumber`
   and asks it for the form it needs: `toString()` for people (`604-555-1234 ext. 22`),
   and methods for dialling, HL7, FHIR, CDS and billing. Google's libphonenumber does the
   parsing, behind strict rules of our own, and formats numbers from outside North
   America.
3. **The entity does the translating.** Each entity keeps the stored text in its field,
   hands screens the readable form from its existing getter, and hands out the object on
   request. The database mapping puts a number into the stored form as it is written or
   bound to a query. About 370 of the roughly 450 places that read a number only show it, and they need
   no change. This was run on the release's Hibernate version.
4. **A conversion that runs by itself twice in a database's life, and after that only
   when the operator is told to run it.** Once inside `carlos-ctl import-o19`, after the
   clinic's data is copied in. Once automatically when the package is updated to beta 11,
   as a database migration. No background task, no button, no daily run. A database that
   still holds numbers that are not in the stored form after its migrations, such as an
   OSCAR 19 database adopted in place over an earlier adoption's history, is found by a
   check that `carlos-ctl db-migrate` and the application both run, and the operator is
   told to run `carlos-ctl phone-convert`. (The optional demo data and the developer
   database are loaded in legacy style after the migrations, so their loaders run it once
   as well.)
5. **OSCAR 19 data gets what the BC directory taught.** Both ways in from OSCAR 19 (the
   import, and adopting the database in place) run the same class with the same rules:
   the typo fixes, taking out what is not the number, the "as received" lines, the
   preference. OSCAR 19's own add-patient form pre-fills the home phone with the clinic's
   area code; a whole number typed after it carries two area codes and, like every value
   that does, is not fixed: it moves out. Every dry run reports, per fix and per
   outcome, what the rules would do to the clinic's own data before anything changes.
6. **Originals kept.** Every value the conversion meets that is not already in the stored
   form is archived as it was, in the same step that changes it.
7. **Nothing silent.** A value that is not a number is visible on a review page, whichever
   route it arrived by. An install where the conversion did not run behaves as CARLOS does
   today, rewrites no stored number by itself, and shows every number on that page.
8. **Standards at every edge.** The stored form is E.164 and RFC 3966. People see ITU-T
   E.123 style. HL7 and FHIR output carries a number and nothing else. A patient's
   preferred number is a stored setting with a check box, never a `*` in the number, and
   is marked in FHIR the way the standard marks it. The CDS import and export use the same
   object.
9. **A typed number is tidied as the user leaves the field.** One shared script, on every
   form that takes a number, shows the readable form at once, moves a typed extension to
   the Ext box, ticks "Preferred" for a typed `*`, fixes a clear slip and says what it
   changed, and says what is wrong with anything else before the form is saved. The
   server applies the same rules by itself, so nothing depends on the script. Every
   page's own format rule that refuses a valid number today is removed.

It fits one issue. It needs three pull requests: the large one in `carlos`, a smaller one in
`carlos-ctl` (the import step, the check after `db-migrate`, and `phone-convert`), and a
small one in `carlos-podman`. The schema change is
one new table and wider number columns.

## Decisions for you

**Settled by you.**

| Settled | Effect on this design |
|---|---|
| Target `release/2026.08` | The PR records it as an owner exception, as the HTML-to-PDF consolidation did (#5442, #5444). |
| Follow HL7 and FHIR where they say something and the library allows | See "Standards" and "HL7 and FHIR". |
| Keep original copies of the data for validation | See "Originals". |
| The fax relay is being removed; do not accommodate it | Fax fields are converted and enforced everywhere. Nothing in this design is built around the relay. |
| No rows written by a CDS import exist; the CDS code conforms by using the library | No exemption for CDS-written rows. The CDS import and export read and write numbers through the shared object. See "CDS import and export". |
| The conversion is part of the import and automatic on the package update to beta 11 | See "The one-time conversion" and "Where it runs". |
| A number typed from now on must be accepted without trouble, and shown in the normal form by JavaScript in the browser wherever possible (final review, 2026-12-10) | One shared script on every form that takes a number; the server applies the same rules by itself; every page's own format rule goes. See "Typing a number on a form". |
| An adopted database that still holds numbers not in the stored form is told to run a conversion (2026-12-10) | `carlos-ctl db-migrate` and the application check for them and name `carlos-ctl phone-convert`; until it runs, the application rewrites no stored number. See "Where it runs", part 4. |
| Letters for digits are read in toll-free numbers, in the last seven characters only (2026-12-10) | Fix I under "Fixing clear typos"; `604-555 CELL` stays refused. |
| The patterns in the BC directory's remaining malformed values are used for fixing and for notes in the CDS import, with no lookups of specific people (2026-12-10) | Fix K, and the CDS changes under "CDS import and export". (Fix L came from the same values and was withdrawn the same day; see the next to last row.) |
| Eleven malformed values in CARLOS's BC directory are corrected from public sources; only clear matches, not the six that rest on aggregators (2026-12-10) | See "Corrections from public sources". |
| An extension after an unbroken ten-digit number is read (fix J), `no phone`, `not applicable` and `not available` are placeholders, and fixes C and J apply to fax fields as well (2026-12-10) | See "Fixing clear typos". |
| A fax number uses the number standard too: it keeps its extension, as a phone number does (2026-12-10: "it should also use the number standard"; option B) | A fax field stores `+16045551234;ext=22` and shows `604-555-1234 ext. 22`. Only the number is dialled; each fax provider is handed what it accepts. See "Using a number". |
| A pharmacy's fax stays as it is today (2026-12-10) | The pharmacy page still asks for one, on add and on edit; the server and REST still accept a blank one. Only the format rule goes. See "Fields a page requires today". |
| The prototype scripts are kept as a reference (2026-12-10) | In `docs/superpowers/specs/2026-12-10-phone-number-normalization-prototype/`, with a README that lists where they differ from this design. |
| OSCAR 19 phone numbers are handled and fixed as learned from the BC data (2026-12-10) | The import and in-place adoption apply the same rules and fixes; the dry runs report what each rule would do. See "OSCAR 19 data". |
| No value with two area codes is fixed (2026-12-10: "no to any two area codes!!!") | Fixes H (the clinic's `phoneprefix` left in front of a whole number) and L (a Canadian area code in front of a whole number in the same province) are withdrawn. A value such as `250-778-716-8990` or `905-416-555-1234` is refused on a form and, on every other route, emptied with all of its text moved out. A CDS `areaCode` element that differs from the number's own area code keeps nothing; one equal to it is one area code sent in two fields. The conversion no longer takes the clinic's prefix; `carlos-ctl` still shows it beside the count of seven-digit numbers, for the operator's choice of area code. See "Fixing clear typos" and "CDS import and export". |
| The preferred number is a stored setting with a check box on the Master Record. Not a `*` in the number, and not a line in the phone comment (this was decision 5) | The `*` is never stored. See "Preferred number". |

**Decisions 1 to 7, settled by you on 2026-12-10.** You took my recommendation on every
one except decision 3, where you took the alternative. The numbers are kept because the rest
of this document refers to them.

| # | Decision | Settled | Why, in short |
|---|---|---|---|
| 1 | What is physically stored | E.164 with an RFC 3966 extension: `+16045551234;ext=22` | One shape and a standard; every other form is a method call. See "Text or E.164". |
| 2 | How code gets from the stored form to what people see | The entity: the field holds the stored text, the existing getter returns the readable form, the object is available on request, the mapping puts a number in the stored form as it is written | About 370 display sites need no change. Run on the release's Hibernate. See "Where stored becomes shown". |
| 3 | Text written beside a number, e.g. `604-555-1234 (mom)` | **The alternative.** The number is stored in the stored form and the note is moved to the record's own notes field. Where the record has no notes field, the number is still stored in the stored form; the note is kept in the archive and listed for review. And no value stays in a field in any other form: two numbers keep the first and move the rest; text that is not a number empties the field and moves all of it (owner, 2026-12-10: "a standard is a standard", "keep the standard") | Every number field holds nothing or one number in the stored form, everywhere. See "Whatever is not the number". |
| 4 | Seven-digit numbers, e.g. `555-1234` | On a conversion run, completed with an area code the operator gives (`--local-area-code 604` on `import-o19`, on `db-migrate` for an adoption, or on `phone-convert`). Phone fields only, never fax. Each is archived and listed. Without the option, or in a fax field, the seven digits are not a full number: the field is emptied and the text moves as any other text does (decision 3) | Ten-digit dialling is required in almost all of Canada; a wrong fax is a privacy breach. |
| 5 | The preferred number | A stored setting with a "Preferred" check box (first table) | See "Preferred number". |
| 6 | How a number is written in HL7 and FHIR output | The readable national form for North America (`604-555-1234 ext. 22`), international form otherwise, never a `*`; the preferred number gets FHIR `rank` 1 | A well-kept number goes out as it does today. One line per interface to change once the receiving guide has been read. |
| 7 | Where the import's conversion step lives | In `carlos-ctl import-o19`, after the copy and before verification. Three repositories | Part of the import, as you asked, and covered by the import's own value check. |

You also accepted two smaller calls of mine: a `*` typed after a patient's number ticks that
number's "Preferred" box, and `carlos-ctl demo-data` runs the conversion once after its
load.

The other calls I made are under "Calls made in this design". You can still overrule any
of them. The larger ones are in bold.

## Text or E.164

You asked for this to be explained.

**E.164** is the international numbering plan. A number is its country code followed by the
national number, at most 15 digits, written with a leading `+` and nothing else:
`+16045551234`. It is what telephone networks, SMS providers and `tel:` links use. It says
what the number *is*. It is not meant to be read by people.

**"Text"** in the earlier revisions meant the number written the way people write it:
`604-555-1234`. That is a *format* of the same number. A format is a choice (hyphens, dots,
brackets, spaces), and a North American format cannot hold a number from anywhere else, so
the earlier design needed a second shape (`+442079460958`) beside it.

| | Stored as national text | Stored as E.164 |
|---|---|---|
| Shapes in the column | Two: `604-555-1234`, and `+…` for other countries | One |
| Is it a standard | A house form; a new integrator must learn the rule | Yes; any phone library or provider reads it |
| Comparing two numbers | Needs parsing unless both are known to be in the stored form | Text equality |
| Search | Strip punctuation on both sides | Digits against digits |
| Extension | A house separator (` x22`) | RFC 3966's `;ext=22`, which the library reads and writes |
| SMS, `tel:` links, the patient portal (on `develop`) | Convert each time | Use as stored |
| What a person sees if code forgets to format | The readable form | `+16045551234;ext=22` |
| What prints from SQL written outside CARLOS's Java (clinic reports, clinic eForm variables) | The readable form | The stored form, until that SQL is given the formatter |

The last two rows are why revisions 1 to 8 chose text: CARLOS has many places that print a
column as it is. Your question, "couldn't we have an easy to-string handler?", is the answer
to that. If the object's `toString()` is the readable form, and the entity's existing getter
returns it, then code that prints a number keeps working without being touched, and code
that needs another form asks the object for it:

| Method (names are the builder's) | Result for `+16045551234;ext=22` | Used by |
|---|---|---|
| `toString()` / display | `604-555-1234 ext. 22` | Screens, printed forms, eForm variables, REST, SOAP |
| stored | `+16045551234;ext=22` | The database, comparisons |
| E.164 | `+16045551234` | SMS, the portal, any provider API |
| international | `+1 604-555-1234 ext. 22` | Where a country code must be shown |
| RFC 3966 | `tel:+1-604-555-1234;ext=22` | Click-to-dial links (#852) |
| dial digits | `6045551234`, or `011…` for other countries | Fax sending |
| parts | country `1`, area `604`, local `5551234`, extension `22` | HL7 XTN components, BC billing, CDS |
| same number as (another) | yes or no, with or without the extension | Sender-account matching, history, deduplication |
| is a number / is unreadable text / is empty | | Every caller that must not guess |

A number from another country reads `+44 20 7946 0958 ext. 22`. Text that could not be read
as a number is still an object: `toString()` returns the text unchanged, and it answers "not
a number" to everything else. HL7 and FHIR each have a place for exactly that state (see
"Standards"), so nothing has to be invented for it.

## How this was checked

Revision 9 was checked as follows. What earlier revisions established is in the file's
history; what still carries over is listed at the end of this section.

- **Three read-only sweeps of the release tree and `carlos-ctl`.**
  1. Every place that reads a phone or fax value: 18 entity classes over 14 tables (three
     of them map `provider`), all JPA-annotated, every number field a `String`. 277 Java
     calls in 83 files, of which about 207 pass the value through (18 of those only to
     test for blank) and about 70 manipulate the text. 113 JSP scriptlet calls in 28 files
     (9 manipulate the text) and 62 EL lines in 27 files. That is 452 reads, about 79 of
     which manipulate the text. About 14 query filters in 8 DAOs, 6 sorts, about 14 projections in 8
     classes, 16 form-record classes that read `demographic` by JDBC, 6 label templates
     with embedded SQL, and 29 eForm variable definitions. Getter counts are by hand and
     good to about 10%.
  2. How `carlos-ctl` migrates and imports: see "Where it runs".
  3. How the CDS code handles numbers: see "CDS import and export".
  I re-read the claims this design rests on: the runner's classpath and Flyway
  configuration, the import's phase order, its declared-rewrite list and its existing
  per-value step with an archive, the patient entity's mapping, the patient search queries,
  the eForm variable code path, and the column widths in the schema contract.
- **The mapping was run** on Hibernate 7.4.14, which is what the release manages
  (`CLAUDE.md` says 7.2.7; it was run there too), against H2 and against a real MariaDB
  10.11.14 with the release's JDBC driver and `jdbcCompliantTruncation=false`. Three
  variants; the results were the same on both databases and are under "Where stored
  becomes shown".
- **A Java migration was run** on Flyway 13.12.0, set up as the runner sets up its
  locations, validation and ignore patterns (its baseline version, batch setting and
  callback were left out), against H2 and against MariaDB 10.11.14. It was found in `db/migration/common`, ran in
  version order between SQL migrations, was recorded once, passed validation from a fresh
  instance, and did not run again. A run made to fail part way left the row unchanged and
  the archive empty, and was recorded as failed. Running again was refused until the
  failed record was repaired, and then completed.
- **Widening was run** on MariaDB 10.11.14 with `ALGORITHM=INSTANT`, which refuses if the
  table would have to be rebuilt: `varchar(20)` and `varchar(15)` to `varchar(32)`, on a
  nullable column, a `NOT NULL DEFAULT ''` column and an indexed column. All went through.
  The same run showed the problem the widening solves: with the packaged `sql_mode`, a
  22-character value written to a `varchar(20)` column is cut to 20 with only a warning.
- **The reading rules were prototyped again** for the new stored form (Python port of
  libphonenumber 9.0.45; the scripts are in the prototype folder beside this document): the number reader, the preference mark, the extension-field
  reader and seven-digit completion. The prototype was run on:
  - 21,004 numbers: the 1,004 example numbers the library has across all 245 regions, and
    20,000 random North American numbers. Each was written in the readable form and read
    back, with and without an extension. All came back as the same stored value, except
    one the stored form cannot hold: Iran's four-digit example, `+989601`.
  - each standard's own written form of a number (see "Standards");
  - CARLOS's BC reference directory: 41,036 non-empty phone and fax values in
    `billingreferral`, `pharmacyInfo` and `professionalSpecialists`. With the rules as
    settled and area code 604 given, **every value ends empty or in the stored form**:
    40,897 (99.66%) are a number as they stand, 3 of them completed with the area code
    and 13 with a cut-off extension label dropped (`604-877-6000, ex`); 35 (0.09%) are a
    number once a clear typo is fixed (`604=875-8223`, `250-782_6360`,
    `604-684-5794 ex 2`, `604-875-2345-7346`, `0016044654911`; by fix: A 4, B 10, C 4,
    D 2, E 1, G 1, I 1, J 2, K 10); 11 are corrected from the public-source list;
    19 (0.05%) are a number with something beside it, which moves out (`?`, `*42`, `(MB`,
    `UPDATED No.`, and one second number); 29 (0.07%) are not a number at all, so the
    field is emptied and all of the text moves out (`unlisted`, `604`, `604-534-411`,
    `6040-870-3277`, `250-778-716-8990`, an email address); and 45 placeholders are
    cleared, 13 of them made only of zeros or `x` (`000-000-0000`, `xxx-xxx-xxxx`). With
    no area code given the three completed values are emptied as well (32). Of the 29 emptied, 9 are fax fields;
    none of them is dialled today as a valid North American number (see "Risks"). The longest stored value is 23 characters. A further 209
    converted values, all in `billingreferral.phone`, end in the word `ext` with no
    digits after it. 156 converted values carry an extension; the longest is six digits
    (14 values).
  - 168,024 stored values (21,003 numbers, each with eight extensions from none to nine
    digits). Each was shown by the getter's rule and set through the setter's rule, which
    is how one entity is copied to another. Every copy was exact.
  - 300,000 random values with the shape of the stored form for a number outside North
    America. The reader would refuse 70% of them, so there the shape test is much looser
    than the reader. With the rule that such a value is shown as stored, the getter never
    failed and every copy was exact.
- **The Java library was compared with the Python port** on 145,858 inputs: every example
  number and its written forms, the random numbers, every distinct directory value with
  and without its extension, and the cases in this document. Parsing, country code,
  national number, extension, the length verdict, validity and four output formats were
  identical on every one, and both list the same 1,004 example numbers. What this does
  not cover is the reader itself, which exists only as the prototype.
- **The browser rules were prototyped** as a throwaway script with no phone library, and
  compared with the server prototype on 79,735 values: every BC directory value and
  about 60,000 generated entries in typed styles. The two agreed on 79,721. The 14 that
  differed were all a cut-off extension label or a stray comma typed after a number,
  which the text had not settled for forms; it has now (see "Typing a number on a
  form"). The script did not cover the Ext boxes or the zeros placeholder.
- **Every form that takes a number was swept** on the release branch (2026-12-10): the
  inputs, their limits, the page scripts and the server checks behind them. The four page
  scripts and two server patterns were run against sample numbers. What stops a valid
  number today is listed under "Typing a number on a form".
- **SRFax's own documentation was read** (2026-12-10) for what a destination may be: an
  eleven-digit number, with no mention of an extension. Nobody at SRFax was asked and no
  fax was sent.
- **The order of operations was run against the prototype** over the BC directory, with
  and without an area code: the same result for all 41,036 values. No value there, and
  none of 200,000 generated entries, was read by two fixes. The prototype is more lenient
  than this text in one way: it would follow a fix with an area code (`555=1234`). The
  text decides; no directory value is affected.
- **Two more independent reviews** (2026-12-10), after the fax decision. A read for
  contradictions made 13 findings. A check of the forms section against the release tree
  made 11, the largest being that few pages save through a plain submit, that most
  writers do not draw their form again on a refusal, and that a pharmacy's fax is
  required on add as well as on edit. I checked the pharmacy page's code and the
  prototype's answers myself before changing the text; the rest of the forms findings
  rest on the reviewer's reading of the code. What changed is under "Typing a number on
  a form", "Saving" and "Calls made".
- **A last pair of reviews** (2026-12-10), of the text as corrected. The read for
  contradictions found 18, all settled in the text. The check against the code confirmed
  about 60 claims in the forms section and corrected 12. The ones that changed the
  design: the pharmacy's fax and the professional contact's work phone are required by
  their pages only, never by the server; a fax number typed at send time is checked by
  three different server rules today, not one; the eForm toolbar wraps the form's submit
  method itself and marks the form as submitting; and the server refuses a patient's
  phone over 20 characters, where the draft said it was cut. I checked those four in the
  code myself.
- **Dropping a leftover at the end in the reader,** on every route, was run over the
  directory: 223 values end in one (209 in the word `ext`, 13 in a cut-off label, one in
  a stray comma), and none of them changes its result.
- **A final read for contradictions** (2026-12-10), by a fresh reader, found 22 places
  where this document disagreed with itself after the day's additions. Each is settled in
  the text. Those that changed a rule are under "Calls made" and marked "final review".
- **The standards' text** was read for revision 8 and is quoted under "Standards".
- **Two independent reviews of this revision** were run. What they changed is at the end
  of this section.

Limits, stated plainly:

- No clinic data was available. Patient data will hold more free text than a reference
  directory, so the measured share of values left for review is a floor, not an estimate.
- Nothing here has been built inside CARLOS. The mapping, the migration and the rules were
  run as throwaway tests outside it.
- The MariaDB used was 10.11.14, the version this sandbox could install. The release
  requires 11.4 or later and CI runs 11.8.
- JSPs were not compiled. The claim that existing display sites keep working rests on the
  getters still returning `String`.
- The import step is designed from reading `carlos-ctl`, not from running it.
- `carlos-podman` was read only as far as how it applies migrations. Its checkout holds
  no import code at all.
- The guide for Ontario's immunization repository could not be read (its server refused an
  automated read).
- The changes made after the second review were prototyped where they are rules (the
  reader, the getter's fallback). Where they are plumbing they were reasoned from reading
  and not run: the converter's two limits, the run record, the import's three checks, the
  demo-data run, and the wider record columns.

What carries over from revisions 1 to 8, because it is about today's code and not about the
design: the field inventory, the list of writers, the list of hand-written rules, the
readers that depend on exact text, the defects found, and the standards' text. What does not
carry over: everything about the background task, the Start button, the CDS receipt
exemption, the relay, undo, and the "no column is widened" call.

**What the two reviews of this revision changed.** Both were independent readers with the
release tree in front of them. I checked each finding myself before changing anything.

The fact check confirmed about 120 claims and corrected 13. The corrections that changed
the design: `provider` is mapped by a third entity (`SecProvider`); the library parses
numbers and formats those from outside North America, and our own code assembles
`604-555-1234`; an import cannot be resumed across a package update, so that case was
removed; `carlos-podman` has no import code; a `develop` database refuses the two
migrations, where the draft said it would run unconverted; the import's own backup holds no
clinic data; and Canada's 310 numbers needed a rule. The rest were counts and citations.

The second review looked for ways the design fails without anyone noticing.

| Finding | How I checked it | What changed |
|---|---|---|
| History rows are filled from the getters, and their phone columns are 20 wide. `604-555-1234 ext. 123` is 21 | Read `DemographicArchive` (it copies `getPhone()`) and the widths in the schema contract | Three history columns, and the form-record columns filled from a contact field, are widened to 40. See "Schema" |
| The import's row count fails when the conversion adds preference rows to `demographicExt` | Read `carlos-ctl`: the count allows extra rows for five named tables only | The step records the rows it adds. See "Where it runs" |
| `property` is merged, not copied, and the merge check cannot be told about a rewrite | Read the manifest and `merge_content_parity` | The merge check is given the same expectation. See "Where it runs" |
| The value check needs one archive row per column, and a test of each archived original against the staged value | Read `copy_value_mismatch_sql` | One archive row per column value. See "Originals" |
| The mapping would rewrite values nobody archived: every legacy value on a route where the conversion did not run, and placeholders and cut-off labels anywhere | Reasoned from the run under "Where stored becomes shown" | The converter changes nothing until a conversion is on record, and never clears or drops. See "Where stored becomes shown" |
| `carlos-ctl demo-data` loads numbers in legacy style after the migrations | Read `dbops.py` | It runs the conversion after its load. See "Where it runs" |
| A value with the stored shape that the reader refuses (`+2505551234`) counts as a number, is not listed, and can make the formatter fail | Prototype, 300,000 random values | Shown as stored, listed on the review page, and the getter cannot fail. See "The object and the reader" |
| A resumed import that repeats the archive reset would delete real originals | Reasoned from the step order | The reset is inside the conversion's own transaction and happens once. See "Where it runs" |
| Two eForm variables join several numbers after removing `;`, and `label` selects every column | Read `apconfig.xml` | Each is handled by name. See "Using a number" |
| No rule for a number with its own extension when the extension field is filled too | Not applicable | Rule added. See "Using a number" |
| The converter cannot know the key of a key/value row | Read the entities | The entity does it where key and value meet. See "Where stored becomes shown" |
| A `*` arriving on a machine interface had no rule | Not applicable | Rule added. See "Preferred number" |
| A browser that trims a value makes unreadable text look changed | Not applicable | Both sides are folded before they are compared. See "Saving" |
| `604-555-1234 x 7785550000` stored a second number as an extension | Prototype | Digits shaped like a telephone number are not an extension. Rule 4 |
| The rules' text refused `, ext 22`, which the prototype read | Prototype; two directory values are written that way | The text now says what was run. Rule 4 |
| A search term with no digits would match every row | Not applicable | Rule added. See "Using a number" |
| Counting seven-digit numbers before an import would be a second copy of the rules | Read the import's phases | The conversion class counts, in a mode that changes nothing. See "Where it runs" |
| A commit that ships the import switch before the raised pin fails CI | Not applicable | Both are in one commit. See "One issue, three pull requests" |
| 16 form-record classes read a patient's phone by JDBC, not ten | Counted | Corrected |

That review found these sound: no accepted input changes a number's digits (400,000 random
strings and 59,784 structured inputs); the stale-form check; that no SQL or JPQL statement
writes a contact field; that the on-blur script does not damage the readable form; and that
the import's pristine check ignores a new table.

## What exists today

**Storage.** 46 contact fields in 14 tables hold numbers as typed. In three of those tables
the number sits inside a key/value row or an XML text column (`demographicExt`, `property`,
`provider.comments`). There is no check constraint, no validation annotation and no shared
helper. Number columns run from 15 characters wide upward. The packaged database and
`carlos-podman` run with `sql_mode=""`, so a value longer than its column is cut off without
an error (the devcontainer is strict). Extensions are stored three ways: a separate field
(patient home and work, `Contact.workPhoneExtension`), inline as ` ext 123`, and inline as
`x123`.

**Format in practice.** In the BC reference data three quarters of values are already
`NNN-NNN-NNNN`, nearly all the rest are the same numbers in another style, and a few tenths
of a percent are something else (two numbers, missing digits, `N/A`, a cut-off extension).
The Master Record's on-blur script writes `NNN-NNN-NNNN` for ten digits and `1-NNN-NNN-NNNN`
for eleven digits starting with `1`, leaves anything starting with `+` alone, and in doing so
removes a `*` typed after a ten-digit number.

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

**The `*`.** A `*` in a patient's number marks it as the preferred number. Nothing writes
it; staff type it, and no screen says so. Two things read it: the eForm variable
`preferredPhone` (`apconfig.xml:339`) and the REST converter `DemographicContactFewConverter`.
The on-blur script, every strip-to-digits site and the library silently drop it. An unused
key for a stored preference already exists (`DemographicExtKey.PHONE_PREFERENCE`).

**A pattern already in the patient entity.** `Demographic` maps `phone` and `phone2` by
field, with the comment "Persist raw legacy values directly. Friendly getters and hydration
setters must not turn a read into an UPDATE". The same class has a getter that shows a
different text from the mapped column (`prefName`). The entity side of this design is that
pattern, applied to numbers.

**Sibling repositories.** `eformbox` holds about 950 distinct templates (each stored twice).
About 670 print the home phone and 220 the work phone into fixed-width boxes, through eForm
variables; none prints an extension; none was found that cuts or re-formats the number. The
template files carry about 700 preset fax numbers in mixed formats, and the fax path
receives them as typed. `carlos-portal` exchanges no phone number with the release branch.
`mycarlos` and `drugref2026` do not depend on the stored form.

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

The library is the right one. It is Google's, Apache-2.0, has no dependencies of its own,
and is released about every two weeks (9.0.45 reached Maven Central on 2 December 2026).
Maven dependencies are not updated automatically in this repository, so raising its version
is a named chore. A stale copy costs wrong "range not recognised" notes, never a refused
number.

## Standards

You asked whether there is a standard to follow, particularly for extensions. There is one
for each thing this design has to write.

| What | Standard | What it says | Used here for |
|---|---|---|---|
| What a number is | ITU-T E.164 | Country code first, at most 15 digits, nothing else | The stored number |
| An extension, for machines | RFC 3966 (`tel:` URI) | `;ext=` followed by the digits. The library reads and writes this form itself | The stored extension |
| A number written for people | ITU-T E.123 | `+` and spaces internationally, the national custom nationally, an extension after "ext." | What `toString()` returns. For North America that is `604-555-1234`, the form CARLOS shows today and the Master Record's own script writes; it is put together by our code, because the library's national form is `(604) 555-1234`. Other countries get the library's international form, which is "consistent with the definition in ITU-T Recommendation E.123" |
| FHIR `ContactPoint`, STU3 (what CARLOS sends) and R4 in the same words | HL7 FHIR | "the value should be a properly formatted telephone number according to ITU-T E.123. However, this is frequently not possible due to legacy data and/or clerical practices". "Need to support legacy numbers that are not in a tightly controlled format." A preference is `rank` | FHIR output; the "unreadable text" state |
| HL7 v2 `XTN` | HL7 v2 | The one formatted string (component 1) "was deprecated as of v2.3 and the detail was withdrawn and removed from the standard as of v2.6". A number is its country code, area code, local number and extension in components 5 to 8, or "an unparsable string" in component 12. Free text about the number has its own component (9). A preference is component 18 | HL7 output and input; the "unreadable text" state |
| Ontario eReferral FHIR guide | Ontario Health | `+[country code]-[area code]-[first three digits]-[remaining digits] ext.[extension]`, and "if country code is not used, the "+" prefix is skipped" | Evidence for decision 6 |
| Ontario CDS schema | OntarioMD | One `phoneNumber` text of up to 25 characters, or area code, number and exchange; an `extension` of up to 5; a type (R, C or W) | CDS import and export |
| A local number without an area code | RFC 3966 | Allowed only with a `phone-context`, which "does NOT indicate a prefix that turns the local number into a global (E.164) number" | Decision 4: a seven-digit number is not a full number |

**Extensions.** The usual spellings are read: `x22`, `ext 22`, `ext. 22`, `extn 22`,
`extension 22`, `xt 22`, `xtn 22`, `poste 22`, `#22`, and the standard `;ext=22`. These are
spellings the library itself reads, plus the French one. Read as clear typos, and logged as
such: `ex`, `loc` and `local` followed by digits, an extension in brackets
(`(ext. 63978)`) and a label followed by `#` (`Ext #1`). Not read: the library's
non-English labels. All that are
read are stored as `;ext=22` and shown as
`ext. 22`. In CDS output the extension goes in the `extension` element. The one HL7
message this work writes carries the readable form, extension included, in component 12
(see "HL7 and FHIR"). A label with no digits after it (`604-555-1234 ext`) is dropped.
Digits after a label that are themselves shaped like a telephone number are a second
number, not an extension: the first number is stored and the rest moves out. A fax number
keeps its extension like any other number (owner, 2026-12-10); only the number is dialled
(see "Using a number"). The stored extension is 1 to 10 digits, kept digit for
digit (`007` stays `007`); HL7 v2.5 and CDS size theirs at five, and "HL7 and FHIR" and
"CDS import and export" say what happens to a longer one. The longest extension in the BC
directory is six digits.

**Other text beside a number** has no standard form inside a number. Both standards keep it
apart: HL7 in component 9, FHIR in whatever comment the resource has. This design does the
same: the note goes to the record's own notes field (decision 3). Both standards also accept
a value that is simply not a clean number. CARLOS does not use that allowance for anything it
converts or receives: a value that is not a number leaves the field (decision 3). The
object still has the state, for a value written past the entities.

**Preference.** Both standards carry it beside the number, never inside it. "Preferred
number" does the same.

The reading rules were run on each standard's own written form. All of these read as the
number they are: `+1 604 555 1234` and `(604) 555 1234` (E.123), `+16045551234` (E.164),
`tel:+1-604-555-1234;ext=22` (RFC 3966), `+1 604-555-1234 ext. 22` (the library's
international form), `+1-604-555-1234 ext. 123456` (the Ontario guide), `(604)555-1234X22`
(HL7's withdrawn formatted string), `+1 604 5551234 X22` (how HL7's own mapping to FHIR
writes one) and `+44 (0)20 7946 0958`.

## Goals

- Every contact field holds nothing or one number in the stored form. Nothing that CARLOS
  converts or receives leaves any other form in a field.
- Code works with a number object, never with the stored text. One class reads numbers for
  every purpose: saving, faxing, billing, search, comparison, CDS, HL7, FHIR.
- Legacy data is converted by that class inside the import and inside the package update
  to beta 11. A database found later with numbers not in the stored form is converted by
  the same class when the operator runs `carlos-ctl phone-convert`, which the operator is
  told to do.
- A number is never changed into a different number, and a value that is not a number is
  never turned into one by a rule; it leaves the field instead, with its original
  archived. The one exception is the reviewed list of eleven directory values corrected
  from public sources.
- A number typed on a form in any usual style is accepted, and is shown in the readable
  form as the user leaves the field.
- The original of every value that was not in the stored form is kept.
- No number, extension or note is lost or hidden. A preference moves from a typed `*` to a
  stored preference and is still shown.
- What people see for an ordinary number does not change: `604-555-1234`.
- No number is dialled with different digits than today, with one correction: a fax
  number written with an extension is dialled without the extension's digits. A fax value
  that is not a full number stops being sent, and is listed (see "Risks").

## Non-goals

- Faster phone search (#3153). Search becomes format-independent. The stored form makes an
  index possible; adding one is a follow-up.
- Click-to-dial links (#852). The object has the method; the links are a follow-up.
- Changing the eForms in `eformbox` or anything in `carlos-portal`.
- Rewriting copies of a number that are part of a record (see "Scope").
- Tidying free text that mentions a number.
- Changing how the ten lab handlers read a patient's phone from a received lab message.
- Bulk editing on the review page, and clinic-defined placeholders.
- A conversion started, paused or undone from a screen. (`carlos-ctl phone-convert` is an
  operator's command for a database the two normal routes did not reach.)

## Anti-goals

- Guessing: reading letters as digits outside the one place they are a standard (fix I,
  toll-free numbers), adding an area code nobody supplied, joining digits that were
  written apart. Keeping the first of two numbers is not a guess about what the
  number is, and it is never silent: the second is moved and listed.
- Refusing a save because of a phone value the user did not touch.
- Refusing a number only because the library's data does not know its area code yet.
- Showing `+16045551234` to a person on a CARLOS screen, printed form, label or shipped
  eForm.
- A conversion that passes while leaving values it could have converted.
- Overwriting a stored value whose original has not been archived first.
- Cutting a value off because its column is too short.
- A second implementation of the rules, in SQL or in Python.
- A page with its own idea of a valid number.
- A browser rule that shows a different number than the server stores, or that stops a
  number the server would take.

## Scope: which fields

Four kinds of place hold a number. Only the first is converted.

**Contact fields** — the current number someone would dial or fax. Converted and enforced.

| Table or store | Fields | Width today |
|---|---|---|
| `demographic` | `phone`, `phone2` | 20 |
| `demographicExt` | `demo_cell` (number); `hPhoneExt`, `wPhoneExt` (extension digits); `phone_preference` (which number is preferred; an existing key that nothing uses today. A setting, not a number: it is written by this work and is not converted or counted) | text |
| `provider` (three entity classes: `Provider`, `ProviderData`, `SecProvider`) | `phone`, `work_phone`; inside `comments` XML: `xml_p_pager`, `xml_p_cell`, `xml_p_phone2`, `xml_p_fax` | 20, 50; text |
| `property` (two entity classes: `Property`, `UserProperty`) | `rxPhone`, `faxnumber`, `appointmentCardPhone`, `appointmentCardFax`, `pref.fax`; `APPT_CARD_PHONE`, `APPT_CARD_FAX` (older keys, still read as a fallback, never written) | 4000 |
| `clinic` | `clinic_phone`, `clinic_fax`; `clinic_delim_phone`, `clinic_delim_fax` (each `\|`-separated entry) | 50, 20; text |
| `site` | `phone`, `fax` | 50 |
| `Contact` (and its subclass `ProfessionalContact`) | `residencePhone`, `cellPhone`, `workPhone`, `fax`; `workPhoneExtension` (extension digits) | 40, 40, 30, 30; 10 |
| `professionalSpecialists` | `phone`, `fax`, `privatePhoneNumber`, `cellPhoneNumber`, `pagerNumber` | 30 |
| `pharmacyInfo` | `phone1`, `phone2`, `fax` | 20 |
| `billingreferral` | `phone`, `fax` | 25, 16 |
| `billing_on_3rdPartyAddress` | `telephone`, `fax` | 15 |
| `Institution` | `phone`, `fax` | 25 |
| `Facility`, `program` | `contactPhone`; `phone`, `fax` | 255 |

**Records** — a copy of a number as it was at a moment. Never rewritten; shown as stored. A
record written after this change holds the readable form, because records are filled from
the entity's getters. The readable form can be longer than the legacy text it replaces
(`x22` becomes `ext. 22`) and reaches 36 characters for a number from another country, so
the record columns that CARLOS fills from a contact field are widened to 40 (see "Schema").
The records are: `demographicArchive`, `demographicExtArchive`, `providerArchive`,
`consultationRequestsArchive`; letterhead phone and fax on consultation requests and
responses; `faxes` (including `destination`); `dataExport.contactPhone`; every `form*` table,
`formBCAR2020Data`, `wcb`, `formWCB`; received lab and HL7 tables (`labPatientPhysicianInfo`,
`mdsPID`, `hl7_*`); `eform_values`; `billing_on_ext`; logs; CDS import ledgers.

**Free text that may mention a number** — not converted and not checked. Five of them
receive the text moved out of number fields (see "Whatever is not the number"): the patient's
`phoneComment`, `Contact.note`, `professionalSpecialists.annotation`, `pharmacyInfo.notes`
and `Institution.annotation`. The rest: any `demographicExt` key a clinic defined itself;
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

Two questions, each with its alternatives.

**What is stored.**

- **E.164 with `;ext=` (chosen, decision 1).** See "Text or E.164". One shape, a standard, and
  every other form is a method call.
- **National text, `604-555-1234 x22`** (revisions 1 to 8). Nothing that reads the database
  directly changes. A house form with two shapes; every machine use re-parses it. If you
  prefer it, the rest of this design still stands with a different stored grammar, and the
  conversion changes a quarter of the values instead of all of them.
- Dropped: both forms side by side in two columns (they drift, and the key/value stores
  cannot hold a second column); normalising in SQL or in Python inside `carlos-ctl` (a
  second implementation of the rules).

**How code gets from stored to shown.** All three were run (see the next section).

- **H. The entity translates (chosen, decision 2).** The field holds the stored text. The existing
  getter returns the readable form. A new accessor returns the object. A converter on the
  mapping normalises what goes to the database. Display sites do not change. Queries keep
  working, and equality parameters are normalised for them.
- **T. The entity field is the object type.** The compiler then finds every Java caller.
  But every existing query that binds a `String` to a number field fails at run time with
  `QueryArgumentException`, and the 57 JSP tags that pass a getter to `<carlos:encode>`
  fail when the page is first opened, not at build. Largest change, and failures surface
  late.
- **S. The getter returns the stored text and every display site formats.** No translation
  layer, but every one of about 370 display sites must change, and a missed one shows
  `+16045551234` to a user.

**How a typed number is tidied in the browser** (final review).

- **One shared script that mirrors the North American rules (chosen; my call).** It acts
  at once, with no request, and can hold a submit back. It is a second, partial copy of
  the rules, so it is checked against the server's answers on every build, and the
  server reads every posted value again.
- **Ask the server as the user leaves each field.** The rules stay in one place. But it
  adds a request per field on every form, cannot hold a submit back without waiting for
  an answer, and fails quietly when the session has ended.
- **Ship a phone library to the browser.** It would cover other countries' formats. The
  JavaScript ports are separate implementations with their own data, which is the kind
  of drift this design is ending.

## Design

### The stored form

```
Number:            +<country code><national number>     +16045551234    +442079460958
With extension:    <number>;ext=<1-10 digits>           +16045551234;ext=22
Extension field:   <1-10 digits>                        22
```

- Digits are the ten ASCII digits only.
- North American numbers are `+1` and ten digits. Area code and exchange each start 2–9.
  One exception: Canada's 310 numbers (`310-1234`) are seven digits with no area code.
  They are complete as written and are stored as `+13101234`.
- Other countries: `+`, then 7 to 15 digits, the first 2–9.
- No `*`, no spaces, no punctuation other than the leading `+` and `;ext=`.
- The form is defined by this grammar, not by the library's formatter, so a library upgrade
  cannot change what counts as the stored form.
- The longest possible value is 31 characters. Every contact column narrower than 32 is
  widened to 32 (see "Schema"). A value is never cut off.

Everything CARLOS converts or receives ends in one of two states: empty, or a number in this
form. The object knows a third, **unreadable text**, only for a value that reached the
column some other way (SQL by hand, a database where no conversion is on record); such a
value is shown as stored and listed for review. "Is this a number" is
a test of shape against the grammar, so it never depends on the library's data and can be
asked in SQL as well as in Java.

### The object and the reader

Two classes, in a package of their own. Nothing else in CARLOS may import libphonenumber
(`com.googlecode.libphonenumber:libphonenumber` 9.0.45); a unit test enforces it.

**`PhoneNumber`** is an immutable value with the methods listed under "Text or E.164". It is
made in exactly two ways:

- **From storage.** Text that matches the grammar is a number. Anything else is unreadable
  text. This never calls the library, so reading a stored value is stable whatever the
  library does later, and it is cheap enough to do on every row.
  For a number outside North America the shape is much looser than the reader: of 300,000
  random values of the right shape, the reader would refuse 70%. Such a value can only
  arrive past the reader (legacy data such as `+2505551234`, or a write past the
  entities). It counts as a number for storage and comparison, **is shown exactly as
  stored**, and is listed on the review page. The same goes for a North American number
  whose extension is shaped like a telephone number (`+16045551234;ext=7785550000`),
  which rule 4 refuses.
- **From something typed, sent or imported**, through the reader below, for a field of a
  given kind (phone, fax, patient phone, extension). The answer is one of: empty; a number;
  or refused, with a reason.

Thin adapters keep the core free of other libraries: one fills an HL7 `XTN`, one fills a
FHIR `ContactPoint`, one reads and writes the CDS phone elements.

**`toString()` cannot fail.** For a North American number our code assembles the readable
form; for any other number the library gives its international form. Either is returned
only when it reads back as the same stored value, and the stored text is returned
otherwise. So the round trip below holds for every stored value by construction, not only
for the numbers that were tested.

**The reader's rules for a number, in order:**

1. **Fold.** The full-width forms of ASCII characters (U+FF01 to U+FF5E) become the plain
   ones; the dashes U+2010 to U+2015 and the minus sign U+2212 become `-`; no-break and
   other Unicode spaces become a space; zero-width and direction marks are removed; runs of
   spaces become one; the ends are trimmed; a leading `tel:` is removed. Nothing else is
   changed, so a character such as `①`, or any other dash, stays and is refused by rule 5.
2. **Preference mark.** For a patient's home, work or cell number only, one `*` at the
   start or end is taken off and reported to the caller as "marked preferred". It is never
   part of the number and never stored in it (see "Preferred number"). A `*` anywhere else,
   or in any other field, is refused.
3. **Placeholder.** A value on a fixed word list (`n/a`, `na`, `none`, `nil`, `unknown`,
   `no phone`, `not applicable`, `not available`, `-`, `--`, `.`; any letter case), or an area code followed only by a dash, or in
   brackets with or without a dash after them, with or without a space before the dash
   (`905-`, `905 -`, `(604)`, `(604)-`, `(604) -`; first digit 2–9, not ending `11`), reads
   as empty. An area code alone is cleared and logged, like every other clear: the
   conversion archives the value as sent (kind `cleared`) and counts it in its report
   (owner, 2026-12-10). A value made only of zeros or `x`, with or without
   separators (`0`, `000-000-0000`, `xxx-xxx-xxxx`), is also a placeholder, counted on its own line
   in a run's report. No other shape does. Other bare digits are never a placeholder:
   `204`, `911` and `988` are refused, not cleared.
4. **Extension.** A label at the end (see "Standards"), in any letter case, with or without
   one comma or semicolon before it, with or without a `.` or `:` after it and with or
   without spaces around it, not the tail of a longer word, followed by 1 to 10 digits, is
   the extension. Digits shaped like a telephone number (seven digits starting 2–9, or
   ten shaped as a North American number) are a second number, and the value is refused:
   `604-555-1234 x 7785550000`. A fax number is read the same way and keeps its
   extension.
   **Leftovers at the end are dropped,** on every route: a label with no digits after it,
   whole or cut off (any label above, `ex`, `loc`, `local`, or the first letters of
   `extension`), with or without an opening bracket or a `.` after it
   (`604-555-1234 ext`, `604-877-6000, ex`, `604 325-4116 loc`, `604-555-1234 (ex`); and
   a `,`, `;` or `:` left at the end by itself (`604-770-2208 ,`). The reader reports a
   dropped label to its caller, and the conversion lists the value under "Worth a look",
   because digits were probably cut off long ago.
5. **Characters.** What remains may hold only digits, spaces and `+ - . ( ) /`. Anything
   else is refused. This is what stops letters being read as digits; fix I below is the
   one narrow exception.
6. **Parse** with region `CA`. The result must be a full-length number; seven digits are
   refused (decision 4 handles them separately), except a 310 number written as
   `310-1234`, `3101234` or with a leading `1`.
7. **North American shape.** For country code 1, area code and exchange start 2–9, or the
   number is a 310 number.
8. **Same digits.** The digits of the result must equal the digits typed, allowing only: a
   leading `1` or `+1` for North America; `+` or `011` and the country code for other
   countries; and a `(0)` written after a country code, in countries that drop it.
9. **Explicit country.** A number outside North America is accepted only when typed with `+`
   or `011`.
10. **Grouping.** For a North American result, the places where the typed digits were
    separated must fall on the 3-3-4 boundaries. `682-2344 201` is refused.
11. **Ambiguity.** `+` or `011` followed by exactly ten digits that would also read as a
    North American number is accepted only in two written forms: plain E.164 with no
    separators (`+6045551234`), which is the machine form, and with the country code as its
    own group (`+60 4-555 1234`), which is how the readable form is written. Grouped any
    other way it is refused: `+604-555-1234`, `0116045551234`. The conversion lists an
    accepted plain one under "Worth a look".
12. **Self-check.** The result must match the grammar. Otherwise refuse.
13. Whether the library recognises the range is reported, never used to refuse.

For an extension field: the same fold; empty and the placeholder words read as empty; 1 to
10 digits, with or without a label in front, read as those digits, unless they are shaped
like a telephone number; anything else is refused. Fix B below is used in an extension
field too, on every route: `ex 22`, `loc 22` and `(x22)` become `22`.

**Fixing clear typos** (owner, 2026-12-10). When the rules above do not give one whole
number, a short list of fixes is tried. How they are used, which the tests hold:

- **One at a time, never two.** Each fix is tried by itself on the value as rule 1 folded
  it, with the preference mark taken off. Two fixes are never combined
  (`604=555-1234 ex 22` and `T: 604=555-1234` are not fixed), and a fix is never followed
  by adding an area code: with an area code given, `555=1234` and `T: 555-1234` are not
  made whole by fix A or G. Step 8 then treats them as it treats any text: `555=1234`
  holds no seven digits that stand on their own, so the field is emptied; `T: 555-1234`
  is seven digits with text beside them, so the number is completed and `T:` moves out.
  A leftover that rule 4 drops is part of reading, not a second fix: `604=555-1234 loc`
  is fixed by A.
- **The result must be one whole number** by rules 4 to 13. Fix K is the one exception,
  and only to rule 9: the record's own country stands in for the `+`.
- **If two fixes would give different numbers, neither is used.** Where two give the same
  number, the earlier letter is the one named. (The one pair known to agree was H and L,
  both withdrawn.)
- **Each fix may add or remove only what the second table below allows.** No fix changes
  any other digit of the number.
- **Each fix used on stored or received data is logged:** an archive row of kind "typo
  fixed" naming the fix, a line on the review page under "Typos fixed" with the original
  and the result, and a count per fix in the run's report. The application log names the
  table, field and fix, never the value.
- **A fix made on a form is shown or logged, never silent.** The browser shows the fixed
  number and what it changed, and what the person then posts is already that number, so
  the server has nothing to fix and nothing is archived. Where the server itself fixes a
  posted value (the script did not run, or the fix is D or E on a number from another
  country, which the browser leaves to the server), it is logged as above, with route
  "form" and the value as posted, because nobody was shown the change. A fix B made in
  an Ext box is shown and logged the same way. A fax number typed at send time is stored
  in no contact field, so a fix made to it has no archive row; the fax's own record
  shows the number it was sent to.

| Fix | What it reads | Example |
|---|---|---|
| A | `=`, `_` or `` ` `` between digits, which are the keys beside or above `-`: read as a separator, or removed when it sits inside a group | `604=875-8223`, `250-782_6360`, `(604) 469-3`123` |
| B | Extension spellings the library does not read: `ex`, `loc` or `local` followed by digits; an extension in brackets with its label; a label followed by `#` | `604-684-5794 ex 2`, `(250) 727-4212 loc 15107`, `604-875-4111 (ext. 63978)`, `604-549-4102 Ext #1` |
| C | After a whole North American number grouped 3-3-4, one more group of 2 to 6 digits, separated by `-`, `,`, `;` or a space: an extension | `604-875-2345-7346`, `250-737-2030, 44367` |
| J | As C, for a whole North American number written as ten digits with no breaks (with or without a leading `1`), followed by a separator and a group of 2 to 6 digits. Digits run on with no separator (`604875411168227`) are not read: an extension cannot be told from a typo | `6049883131-4500`, `6046697153 212226` |
| K | A number outside North America written in its country's national style, or with its country code and no `+` or `011`, on a record whose own address is in that country. The record must state the country: `billingreferral.country`, the country at the end of a specialist's address, the country of a CDS address's subdivision code. The library must call the result a valid number of that country, and the digits must be the country code (if written) and the national number, with or without the country's trunk `0`. A record with no country, or in Canada or the United States, never gets this fix | South Africa: `021-913-6660` becomes `+27219136660`, `0862107947` becomes `+27862107947`. United Kingdom: `44-1249 782204` becomes `+441249782204`. Australia: `61 8  8258 3748`. Israel: `972-9-8948941`. Hong Kong: `85294678801`, and `-28775216`, whose leading `-` is where a separate country code was dropped |
| D | The international prefix `00` read as `+` | `0016044654911`, `001 250 5985158` |
| E | A trunk `0` written after a country code without brackets, for a country whose numbers drop it | `+41 0768125976` |
| G | A label that only repeats the field's kind, before the number: `T:`, `Tel:`, `Ph:`, `Phone:` in a phone field, `F:`, `Fax:` in a fax field | `T: 604-560-0143` |
| I | Letters for digits in a toll-free number (owner, 2026-12-10), read by the telephone keypad (ITU-T E.161: ABC is 2, and so on). Only when: the area code is toll-free (800, 833, 844, 855, 866, 877, 888) and written in digits; the letters are within the last seven characters of the number, which come to exactly seven digits and letters; an extension written after it is allowed; no word in the letters is a label (`CELL`, `HOME`, `WORK`, `FAX`, `OFFICE`, `MOBILE`, `PAGER`, `PAGE`, `MAIN`, `DESK`, `PHONE`, `TEL`, `EXT`, `LOC`, `LOCAL`, `POSTE`, `RES`, `BUS`, `MOM`, `DAD`); phone fields only | `1 888 80-AROGA` becomes `+18888027642`; `1-800-FLOWERS` becomes `+18003569377` |

There is no fix F. A value made only of zeros or `x` is a placeholder (rule 3) on every
route: it is cleared, archived as "cleared", and adds no "as received" line.

There is no fix H and no fix L (owner, 2026-12-10: "no to any two area codes!!!"). A value
that carries two area codes, an area code in front of a whole number, is never fixed into
a number, whichever provinces the two are in and whatever the clinic's `phoneprefix` is:
`250-778-716-8990`, `905-416-555-1234`, `905-905-555-1234`, `604604-555-1234`,
`902-782-555-0123`. A form refuses these unbracketed values with the digit-count
message. When the first area code is in parentheses, as in `(250) 604-555-0123`, the
form refuses the value with the note-beside-number message (owner, 2026-12-11).
On the conversion, machine and CDS routes no whole
number in it stands on its own (it is joined to the digits in front of it), so "Taking out
what is not the number" empties the field and moves all of the text out. Earlier
revisions read such values as fixes H (the clinic's prefix left in front, from OSCAR 19's
add-patient form) and L (a Canadian area code in front of a number in the same province).

| Fix | The only thing it may add or remove | Fields | Routes |
|---|---|---|---|
| A | the stray character | all | all |
| B | the label's spelling | all | all |
| C, J | nothing; the last group becomes the extension | all | all |
| D | `00` becomes `+` | all | all |
| E | one `0` after the country code | all | all |
| G | the label | all, each by its own kind | all |
| I | letters become their keypad digits | phone, never fax | all |
| K | adds the record's country code where it is not written; removes that country's trunk `0` | all | the conversion, machine interfaces and the CDS import, wherever the record states its country; not forms |

"All" routes are the conversion, machine interfaces, the CDS import, and forms (in the
browser and again on the server; see "Typing a number on a form"). Phone and fax fields differ in three things only: a
fax field never has an area code added (decision 4), never has letters read as digits
(fix I), and drops the label `F:` or `Fax:` where a phone field drops `T:` or `Tel:`
(fix G).

Not fixed, because which digit is wrong cannot be known: an extra or missing digit
(`6040-870-3277`, `604-534-411`), digits grouped wrongly (`250-3700-8000`), a country code
without `+` on a record that does not say it is in that country (`012369897961` on a
Vancouver specialist), letters in a number that is not toll-free (`604-555 CELL`
would read as the valid `+16045552355`, `604-555-HOME` as `+16045554663`), letters in a
toll-free number that spell a label (`1-800-555-HOME`, and so a real `1-877-WORK-NOW` too),
letters in the area code (`1-8OO-555-1234`), more than seven letters and digits after
the area code (`1-800-MICROSOFT`), and a letter number in a fax field. A label that says
something about the number (`Cell:` in a home phone field) is not dropped; it moves out as
a note. A single trailing digit after a number (`604-555-1234 5`) is not read as an
extension. Digits in brackets with no label (`604-555-1234 (22)`) are a note, not an
extension: the number is kept and `22` moves out. An area code in front of a whole number
(`250-778-716-8990`, `604-416-555-1234`, and `905-604-555-1234` left by OSCAR 19's
add-patient prefill) is two area codes, and is not fixed (above).

Fixes A to E, G, J and K were each read off values in the BC directory; K came from the 53
values that no earlier rule could keep, and fixes 10 of them:
`021-913-6660` and `021- 9112492` (`+27219136660`, `+27219112492`); `0862107947`
(`+27862107947`); `-28775216` and `-94677949` (`+85228775216`, `+85294677949`);
`85294678801` (`+85294678801`); `61 8  8258 3748` (`+61882583748`); `972-9-8948941`
(`+97298948941`); `44-1249 782204` and `44-1249 783110` (`+441249782204`,
`+441249783110`). One more of the 53, `250-778-716-8990` (a specialist's phone), carries
two area codes: its field is emptied and all of it moves out.

Which route uses which fix is in the second table above.

Fix I keeps what was written: the letters are in the archive row, and for a patient's own
number in the "as received" line of the phone comment (`Home phone as received: 1 888
80-AROGA`). The stored form cannot hold letters, so screens show the digits. Run over the
BC directory, fix I is used on exactly one value, `1 888 80-AROGA`, and changes no other
result.
Forms use the fixes the second table allows them. The browser shows the fixed number as
the user leaves the field, with a line saying what it changed, and the server applies the
same fix by itself when the script did not run (see "Typing a number on a form").

**Corrections from public sources** (owner, 2026-12-10). Eleven values in CARLOS's own BC
directory are malformed beyond any rule, and the right number is clear from public
sources. Each entry was found by a web search on 2026-12-10 and kept only when a public
source lists that clinic or hospital at the record's address and the number agrees with
the stored digits apart from the error. Six more matched only on directory aggregators
and are not here; neither are records whose current number does not agree with the
stored digits.

| Table | Key | Field | Stored value, exactly | Corrected | The error | Source |
|---|---|---|---|---|---|---|
| `professionalSpecialists` | 3692 | `phone` | `250474331` | `+12504743311` | last digit cut off | [Pathways: Arbutus Family Medicine](https://pathwaysmedicalcare.ca/clinic/arbutus-family-medicine) |
| `professionalSpecialists` | 5388 | `phone` | `250474331` | `+12504743311` | last digit cut off | [Pathways: Dr Agnes Hsu at Arbutus](https://pathwaysmedicalcare.ca/clinic/arbutus-family-medicine-hsu-agnes/) |
| `professionalSpecialists` | 8611 | `phone` | `(250) 768 - 692` | `+12507686920` | last digit cut off | [Central Okanagan Division: Westside Medical Associates](https://divisionsbc.ca/central-okanagan/family-physicians/family-practice-clinics/west-side-medical-associates) |
| `professionalSpecialists` | 12027 | `phone` | `250-2996-2700` | `+12509962700` | a doubled `2` | [Pathways: Dr Frederick Steyn](https://pathwaysmedicalcare.ca/clinic/fort-st-james-health-centre-steyn-frederick/) |
| `professionalSpecialists` | 9573 | `phone` | `+1 (604) 885-64` | `+16048856400` | last two digits cut off | [Upstream Family Medicine](https://sc.fetchbc.ca/service.html?i=95) (listed at 108-4330, the record says 4336) |
| `professionalSpecialists` | 1822 | `phone` | `2500-370-8000` | `+12503708000` | a doubled `0` | [Island Health: Royal Jubilee Hospital](https://www.islandhealth.ca/our-locations/hospitals-health-centre-locations/royal-jubilee-hospital-rjh) |
| `billingreferral` | 05788 | `phone` | `250-3700-8000` | `+12503708000` | a doubled `0` | the same switchboard; 1900 Fort St is on the hospital's grounds |
| `professionalSpecialists` | 9038 | `phone` | `604-682344` | `+16046822344` | a dropped `2` | [Providence Health Care: St Paul's Hospital](https://providencehealthcare.org/node/46) |
| `professionalSpecialists` | 13479 | `phone` | `250 862 400` | `+12508624000` | last digit cut off | [Interior Health: Kelowna General Hospital](https://www.interiorhealth.ca/locations/kelowna-general-hospital) |
| `professionalSpecialists` | 11240 | `phone` | `875-4111 (63711)` | `+16048754111;ext=63711` | area code missing | [VCH: Vancouver General Hospital](https://vch.ca/en/location/vancouver-general-hospital/services) |
| `professionalSpecialists` | 8117 | `phone` | `604875411168227` | `+16048754111;ext=68227` | extension run on | the same switchboard; the extension is the stored value's own |

- **Where it lives.** A reviewed data file beside the case file,
  `scripts/fixtures/phone/public-source-corrections.json`, packaged with the phone code.
  Each entry carries the table, key, field, stored value, correction, error and source
  link above, and the date it was checked.
- **How it is used.** The conversion looks an entry up before the rules: only when the row
  with that key still holds exactly that stored value. A value a clinic has edited since,
  or the same key holding another value, is left to the rules. It works the same on every
  route that runs the conversion (a fresh install, an adoption, an OSCAR 19 import of the
  same directory rows, `phone-convert`). Machine interfaces and the CDS import never use it.
- **Recorded.** Each use is an archive row of kind "corrected", naming the source, and a
  line on the review page under "Corrected from a public source", with the original, the
  correction and the link. The application log names the table and field only.
- **Checked by the build.** A test reads the file and fails if an entry's correction is not
  in the stored form, if taking out its stored value (with the operator's area code 604
  and with none) would already give the corrected number (a correction must never
  override the rules and fixes), or if an entry has no source.
- **Not a growing list.** It covers CARLOS's own seed data, checked once. Adding an entry is
  a reviewed change to the file, with its source, like a new typo fix.

**The order, for every value on every route.**

1. Fold (rule 1).
2. On a conversion run only: the public-source list, by table, key and exact stored
   value.
3. The preference mark (rule 2).
4. Placeholder (rule 3): the field is empty.
5. The reader (rules 4 to 13): a number.
6. The typo fixes, used as described above: a number, logged.
7. An area code the operator gave, for a value that is exactly seven digits grouped as a
   local number once rule 4 has taken off its extension or its leftover (decision 4):
   `555-1234`, `555-1234 x22`, `555-1234 loc`. Never after a fix.
8. Taking out what is not the number (below). The stretch it keeps is read by steps 5 and
   7 only, never by a fix.

A form stops after step 6. A person is there, so the value is refused with the reason
instead of being taken apart, and no area code is added for them. Leftovers at the end
are dropped by rule 4, so they are dropped on a form as everywhere else.

**Taking out what is not the number** (decision 3). When the rules and the fixes do not give
one whole number, a second operation decides what the field keeps. It never invents digits and never joins
digits that were written apart.

One condition governs every case below: **a number is kept only when it stands on its
own,** not cut out of a longer run of digits. That means: directly before it there is no
digit, and no digit followed by joining characters (one or more); directly after it there
is no digit, and no joining characters (one or more) followed by a digit. The joining characters are a space,
`-`, `.` and the stray characters of fix A (`=`, `_`, `` ` ``). So nothing is kept from
`T: 604=555-1234`, with or without an area code given: `555-1234` is joined to `604`. A `+`, `011` or `00` written in front of its
digits belongs to the number and is never left off to make one, however many joining
characters stand between them. A group in brackets (round or square) that holds a digit or
a `+` joins like a digit before a number: a number directly after such a group, or after
it and joining characters (one or more), does not stand on its own. After a number a bracketed group is
a note, as in `604-555-1234 (22)` below. A bracketed note with a digit in it before a number
(`(after 5pm) 604-555-0123`) therefore keeps nothing: all of it moves out. So nothing is kept from `9-(250) 555-0123` or `(+44) 604-555-0123`,
and an operator's area code never replaces one that was typed in brackets (owner's rule,
2026-12-10: what cannot be read for certain is blanked, moved out and logged).

In order:

1. **One number and a note.** The value is one stretch the rules accept as a number, plus
   text before or after it, separated by a space, a bracket or punctuation, and reading
   from the front and from the back finds the same number. The field keeps the number and
   the text moves out.
2. **Seven digits and a note,** in a phone field when the operator gave an area code: as
   above, with the number completed (decision 4). Not when a bracketed group holding a
   digit stands after the seven digits, directly or after joining characters
   (`555-0123 (250)`): that may be the area code written after the number, so the operator's
   is not used and the value falls to case 3 or 4.
3. **More than one number, or a number inside other text.** The first stretch, from the
   left, that the rules accept as a full number and that stands on its own is kept.
   Everything else moves out, the other numbers included.
4. **No number at all.** The field is emptied and all of the text moves out. This covers
   `unlisted`, `604`, `911`, `604-555-123`, `6040-870-3277`, `604-555 CELL`, a value
   with two area codes (`250-778-716-8990`), and seven digits with no area code given.

"Moves out" means: to the record's notes field where it has one (see "Whatever is not the
number"), into the archive always, and onto the review page. Examples: `604-555-1234
(mom)` keeps the number and moves `mom`; `Dr Smith 604-555-1234 x22` keeps the number with
its extension and moves `Dr Smith`; `604-555-1234 or 778-555-0000` keeps the first and
moves `or 778-555-0000`; `250-519-7700 x1-2789` keeps `+12505197700` and moves
`x1-2789`; `604-555-1234 (22)` keeps the number and moves `22`;
`021-913-6660` on a record that states no country keeps nothing, because no full number
stands on its own in it (`913-6660` is joined to `021`), and moves all of it (on a South
African record fix K has already read it); `604-555-1234 5` and
`604-555-1234 7785550000` keep nothing, because the number is directly followed by more
digits and which digits belong cannot be known; `+604-555-1234`, refused by rule 11,
keeps nothing, because the `+` is not left off; `250-778-716-8990`, `905-416-555-1234`,
`905-905-555-1234`, `604604-555-1234` and `902-782-555-0123` keep nothing, because the
whole number in each is joined to the area code in front of it, and move all of it.

**Two properties the tests must hold, because the design leans on them:**

- *Round trip.* For every stored value, what the getter returns, set through the setter,
  gives the same stored value. Entities copy numbers to each other through getters and
  setters, so this is not optional. Run in the prototype on 168,024 stored values from all
  245 regions and on 300,000 random values of the stored shape, with no failure. The build
  runs it in Java over the library's example numbers and over generated values. The one
  example the stored form cannot hold (`+989601`) is in the case file as refused.
- *Stable.* Reading a stored value again gives the same stored value.

**Dial digits.** For a number they come from the object, and from the number alone: an
extension is never dialled. After the conversion there is no
other kind of value in a fax field, so a fax value that was not a full number is empty and
is not sent (see "Risks"). For unreadable text that reached a column some other way, each
fax call site works the digits out as it does today, by stripping to digits.

A shared case file, `scripts/fixtures/phone/phone-number-cases.json`, lists inputs and the
expected answer. An input is the value with its context: the field kind, the route, and
where they matter the record's country and the area code given.
The Java test and the browser-script test both run from it, as
`data-uri-carrier-cases.json` does for eForm signatures. The file does not exist yet: the
builder writes it from this document, in the first commit, where it is reviewed. Every
example in this text is a case with the answer this text gives, and so is every value in
"What the library does to legacy values", every standard's written form, and every
adversarial case from the reviews. Once it is reviewed, the case file decides wherever
this text could be read two ways.

### Where stored becomes shown

You asked whether this could simply be handled at the DAO in a number of cases. It can, one
layer below the DAO: in the entity and its mapping. That covers every read and write that
goes through Hibernate, and it is why most of the code base does not change.

For each contact column of each entity:

```java
@Access(AccessType.FIELD)
@Convert(converter = StoredPhoneNumberConverter.class)
@Column(name = "phone", length = 32)
private String phone = "";                      // the stored text

public String getPhone() { ... }                // the readable form: 604-555-1234 ext. 22
public void setPhone(String typed) { ... }      // reads what was typed; keeps the stored
                                                // value when it is what the getter showed
public PhoneNumber phoneNumber() { ... }        // the object, for code that needs more
```

- **The getter keeps its name and its `String` type**, so the Java callers that pass a
  number through, the JSP tags and the EL expressions keep compiling and keep showing
  `604-555-1234`.
- **The setter reads.** A typed value that equals what the getter showed leaves the field
  alone. Otherwise it is read by the rules; a number is stored in the stored form, a
  placeholder as empty, and text that cannot be read is kept as given.
- **The converter** runs when Hibernate writes or binds a query parameter. A value already
  in the stored form passes. A value that reads as a number, with nothing dropped on the
  way, is put in the stored form. Anything else is written exactly as given. On the way
  out of the database it does nothing. Two limits keep it from becoming a second, quiet
  conversion:
  - **It never clears a value and never drops anything from one.** A placeholder, a label
    with no digits after it and a `*` are dealt with where a person or an interface is
    making a change (the setter and the form check), and in the one-time conversion,
    which archives first.
  - **It changes nothing until a conversion is on record for the database.** See "If the
    conversion did not run".
- **The new accessor is not a bean property** (no `get` prefix), so Jackson, Struts
  parameter binding and `BeanUtils.copyProperties` do not see it and no JSON gains a field.
- `Provider`, `SecProvider` and `Program` are mapped by getter today. Their number columns
  move to field access with the getter marked `@Transient`, the way `Demographic` already
  does it. `provider` is mapped by three classes (`Provider`, `ProviderData`,
  `SecProvider`) and `property` by two; each of them gets the same mapping, and the
  mapping test under "Guards" finds them by table, not by class name.

What the run showed (Hibernate 7.4.14; the same on H2 and on MariaDB 10.11.14):

| Case | Result |
|---|---|
| `setPhone("(604) 555-1234 x22")`, save | column holds `+16045551234;ext=22` |
| load | `getPhone()` gives `604-555-1234 ext. 22`; the object gives the stored form |
| load and commit with nothing changed | no UPDATE |
| a form posts back the value it was shown | no UPDATE |
| unreadable text in the column, row saved for another reason | text unchanged |
| a readable value written past the entity (`(604) 555-9999`), row loaded and committed | no UPDATE |
| the same row, saved for another reason | column becomes `+16045559999` |
| query `phone = :p` with `604 555 1234 ext 22`, and with a literal | matches; the parameter and the literal are normalised |
| bulk update `set phone = :p` with `604.555.0000` | column holds `+16045550000` |
| a detached copy merged with a typed value | column holds the stored form |
| query `phone like :p` with `%604-555%` | **does not match** stored numbers |
| query `phone like :p` with `%604555%` | matches |
| query `select d.phone` (a projection) | returns the stored text |
| a native SQL query | sees the stored text; its parameters are not normalised |
| the same mapping on one column of a class mapped by getter | every row above gives the same result |
| column is NULL, the form posts an empty value, another field changes | column stays NULL |
| the entity serialised by Jackson | `phone` in the readable form; no field for the object accessor |
| JSON with a typed number read into the entity by Jackson | field holds the stored form |
| `BeanUtils.copyProperties` from one entity to another | the target holds the same stored value, for a number and for unreadable text; the object accessor is not among the properties |

The converter in that run read every value and had neither of the two limits above. They
are narrower than what was run and are for the builder's tests.

So the entity covers reading for display, writing, equality queries and copying. It does
not cover four things, each of which is listed and handled in "Using a number":

1. **`LIKE` searches** (about 14 filters in 8 DAOs). The DAO reduces the search term to
   digits.
2. **Projections and native SQL in Java** (about 14 projections in 8 classes; 16
   form-record classes that read `demographic` by JDBC). Each wraps the value in the
   object.
3. **SQL outside Java**: 29 eForm variable definitions, 6 label templates, and whatever
   SQL a clinic wrote itself.
4. **Telling the user a value was refused.** The mapping cannot talk to the user, so forms
   check before they save (see "Saving").

**Stores without a column per number** get the same treatment where their values pass:

- `demographicExt` and `property` are key/value. A converter on the `value` column could
  not know which key it is writing, so there is none. The entity does the work where key
  and value meet: one private method, used by every constructor and setter, reads the
  value when the key is on the field list, and the getter returns the readable form for
  those keys and only those. A query that selects or compares `value` for a listed key
  gets the stored text (`ProviderDaoImpl` takes `MAX(TRIM(value))` of a provider's fax
  rows). Those queries are on the raw-reader list by hand, because a scan by column name
  cannot see them.
- `provider.comments` is XML read by position. The one helper that reads and writes its
  tags (`SxmlMisc`) does it for the four number tags.
- `clinic_delim_phone` and `clinic_delim_fax` are `|`-separated lists. Each entry is
  treated as a number; the entries and separators never change.

**If the conversion did not run** on some route, every stored number is unreadable text to
the object. CARLOS then behaves as it does today: numbers show as stored, fax digits are
stripped as today, HL7 and FHIR send the text. The mapping rewrites none of them. The
application reads, when it starts, whether a conversion is on record (a run record, and a
check that finds nothing to convert; see part 4 of "Where it runs"), and until one is the
converter passes every value through. So no legacy value is changed without its original
being archived first. A number a user types is still saved in the stored form. The review
page shows everything else and says at the top that no conversion is on record, or how
many values are waiting for `carlos-ctl phone-convert`. That failure is loud, not silent.

**What each use does with unreadable text.** This decides how CARLOS behaves on a database
that was never converted, and for any one unreadable value in a converted one:

| Use | Unreadable text |
|---|---|
| Screens, REST, SOAP, HL7 and FHIR output | the text as stored |
| CDS export | as today: the text with its whitespace collapsed, carried in the native record when it does not fit |
| Fax dial digits | stripped to digits, as today |
| Comparing (sender account, fax log, identical fax rows) | by its digits, with a leading `1` in front of ten digits ignored. An empty value equals nothing |
| BC billing | today's rule: the first three digits are the area code |
| Search, and the equality lookup | by its digits |
| The preferred number | with no preference row, a patient's number whose text starts or ends with `*` is the preferred one, which is today's rule. After a conversion no such text exists |
| A number joined with its extension field | the text, then the extension field, as today |

### Saving

One rule comes first and applies to every route:

> **A value the user did not change is not written and is never refused.** A posted value
> is unchanged when it equals what was shown, after both are folded as rule 1 folds them (a
> browser may trim a value or change its spaces and line breaks); or when both read as the
> same number with the same extension; or when nothing is stored and the posted value reads
> as empty. On an HTML form, a field the request does not carry at all is also left as
> stored.

This is what stops unreadable legacy text blocking an unrelated edit. Four consequences are
stated because they are easy to get wrong:

- **Emptying a field is a change.** If a field holds any text, a placeholder included, and
  the user empties it, it is cleared, unless its page requires the field (see "Fields a
  page requires today").
- **Nothing stored and nothing typed creates nothing.** An empty posted value for a key
  that has no row (`demo_cell`, `hPhoneExt`, `wPhoneExt`) creates no row. Today the Master
  Record saves an empty row for each on every save.
- **History rows stay complete.** Where a save writes history rows, a field that was not
  written is recorded with its stored value.
- **REST and HL7 keep their meaning of "absent".** They send whole records. A number that
  is missing, null or empty in a REST update, or empty in an HL7 patient or staff update,
  clears the stored number, as it does today.

NULL and the empty string both mean "no value" and count as equal. This work does not change
which of the two a writer stores, and the conversion never rewrites one as the other.

"What was shown" means: for a field the form shows from another place, that value (the older
`APPT_CARD_*` key when the newer key is empty, and the add-patient form's prefill from the
clinic's `phoneprefix`, which on a new patient is saved as empty); for a `property` key held
in several rows, the lowest-numbered row, which the forms are made to show; for a number and
extension that one column holds together, the joined value; for an XML tag in
`provider.comments`, the text between the tags; for a `|`-separated list, each entry.

For a value that has changed:

| Route | Behaviour |
|---|---|
| Interactive forms | It must read as a number or as empty, after the fixes a form may use (see "Fixing clear typos"). The server does this by itself, whether or not the browser script ran. A placeholder is saved as empty. A label with no digits after it, whole or cut off, is dropped. A `*` at the start or end of a patient's number ticks that number's "Preferred" box and is not saved in the number. Where a field has its own extension box, an extension typed inside the number goes to the box when the box is empty or holds the same digits, and is refused when it holds other digits. Anything else is refused: nothing in the request is saved, and the user gets a message naming the field and the reason, with the typed values still in the form. A note typed beside a number is refused with a pointer to the record's notes box, where it has one; the person moves it, because they are there to see where it goes. Fixes #7148 and lets a fax be cleared. |
| Machine interfaces (REST, HL7 patient and staff updates, the `DemographicExtService` AJAX endpoint that clinic eForms post to) | Never refuse because of format. A value that reads as a number is stored in the stored form; a placeholder is stored as empty; a clear typo is fixed, archived and listed (see "Fixing clear typos"); anything else goes through "Taking out what is not the number": the field keeps the number or is emptied, and the rest moves to the record's notes field after any notes value the same request sets, is archived with the value as sent, and appears on the review page at once (see "Whatever is not the number"). One `*` at the start or end of a patient's number is taken off and sets the preference; "Preferred number" says what happens with more than one. An extension sent inside a patient's number stays with the number; the extension field is set only by its own value. Existing length limits stay. |
| CDS import | The same as a machine interface, with an import notice for each value it took something out of. See "CDS import and export". |
| A write that goes past the entities (SQL by hand, a restore of single tables) | Stored as given. It appears on the review page if it is not in the stored form. If it reads as a number with nothing dropped, it is put in the stored form the next time its row is saved, while a conversion is on record (see "If the conversion did not run"). That lasts until the application next starts: the check at start then finds the value, and the mapping waits until it is corrected on its form or `carlos-ctl phone-convert` has run (part 4 of "Where it runs"). Anything else stays until someone corrects it. No archive row is written for it, because it is not legacy data (see "Calls made"). |

All contact values in a request are checked before the first write, so a refusal never
leaves half a save. (`UserPreference2Action`, `providerupdatepreference.jsp`,
`providerupdate.jsp` and the add-patient action write in several steps today.)

**The typed values survive a refusal.** Most writers do not draw their form again today.
Some answer with a result page or JSON: `providerupdate.jsp`, `provideraddarecord.jsp`,
`providerupdatepreference.jsp`, `RxManagePharmacy2Action`, patient add and edit (an
error page with a back link), and the Rx fax page (`providerFaxErr.jsp`). One, the BC
third-party address page, already draws its form again with the posted values, and is
the model. Others draw the form again from the stored row (the Rx phone
page, the BC referral doctor page), show only a status line (the appointment-card page),
or have no error path at all (the clinic page). One rule covers all of them: **a refusal
never shows the form filled from the stored row.** Either the form is drawn again with
the posted values and the message beside the field, or the answer is a page or JSON
carrying the message, from which the browser's Back returns to the form as it was typed.
A writer with no error path gets one. A browser check on each page posts a bad value
with the script blocked and proves the typed values are still there.

Where an extension written inside a patient's home or work number goes depends on who
is there to see it:

| Route | The extension |
|---|---|
| A form | to the Ext box, when the box is empty or holds the same digits; refused when it holds other digits |
| The CDS import | to the patient's extension field, where the chart's own `extension` element goes. If that element holds a different extension, the one in the number stays with the number, the element's goes to the field, and the patient is listed |
| REST, HL7, the eForm endpoint | stays with the number as sent (`;ext=22`), so reading a record and writing it back changes nothing |
| The conversion | stays with the number, as legacy data had it (see "Calls made") |

Writers of a contact field, from the earlier review cycles. With the entity doing the
normalising, none of these needs formatting code of its own; the interactive ones need the
check that produces the message.

| Area | Writers |
|---|---|
| Patient | `DemographicAddRecord2Action`; `DemographicUpdate2Action`; `DemographicExtService2Action` (any ext key); REST `DemographicService` create and update through `DemographicConverter` and `DemographicManagerImpl`; `integration/hl7/handlers/PhsStarHandler` (ADT create and update); `ClientManagerImpl` and `DemographicExtDaoImpl` (generic ext writers); whole-record re-saves that carry the phone along (`DemographicProviderReassignmentService`, `BillingObecOutputApplyService`, `DemographicPatientStatusRosterStatusHandler`, `CreateAnonymousClientAction`); the three CDS import writers |
| Provider | `provideraddarecord.jsp`, `providerupdate.jsp` (the row and the whole `comments` XML, through `SxmlMisc`) |
| Provider properties | `providerupdatepreference.jsp` with `ProviderPropertyAction`; `ProviderProperty2Action`; `ProEditPhoneNum2Action`; `ProEditFaxNum2Action` with `ProviderFaxUpdater`; `UserPreference2Action` (any `pref.*` key); REST `ProviderService.saveProviderSettings` with `ProviderManager2.updateProviderSettings`; REST `PersonaService.updatePreference` (any key) |
| Contacts and specialists | `Contact2Action` (personal and professional contacts, including a new specialist; it binds request parameters straight onto the entity); `SpecialistContactEditPersister` and `DemographicContactCreator`; `ProfessionalSpecialist.applyProfessionalContact`; `EctConAddSpecialist2Action` with `ProfessionalSpecialistsManager`; `PhsStarHandler` staff master (MFN^M02); saving a consultation request, which merges its specialist |
| Pharmacy | `RxManagePharmacy2Action` through `RxPharmacyData` and `PharmacyInfoDaoImpl`; REST `PharmacyService` |
| Clinic, site, facility, program, institution | `ClinicManage2Action`, `SitesManage2Action` and `ProgramManager2Action` (both bind onto the entity), the two `FacilityManager2Action` classes, `EctConAddInstitution2Action` |
| Referral doctor, third-party address | `AddReferralDoc2Action`; `BillingThirdPartyService` from `OnThirdPartyAddressEdit2Action` and the BC `onAddEdit3rdAddr.jsp` |
| Fax settings | `ConfigureFax2Action` (a protocol value: ten digits) |

No SOAP operation writes a contact field on the release branch, and no SQL or JPQL statement
writes one (both confirmed twice in earlier cycles). The conversion will be the one class
that does.

### Typing a number on a form

Asked for in the final review (owner, 2026-12-10): a number typed from now on must be
accepted without trouble, and the browser should show it in the normal form wherever it
can. The server still decides. The browser's part is to show the person, as they leave
the field, what the server will store or why it will not.

**What stops a valid number today,** from a sweep of every form on the release branch.
All of it goes.

| Where | Today |
|---|---|
| `providerPhone.jsp`, `providerFax.jsp` (`validate()`) | only `604-555-1234` is accepted: no brackets, spaces, dots, leading `1`, `+` or extension |
| `ProEditPhoneNum2Action`, `ProEditFaxNum2Action` | `ext. 22` is refused (only `x` is allowed), and a blank fax is refused (#7148) |
| `ManagePharmacy2.jsp` (`isFaxNumberCorrect`) | counts the characters left after taking out `-` only, so brackets, spaces, dots, `+` and extensions are refused. A blank fax is refused when a pharmacy is added and when it is edited, by this page only: the server and the REST pharmacy service accept one (see "Fields a page requires today"). Both saves are AJAX and answer a failure with a generic alert |
| `formatPhoneNum` (two copies) | rewrites any ten digits wherever they came from: `555-1234 x123` becomes `555-123-4123`. On the add form it runs again on submit |
| `ConsultationFormRequest.jsp` (`checkPhone`) | counts every digit, so a long extension is refused and a short one is dialled as part of the fax number |
| `FaxManagerImpl.validateFaxNumber` | on the eForm and document path only (`Fax2Action`), a fax typed with dots or an extension throws |
| `CoverPage.jsp` (jQuery Validate) | in the browser, any seven characters pass |
| `FaxDestination.forQueue` | the server's rule for a consultation's cover page and for a resend, and a second rule on the eForm path. With SRFax it strips to digits and refuses anything but 10 to 15 of them, so an extension's digits are dialled |
| `provideraddarecordhtm.jsp`, the program page | `maxlength` 20 on the provider's phone and work phone (the edit page allows 50 for the work phone), and 25 on the program's phone and fax, whose columns hold 255 |
| The add-patient form's prefill | `905-` left in the box is saved as the phone, and a whole number typed after it keeps the prefix in front |
| Narrow columns under the packaged `sql_mode` | a value longer than its column is cut with no message: `billing_on_3rdPartyAddress` holds 15 behind an input that allows 50. A patient's home and work phone are the exception: the server refuses more than 20 characters with an error page (`Demographic.validateFieldLengths`), and `604-555-1234 ext. 123` is 21 |
| `addappointment.jsp`, `editappointment.jsp` (`rePhone`) | a search term counts as a phone only in a few ten-digit styles (`604-555-1234`, or with spaces or dots) |
| `admin/manageFaxes.jsp` (the resend prompt) | its own pattern for a fax number typed at send time |

No input has a `pattern`, a key filter or a mask today, and none is added.

**One shared script,** `share/javascript/carlosPhoneInput.js`. Plain JavaScript, no phone
library and no inline code, so it also loads on pages that set their own script policy.
An input opts in with one attribute that gives its kind, and names its companions where
it has them:

```html
<input type="text" name="phone" data-carlos-phone="patient"
       data-carlos-phone-ext="hPhoneExt" data-carlos-phone-preferred="homePreferred">
```

Kinds: `phone`, `fax`, `patient` (takes a `*`), `ext`, and `phone-list` and `fax-list` for
the clinic's `|`-separated boxes, where each entry is treated by itself.

**How it gets onto a page.** A page includes one shared fragment
(`/WEB-INF/jspf/carlos-phone-input.jspf`). The fragment writes the script tag and one
hidden element that carries the messages from the message bundle as `data-` attributes,
because a static script cannot read the bundle. It has no inline script, so it works
under a page's own script policy. The script installs itself once per window, however
often it is included, and listens on the document, so it covers boxes put on the page
after it loads: the pharmacy form filled by AJAX, the eForm toolbar's fax box, and the
BC referral doctor page, which is the only page with a number box that the
Administration shell loads into itself (the shell includes the fragment for it). The
other Administration pages with number boxes are frames and include it themselves. On
an eForm page the two renderers add the script with `EForm.addHeadJavascript`, as they
add the fax scripts today. That method adds a script tag and nothing else, so the
messages come with the toolbar's own fragment, which is a JSP, is fetched at run time
and is put on the page as HTML.

**It only acts on what a person did.** It leaves read-only and disabled boxes alone, and
it ignores events made by script (`isTrusted` false): the shared fax recipient
autocomplete (on the cover page and the eForm toolbar) and the eForm library's
`faxControl.js` fire a `change` from script after they fill a box. Code that writes a
number into a marked box (those two, the consultation form's own autocomplete, which
sets the value with no event, and the CPSO search on the specialist page) calls the
script's own function, so the box shows the same form as a typed one. A value the server writes into a box as the page is drawn
(the add-patient form opened from a lab's patient search, which takes the phone from the
request) is passed through the reader on the server, so it arrives in the readable form
with no script.

**It acts when the user leaves a field they changed,** and once more before the page
saves. A value the user did not change is never rewritten and never flagged, which is
the first rule of "Saving" seen from the browser.

Few of these pages save through a plain submit button, so "before the page saves" is
three things:

- **A `submit` listener on the document, in the capture phase.** It stops the event when
  a field is flagged, so it runs before any handler on the form itself: the page's
  `onsubmit`, its `confirm()` or `prompt()`, its spinner. Most pages save this way,
  the program page and the cover page among them. The BC referral doctor page does too:
  the Administration shell turns its submit into an AJAX post, after this listener.
- **`HTMLFormElement.prototype.submit`, wrapped once per window.** A form submitted from
  script fires no event; the professional contact page, the consultation form and the
  eForm toolbar save that way. The wrap calls the function it found there, as the
  others do.
- **A call to the script's check from each handler that reads a box without submitting
  it:** the pharmacy page's `$.post`; the "add recipient" buttons on the cover page and
  the consultation form; the fax resend prompt; and the eForm toolbar's `remoteFax()`,
  which copies the typed number into a hidden field of the eForm and then saves the
  eForm, so the check has to come before the copy.

**Other code on these pages hooks the same two places,** and the script has to live with
it:

- The patched CSRFGuard client wraps the form's submit method (once per window, calling
  the function it found). So does the eForm toolbar, up to three times, and its first
  wrap marks the eForm as "submitting", which disables Save until the page reloads. A
  refusal by the phone script must never leave that mark set. So on an eForm page the
  toolbar calls the script's check at the start of `remoteSave()` and `remoteFax()`,
  before anything is marked, and does not rely on the order of the wraps.
- `carlosCsrfForm.js` (on the Administration shell and the BC referral doctor page) has
  its own capture-phase listener on the document, which can stop a submit and send it
  again. Three other scripts listen the same way (`eform-runtime-compat.js`,
  `rx-allergy-dialog.js`, `appointmentPatientLink.js`). Capture listeners run in the
  order they were added, so the phone script cannot promise to run first. What it must
  promise, and what the browser check proves on each page, is that a flagged value never
  reaches the server and that a good save still carries its CSRF token.

A submit that is not a save skips the check: a button with `formnovalidate` or the
script's skip attribute (Cancel, Search, a tab switch). The script reads a form's
attributes with `getAttribute` and calls its methods through the prototype, because a
control named `method`, `action` or `submit` hides the form's own. A save the script
misses is not a hole: the server refuses the same value with the same message.

| Typed | Shown on leaving the field |
|---|---|
| `6045551234`, `(604) 555-1234`, `604.555.1234`, `1-604-555-1234`, `+1 604 555 1234` | `604-555-1234` |
| `604-555-1234 x22`, `ext 22` or `#22`, where the field has an Ext box | `604-555-1234`, and `22` in the Ext box. If the box already holds other digits: a message, and nothing is moved |
| The same, where there is no Ext box, in a phone or a fax box | `604-555-1234 ext. 22` |
| `604-555-1234*` on a patient's number | `604-555-1234`, with "Preferred" ticked for it and cleared on the other two |
| `n/a`, `none`, `000-000-0000`, `905-`, `(604)` | empty |
| `604-555-1234 ext`, `604-555-1234 loc`, `604-555-1234 ,` | `604-555-1234` |
| A clear slip: `604=555-1234`, `604-555-1234 ex 22`, `T: 604-555-1234`, `604-555-1234-22`, `6045551234-22`, `1-800-FLOWERS` | the fixed number, and under the field until it is edited again: "Changed from 604=555-1234" |
| `310-1234` | `310-1234` |
| A number from another country, typed with `+`, `011` or `00` | left as typed when it has 7 to 15 digits after the prefix and only number punctuation. The server shows it in its country's form after the save. The library that knows each country's plan stays on the server |
| `x22` or `ext 22` in an Ext box | `22` |

| Typed | Message under the field |
|---|---|
| `555-1234` | the area code is needed |
| `604`, `604-555-123`, `6040-555-1234`, `9-604-555-1234`, and an unbracketed value with two area codes (`250-778-716-8990`, `905-416-555-1234`) | a number here has ten digits, and how many this one has |
| `604-555-1234 (mom)`, `604-555-1234 (22)`, `604-555 CELL`, `(250) 604-555-0123` | only the number goes here; the rest goes in the notes box, named. On a record with no notes box: the number alone |
| `604-555-1234 or 778-555-0000`, `604-555-1234 7785550000` | one number per box |
| `after 5pm`, or a whole number, in an Ext box | digits only, up to ten |

A `*` at the start or end of a patient's number never brings a message in the browser:
it moves the tick, as ticking another box does, and so does a second one. On the server
a posted `*` does the same: it wins over a tick on another number. Two `*` in one post,
which only a post made without the script can carry, do not say which number is meant,
and the post is refused. That is the one case where a post without the script is
refused and the same typing with it is not. A `*` anywhere else is flagged like any
other character that is not part of a number.

A flagged field keeps what was typed. The message is tied to the field for screen readers
(`aria-invalid`, `aria-describedby`, announced as an alert), comes from the message
bundle, and goes when the field is edited. A form with a flagged field is not submitted,
and the first flagged field gets the focus. A form that saves by AJAX (the pharmacy page)
calls the script's check before it posts, and shows the server's own message when the
server refuses.

**The add-patient prefill.** The home phone box still starts with the clinic's
`phoneprefix`. Left as it is, it is saved as empty, as "Saving" says: it is what was shown.
Seven digits typed after it make a whole number, as today. A whole number typed after it
(`905-416-555-1234`), or one starting with `+` or `011`, is two area codes or a prefix in
front of a number, and is not fixed (owner, 2026-12-10): it is flagged as the user leaves
the field, with the reason the message table gives (for `905-416-555-1234`, a number here
has ten digits and this one has 13), and the person takes the prefix out. The server
refuses it the same way when the script did not run.

**The server does the same by itself.** The form check behind every writer reads a
changed value with the same rules and the same fixes. A form posted without the script
(the script failed to load, a cached page, a check that posts directly) is accepted or
refused exactly as with it, with the one exception of two `*` in one post (above). The script only ever writes the readable form of a number it
has read, and the readable form reads back as the same stored value, so a rewrite in the
browser cannot store a different number than the server would have read from what was
typed. The two are held together by tests:

- The shared case file is run in Java and against the script.
- A second file of generated entries, built by a tool with a fixed seed and checked in,
  holds each entry with its expected answer. The Java test and the script's test both
  run from it, and the build fails when the tool's output no longer equals the file. Two
  properties are stated over it: the script never shows a number the server reads
  differently, and never flags a value the server accepts on a form.
- A browser check on each page below types each style, leaves the field, saves and
  reloads, and repeats the save with the script blocked. It also proves that a flagged
  value stops the save before any request is sent, whichever way the page saves, and
  that a good save still carries its CSRF token.

**Every box that takes a number.** The marker goes on each of these. The field list (see
"Guards") names the form controls for each contact field, and the build fails for a
control without the marker.

| Page | Boxes |
|---|---|
| Patient add and edit | home, work and cell (`patient`), and the two Ext boxes |
| Provider add and edit | phone, work phone, pager, cell, second phone, fax |
| Provider Rx phone and Rx fax, preferences, appointment-card settings, `UserPreferences.jsp` | each phone and fax. `UserPreferences.jsp` has one, the fax box (`pref.fax`). Its marker goes on the tag in the JSP: `UserPreference2Action.getTextData` writes only the name and value, and is shared with boxes that are not numbers |
| Contact and professional contact | residence, cell, work with its Ext box, fax |
| Specialist | phone, fax, private, cell, pager |
| Institution | phone, fax |
| Pharmacy | phone 1, phone 2, fax |
| Clinic | phone, fax, and the two `\|`-separated lists |
| Site, program | phone, fax |
| Facility | contact phone |
| Referral doctor (BC), third-party address (ON and BC) | phone, fax |
| A fax number typed when sending | `fax`. The value is not stored as a contact field. See "A fax number typed when sending" below |

**A fax number typed when sending.** Five places take one, and they differ:

| Place | The box | How its value travels |
|---|---|---|
| The cover page (`CoverPage.jsp`) | `recipientFaxNumber` and `additionalRecipient_fax` | named fields of the cover page's form, sent by a real submit; the "add recipient" button also reads the second one |
| The consultation form | `copytoSpecialistFax`, the one typed box | read by its button's handler (`AddOtherFaxProvider`) |
| The eForm toolbar | `remoteFaxNumber` (a `tel` input) | `remoteFax()` copies it into a hidden field and saves the eForm; it is checked by the server only later, when the cover page is sent |
| An eForm template that uses the eForm library | `otherFaxInput`, when the template's author wrote one; the library makes a hidden one otherwise | read by the library's `AddOtherFax` and `AddOtherFaxProvider` (`faxControl.js`) |
| The fax administration page | the browser's own prompt, on a resend | posted by AJAX |

The first three boxes carry the marker. A template's own `otherFaxInput` cannot, because
CARLOS does not write the template, so the library's two functions pass the value they
read through the script's function; a test of `faxControl.js` holds that, since a scan of
JSPs cannot see it. The resend prompt's answer goes through the same function before it
is posted.

On the server one rule replaces today's three. Today `FaxManagerImpl.validateFaxNumber`
checks the eForm and document path, `FaxDestination.forQueue` alone checks a
consultation's cover page and a resend, and the answer depends on the path and the fax
provider. After this, `Fax2Action.validateFaxInputs`, `EctConsultationFormFax2Action` and
`FaxManagerImpl.resendFax` each read the typed value like any typed number and refuse
what is not one whole number, so the browser and the server agree.
`FaxDestination.forQueue` stays as the provider's own check, and is handed the dial
digits from the object. Where the number has an extension, the page says the fax goes to
the number and the extension is not dialled.

Not marked: the fax account number (`configureFax.jsp`, a protocol value with its own
ten-digit rule), the WCB area-code and number boxes (a record in a fixed format), search
boxes, boxes on clinical forms that hold a record's copy of a number, and read-only boxes
that only show a number (`viewContact.jsp`, the consultation form's specialist phone and
fax).

**Limits on the boxes.** No marked box has a `maxlength` under 40 (10 for an Ext box), a
`pattern`, or a type other than `text` or `tel`. The two `maxlength` values in the first
table are raised. A patient's home and work boxes get their limit as the page runs, from
the column's width (`demographic-field-length-limits.jspf`, fed by
`Demographic.PHONE_MAX_LENGTH`); the box's limit becomes 40 by itself, apart from the
column's 32, because a readable form can be longer than its stored form. A scan of the
JSPs cannot see a limit set that way, so the browser check reads it. The server's own
length check for a patient (`Demographic.validateFieldLengths`, 20 today, also used by
REST) is made on the stored form against the widened column, not on what was typed. Taking a page's
formatter out takes its calls out too: the patient edit page calls `formatPhoneNum` from
its body's `onLoad`, ahead of `checkRosterStatus2()`, which would never run if the call
were left behind. A clinical form's box that CARLOS fills from a contact field follows its widened
column: four shipped forms limit such boxes to between 15 and 30 characters today, and
`604-555-1234 ext. 22` is 20. Hints that state a required format (`(XXX-XXX-XXXX)`,
`xxx-xxx-xxxx`) are reworded as an example.

**Fields a page requires today stay as they are.** The pharmacy page will not save a
pharmacy without a fax number, added or edited, and the professional contact page will
not save a contact without a work phone. Both rules live in the page's own script and
nowhere else: the server accepts a blank value today, and so does the REST pharmacy
service. They are rules about what a record needs, not about how a number is written,
and this design leaves them exactly where they are. It does not add them to the server,
which would start refusing REST and script-less saves that are accepted today. What
follows:

- The pharmacy page's check becomes "not empty" and asks for a fax number. It no longer
  lists formats; the shared script handles format.
- The rule that an unchanged value is never refused is about format. A box the page
  requires, left empty, is still stopped by the page, as today.
- A pharmacy whose fax the conversion emptied, because it held no number, is asked for
  one the next time it is edited on that page, as a pharmacy with a blank fax is today.

You settled on 2026-12-10 that a pharmacy's fax stays as it is today.

### Using a number

Each hand-written rule in "What exists today" is replaced by a method on the object. One
stays: the fax call sites' strip-to-digits for unreadable text. The PR lists every input
whose result changes. About 70 Java sites and 9 JSP sites manipulate a number's text today;
these are the ones that change.

- **Fax sending.** The queue value, the dial form and the ten-digit caller ID come from the
  object and equal today's for every number that sends today, including `+<country>` sent
  as `011…`. The object gives ten digits for a North American number and CARLOS's SRFax
  client adds the leading `1`, as it does today, so the SRFax service receives eleven. The existing fax tests must pass unchanged.
- **A fax number with an extension** (owner, 2026-12-10). It is stored and shown like any
  other number. What is dialled is the number alone. Today the extension's digits are
  appended to the dial string (`604-555-1234 ext. 22` is dialled as `604555123422`), so
  this is the one case where the digits dialled change, and it is the correction of a
  wrong number. SRFax's documented destination is an eleven-digit number with no place
  for an extension, so with SRFax the fax arrives at the number's own line. The provider
  boundary (`FaxProviderClient`) is handed the object, so a provider that can dial an
  extension after a pause could be given it later; none is added here. Where a fax is
  about to be sent to a number with an extension, the page says the extension is not
  dialled. Two of the 16,162 fax values in the BC directory carry an extension.
- **Comparing fax numbers** (the sender account, the fax log, identical fax rows) ignores
  an extension: two values with the same number are the same fax line.
- **Sender account.** All eight places compare numbers, not text. The two JavaScript
  comparisons are replaced by a selection computed on the server. Values that match no
  account today because of their style (`1-604-…`, dotted) will start preselecting one; the
  PR says so.
- **Specialist fax and the fax log** are compared as numbers. This also makes the match work
  for numbers stored without a leading `1`.
- **Identical fax rows.** `ProviderDaoImpl` offers a provider only when all of that
  provider's `faxnumber` rows hold identical text. After conversion, rows that held one
  number in different styles are identical, so some providers are offered who were not.
- **BC billing (WCB, Teleplan).** Area code and local number come from the object's parts.
  For a North American number without an extension the output is identical to today's.
  With an inline extension today's output depends on where the database cuts it and is
  wrong in one of the two WCB forms; it becomes the seven-digit local number. A number
  outside North America has no area code in these formats; the builder confirms what they
  require. `Misc.cleanNumber` also formats WCB dates, so it stays; only its phone callers
  move.
- **Joining an extension.** Where a record has a separate extension field (a patient's home
  and work numbers, a contact's work number), the entity's object combines the two. The
  five hand-written joins go. The result reads `ext. 22` everywhere, including
  `ProfessionalSpecialist.healthCareTeamConsultant`, which the consultation form and the
  CDS export's consultation letter share.
  When a number carries its own extension and the extension field is filled as well
  (legacy data: `604-555-1234 x22` with `hPhoneExt` = `201`), nothing is merged and
  nothing is dropped. Each stays where it is, the joined value uses the number's own
  extension, the extension box still shows the field, and the patient is listed under
  "Worth a look" when the two differ.
- **Search.** The typed term is reduced to digits and matched against the digits of the
  stored value, so `6045551234`, `604-555-1234` and `(604) 555-1234` all find the patient.
  Unreadable text is matched on its digits too, so a legacy value is still found. A term
  with no digits in it is never turned into a pattern that matches every row; it matches
  nothing by number. Entry
  points: patient search in `DemographicDaoImpl` (seven queries, one for REST),
  `SearchDemographicAutoComplete2Action`, `ProfessionalSpecialistDaoImpl`, the prefix
  searches in `ContactDaoImpl`, `ProfessionalContactDaoImpl` and
  `Billing3rdPartyAddressDaoImpl`, and the in-page filters in `SelectPharmacy2.jsp` and
  `ConsultationFormRequest.jsp`. The appointment screen's rule for "this search term is a
  phone number" is replaced too. `DemographicDaoImpl.getDemographicByNamePhoneEmail`, the
  one query that compares a patient's phone for equality, compares the same way. So
  finding a record by number never depends on the mapping being active.
- **A fax number typed when sending** (the places listed under "Typing a number on a
  form") is read like any typed number, in the browser and on the server, in place of
  `FaxManagerImpl.validateFaxNumber`, `checkPhone`, the resend prompt's pattern and the
  cover page's length rule. One whole number, in any usual style, is sent with the
  digits it is sent with today. Anything else is refused with the reason. Today the
  answer depends on the path: the cover page's browser rule passes any seven characters,
  the eForm path refuses dots, and with SRFax the server refuses fewer than ten digits
  and dials an extension's digits as part of the number. A number
  taken from a stored record, not typed, is sent as described under "Fax sending" and
  "A fax number with an extension" above.
- **Projections and JDBC readers in Java.** Each wraps the column value in the object
  before it is shown: `BillingmasterDAO`, `OscarAppointmentDaoImpl` with `ScheduleService`,
  `CdsExportPrintedFormReadDao`, `DemographicReportColumns` (the demographic report tool),
  and the form-record classes that prefill a form from `demographic` (`FrmBCINRRecord`,
  `FrmConsultantRecord`, `FrmBCHPRecord`, `FrmBCClientChartChecklistRecord`,
  `FrmInvoiceRecord`, `FrmGrowthChartRecord`, `FrmAdfV2Record` and the rest of the sixteen).
- **eForm variables.** All of them are evaluated through one pair of private methods
  (`EFormUtil.readApValues` and `readApJson`). The 29 definitions in `apconfig.xml` that
  return a number are marked there, and that code path returns the readable form for a
  marked variable. So `phone`, `cell`, `clinic_fax` and the rest print `604-555-1234` as
  today, in every template, with no template changed. `preferredPhone` reads the stored
  preference. The SQL that cuts `<xml_p_fax>` out of `provider.comments` keeps working
  because the tag still holds one value.
  Three definitions need more than a mark. `label` selects every column of the patient
  and prints `phone` and `phone2` inside a longer text, so the mark is per column, not
  per variable. `multisite_phone_list` and `multisite_fax_list` join every site's number
  with `;` after removing `;` from each, which would turn `+16045551234;ext=22` into
  `+16045551234ext=22`; each number is formatted before the list is joined.
- **Label templates.** The six shipped templates that select a number in their own SQL
  print the readable form. Whether by an expression or a parameter is the builder's choice.
- **SQL a clinic wrote itself.** A clinic can replace `apconfig.xml` (property
  `eform_databaseap_config`), substitute its own label templates, and bring its own report
  templates and saved queries from OSCAR 19. Those read the column and will show the
  stored form; one that filters on `phone LIKE '604%'` will return nothing. This cannot be
  fixed from here, so it is made visible: the conversion scans the clinic's report
  templates, saved queries, and eForm HTML for SQL or script that names a contact column,
  and the review page lists each one found. `docs/phone-numbers.md` gives the pattern to
  use instead.
- **Query by Example and Report by Template** show the stored form when a query selects a
  number column. For a report that is the unambiguous, sortable form; it is in "What users
  will notice".
- **`provider.comments`.** Only the text between a tag's literal open and close tags is
  replaced, and the pair is kept when a value is cleared. The XML is never re-serialised.
- **History popup.** The Master Record's address and phone history decides "changed" for a
  phone as the saving rule does: two values that are the same number with the same
  extension are equal, and anything that is not a number is compared as text. Records
  written before this change hold legacy text and records written after hold the readable
  form; neither shows as a change against the same number.
- **History rows.** `DemographicArchive` and `ProviderArchive` are filled from the entity's
  getters, so a history row written after this change holds the readable form. Their phone
  columns are 20 wide today and `604-555-1234 ext. 123` is 21, so they are widened (see
  "Schema").
- **Small readers.** `EctDisplayContacts2Action` cuts a number over 15 characters; it shows
  the whole number. `AppointmentMailer` fails on a NULL clinic phone; it is given a guard.
  `demographicsearchresults.jsp:496` reformats a ten-character phone by position; it shows
  what the getter returns. The optional dashboards under `release/` that test whether a
  phone is shorter than `###-###-####` read the column directly; their test is rewritten
  against the stored form.
- **Sorting by phone** sorts on the stored form, which orders by country, area code and
  number.

### Preferred number

Settled by you on 2026-12-10: the preference is a stored setting of its own, chosen with a
check box. It is not a `*` in the number, and it is not a line in the phone comment. A
number field holds a number and nothing else.

**Where it is kept.** One row per patient in `demographicExt`, key `phone_preference`,
value `home`, `work` or `cell`. The key is already in the code
(`DemographicExtKey.PHONE_PREFERENCE`) and nothing reads or writes it today. No row means
no preference.

**On the Master Record and the add-patient form.** A "Preferred" check box beside each of
the three numbers:

```
Home phone  [ 604-555-1234     ]  Ext [     ]   [ ] Preferred
Work phone  [ 604-555-9999     ]  Ext [ 22  ]   [x] Preferred
Cell phone  [ 778-555-0000     ]                [ ] Preferred
```

At most one is ticked: ticking one clears the others, and clearing it removes the
preference. The view page says "preferred" beside that number. If the preferred number is
later emptied, the preference goes with it. The check boxes are covered by the form's
stale-edit check, as the numbers are.

**A typed `*`.** Staff who are used to typing `*` after a number can go on doing it. The
`*` ticks that number's box, which clears the other two as ticking it by hand does, and
is not saved. In the browser a second `*` moves the tick. On the server a posted `*`
wins over a tick on another number, and a post with two `*`, which only a post made
without the script can carry, is refused with a message. This part is my call (see "Calls made"); without it a typed `*` is refused
like any other character.

**What reads it.**

- The eForm variable `preferredPhone` and the REST contact converter
  (`DemographicContactFewConverter`) return the preferred number. With no preference they
  fall back in the order each uses today: home, cell, work for the variable; home, work
  for the converter. The variable's defect (it returns the home number when the work
  number is marked) goes with the old SQL.
- FHIR output gives the preferred number `rank` 1 (decision 6).
- Every other output carries the number alone. No screen, printed form, eForm, REST or
  SOAP answer shows a `*`.

**Machine interfaces** (REST, HL7 patient updates, the eForm endpoint, the CDS import)
never refuse a value. A patient's number that arrives with one `*` at its start or end is
stored without it, and that field becomes the preferred one. If more than one number in
the same request carries a `*`, the request does not say which is preferred: the numbers
are stored without the `*`, no preference is set, and the patient is listed under "Worth a
look".

**Legacy data.** The conversion reads `604-555-1234*` as the number `+16045551234`, marked
preferred:

- the original, with its `*`, is archived;
- the number is stored as `+16045551234`;
- a preference row is written for that field, when the patient has none and this was the
  patient's only marked number.

A patient with more than one marked number has all of them converted and no preference
set, and is listed under "Worth a look"; the archive shows which were marked. A marked
value with something beside the number (`604-555-1234 (mom)*`) has the `*` taken off
first, then keeps the number, moves the rest, and sets the preference. A marked value with
no number in it (`unlisted*`) empties the field, moves the text and sets no preference.

**The import's row count.** Preference rows are new rows in a table the import copies and
then counts against the dump. The import step records how many it wrote, so verification
expects exactly that many more rows in `demographicExt` and no others (see "Where it
runs").

### Whatever is not the number

Settled by you (decision 3): a number field holds the number alone, and nothing else stays
in it in any form. What the reader takes out (see "Taking out what is not the number") goes
to the record's own notes field.

**Where it goes.**

| Record | Number fields | Notes field |
|---|---|---|
| Patient | home, work, cell | the phone comment (`demographicExt` key `phoneComment`), shown on the Master Record beside the numbers |
| Contact (personal and professional) | residence, cell, work, fax | `Contact.note` |
| Specialist | phone, fax, private, cell, pager | `professionalSpecialists.annotation` |
| Pharmacy | phone 1, phone 2, fax | `pharmacyInfo.notes` |
| Institution | phone, fax | `Institution.annotation` |
| Provider, clinic, site, facility, program, referral doctor, third-party address, provider settings | all | none: the text is kept in the archive and listed under "Notes not kept on the record" |

**How it is written.** On its own line at the end of the notes field, with the name of the
number it came from: `Home phone: mom`, `Fax: attn Dr Smith`, `Work phone: unlisted`. What
the notes field already held is kept as it was. The notes fields are unbounded text, so
nothing is cut. If the same line is already in the field word for word, it is not added
again.

**A patient's own numbers: the value as received** (owner, 2026-12-10). For a patient's
home, work and cell numbers, the one-time conversion (the OSCAR 19 import, and the package
update on an adopted OSCAR 19 database) and the CDS import write the whole original
instead of the moved part, whenever what is stored is not exactly what was there apart
from formatting: a typo was fixed, an area code was added, text was moved out, or the field
was emptied. One line per number: `Home phone as received: 604=875-8223`,
`Work phone as received: 604-555-1234 (mom)`. A value that differed only in formatting
(`(604) 555-1234`, `1-604-555-1234`) and a placeholder cleared (`N/A`) add no line.
Neither does a `*` taken off, a leftover dropped from the end (`604-555-1234 ext`), or an
extension the CDS import moved from the number to the extension field: nothing the chart
said is missing from the record. So a
clinician opening the Master Record sees what OSCAR 19 or the sending EMR held, without
going to the archive. Machine interfaces keep the shorter `Home phone: mom` line, because
the sender is still there to ask.

**Who moves it.**

- **The one-time conversion**, for legacy data. The number column gets its archive row, and
  the notes field gets one row for the run, holding its text before and after every line
  the run added (a patient's phone comment can receive three). So both originals are on
  file and the move can be read back.
  For a patient's own numbers it writes the "as received" line (above).
- **Machine interfaces** (REST, HL7 patient and staff updates, the eForm endpoint) and the
  **CDS import**, because they never refuse a value. For a patient's own numbers the CDS
  import writes the "as received" line (above). If the
  same request also sets the
  notes field, the moved text is added after what it sets.
- **Not interactive forms.** A person typing anything but a number is refused with a
  pointer to the notes box, and moves it themselves. On a form for a record with no notes
  box, the message says the number field takes a number only.

**An extension field that does not hold an extension** (`hPhoneExt` = `after 5pm`, or a
whole number) is treated the same way. The conversion and machine interfaces empty the
field and move the text to the notes field (`Home phone extension: after 5pm`). A form
refuses it.

**A record with no notes field.** A standard is a standard: the field holds the number or
nothing. The text is not written anywhere on the record. It is kept in the archive with the
original value, and listed on the review page under "Notes not kept on the record", so
someone can decide whether it matters.

**Every move is archived, whoever makes it.** The conversion archives as it converts.
Machine interfaces and the CDS import write an archive row too, with the value as sent, so
text that arrives later is kept and listed the same way. The application log records only
that a move happened, with the table and field; never the number or the text, which are
patient data.

**Visibility.** Moved text can be a caution about that number ("do not leave a message"),
or a number someone still needs (a seven-digit number, a second number, a fax typed with a
stray character). It leaves the number field, so screens and printouts that show only the
number no longer show it. Every move is listed on the review page under "Notes moved" (or
"Notes not kept on the record"), with the record and the field it came from, until someone
marks the list seen. A field that was emptied is marked on that list, so a missing number
can be found and typed in. The patient's phone comment is shown on the Master Record's view
and edit pages, next to the numbers.

**The import's checks.** The notes fields are columns the conversion changes, so they are
verified like the number columns: the value check is told to expect the archived "after",
and the archived "before" must equal the staged dump. A patient with no phone comment gets
a new `phoneComment` row, which the import step records and the row count allows, as it
does for preference rows.

### HL7 and FHIR

One rule: **a number field carries a number, and what the standard has its own place for
goes in that place.** The adapters take the object and fill the standard's structure.

| Interface | Today | In this PR |
|---|---|---|
| FHIR `Patient`, `Practitioner` and `Organization` (STU3). One caller: the immunization submission to Ontario's repository | The stored text as it is: `*`, extension, legacy text and all | For a number: the readable form (decision 6), never a `*`. The preferred number gets `rank` 1. Unreadable text is sent as it is, which FHIR allows for. An empty value is sent as today. |
| The prescription HL7 message (v2.6, printed as a QR code; off unless a provider turns it on) | The stored text in component 12, the component for a number sent as text | The same component, holding the readable form. |
| Incoming HL7 patient and staff updates (`PhsStarHandler`) | Reads component 1 only. A sender that fills components 5 to 8 or 12 instead, as HL7 has asked since v2.3, is read as sending no number, and the stored number is cleared | When component 1 is empty, the number is put together from components 5 to 8, or taken from component 12. When component 1 is present it is read as today. |
| REST and SOAP | The stored text | The readable form, which for a well-kept number is what they send today. No `*`. They accept any style the reader accepts. |
| Lab results received by HL7 | Ten lab handlers show the patient's phone from component 1 only | Not in this PR. These are records of what a lab sent, and each handler needs that lab's sample messages. Filed separately. |

Why the readable national form and not `+1` (decision 6). Base FHIR points to E.123, which
has a national and an international notation. The one Ontario FHIR guide that could be read
prescribes exactly the national form when the country code is left out. The guide of the
system CARLOS actually sends to could not be read. And a well-kept number goes out as
`604-555-1234` today. Adding `+1` would change what a live receiver gets on the strength of
a guess. It is one method call per interface once that guide has been read.

`rank` is set only on the preferred number, and only if the receiving guide does not exclude
the element (the same check). A patient's home and work extensions are stored in their own
fields and are not part of FHIR output today; with the object they are part of the number,
so they go out as `ext. 22`. If the receiving guide objects, the adapter leaves them off.

HL7 v2.5 sizes the extension component at five digits. Nothing in this PR writes that
component (the prescription message uses component 12), so it is noted for whoever first
sends structured components.

### CDS import and export

You decided that the CDS code conforms and that no rows written by a CDS import exist to
protect. What the code does today, from the sweep:

- **Import.** A phone sent as one text is stored as sent if it fits; a patient's number
  over 20 characters is not stored and is kept only in the import's ledger, with a
  notice. One sent as area code, number and exchange is built into `AAA-EEE-NNNN`
  (`CdsPhoneComponents.combine`). The
  patient's home, work and cell go to `demographic.phone`, `phone2` and `demo_cell`, with
  home and work extensions in `hPhoneExt` and `wPhoneExt`. A contact's residence and cell
  numbers are stored as `number + " ext " + extension`; its work number and extension are
  stored separately. A preferred pharmacy's phone and fax are stored the same joined way,
  and a value over 20 characters is not stored at all.
- **Source values are already kept.** `cds_import_field.original_value` holds every XML
  field as sent, and `cds_import_preparation.payload` holds the values the import prepared
  to write.
- **Export.** Always the one-text form, with the stored text written out after whitespace
  is collapsed. A number over 25 characters or an extension over 5 is not cut; it is
  carried in the native record instead.
- **The export compares bytes.** For an imported chart,
  `CdsExportDemographicRetainedPhonesReconciler` compares the current value with the
  import-time value and with the prepared value, byte for byte (length and SHA-256). Two
  other classes rebuild `number + " ext " + extension` to do the same for contacts and
  pharmacies.

What changes:

- **The import writes numbers through the reader.** Both input shapes give the same stored
  form. An extension goes where the record keeps it: the patient's extension fields, a
  contact's work-extension field, or `;ext=` in the column. When the number's text
  carries an extension and the `extension` element holds a different one, neither is
  dropped: the element's goes to the extension field, the one in the text stays with
  the number, and the patient is listed under "Worth a look", as for legacy data. A
  value that is not one clean number first gets the typo fixes ("Fixing clear typos"), and then, if it still is not,
  goes through "Taking out what is not the number". Each gets an import notice, as today's
  competing-value cases do, naming the field and what was done (typo fixed, text moved,
  field emptied), never the value. The value as sent is still in the import's ledger.
  The extension element gets the extension-field reader and fix B, so `x22` or `ex 22`
  sent there becomes `22`.
- **What was received goes on the patient's record too**, as it does for the OSCAR 19
  import: for the patient's own numbers, any value stored differently from what the chart
  sent, apart from formatting, adds a `Home phone as received: …` line to the phone
  comment (see "Whatever is not the number"). Contacts' and pharmacies' numbers keep the rule for their own records: moved
  text goes to the contact's or pharmacy's notes field.
- **What the BC directory taught, applied to CDS.** The 53 directory values that no rule
  could keep showed four things a CDS chart can carry too, and the import handles each:
  - *The parts do not join.* Today a `PhoneNumber` sent as `areaCode` and `number` that
    `CdsPhoneComponents.combine` cannot join is dropped from the record and kept only in
    the ledger, with a notice. Under this design no phone is dropped: when `number` is
    already a whole number with its own area code equal to `areaCode`, it is read alone
    (one area code sent in two fields, not two area codes); when its own area code
    differs from `areaCode`, the value carries two area codes, which is never fixed
    (owner, 2026-12-10), so the field keeps nothing and both parts go to the notes as
    received; otherwise
    the parts are joined as written and read like any other value, so the typo fixes and
    "Taking out what is not the number" apply, and what cannot be kept lands in the notes
    below.
  - *A foreign number without `+`.* The patient's address carries an ISO 3166-2
    subdivision code; its country part is the record's country for fix K. A contact has no
    address in CDS, so fix K is not used for contacts.
  - *A stray area code in front* (`250-778-716-8990`), which is two area codes and is
    not fixed: the field keeps nothing and all of it goes to the notes; and *an extension
    run onto an unbroken number* (fix J).
  - *Missing or extra digits* cannot be fixed. They are kept as notes, not dropped.
- **Notes from the CDS import.** For the patient's own numbers, an "as received" line in the
  phone comment, naming the CDS type (`R` home, `W` work, `C` cell): `Cell phone as
  received: 604-555-123`. For a contact, moved text goes to the contact's notes after the
  `Note` the chart sends for that contact. For a preferred pharmacy, to its notes. The
  import notice for each names the field and the fix or outcome (for example "typo fixed,
  K" or "text moved"), never the value; the value as sent stays in the ledger as today.
- **The prepared values hold the stored form**, and the prepared phone comment holds the
  added lines, so "what the import prepared", "what the import wrote" and "what is there
  now" are the same bytes for an untouched chart, and the export's comparison keeps its
  meaning.
- **The export writes from the object.** `phoneNumber` is the number in the readable form
  without its extension, and `extension` is its own element, as the schema intends. Today an inline extension goes out inside the
  number text. The existing rule for a value that does not fit (carry it, never cut it)
  stays.
- **The two rebuilders** use the object's own joining, so the import and export sides
  cannot drift apart again.
- **The fixed 20, 25, 30 and 5** in the import and export classes are read from one place.
  20 becomes the widened column width.
- **The legacy CDS 4 export** (`Util.onlyNum`) takes its digits from the object.

What that costs, all of it in the same PR:

- The importer's ruleset digest changes. It blocks resuming a partially written import; you
  have said none exists.
- `docs/cds-spec-review.json` pins 127 source files by hash, among them `Demographic`,
  `Contact`, `PharmacyInfo`, `ProfessionalContact` and the import writers. Each edited file
  needs re-review before `scripts/cds-spec-crosswalk.py --check` passes.
- The physical schema contract (`on.json`, `bc.json`) and the export's source-schema
  descriptors pin column types. `CdsExportSourceSchemaValidator` refuses an export on any
  difference, so both are regenerated for the wider columns.
- The clinical contract's one line about phones (`docs/cds-clinical-import-contract.md`)
  is rewritten.
- About 38 CDS test files carry literal phone strings (around 60 assertions).
- The change is qualified on the fresh ON and BC MariaDB tier and with the packaged WAR,
  as the project rules (`CLAUDE.md`, "CDS Import Context") require for a native change.

One consequence to know. If a test install does hold charts that came through a CDS import
under beta 10 or earlier, the conversion rewrites their numbers, and the export then
reports those numbers as edited in CARLOS. Nothing is lost; the export's outcome for them
changes.

### The one-time conversion

One Java class, `PhoneNumberConversion`, using plain JDBC and the reader. It has no Spring
context and no entity, so it can run inside a database migration and from a command line.
It walks every contact field in primary-key order and reads each value with the reader.
There is no SQL pattern filter: under the database's case-insensitive collation one could
miss values. A legacy value is never trusted because of its shape: `+6045551234` has the
shape of the stored form and is still read, noted and listed (rule 11).

| Value | Example | Action |
|---|---|---|
| Reads as itself | `+16045551234` | None. Archived only when the reader has something to note about it (kind "noted") |
| A patient's own number that needs more than formatting (typo fixed, area code added, text moved, field emptied) | `604=875-8223` in `demographic.phone` | As the row for that case, plus a `Home phone as received: 604=875-8223` line in the phone comment, archived with the comment's original (see "Whatever is not the number") |
| Reads as a number | `604-555-1234`, `(604) 555-1234`, `1-604-555-1234`, `604.555.1234 ext 22`, `604-555-1234 ext` | Archive, then write the stored form |
| A patient's number with a `*` | `604-555-1234*` | Archive the original. Write `+16045551234`; the `*` is not stored. Write the preference row (see "Preferred number") |
| Placeholder | `905-`, `(604)`, `N/A`, `none`, `-` | Archive, then clear |
| Extension field holding a label and digits | `hPhoneExt` = `x22` | Archive, then write `22` |
| Extension field holding anything else | `hPhoneExt` = `after 5pm`, `5551234` | Archive the field and the notes field. Empty the field, and add the text to the notes field |
| Seven digits in a phone field, when the operator gave an area code (decision 4) | `555-1234`, `682-2344 x201` | Archive as "completed", then write the completed number. Listed under "Area code added" |
| A number with something beside it | `604-555-1234 (mom)`, `Dr Smith 604-555-1234 x22`, `604-555-1234 or 778-555-0000`, `555-1234 (mom)` with an area code given | Archive the number column and the notes field. Write the number in the stored form, and add the rest to the notes field. On a record with no notes field, archive the number column only, write the number, and list the text (see "Whatever is not the number") |
| A number followed by an extension label cut off with no digits | `604-877-6000, ex`, `604 325-4116 loc` | Archive, then write the number. Listed under "Worth a look" |
| No number in it, even after the typo fixes | `unlisted`, `604`, `911`, `604-555-123`, `6040-870-3277`, `604-555 CELL`, two area codes (`250-778-716-8990`, `905-416-555-1234`), seven digits with no area code given or in a fax field | Archive both columns. Empty the field, and add all of the text to the notes field. On a record with no notes field, archive and list it |
| Has the shape of the stored form, and the reader does not accept it | `+2505551234` | Archive as "left". It stays as it is, is shown as stored, and is listed |
| A number with its own extension, where the record's extension field is filled too | `604-555-1234 x22` with `hPhoneExt` = `201` | Each is converted where it is. Nothing is merged or dropped. Listed when the two differ |
| An entry of a `\|`-separated clinic list | `604-555-1234\|(604) 555-9999` | Each entry is converted in place. An entry that is a placeholder, or has no number, becomes empty; its text is archived and listed (the clinic has no notes field). The number of entries and the separators never change, because the phone and fax lists are read position by position |

How it writes:

- **Only the value changes.** Each change is one statement that sets that one column by
  primary key, and only if the column still holds what was read. Columns the database
  stamps on every update are held at their value; the list is taken from the database's
  own catalogue for the tables it updates (`pharmacyInfo.addDate` and `Contact.updateDate`
  in the shipped schema). No entity is loaded and saved, so no other column is rewritten
  and no save hook runs. In particular the conversion does **not** set `lastUpdateUser` or
  `lastUpdateDate` and writes no `demographicArchive` or `providerArchive` row; the reasons
  are under "Calls made". The only rows it adds are archive rows, its own run record,
  preference rows, and phone-comment rows for patients who had none.
- **Original and change together.** The archive row and the change are written in the same
  transaction, and the migration runs the whole conversion as one transaction, so a failed
  run leaves every value as it was. This needs transactional tables. The shipped schema's
  are InnoDB, but an adopted OSCAR 19 database can still have MyISAM ones, so the schema
  migration first converts any contact table that is not InnoDB, as `V1.0.59.37` already
  does for the prescription tables.
- **It checks lengths itself.** The application's connections cut an over-length value
  with only a warning; the migration's connection is set up differently and is probably
  strict. The conversion depends on neither: it never writes a value longer than its
  column.
- **Proof before write.** A value is rewritten only when every rule under "The object and
  the reader" holds. The public-source list is the one exception: a reviewed replacement,
  made only where the stored value is exactly the one checked, and archived as one.
- **Safe to repeat.** A second run changes nothing and adds no archive row.
- **Deleted rows too.** Rows their table marks as deleted or inactive are converted like any
  other.
- **It runs with the application stopped.** Every route that runs it requires that.
- **Report.** Counts per table, field and outcome, on standard output and in the archive.
  No numbers, no patient identifiers.
- **It also looks for clinic SQL** that reads a contact column (see "Using a number") and
  records what it finds.

Completing a seven-digit number (decision 4) is deliberately narrow. The value must be
exactly seven digits grouped as a local number, with or without an extension or a
leftover at the end that rule 4 takes off; the field
must be a phone field, not a fax field; the operator must have given the area code; the
exchange must not be a service code (`211` to `911`); and the completed number must pass
every rule above. A 310 number is never completed, because it is already a number. A
preference mark comes off first, so `555-1234*` is completed and sets the preference. An
area code that is not shaped like one, or is a service code, is refused before the run
starts. The library cannot vouch for the result: its North American data checks area
codes, not exchanges. The safeguards are the operator's explicit choice, the archive, and
the list. In the prototype, with area code 604, the BC directory's seven seven-digit
values came out as three completed (`520-4000`, `370-8111 ext 141`, `985-8053`) two
placeholders made only of zeros (`000-0000`, `0000000`, cleared), and two that are not a
number (a fax number, `1-999-9999`), whose fields are emptied and whose text moves out.

### Where it runs

How migrations and imports work today, from the sweep and my own reading:

- `carlos-ctl db-migrate` launches `FlywayRunner` with the whole deployed application on
  its classpath: `carlos-flyway-runner.jar`, `WEB-INF/classes` and `WEB-INF/lib/*`.
  Credentials go through the environment. The package's post-install script calls it on
  every install and update, with the service stopped. If it fails, the service is not
  started and the operator is told to run `carlos-ctl db-migrate` again.
- No Java migration exists in CARLOS yet. Flyway 13.12.0 finds one in
  `db/migration/common` with the runner's configuration as it stands (run; see "How this
  was checked"). The application's own start-up check reads the same location, so it sees
  the same migration.
- `carlos-ctl import-o19` runs Flyway only *before* the copy, on the empty database. Its
  phases are: check pristine, back up, stage the dump, preflight, copy and transform,
  documents, properties, verify. After the copy it runs SQL only. It already has one step
  that rewrites values after saving the originals (prevention type codes, into
  `o19_archive.prevention_type_original`), and its value check has a way to be told the
  expected value of a column changed after the copy (`post_copy`). A table rewritten
  without that is excused from the value check by name (`POST_ETL_REWRITTEN`).
- After the import's `--cleanup`, no copy of a patient's original phone number remains
  anywhere unless the operator kept the dump. The archive in this design is the only one.
- The import's verification has three checks that this work touches. A copied table's row
  count must equal the dump's, with extra rows allowed only for five named tables and only
  as many as the import recorded adding. A copied table's values must equal what the copy
  wrote, unless the check is told otherwise through `post_copy`. A merged table
  (`property` is one) has its own check, which has no such way in.
- `carlos-ctl demo-data` loads the optional demo dataset into an empty database, after
  checking that every migration has run. So its numbers arrive after the Java migration
  has finished.

**1. The package update to beta 11, and every fresh install.** Two migrations in the
release line's sequence:

- `V1.0.59.71` (SQL): widen the number columns and create the archive table.
- `V1.0.59.72` (Java): run `PhoneNumberConversion` over whatever the database holds.

Nobody has to do anything; `carlos-ctl db-migrate` already runs on every install and
update. Flyway records the migration and never runs it again, so on this path nobody
has to remember anything. The conversion itself needs no change to `carlos-ctl` here; the
check in part 4 and `--local-area-code` are the `carlos-ctl` changes on this path. On a fresh install it converts the seed data (one clinic row, and in
BC about 41,000 directory values). It covers in-place adoption of an OSCAR 19 database
(`db-baseline`, then `db-migrate`) the same way, and a restored backup from before beta 11.
Seven-digit numbers are not completed on the package update, because no operator is asked
anything. An operator adopting a database in place is asked: see "OSCAR 19 data". Where
the history already records the migration and the data was never converted, part 4
applies.

**2. The OSCAR 19 import.** A new step in `carlos-ctl import-o19`, after the copy and
before verification:

- It runs the same class from the deployed application, the way the import already runs
  Flyway, with `--local-area-code` if the operator gave one.
- **The class clears the stale archive rows itself, inside its own transaction.** The
  migration archived the seed rows before the copy. For a table the import empties or
  replaces, those archive rows describe seed rows that are gone, so they are removed. For
  a table the import merges into, the seed rows are still there and their archive rows
  stay. This happens in the same transaction as the conversion, and only when no import
  run is on record. So a resumed import that reaches the step a second time removes
  nothing and changes nothing.
- **Verification is told what the step did.**
  - *Values.* For a contact column that has an archive row, the value check is told
    through `post_copy` to expect the archive's "after" where it would have expected the
    copy's own value. A second query checks that the archive's "before" equals the value
    in the staged dump. Together they show, for every contact value, that what is stored
    is either what the copy wrote or the recorded conversion of exactly that. No patient
    table is excused from the check, and every archived original is shown to be what
    OSCAR 19 held. This needs exactly one archive row per column value (see "Originals").
  - *Rows.* The step adds preference rows to `demographicExt`, and a phone-comment row
    for a patient who had none. It records how many of each, the
    way the import's roles step does for the tables it adds rows to, and the row count
    allows exactly that many.
  - *The merged table.* The check for `property` is given the same expectation as the
    value check. Excusing `property` by name is the fallback; it would leave five
    provider settings unverified by the import, though still archived.
- **Seven-digit numbers are counted by the same class,** run over the staged dump in a
  mode that changes nothing. The dry run and the report say how many there are per table
  without a second copy of the rules. They also show the clinic's `phoneprefix`, so the
  operator can decide about the area code before the real run.
- **Everything new in `carlos-ctl` waits for CARLOS to ask.** One marker ships with
  CARLOS: the manifest section. Beside a CARLOS without it, a newer `carlos-ctl` skips
  the import step, the conversion at the end of `demo-data`, the check at the end of
  `db-migrate` and the counts in `db-baseline --dry-run`, without a word, and
  `phone-convert` and `--local-area-code` refuse and say that the installed CARLOS has
  no phone conversion.
- An import cannot straddle the package update. The import applies the packaged migrations
  itself before the copy, checks the schema against the package at every start, and
  refuses to continue if the package's schema changed once the copy has begun ("restore
  the original packages to finish"). So the step always runs on a schema that already has
  the conversion migration, and an import begun under beta 10 is finished under beta 10.

Between them the two paths convert each database's data once. Part 4 covers a database
they did not reach. Then: `carlos-ctl`
gets a release, and the `carlos` PR raises `debian/carlos-ctl.pin` and the `Depends` floor.

**3. Loads that happen outside the migrations.** They must not be left silently
unconverted.

- **The devcontainer** loads the SQL files with the `mariadb` client, then the demo data.
  It gets the schema migration but not the Java one. The developer build script runs the
  conversion class once after the database and the demo data are loaded; it is safe to
  repeat. The developer reset empties the archive first.
- **`carlos-ctl demo-data`** loads after the migrations (see above). It runs the
  conversion class at the end of its load, through the same host method as the import
  step. Its numbers are fictitious, but without this every demo install would list all of
  them for review.
- **`carlos-podman`** applies migrations as SQL files the operator names. It needs a way
  to run the conversion class from its image after them. That is the third PR. Its
  repository holds no import code today; `carlos-ctl` says `carlos-podman` will subclass
  the import's host, and when it does it inherits the step with the one host method.
- Anywhere it is missed, the application says so (see "If the conversion did not run").

**4. A database whose numbers were not converted** (owner, 2026-12-10: "adopted databases
with invalid phone numbers should be told to run a phone number conversion"). The
migration runs once per Flyway history, not once per data. Ways a database can end its
migrations still holding legacy numbers:

- an OSCAR 19 database adopted in place over a history that already records `V1.0.59.72`:
  a legacy dump loaded over an earlier adoption, a case `db-baseline` already knows about
  (it leaves the earlier history in place and looks for contradictions in it);
- `db-baseline --stamp-only` over such a history;
- legacy data restored over a converted database;
- values written past the entities with SQL.

The check, the operator's command, and what the application does meanwhile:

- **The check.** `PhoneNumberConversion` in a check mode that reads and changes nothing:
  over the same field list, it counts contact values that are neither empty nor of the
  stored shape (the grammar under "The stored form"). Shape only, no library, so it is
  quick. After any conversion run the count is zero by construction: every field ends
  empty or in the stored form, and values kept as "left" have the stored shape.
- **Who runs it.** `carlos-ctl db-migrate`, after Flyway succeeds: on every install and
  update, and as the second step of an in-place adoption. The application, when it starts.
  `db-baseline`'s closing line names `db-migrate`, as it does today.
- **What the operator is told.** Counts by table and field, never a value: "1,204 phone
  and fax values in this database are not in the stored form. See what a conversion would
  do with `carlos-ctl phone-convert --dry-run`, then run `carlos-ctl phone-convert`." The
  post-install output shows it on a package update. The review page says the same at the
  top, and the Administration menu shows the count beside the review page's entry.
  `db-migrate` still succeeds; see "Calls made".
- **Meanwhile.** "A conversion is on record" (see "Run record") also requires that the
  check at start found nothing to convert. Until then the mapping changes no stored value
  on its way to the database, as on a database never converted, so no legacy value is
  rewritten on save without its original archived first. Everything else works. A number
  a user types is read by the setter and saved in the stored form. Numbers already
  converted show in the readable form. Search, and the one equality lookup on a patient's
  phone, compare digits in the DAO and do not depend on the mapping (see "Using a
  number"). The application log gives the count only.
- **One value is enough.** A single value written past the entities in another form puts
  the database in this state at its next start. That is deliberate: the alternative is a
  threshold that guesses how many unconverted values are too many. Correcting the value
  on its form, or running `phone-convert`, ends it at the following start.
- **`carlos-ctl phone-convert`.** Needs root, the service stopped and no migration pending;
  it refuses otherwise and says why. It runs the class through the same host method as
  the import step and `demo-data`, with route "operator command". It takes
  `--local-area-code` (decision 4) and `--dry-run`, which reports what every rule and fix
  would do, by table, field and outcome, the count of seven-digit numbers and the
  clinic's `phoneprefix`, and changes nothing. It applies the same rules as the import,
  including the "as received" lines and the preference. It says to back up first, as
  `db-migrate` does; every value it changes is archived in the same transaction. On a
  database the check finds clean it records a run that changed nothing.

**OSCAR 19 data.** Both ways in from OSCAR 19 handle its numbers the same way, with what
the BC directory taught:

- **The same class and rules on both routes.** `import-o19` runs the conversion as its own
  step; an in-place adoption runs it as the migration in `db-migrate` (or, under part 4,
  as `phone-convert`). Either way the typo fixes, taking out what is not the number, the
  notes moves, the "as received" lines and the preference check box apply to every
  patient, provider and contact number OSCAR 19 held.
- **What OSCAR 19's forms add, read from its code.** The add-patient form pre-fills the
  home phone with `phoneprefix`: left alone it is a placeholder (`905-`, cleared); with a
  whole number typed after it, two area codes, which are not fixed: the field is emptied
  and the text moves out (owner, 2026-12-10). The on-blur formatter rewrites only 10 or 11 digits,
  so anything else, a number with its extension in the number box, seven digits, a number
  with a note, is stored as it was typed: the shapes the BC directory showed. A `*` marks
  the preferred number. The extension boxes are free text, read by the extension rule.
- **The area code on both routes.** The import takes `--local-area-code`. For an in-place
  adoption, `db-baseline --dry-run` reports the count of seven-digit numbers and the
  clinic's `phoneprefix`, its closing line names `carlos-ctl db-migrate
  --local-area-code NNN`, and `db-migrate` passes the code to the migration. Without it,
  seven-digit numbers move out as on the package update. The same clinic data, with the
  same area code, ends the same on both routes.
- **Before anything changes.** The import's dry run, `db-baseline --dry-run` and
  `phone-convert --dry-run` run the class over the clinic's data in the mode that changes
  nothing and report counts per fix and per archive kind (see "Originals"), by table and
  field, with no value in the output. A shape
  the BC directory never showed appears there as a count of values moved or emptied,
  before the real run, and on the review page after it.

**After that, nothing runs by itself.** A number typed, sent or imported later is put in
the stored form by the entity as it is saved. A person typing anything else is refused; an
interface sending anything else has it taken out and moved, as the conversion does. Only a
value written past the entities can stay in another form. It shows on the review page, and
the check in part 4 tells the operator to run `carlos-ctl phone-convert`.

### Originals

A new table, `phone_number_original`. Each row is one column value the conversion met that
was not in the stored form: the table; the field or key; the row; the value before (NULL or
the text); the value after; what was done and, where the value was not changed, why; which
route ran (migration, import, demo data, developer build, container image or operator
command); and when. Rows are also written outside a conversion run, by a machine interface
or the CDS import that changes a value beyond formatting, and by the server when it fixes
a typo in a posted form value: those name their route (REST, HL7, eForm endpoint, CDS
import, form) and no run, one row per column value per request.
**Within a run there is exactly one row per column value**, which is what lets the import's
value check pair them. A later run adds a row for a value an earlier run met only when it
finds that value out of the stored form again (legacy data loaded over a converted
database); each row names its run, and the latest is the one in force. For a
column that holds several numbers (the XML in `provider.comments`, a `|`-separated list)
the before and after are the whole column, and the row's detail says what was done to each
tag or entry. A `*` that was taken off a patient's number is recorded in the detail. Rows
are never edited.

| Kind | Meaning | Value changed |
|---|---|---|
| converted | the same number, written in the stored form | yes |
| cleared | a placeholder, now empty (a value made only of zeros or `x` included) | yes |
| completed | seven digits, with the operator's area code added | yes |
| typo fixed | a clear typo fixed (see "Fixing clear typos"); the row names the fix | yes |
| text moved | the number written in the stored form, or the field emptied, and the rest moved to the notes field. Also an extension field emptied | yes |
| note added | the notes field that received moved text: its text before and after, one row per notes field per run or request. The detail names the number fields the lines came from | yes |
| text not kept | as "text moved", on a record with no notes field: the text is only here | yes |
| left | has the stored shape and is not accepted by the reader (`+2505551234`) | no |
| noted | already in the stored form, with something to look at (see "Worth a look") | no |
| corrected | a value in CARLOS's own directory replaced by the number on the public-source list (see "Corrections from public sources"); the row names the source | yes |

- **One kind per row.** Where two apply, the row takes the first of: corrected; text
  moved or text not kept; completed; typo fixed; converted. The detail records the rest.
  `555-1234 (mom)` with an area code given is "text moved" with "completed" in its
  detail, and is on both lists. A run's report and every dry run count by these same
  kinds, with "of which emptied" beside the two text kinds.
- **Under E.164 nearly every legacy value is "converted"**, so the archive is in effect a
  full copy of every phone and fax value as OSCAR 19 held it. That is what you asked for,
  and after the import's cleanup it is the only such copy.
- **Left values are archived too**, so if staff later correct one on a form the original is
  still on file.
- **Kept.** The application never deletes these rows. They are in the application's own
  database, so they are in every backup.
- **Run record.** Each run writes one record of itself (route, time, counts) in the same
  transaction as its changes. "A conversion is on record" means such a record exists and
  the check in part 4 of "Where it runs" found nothing to convert when the application
  started.
- **Validation.** `docs/phone-numbers.md` gives the query for "the original value of any
  contact field". The conversion checks itself with a query over this table: every
  converted row must satisfy the same-digits rule, and every completed row must differ
  from its original by the area code alone.
- **Access.** The table is `restricted`: Query by Example and Report by Template cannot read
  it. It holds copies from tables that are themselves restricted (`professionalSpecialists`,
  `property`), so it cannot be more open than they are.
- **Size.** One row per non-empty legacy value. A clinic with 100,000 patients should expect
  a few hundred thousand rows.
- **CDS imports** write a row only for a value they changed beyond formatting (a typo
  fixed, text moved, a field emptied), with the value as sent, so it is listed on the
  review page like any other. Every other source value is already in the import's ledger.

There is no undo. See "Calls made".

### Review page

Administration → "Phone numbers to review". Read-only. Fixing is done on the record's own
form.

- **To review.** Contact values that are not empty and not in the stored form, read live
  from the tables, so a value fixed a minute ago is gone from the list and a value
  written past the entities a minute ago is on it. The list also holds the few values
  that have the stored shape and that the reader does not accept (a number outside North
  America that no country's plan holds, or an extension shaped like a telephone number);
  those are checked in Java as the page loads. Each line: where
  it is, the value, the reason, and a link to the record. It can be grouped by value. Rows marked deleted are
  left out unless "Include deleted records" is ticked.
- **Corrected from a public source.** Every value the conversion replaced from the
  public-source list: the record, the original, the correction and the source link.
- **Typos fixed.** Every value a typo fix was used on, by the conversion, a machine
  interface, the CDS import, or the server on a posted form value: the original, the
  result and the fix, from the archive.
- **Area code added.** Values a conversion run completed (decision 4), from the archive,
  each with its original, where the live value is still what the run wrote.
- **Notes moved.** Everything the conversion, a machine interface or the CDS import moved
  out of a number field, with the record, the field it came from, what the field kept
  (the number, or "emptied") and the text. An
  administrator can mark the list seen; nothing is changed by doing so.
- **Notes not kept on the record.** The same, for records with no notes field (provider,
  clinic, site, referral doctor and the rest): the record, the field, what it kept, and
  the text, from the archive. Marked seen the same way.
- **Worth a look.** From the archive: numbers whose range the library does not recognise;
  plain `+` numbers whose ten digits would also read as a North American number; patients
  who had more than one marked number; patients whose number carries its own extension
  while the extension field holds a different one; converted values whose original ended
  in an extension label, whole or cut off, with no digits after it, where the digits were probably cut off long
  ago (209 in the BC directory); and converted values whose original filled its column
  exactly and ended in an extension.
- **SQL that reads a number column.** The clinic's report templates, saved queries and
  eForms that the conversion found reading a contact column directly.
- **Conversion.** When it ran, by which route, and its counts by table, field, outcome and
  fix. If no conversion is on record, the page says so at the top; if the check finds
  values to convert, it gives the count and says to run `carlos-ctl phone-convert`.

Opening the page needs administrator read access; seeing patient values on it also needs
read access to patient records. Viewing is logged.

### Schema

Forward Flyway migrations only, in the release line's sequence, from `V1.0.59.71`
(`V1.0.59.68` is reserved by PR #6291 and `V1.0.59.66` is an unused gap that stays unused).

- **Wider columns.** Every contact column narrower than 32 characters becomes
  `varchar(32)`: 20 columns in 9 tables (the two in `demographic`, `provider.phone`,
  `clinic.clinic_fax`, `Contact.workPhone` and `fax`, the five in
  `professionalSpecialists`, the three in `pharmacyInfo`, and the two each in
  `billingreferral`, `billing_on_3rdPartyAddress` and `Institution`). Nullability and
  defaults stay. The statement is conditional per column, so an adopted database that
  already has a wider column is left alone. At these sizes MariaDB changes an InnoDB
  table's definition without rebuilding it (run; see "How this was checked"). The
  migration does not demand that, because a MyISAM table cannot do it. The entity
  `@Column` lengths and the length constants (`Demographic.PHONE_MAX_LENGTH` and the CDS
  ones) follow.
- **History and record columns.** These hold the readable form, which can reach 36
  characters. `demographicArchive.phone` and `phone2` and `providerArchive.phone` are 20
  wide and become `varchar(40)`. Form tables that keep a copy of a number have narrow
  columns too: 29 columns in 12 form tables of the Ontario schema, and 31 in 12 of the BC
  one, are narrower than 40 (`formConsult.cl_phone` is 16, `formMentalHealth.c_homePhone`
  is 10). Those that CARLOS fills from a contact field are widened to 40 in the same
  conditional way; the builder confirms which they are. Some of them cut ordinary numbers
  off today. What this change adds is that `ext. 22` is longer than `x22`.
- **Transactional tables.** Any contact table that is not InnoDB is converted to InnoDB
  first, with the conditional statement `V1.0.59.37` uses.
- **One new table,** `phone_number_original`, added to `carlos_report_grants.sql` as
  `restricted`, with a reason on its row, and to
  `QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES` and its test.
- **The Java migration** lives in package `db.migration.common`, because that is where
  Flyway looks, and only calls `PhoneNumberConversion`. It is the one class outside the
  `io.github.carlos_emr.carlos` namespace, and the PR says so.
- **Regenerated or updated with them:**
  - the physical schema contract (`on.json`, `bc.json`), with its tool;
  - the CDS export's source-schema descriptors and source catalogue (a ruling for the new
    table, the changed widths, the refreshed hashes);
  - the OSCAR 19 import manifests, with their tool, for the new table and the wider
    columns. The new section that switches the import step on and names the contact
    columns is added in the commit that converts, not with the schema;
  - `o19-pre-copy-transitions.json`, by hand: one entry per province from each published
    contract to the new one, checked by `scripts/ci/test_package_lifecycle.py`;
  - `scripts/flyway-merge-order.txt` and the list in `database/mysql/migration/README.md`,
    which must now mention that one migration is Java.
- `pom.xml` gains the library; `make lock` updates the dependency lock file.
- The developer reset and `populate_db.sh` empty the new table, because they reload every
  other table with the same row numbers.

### Guards against omission

- **Field list.** One Java list names every phone-like column and key and its kind: contact
  field (phone, fax, patient phone, extension), record, free text (the notes fields
  among them), setting (`phone_preference`, which holds `home`, `work` or `cell` and is
  neither read as a number nor counted by the check), protocol value, or not a phone. A test reads the physical schema contract and fails the build when a column whose
  name looks like a phone is not on the list. The pattern is wide (`phone`, `fax`, `tel`,
  `cell`, `pager`, `mobile`, `number`, `area`), and the columns it cannot catch by name are
  listed by hand. The conversion, the mapping test, the review page and the import manifest
  all read this list. For a record column the list also says whether CARLOS fills it from
  a contact field; one that is must be at least 40 wide in the schema contract, or the
  build fails.
- **Mapping test.** For every contact column on the list, the entity that maps it carries
  the converter, maps the column by field, and has a getter that returns the readable form.
  A column added later without them fails the build.
- **Raw-reader list.** A test scans Java, JSP, Jasper templates and `apconfig.xml` for SQL
  or JPQL that names a contact column, or that reads `demographicExt.value`,
  `property.value` or `provider.comments`, and fails the build when the file is not on a
  reviewed list saying how that site handles the stored form. Such a scan cannot be
  complete, which is why the next guard exists.
- **End to end.** After the browser and API checks have exercised every write path, every
  contact value in the database is empty, in the stored form, or was deliberately entered
  as unreadable text by a test. The existing checks and fixtures that type or seed
  seven-digit numbers are updated.
- **Round trip and stability** tests over the library's example numbers and over generated
  values of the stored shape (see "The object and the reader").
- **No quiet rewrite.** With no conversion on record, loading and saving every mapped
  entity changes no contact value. With one on record, a placeholder and a value ending
  in a bare extension label, written past the entity, survive a save unchanged.
- **Library boundary.** A test fails if any class outside the phone package imports the
  library, or if a removed helper reappears.
- **Shared case file** for the Java and browser rules, and the generated entry file that
  both sides run (see "Typing a number on a form").
- **Form controls.** The field list names the form controls bound to each contact field.
  A test scans the JSPs and fails the build when one lacks the script's marker, has a
  `maxlength` under 40 (10 for an Ext box), a `pattern` or a type other than `text` or
  `tel`, or when a page defines or calls its own phone formatter or validator:
  `formatPhoneNum`, `checkPhone`, `isFaxNumberCorrect`, `rePhone`, the `###-###-####`
  patterns of the two `validate()` copies, the resend prompt's pattern in
  `manageFaxes.jsp`, and the cover page's jQuery Validate length rules on its fax boxes. A read-only box
  is exempt. The same test covers the server: the patterns in `ProEditPhoneNum2Action`
  and `ProEditFaxNum2Action` and `FaxManagerImpl.validateFaxNumber` are gone.

## Calls made in this design

The ones in bold are larger than the rest.

- **There is no undo.** Revisions 1 to 8 could undo a run from the review page. With the
  entity normalising on save, a value restored to its legacy style would be rewritten the
  next time its row was saved, so an undo button would not do what it says. The originals
  are all on file and the query to read them is documented. Putting a clinic's originals
  back means importing its OSCAR 19 dump again. (The import's own backup is taken before
  any clinic data is loaded, so it holds none.)
- **Number columns are widened** (revisions 5 to 8 widened none). A North American number
  with a five-digit extension is 22 characters in the stored form, and ten columns are
  20 or narrower. The earlier objection was that the CDS export pins widths; the CDS code
  is now in scope.
- **The conversion does not mark rows as edited.** No `lastUpdateDate`, no last editor, no
  history snapshot. Stamping would make the roster "as of" reports answer from history rows
  for every converted patient, which changes their result in two cases the reviewers
  constructed; it would also make the SOAP "updated since" feed return every converted
  patient at once. The record of the change is `phone_number_original`.
- **`db-migrate` warns and does not fail** when the check finds values to convert.
  Failing would stop a package update, and leave the clinic without its EMR, over
  something the application handles safely meanwhile: it rewrites no stored number until
  `phone-convert` has run. The warning is in the post-install output, on the review page
  and in the Administration menu.
- **`phone-convert` needs the service stopped**, as `db-migrate` does, so no save races
  the conversion.
- **No value with two area codes is fixed** (owner, 2026-12-10: "no to any two area
  codes!!!"). Fixes H and L, which read the clinic's `phoneprefix` or a same-province area
  code left in front of a whole number, are withdrawn. Such a value is refused on a form
  and, on every other route, emptied with all of its text moved out, archived and listed.
  The dry runs show each clinic how many values are emptied before anything changes.
- Getters return the readable form and REST and SOAP send it. A client that wants E.164
  can be given a field for it later; none is added now.
- The new object accessor is not a bean property.
- Forms tidy what is clearly a number, fix the clear slips a form may fix, and refuse the
  rest with the reason; machine interfaces never refuse because of format.
- **Forms fix clear slips (final review).** Until this revision a form refused anything
  that was not a number as typed. Now the browser, and the server behind it, apply the
  fixes that need nothing but the typed text (A, B, C, D, E, G, I and J) and show what
  changed. K stays off forms: it needs the record's country, and the person is there to
  type the number right. Overrule this and forms go back to refusing.
- An extension typed inside a number goes to the Ext box when the box is empty or agrees
  (final review). It was refused before.
- A label with no digits after it, typed on a form, is dropped, as the conversion drops
  it (final review).
- A value made only of zeros or `x` is a placeholder on every route, archived as
  "cleared" and not as a typo fix (final review). There is no fix F.
- Two fixes are never combined, a fix is never followed by adding an area code, and a
  value that two fixes read as different numbers is not fixed (final review).
- Unreadable text has one stated answer for every use (see "If the conversion did not
  run"), so a database that was never converted behaves as it does today.
- Everything new in `carlos-ctl` stays off beside a CARLOS that does not carry the
  manifest section; the two new commands that need it refuse and say why.
- One value out of the stored form at start makes the mapping passive until it is
  corrected (final review). No threshold decides how many are too many. Finding a record
  by number does not depend on the mapping.
- A value in an extension field that is not an extension is moved out like any other text
  (final review).
- **The pharmacy page still asks for a fax number, and the professional contact page for
  a work phone,** as today, on add and on edit. Those two rules are in the pages' own
  scripts only; the server and REST accept a blank value today and still will. Only the
  format rules go. You settled this on 2026-12-10: a pharmacy's fax stays as it is
  today. An earlier revision of this document said a pharmacy could be added without a
  fax; that was wrong.
- A fix the server makes on a posted form value is archived and listed, because nobody
  was shown it (final review). A fix the browser showed is not.
- A leftover at the end of a number (a label with no digits, a stray comma) is dropped by
  the reader on every route, a form included, and is not a second fix (final review).
  So `604=555-1234 loc` is fixed by A.
- Digits in brackets with no label (`604-555-1234 (22)`) are a note, not an extension.
- A typed `*` moves the tick, in the browser and on the server, and wins over a tick on
  another number. A post with two `*` is refused (final review).
- A value CARLOS itself writes into a number box is never treated as typed: the script
  ignores read-only boxes and events made by script (final review).
- A CDS phone whose area code element differs from the number's own area code keeps
  nothing (final review; since 2026-12-10 for any two area codes, not only two
  provinces). One whose area code element equals the number's own is one area code sent
  in two fields, and the number is read alone.
- A fax number keeps its extension (your call, option B). Mine within it: only the number
  is dialled, comparisons between fax numbers ignore the extension, and the sending page
  says the extension is not dialled.
- A note moves to the record's notes field on a line naming the number it came from. A
  number directly followed or preceded by more digits is not cut out of them: the whole
  value moves. Interactive forms refuse a note beside a number instead of moving it.
- On a record with no notes field the number is stored alone and the note is kept only in
  the archive and on the review page (your call).
- An extension label cut off with no digits (`ex`, `loc`) is dropped and listed, as a bare
  `ext` is. It is not moved as a note.
- A `*` moves to the stored preference, which you settled.
- Sending to a stored number that is a whole number is never stricter than today, and it
  is dialled with today's digits unless it carries an extension, which is no longer
  dialled. A fax number typed at send
  time is checked like any typed number, in the browser and on the server, by one rule
  on every path (final review). Today the rule depends on the path and the provider.
- The mapping never clears a value and never drops anything from one, and it changes
  nothing until a conversion is on record. After that, a readable value written past the
  entities is put in the stored form the next time its row is saved, with no archive row:
  it is not legacy data, and the number is provably the same.
- A value with the stored shape that the reader does not accept is shown as stored and
  listed. It is not rewritten.
- Digits after an extension label that are shaped like a telephone number are a second
  number, not an extension.
- A number that carries its own extension keeps it when the extension field is filled
  too. Nothing is merged.
- History columns, and form-record columns filled from a contact field, are widened to 40.
- `carlos-ctl demo-data` and the developer build run the conversion after they load,
  because they load numbers in legacy style after the migrations. The alternative is to
  ship the demo data already in the stored form and check that at build.
- Seven-digit numbers are completed only on a conversion run (`import-o19`, `db-migrate`
  on an adoption, `phone-convert`), only for phone fields, and only with an area code the
  operator typed. Never on a form. The clinic's `phoneprefix` is shown to the
  operator and never used by itself: its stock value is `905-`, so it cannot tell "this
  clinic is in 905" from "nobody set it".
- A patient with more than one `*` gets no preference set, and is listed, whether in
  legacy data or on a machine interface.
- A `*` typed after a patient's number ticks that number's check box. Without this call a
  typed `*` would be refused like any other character.
- A preference that points at a number later emptied is removed with it.
- Inside a `|`-separated clinic list an entry is converted in place, or emptied when it has
  no number; the entries are never removed, because the lists are read by position.
- Of two numbers in one field, the first is kept. A number that is joined to other digits
  (`021-913-6660`) is never cut out of them.
- A legacy inline extension on a patient's number stays with the number (`;ext=22`), even
  though the patient has an extension field. Moving it would take it off every printout
  that prints the phone. On a form with an extension box, an extension typed inside the number is moved to the
  box.
- RFC 3966 text (`tel:…`, `;ext=22`) is read as a number. Revision 8 refused it.
- Label spellings for an extension are ones the library reads (`ext`, `extn`, `extension`,
  `xt`, `xtn`, `x`, `#`) plus `poste`. `ex`, `local` and `loc` with digits after them, a
  bracketed extension and `Ext #` are read as typo fixes and logged; with no digits they
  are a cut-off label and are dropped.
- The nine typo fixes (A to E, G, I, J and K) are the whole list. A to E, G, J and K were
  each taken from values in the BC directory, I from the keypad standard for toll-free
  numbers at your request; each may add or remove only what its row allows. There is no
  F, H or L. Adding one later
  is a change to the case file and this list, not a judgement made at run time.
- **Fix K trusts the record's own country and the library's numbering plan together.**
  Neither alone is enough: `012369897961` is not read on a Canadian record, and a foreign
  record's value is read only as a valid number of that country.
- **Fix I is held to phone fields and refuses label words.** A wrong fax is a privacy
  breach, and a letter fax number is rare. The word list costs a real vanity number that
  spells a label (`1-877-WORK-NOW`): it moves out and is listed, which is the safe side.
- Canada's 310 numbers are stored and accepted as seven digits. Nothing else seven digits
  long is.
- The ten lab handlers that read only HL7's withdrawn number component are not changed
  here.
- The Master Record stops saving empty rows for the cell number and the two extensions.
- Archived originals are kept for good; there is no purge.
- Placeholders are cleared, not listed. Each is archived first.
- Short codes such as `911` in a number field are not a number: the field is emptied and
  `911` moves to the notes field, and is listed. `program.emergencyNumber` is free text and
  is not touched.
- Bare digits are never treated as a placeholder, except a value made only of zeros;
  other bare digits are moved out like other text. A
  clinic whose `phoneprefix` was bare digits (`604`) and whose staff left it in the phone
  box will find those as one grouped line on the review page, and a `Home phone as received: 604` line
  in each such patient's phone comment.
- No phone library in the browser; the server is the authority. The browser script
  mirrors the North American rules only, and is checked against the server's answers on
  every build (final review).
- Reference-directory defects shipped in CARLOS's seed data are listed, not hand-corrected,
  except the eleven with a clear public-source correction (owner, 2026-12-10). Those are
  applied by the conversion only where the stored value is still exactly the one checked,
  so a clinic's own edit always wins. Corrections that rest only on aggregator sites, or
  that would put in a different number rather than correct the one stored, are not made.
- `fax_config.faxNumber` stays ten digits because SRFax and the inbound match require it.
- The review page changes nothing.
- `DemographicExtService` is treated as a machine interface, because clinic eForms post to
  it.
- Records written after this change hold the readable form, not the stored form.

## What users will notice

1. Numbers look as they do today: `604-555-1234`. A number typed in any usual style is
   shown that way as soon as the user leaves the field.
2. Extensions read `ext. 123` everywhere; today they vary by screen.
3. A changed phone or fax value that is not a full number is flagged under the field as
   soon as the user leaves it, with what is wrong, and cannot be saved. A note typed
   beside a number is flagged with a pointer to the notes box. An extension typed inside
   a number lands in the Ext box where there is one.
4. Notes that were written beside a number in OSCAR 19 (`604-555-1234 (mom)`) are in the
   record's notes field after the import; on a patient, as the whole original
   (`Home phone as received: 604-555-1234 (mom)`),
   and are listed for administrators under "Notes moved".
5. A leading `1-` is no longer shown.
6. Searching by phone works whatever punctuation is typed.
7. A fax number can carry an extension, shown like any other (`604-555-1234 ext. 22`).
   Only the number is dialled, and the page says so when a fax is sent. Today the
   extension's digits are dialled as part of the number, or the fax is refused.
8. A number newly typed with a clear slip (`604=875-8223`, `ex 2`) is tidied as the user
   leaves the field, with a line saying what changed. One with a switchboard prefix
   (`9-604-…`), or too few or too many digits, is flagged and not saved. A value stored in OSCAR 19 with a clear typo (`604=875-8223`, `ex 2`,
   `0016044654911`) is fixed by the import and listed under "Typos fixed". One that cannot
   be fixed is not a number to CARLOS: after the import its field is empty and the text is
   in the record's notes field and on the review page. A fax value like that is no longer
   sent until someone types the number in.
9. The preferred number is chosen with a "Preferred" check box beside each of a patient's
   numbers on the Master Record. Typing `*` after a number still works and ticks the box.
   The `*` itself is never stored, shown or printed.
10. A record whose number was only a placeholder (`905-`, `N/A`) now behaves as having no
    number: a fallback number is used where one exists (the Rx header, the contact list),
    and the record drops out of fax pick-lists.
11. A report written in Query by Example or Report by Template that selects a number column
    shows it as `+16045551234`, and one that filters on the old text finds nothing. The
    review page lists the clinic's own templates that do this.
12. Phone sort order changes.
13. Seven-digit numbers that a conversion run completed are listed for a check, each with
    what it was. A seven-digit number typed on a form is flagged: the area code is needed.
14. Administrators have a page listing the values that are not numbers.
15. A provider's Rx phone and fax, and a pharmacy's numbers, take any usual style. A
    pharmacy still needs a fax number, as today.
16. A fax number typed when sending is checked as it is typed. Something that is not a
    whole number is flagged at once; today the cover page's own check passes any seven
    characters and the fax is refused later, or not, depending on the path.

## What outside systems will notice

- REST and SOAP send `604-555-1234` for a number, whatever style it was typed in, and
  `ext. 22` for an inline extension. A client that sends `(604) 555-1234` and later reads
  the record gets `604-555-1234`.
- REST and SOAP no longer carry a `*` inside a number. A patient's number sent with a `*`
  is stored without it and becomes the preferred one.
- Anything that reads the database directly sees E.164 with `;ext=`.
- The SOAP "updated since" feed does not report a patient because of the conversion.
- A number that was a placeholder is sent as empty.
- A number that had anything beside it is sent as the number alone, and a field that held
  no number is sent as empty; the text is in the record's notes field, which REST and SOAP
  already carry for patients (`phoneComment`).
- A REST or HL7 update that sends anything but one clean number has the number kept (or the
  field emptied) and the rest moved to the record's notes field, or, for a record with
  none, kept in the archive and listed.
- A REST update that omits a number or sends null still clears it, and so does an empty
  field in an HL7 update.
- SRFax is handed the same digits as today for every number that sends today, except a
  fax number written with an extension, which is now dialled without the extension's
  digits.
- FHIR output (the immunization submission) no longer carries a `*` inside a number; the
  preferred number has `rank` 1. An extension reads `ext. 22`.
- The prescription HL7 message carries the readable form, without a `*`.
- An HL7 patient or staff update that gives a number only in the structured components is
  stored. Today it clears the number.
- The CDS export writes the readable form in `phoneNumber` and an inline extension in
  `extension`. The legacy CDS 4 export sends ten digits where it sent eleven for a number
  stored with a leading `1`.

## One issue, three pull requests

**Issue.** Title: "Phone and fax numbers: stored as E.164, read through one object,
converted once". Type: Feature. It carries this design's goals, the field table,
the two "will notice" lists and the acceptance criteria below as its checklist. It closes
#7148 and refers to #852 and #3153 as follow-ups and to #7153 for the forward merge. Defects
found on the way that are not about format are filed separately (see the end).

**Pull request in `carlos`** (the large one), built as commits that each pass CI:

1. Library, the phone package (object, reader, adapters), case file, tests, lock file. No
   behaviour change.
2. Field list, mapping test, raw-reader list and their build tests.
3. Schema migration, grant lists, regenerated contract, descriptors, manifests and
   transition file.
4. The entity mapping, the key/value and XML stores, and the form checks at every listed
   writer; the shared browser script, its marker on every box, the generated entry file
   and its tool; the pages' own formatters and validators removed.
5. Using: fax, sender account, billing, search, extension joining, projections and JDBC
   readers, eForm variables, label templates, history popup, small readers; old helpers
   removed.
6. Preferred number: the stored preference, the Master Record check boxes, the eForm
   variable and the REST converter. Whatever is not the number: taking it out, and moving
   it on machine interfaces and the CDS import.
7. HL7 and FHIR output and the incoming HL7 reader.
8. CDS import and export, with the crosswalk re-review and the qualification run.
9. The conversion class, the archive, the Java migration, the manifest section that
   switches the import step on, and the raised `carlos-ctl` pin and `Depends` floor, so
   that no commit ships the switch without the tool that understands it. This is the
   commit that converts.
10. The review page.
11. Documentation: a new `docs/phone-numbers.md`, a `CLAUDE.md` section, release notes, the
    import runbook; the developer scripts; browser checks; the release line's coverage
    records and path bindings.

**Pull request in `carlos-ctl`** (small, though more than the last draft said): the host
method that runs the class; the import step; `--local-area-code`; the seven-digit count in
the dry run; the three changes to verification (the `post_copy` expectations with the
check of archived originals, covering the notes fields too, the count of added preference
and phone-comment rows, and the check for the merged `property` table); the report lines;
reading `phoneprefix` from the bundle's properties to show beside the seven-digit count;
running the class at the end
of `demo-data`; the `phone-convert` verb; the check at the end of `db-migrate`, and its
`--local-area-code`; and the dry-run counts and closing line of `db-baseline`. Merged and released first. Every new step, check, command and option stays off
until the marker that ships with CARLOS is there (see "Where it runs").

**Pull request in `carlos-podman`** (small): running the conversion class from its image
after its SQL migrations.

The topic branch in `carlos` is cut from `release/2026.08` and the PR goes back to it. (The
branch this document sits on was cut from `main`; the work does not continue on it.) The PR
description records the owner exception. It touches paths that trigger the CDS workflows, so
those run. Release-line chores:

- a coverage floor record for every changed Java source
  (`scripts/coverage/manage-coverage-floors.py`). The freshness check in
  `release-verification.yml` fails a pull request to `release/2026.08` that lacks one;
- a `pathBindings` entry (reason, tests, checks, workstream) in
  `docs/testing/release-2026.08-verification.json` for every changed production path
  (`scripts/ci/release-scope-audit.py`).

Maintainers forward-merge the release branch into `develop` afterwards. `develop` has SMS
and patient-portal phone code and columns that this work does not cover, and a `develop`
database that has already passed `V1.0.60` refuses migrations numbered `V1.0.59.71` and
`.72`: the runner and the start-up check both validate, neither allows out-of-order
migrations, and the migration README's answer for such a database is to rebuild it. So on
`develop` the two migrations need numbers in its own sequence. #7153 lists what to check
and must be settled before that merge. The field-list and mapping tests fail the build on `develop`
until its extra phone columns are classified, so the gap cannot be merged unnoticed.

Size: my estimate from the sweep counts is 210 to 280 files in `carlos` (about 25 form
pages carry the marker, most of them already touched for the form check), each needing its
coverage record and path binding. That is large for one review. The commit order and the
build-failing tests are what make it reviewable. Splitting it would mean a period where
some code expects the stored form and other code does not.

## Acceptance criteria

Rules and lists

- [ ] Every phone-like column in the physical schema contract is on the field list; the build
      fails when one is not.
- [ ] Every contact column on the list is mapped with the converter, by field, with a getter
      that returns the readable form; the build fails when one is not.
- [ ] Every source file found by the raw-reader scan is on the reviewed list.
- [ ] No class outside the phone package imports libphonenumber; the hand-written phone
      helpers are gone or reduced to a call, except the fax strip for unreadable text.
- [ ] Every case in the shared case file passes in Java, and every case marked as typed on
      a form passes in the browser-script test. Every example in this document is in the
      file, with the answer this document gives.
- [ ] For every example number the library has, in every region, that the stored form can
      hold, the readable form reads back as the same stored value, with and without an
      extension; and reading a stored value gives the same stored value. The examples the
      stored form cannot hold are listed in the case file as refused (one today).
- [ ] `310-1234` is accepted, stored as `+13101234`, shown as `310-1234`, and never
      completed with an area code.
- [ ] No accepted input produces a result whose digits differ from the digits typed, beyond
      the stated allowances; tested by generated inputs as well as the case file.
- [ ] Run over the BC directory, the Java conversion gives the counts under "How this was
      checked", by outcome and by fix, with area code 604 and with none (`bc_counts.py`
      in the prototype folder prints them).
- [ ] A stored value whose readable form does not read back (`+2505551234`,
      `+16045551234;ext=7785550000`) is shown as stored and is on the review page.
- [ ] Digits after an extension label that are shaped like a telephone number are refused,
      in a number and in an extension field. `, ext 22` and `; x22` are read.
- [ ] For every value of the stored shape, generated as well as listed, the getter does not
      fail and a copy through getter and setter is exact. A value of the stored shape that
      the reader does not accept is shown as stored.

The entity and saving

- [ ] For each mapped entity: a typed number is stored in the stored form; loading and
      committing writes nothing; posting back what was shown writes nothing; unreadable
      text survives an unrelated save unchanged.
- [ ] Each listed interactive writer: accepted styles save; a bad changed value is refused
      with the typed values kept and nothing saved; a fax can be cleared, except where
      its page requires one (the pharmacy page's fax, the professional contact page's
      work phone).
- [ ] Each listed writer: saving with every contact field untouched writes none of them,
      whatever legacy text they hold, including a field the form disables, the
      appointment-card fields shown from the older key, a provider with duplicate property
      rows, the health-care-team specialist editor, and `|`-separated clinic lists.
- [ ] Each listed form: emptying a field that holds a placeholder or other legacy text
      clears it, except a field its page requires.
- [ ] A pharmacy whose fax the conversion emptied asks for a fax number the next time it
      is edited.
- [ ] A Master Record save with the cell number and extensions untouched and empty creates
      no row for them, and the history popup shows no change for that save.
- [ ] The add-patient form saved with the home phone left at its prefill stores an empty
      phone, for the default prefix and for a bare-digit prefix.
- [ ] A REST read followed by a write of the same record changes no contact value. REST and
      HL7 updates never fail because of a phone's format. A REST update that omits a number
      or sends null, and an HL7 update with an empty field, clear it as they do today.
- [ ] JSON produced by serializing an entity directly has the same fields as before.
- [ ] A save that writes history rows records every contact field, written or not, with
      its stored value.
- [ ] REST and SOAP reads return the readable form for a number stored in each legacy
      style, and never a `*`.
- [ ] No JSP fails to translate: every JSP that reads a contact value is opened by a browser
      check or compiled by the `jspc` profile.
- [ ] With no conversion on record, loading and saving each mapped entity changes no
      contact value, whatever legacy text it holds. With one on record, a placeholder and
      a value ending in a bare extension label, written past the entity, survive a save
      unchanged, and a readable number written past the entity while the application is
      running is put in the stored form by the next save of its row.
- [ ] A posted value that differs from what was shown only by trimming, spaces or line
      breaks is treated as unchanged.
- [ ] On a database with a run record and one value written past the entities in another
      form, after a restart: converted numbers show in the readable form; a typed number
      is saved in the stored form; phone search and `getDemographicByNamePhoneEmail` find
      a converted patient from a typed number; saving the stray value's row for another
      reason leaves the value as it is; the review page gives the count. After the value
      is corrected on its form and the application restarted, the mapping is active.
- [ ] A history row written for a patient and for a provider whose number has a ten-digit
      extension, and for one whose number is from another country, holds the whole
      readable form. The same holds for each form-record column the field list marks as
      filled from a contact field.

Typing on a form

- [ ] On each page under "Every box that takes a number": a number typed in each usual
      style shows the readable form on leaving the field, saves, and shows the same after
      a reload; an extension typed inside a number lands in the Ext box where there is
      one, and is refused when the box holds other digits; a `*` ticks "Preferred" and
      clears the other two; each clear slip is fixed with its "Changed from" line; each
      flagged example shows its message, keeps what was typed, and stops the submit.
- [ ] The same saves with the script blocked give the same stored values, and the same
      refusals with the server's message (two `*` in one post apart).
- [ ] A field the user did not change is never rewritten or flagged by the script,
      whatever legacy text it holds, including one filled by AJAX after the page loaded.
- [ ] Over the generated entry file, the script never shows a number the Java reader reads
      differently from what was typed, and never flags a value the Java reader accepts on
      a form. The file equals its tool's output.
- [ ] No marked box has a `maxlength` under 40 (10 for an Ext box) or a `pattern`; every
      form control bound to a contact field carries the marker; no page defines or calls
      its own phone formatter or validator. The build fails otherwise. The patient's home
      and work boxes, whose limit is set as the page runs, take 40 characters in the
      browser check.
- [ ] A pharmacy's phone and fax accept every usual style, and its fax an extension. The
      pharmacy page stops a blank fax on add and on edit, as today, with a message that
      asks for a fax number; the server and the REST pharmacy service accept a blank
      one, as today. A format refusal by the server shows the server's message on that
      page. The professional contact page still asks for a work phone. A provider's Rx phone and Rx fax accept every
      usual style and can be cleared (#7148).
- [ ] On each page, a flagged value stops the save before any request is sent, whichever
      way the page saves (a submit button, a submit from script, AJAX); Cancel, Search
      and tab buttons still work with a flagged field on the page; the page's own
      confirmation is not shown for a save that is stopped; and a good save carries its
      CSRF token.
- [ ] A value written into a box by script (an autocomplete, the CPSO search) or by the
      server (the add-patient form opened from a lab's patient search) is shown in the
      readable form and is never flagged as if the user had typed it. A read-only box is
      never touched.
- [ ] A refusal by the server, on each listed writer with the script blocked, leaves the
      typed values in the form, or on the form the browser's Back returns to. No refusal
      shows the form filled from the stored row.
- [ ] A fix the server makes on a posted form value (`604=555-1234` with the script
      blocked; `0044 20 7946 0958` with it, which the browser leaves as typed) is
      archived with route "form" and is on the "Typos fixed" list. A fix the browser
      made adds no archive row. A fix to a fax number typed at send time adds none
      either, and the fax's record shows the number dialled.
- [ ] With the script blocked, a post with a `*` on one number and "Preferred" ticked on
      another sets the starred number as preferred, and a post with two `*` is refused.
- [ ] The messages under a field come from the message bundle, on every page, the eForm
      toolbar and the Administration shell included.
- [ ] A patient's home phone typed with a ten-digit extension, and one from another
      country, save from the add and edit forms and through REST; the server's length
      check does not refuse them.
- [ ] On the add-patient form: the prefill left alone saves an empty phone; seven digits
      typed after it save as a whole number; a whole number, or a number starting with
      `+`, typed after it (`905-416-555-1234`) is flagged on leaving the field and not
      saved, and the server refuses it with the same message with the script blocked.
- [ ] A fax number typed in each send-time place (the cover page's two boxes, the
      consultation form's box, the eForm toolbar's box, an eForm template's
      `otherFaxInput`, the resend prompt) is tidied and flagged like a fax field, in the
      browser, and refused by the server with the script blocked, on each of the three
      server paths (`Fax2Action`, `EctConsultationFormFax2Action`, the resend).
- [ ] On an eForm page, a flagged fax number in the toolbar stops Save and Fax, and Save
      works again as soon as the number is corrected, without a reload. One whole number in each usual style sends
      with the digits it sends with today. Every preset fax number in `eformbox` reads as
      one whole number, or is listed in the PR.
- [ ] An Ext box value that is not 1 to 10 digits is refused on a form. The same value in
      legacy data, or from a machine interface, empties the field and moves to the notes.
- [ ] `604=555-1234 ex 22` and `T: 604=555-1234` are not fixed on any route.
      `604=555-1234 loc` is fixed by A. `604-555-1234 ext`, `604-555-1234 loc` and
      `604-770-2208 ,` read as the number on every route, a form included.
- [ ] In an Ext box, `x22`, `ext. 22`, `ex 22`, `loc 22` and `(x22)` become `22` on every
      route.
- [ ] A typed number on a page that sets its own script policy (the eForm toolbar's fax
      box) is tidied, and the console logs no enforced policy violation (Struts' own
      policy header is report-only).
- [ ] A box on a shipped clinical form that CARLOS fills from a contact field shows the
      whole readable form of a number with a ten-digit extension.

Using

- [ ] A fax sent from a consultation, a prescription and an eForm uses the same sender
      account before and after the conversion, for a sender number stored in each legacy
      style.
- [ ] Every fax destination that produces dial digits today produces the same dial digits,
      checked over the BC directory fax values and the preset numbers in `eformbox`,
      except a value written with an extension (two in the directory), which is dialled
      as the number alone.
- [ ] A fax field typed or stored as `604-555-1234 x22` stores `+16045551234;ext=22`, shows
      `604-555-1234 ext. 22`, is sent to the SRFax service as `16045551234`, selects the same sender account
      as the number without the extension, and the sending page says the extension is not
      dialled.
- [ ] The existing fax and WCB tests pass unchanged, or each changed expectation is listed
      with its reason.
- [ ] An eForm that prints `phone`, `phone2`, `cell`, `clinic_phone`, `clinic_fax`,
      `doctor_fax` and each of the other marked variables shows `NNN-NNN-NNNN` for a number
      that was `NNN-NNN-NNNN` before. `preferredPhone` returns the preferred number, for
      each of home, work and cell, and falls back as today when there is no preference.
- [ ] The `label` variable prints both numbers in the readable form, and the two
      multi-site list variables print each site's number in the readable form, extension
      included.
- [ ] The six shipped label templates print the readable form.
- [ ] Every form-record class that prefills from `demographic` shows the readable form.
- [ ] Each other listed reader of a projection or of JDBC shows the readable form:
      `BillingmasterDAO`, `OscarAppointmentDaoImpl` with `ScheduleService`,
      `CdsExportPrintedFormReadDao` and the demographic report tool.
- [ ] Phone search finds a patient from `6045551234`, `604-555-1234` and `(604) 555-1234`,
      at every listed entry point, and finds a patient whose number is unreadable text by
      its digits. A term with no digits matches nothing by number.
- [ ] `provider.comments`: `SxmlMisc`, `RxProviderData` and the `apconfig.xml` fax lookup
      return the right value after conversion, and every other tag is byte-identical.
- [ ] FHIR `Patient`, `Practitioner` and `Organization` output: a number is sent in the
      readable form with no `*`; the preferred number, and only that one, has `rank` 1;
      unreadable text is sent unchanged; an empty value is sent as today. The existing FHIR
      tests pass unchanged, or each changed expectation is listed with its reason.
- [ ] The prescription HL7 message carries the patient's and the clinic's numbers in
      component 12 in the readable form.
- [ ] An incoming HL7 patient or staff update with the number in components 5 to 8, or in
      component 12, and component 1 empty stores that number. With component 1 present it
      behaves as today. With all of them empty it clears the number as today.
- [ ] The Master Record's "Preferred" check boxes save and show the preference, and at most
      one is ticked, on the Master Record and on the add-patient form. A typed `*` ticks
      the box and is not stored in the number. Emptying the preferred number removes the
      preference.
- [ ] A REST update and an HL7 patient update that send one number with a `*` store the
      number without it and set the preference. With two, both numbers are stored without
      the `*`, no preference is set, and the patient is listed.
- [ ] After every check has run, no stored value that is a number contains a `*`.
- [ ] A patient whose number carries its own extension, and whose extension field holds a
      different one, keeps both after the conversion and is listed.

Conversion and archive

- [ ] On fresh ON and BC MariaDB databases loaded with every kind of legacy value: after the
      migration, no contact value remains that the conversion could convert; applying the
      migrations again changes nothing.
- [ ] Every changed value has its original in `phone_number_original`, written in the same
      transaction; every value it took something out of has its own row, and each notes
      field that received text has one "note added" row for the run; the counts in the
      report agree with the table.
- [ ] After the conversion, every contact value in the database is empty or in the stored
      form, except values of the stored shape that the reader does not accept.
- [ ] A run interrupted part way leaves no converted value without its original, and
      completes when run again. On MariaDB the failed migration is cleared with
      `carlos-ctl db-repair` and `db-migrate` then completes it.
- [ ] After a run, the only differences in a contact table are the contact values, the
      notes fields that received text, and the preference and phone-comment rows the run
      recorded adding. In
      particular `lastUpdateDate`, `lastUpdateUser`, `Contact.updateDate`,
      `pharmacyInfo.addDate` and `demographicExt.date_time` are unchanged, and no history
      row was written.
- [ ] The roster "as of" report returns the same patients before and after a run.
- [ ] No value is cut off, on the packaged (non-strict) database.
- [ ] No short code is cleared or rewritten; no bare-digit value is treated as a
      placeholder, except one made only of zeros.
- [ ] A `|`-separated clinic list keeps its number of entries and its separators.
- [ ] A legacy `604-555-1234 (mom)` on a patient ends as `+16045551234` with
      `Home phone as received: 604-555-1234 (mom)` on its own line in the phone comment, any earlier comment kept, and
      both originals archived. On a contact, specialist, pharmacy and institution the note
      goes to that record's notes field. On a record with no notes field (a referral
      doctor, a site) the number is stored in the stored form, the note is in the archive,
      and it is on the "Notes not kept on the record" list. Each moved note is on the
      "Notes moved" list.
- [ ] A REST or HL7 update that moves text out of a number field writes an archive row
      with the value as sent; the application log for it names the table and field only.
- [ ] A REST and an HL7 update that send `604=875-8223` store `+16048758223`, write an
      archive row of kind "typo fixed" with the value as sent, and are on the "Typos
      fixed" list.
- [ ] A patient's home phone sent as `604-555-1234 x22`: by REST and HL7 it is stored as
      `+16045551234;ext=22` and the extension field is untouched; by a CDS chart with no
      `extension` element it is stored as `+16045551234` with `22` in the extension
      field; by a CDS chart whose `extension` element is `201`, both are kept where they
      were sent and the patient is listed.
- [ ] Every example under "Taking out what is not the number" gives the stated result in
      Java, including two numbers, text with no number, a seven-digit number with a note,
      and digits in brackets with no label. Typed on a form, each is flagged and not
      taken apart.
- [ ] A REST and an HL7 patient update that send a number with a note store the number and
      add the note to the phone comment, after any comment the same request sets.
- [ ] The import's verification passes with notes moved: the notes fields are checked, not
      excused, and the added `phoneComment` rows are counted.
- [ ] A legacy `604-555-1234*` ends as `+16045551234`, with its original archived and a
      preference row for that field, when it was the patient's only marked number. With
      more than one, the numbers are converted, no preference is set and the patient is
      listed.
- [ ] Within a run there is exactly one archive row per column value, also for
      `provider.comments` with several number tags and for a `|`-separated list, and one
      "note added" row for a phone comment that received three lines.
- [ ] A value of the stored shape that the reader does not accept (`+2505551234`) is
      archived as "left", unchanged, and on the review page.
- [ ] With an area code given, a seven-digit phone value is completed, archived as
      "completed" and listed; a seven-digit fax value, and every seven-digit value when no
      area code is given, empties its field and moves to the notes field.
- [ ] Every example in the "Fixing clear typos" table gives the stated number, is archived
      as "typo fixed" with its fix, and is on the "Typos fixed" list. Every example under
      "Not fixed" is not fixed. No fix adds or removes anything but what its row in the
      second table allows, and no value that two fixes read as different numbers is
      fixed; both tested over generated inputs.
- [ ] Fix I: `1 888 80-AROGA` and `1-800-FLOWERS x22` become `+18888027642` and
      `+18003569377;ext=22`, archived with their letters; for a patient's home phone the
      phone comment gains `Home phone as received: 1 888 80-AROGA`. `604-555 CELL`,
      `604-555-HOME`, `1-800-555-HOME`, `1-8OO-555-1234`, `1-800-MICROSOFT` and
      `1-800-FLOWERS` in a fax field are not fixed. Over the BC directory, fix I is used
      on `1 888 80-AROGA` only.
- [ ] Fix J: `6049883131-4500` and `6046697153 212226` in a phone field become
      `+16049883131;ext=4500` and `+16046697153;ext=212226`; `604875411168227` and
      `6045551234 5` are not fixed. In a fax field, `604-555-1234-22` (fix C) and
      `6045551234-4500` (fix J) become `+16045551234;ext=22` and `+16045551234;ext=4500`.
      With an area code given, `555=1234` is emptied and moved out, and `T: 555-1234`
      is completed with `T:` moved out (archived as "text moved", not as a typo fix).
      `T: 604=555-1234` keeps nothing, with or without an area code. `No phone`, `Not applicable` and `Not available` are cleared as placeholders.
      Over the BC directory these change exactly six values: the two fix J numbers and
      the four placeholder phrases.
- [ ] Each entry in "Corrections from public sources" is applied on a fresh BC install:
      the field holds the corrected number, the archive row is "corrected" with its
      source, and the review page lists it. A row whose value was edited first is left
      alone. On an ON install, which has none of these rows, the run reports no
      correction. The build fails for an entry with no source, one
      not in the stored form, or one whose stored value the rules would already keep.
- [ ] Fix K: each example in the table gives the stated number when the record states that
      country, and is not fixed on a record with no country or a Canadian one.
      `012369897961` on a Vancouver record is not fixed. Over the BC directory K fixes
      exactly the 10 values listed under the fix tables.
- [ ] No value with two area codes is fixed: `250-778-716-8990`, `905-416-555-1234`,
      `905-905-555-1234`, `604604-555-1234`, `902-782-555-0123` and `604-416-555-1234` are
      refused on a form with the message for the wrong number of digits, and on the
      conversion, a machine interface and the CDS import empty the field and move all of
      the text out, archived and listed. Over the BC directory, `250-778-716-8990` is
      emptied.
- [ ] CDS import: a `PhoneNumber` sent as `areaCode` 416 and `number` `416-555-1234` stores
      `+14165551234`; `areaCode` 905 and `number` `416-555-1234`, `areaCode` 604 and
      `number` `416-555-1234`, and `areaCode` 604 and `number`
      `555-123`, keep nothing in the field, and the
      text sent goes to the patient's phone comment as an "as received" line, or to the
      contact's notes after the note the chart sent. No phone sent in a chart is left only
      in the import's ledger.
- [ ] CDS import: a patient whose address subdivision code is `GB-WIL` and whose home
      phone is sent as `44-1249 782204` stores `+441249782204` and gets an "as received"
      line; the import notice names fix K and not the value.
- [ ] Every example under "Taking out what is not the number" gives the stated result:
      `604-555-1234 or 778-555-0000` keeps the first; `021-913-6660` (on a record with no
      country), `6040-870-3277`, `604-555-1234 5`, `604-555-1234 7785550000` and
      `+604-555-1234` empty the field; no kept number is cut out of a longer run of digits or completed
      from digits that sat beside other digits.
- [ ] The widening migration leaves a column that is already 32 or wider untouched, and no
      InnoDB table is rebuilt. A contact table created as MyISAM is InnoDB afterwards and
      is converted like the others.
- [ ] No legacy value is skipped because of its shape: `+6045551234` in a column is
      archived as "noted" and listed under "Worth a look".
- [ ] A second run of the conversion changes no value and adds no archive row.

Routes

- [ ] The install test (`scripts/deb-upgrade-verify.sh`) from beta 10 with mixed phone
      formats ends with converted data, archived originals, the service started, and the
      packaged log audit passing. Nobody ran a command.
- [ ] An `import-o19` run over a fixture dump with mixed phone formats ends with converted
      data and archived originals; the import's verification passes with no patient table
      excused from the value check; every archived original equals the value in the staged
      dump; no archive row from before the import remains for a replaced table; the row
      count accepts exactly the preference and phone-comment rows the step added; and `property` is checked,
      not excused.
- [ ] An import interrupted after the conversion step has committed, and then resumed,
      ends with the same archive rows as an uninterrupted one.
- [ ] `carlos-ctl demo-data` ends with every demo number empty or in the stored form.
- [ ] An OSCAR 19 fixture database adopted in place over a history that already records
      `V1.0.59.72` ends `db-migrate` successfully with a warning that gives counts by
      table and field, no value, and names `carlos-ctl phone-convert`. The application
      starts, rewrites no stored number on save, and the review page and Administration
      menu give the count. After `carlos-ctl phone-convert` the check finds nothing, the
      data is converted with its originals archived, and the warning is gone.
- [ ] `carlos-ctl phone-convert` refuses while the service runs or a migration is pending;
      its dry run changes nothing; run a second time, it changes nothing. With
      `--local-area-code 604` it completes seven-digit phone values, archives each as
      "completed" and lists them.
- [ ] The same OSCAR 19 fixture dump, with the same area code, ends with the same contact
      values, notes moves, "as received" lines and preference rows whether it came in by
      `import-o19` or by in-place adoption.
- [ ] A whole number left behind OSCAR 19's add-patient prefill (`905-604-555-1234` or
      `905-416-555-1234` in a patient's home phone) is not fixed, whatever the clinic's
      `phoneprefix`: the field is emptied, the text is in the phone comment's "as
      received" line, archived and listed.
- [ ] The dry runs of `import-o19`, `db-baseline` and `phone-convert` report counts per fix
      and per archive kind, and no value appears in their output.
- [ ] The import's dry run reports the count of seven-digit numbers and the clinic's
      `phoneprefix`. The count comes from the conversion class and changes nothing.
- [ ] A newer `carlos-ctl` with a CARLOS release that lacks the manifest section runs
      `import-o19`, `db-migrate`, `db-baseline` and `demo-data` exactly as before, and
      `phone-convert` and `--local-area-code` refuse with a message that says why.
- [ ] The devcontainer ends its build with converted demo data, and a developer reset
      leaves no stale archive row.
- [ ] A `carlos-podman` database that has had the SQL migrations applied and the conversion
      run from its image ends with converted data and archived originals.
- [ ] On a database that was never converted the application starts and serves, numbers
      show as stored, and the review page says no conversion is on record. A fax to a
      stored number is dialled with today's digits; the sender account is chosen as today
      or better; WCB and Teleplan output is byte-identical; `preferredPhone` and the REST
      contact converter return the starred number; the CDS export writes the stored
      text.
- [ ] The review page's "To review" list holds, live, the contact values that are not
      empty and not in the stored form, and the values of the stored shape that the
      reader does not accept, and no others. A value corrected since is not shown. Rows
      marked deleted appear only with "Include deleted records" ticked. Marking a list
      seen changes no data.
- [ ] Each "Worth a look" list holds the fixture values made for it: an unrecognised
      range, a plain `+` number that also reads as North American, a patient with two
      marked numbers, a patient whose number and extension field hold different
      extensions, an original ending in a label with no digits, and an original that
      filled its column and ended in an extension.
- [ ] A record whose only number was a placeholder uses its fallback number where one
      exists (the Rx header, the contact list) and is not offered in fax pick-lists.
- [ ] A provider whose `faxnumber` rows held one number in different styles is offered
      after the conversion, and a sender number stored as `1-604-…` or with dots
      preselects its account. Both are listed in the PR as changes.
- [ ] A Query by Example query that selects a number column returns the stored form, and
      a list sorted by phone is in stored-form order.
- [ ] A report template, a saved query and an eForm seeded with SQL that names a contact
      column are each listed on the review page after the conversion.
- [ ] The review page is refused without administrator read access; patient values on it
      are hidden without read access to patient records; opening it is logged.
- [ ] Query by Example and Report by Template cannot read `phone_number_original`.
- [ ] After the browser and API checks have run, every contact value in the database is
      empty, in the stored form, or one a test entered as unreadable text on purpose.
- [ ] The conversion's run time, the review page's load time and the time the check takes
      when the application starts are measured on a synthetic database with 5,000–15,000 patients, as approved by the owner
      and recorded in the PR.

CDS

- [ ] After the OSCAR 19 import, a patient whose home phone was `604=875-8223`, whose work
      phone was `555-1234` (area code 604 given) and whose cell was `unlisted` has one
      "as received" line for each in the phone comment, after any comment OSCAR 19 held; a
      patient whose numbers differed only in formatting or were placeholders gains none;
      the import's value check passes with the comment checked.
- [ ] A CDS import of a chart whose home phone is `604=875-8223`, whose work phone is
      `604-555-1234 (mom)` and whose cell is `unlisted` stores `+16048758223`,
      `+16045551234` and nothing; the phone comment gains one "as received" line for each,
      with the whole original, after any comment the chart carried; each has an import
      notice and an archive row. A chart whose numbers differ only in formatting gains no
      line. An export of that chart right after the import reports no phone or comment
      as edited in CARLOS.
- [ ] After a CDS import of fixtures holding phones in every legacy style and both input
      shapes, every stored number is in the stored form or empty, every value something was
      taken out of has an import notice and an archive row, and every source value is in
      the import's ledger as sent.
- [ ] An export of an untouched imported chart re-emits its original phone elements; an
      export after a number was edited in CARLOS emits the edited number in the readable
      form with its extension in the `extension` element.
- [ ] A value that does not fit the schema's lengths is carried in the native record, never
      cut.
- [ ] `scripts/cds-spec-crosswalk.py --check` passes after re-review; the schema contract
      and the export's source descriptors are regenerated; a CDS export succeeds on a
      migrated database.
- [ ] The native tier passes on fresh ON and BC MariaDB, and the packaged-WAR check passes.

## Risks

| Risk | Handling |
|---|---|
| The conversion changes a number | Thirteen rules; digits, grouping and ambiguity must all hold or nothing is written. Tested by the case file and generated inputs. Every original is archived, and the import's own value check compares each archived original with the staged dump. The eleven public-source corrections are a reviewed list, applied only to the exact value that was checked. |
| A moved note was a caution about that number | Every moved note is listed under "Notes moved"; the patient's phone comment sits beside the numbers on the Master Record; both originals are archived. The caution no longer prints with the number, which you accepted with decision 3. On a record with no notes field the note is on the review page and in the archive only. |
| A completed seven-digit number is wrong | Only when the operator supplies the area code; phone fields only; each one archived and listed for a check. |
| A place that reads the column directly is missed | It shows `+16045551234` to a user: visible, and not wrong. The raw-reader list fails the build for what a scan can see. |
| A place that manipulates the readable text is missed | It behaves as it does today for a North American number, because the getter returns the same text as today. |
| A JSP or a serializer breaks on a changed type | No type changes: getters stay `String`, and the new accessor is not a bean property. Every JSP that reads a contact value is opened or compiled in CI. |
| The round trip from the readable form fails for some number | Tested over every region's example numbers in the build. A value whose readable form does not read back is shown as stored and listed, so nothing is rewritten. |
| An adopted database keeps legacy numbers because its history already records the migration | The check at the end of `db-migrate` and at start finds them and names `carlos-ctl phone-convert`; until it runs, the application rewrites no stored number. |
| Fix I turns a note into a number | Toll-free area codes only, letters only in the last seven, exactly seven of them, no label words, phone fields only. `604-555 CELL` and `1-800-555-HOME` stay refused. |
| A value with two area codes is read as the wrong number | No fix reads it (owner, 2026-12-10). A form refuses it; every other route empties the field and moves all of the text out, archived and listed. |
| A route runs without the conversion | The application behaves as today, rewrites no stored number by itself, and the review page shows every number and says no conversion is on record. |
| The mapping rewrites a value nobody archived | It changes nothing until a conversion is on record, and never clears or drops. Tested for every mapped entity. |
| A history row or a form record cuts a number off | The columns filled from a contact field are widened to 40, and the build fails for one that is not. |
| The import's verification cannot pass with the conversion in it | The `carlos-ctl` change tells each of the three checks what the step did. This was read, not run; it is the first thing to prove in that PR. |
| The package update converts with no backup taken by the package | True of every migration today. Every changed value's original is archived in the same transaction. The release notes say to back up first, as they do now. |
| A long conversion delays the update | Measured on 5,000–15,000 synthetic patients before release. It runs once per database on the normal routes. |
| The migration fails part way | Its changes roll back, the service stays stopped, and the operator is told what to run: `carlos-ctl db-repair`, then `carlos-ctl db-migrate`. Run on MariaDB 10.11. The post-install hint names only `db-migrate` today; it is extended. |
| The CDS change disturbs a qualified import or export | It is in the PR with its re-review and its qualification on the native tier and the packaged WAR. No CDS-imported chart exists to protect. |
| A typo fix reads the wrong number | Nine fixes only, each tied to a pattern seen in the data or to the keypad standard for toll-free numbers (I); none reads a value with two area codes; each may add or remove only what its row allows; two are never combined, and a value two fixes read differently is not fixed; every use on stored or received data is archived and listed under "Typos fixed". |
| The browser shows one number and the server stores another | The script only writes the readable form of a number it has read, which reads back as the same stored value. The generated entry file is run on both sides in the build. The server reads every posted value again. |
| The script flags a number the server would take | Tested over the same file. A flag only ever stops a field the user changed. |
| A page is missed and keeps its own rule, or its own limit | The build fails for a contact control without the marker, for a `maxlength` under 40, and for a removed formatter or validator that reappears. |
| A page saves in a way the script does not catch | The server refuses the same value with the same message, and the typed values survive the refusal. The browser check on each page proves the save is stopped before a request is sent. |
| The script's hooks collide with others on the same page | The patched CSRFGuard client and the eForm toolbar wrap the same submit method, and four scripts listen for submit in the capture phase. Every wrap calls the function it found. On an eForm page the toolbar calls the check before it marks the form as submitting. The browser check proves on each page that a flagged value never reaches the server, that a good save carries its token, and that Save still works after a refusal. |
| One stray value makes the mapping passive | Deliberate, and visible: the count is on the review page, in the Administration menu and in the log. Typed numbers, display, search and lookups do not depend on the mapping. Correcting the value ends it. |
| Someone takes a fax number's extension to mean the fax reaches that extension | Only the number is dialled, because SRFax has no way to dial an extension. The sending page says so. Today the same value is dialled as a wrong number. |
| A fax that sends today stops sending | Accepted with decision 3: a fax value that is not a full number, even after the typo fixes, is emptied. In the BC directory the fixes turn the two fax values that looked like real numbers (`604=875-8223`, `250-782_6360`) into numbers; fix K turns four more into numbers (two in South Africa, one in Hong Kong, one in the United Kingdom); 9 fax values are still emptied, and none of them is a number that sends today: too short, too long, seven digits, or an email address. Each is on the review page marked "emptied", with its text, and in the archive. Every value that is a full number sends with the same digits as today, tested over the directory and the preset fax numbers. |
| A number someone needs is no longer in the field | A seven-digit number with no area code, a second number, or a number typed with a stray character moves to the notes field (or the archive) and is listed. It is not dialled or faxed from there. |
| A clinic's own report or eForm SQL silently returns nothing | Found by the conversion and listed on the review page. |
| Library data goes stale | Range recognition never refuses. The stored form does not depend on the library's formatter. Raising the version is a named chore. |
| Three repositories must land in order | `carlos-ctl` first, inert until the manifest asks; then `carlos` with the raised pin and floor; `carlos-podman` beside it. |
| The PR is too large to review well | Ordered commits; build-failing lists. |
| A receiver objects to the changed HL7 or FHIR output | Decision 6. A well-kept number goes out as it does today. The receiving guide is read first. |
| A feature lands on a release branch | Settled by you, recorded as an owner exception. No published migration is edited. |
| The forward merge meets phone code this work never saw | #7153, to be settled before the merge. |

## Left to the builder

Package and class names beyond `PhoneNumber` and `PhoneNumberConversion`; the exact API;
the columns and indexes of the archive table; how the eForm variable definitions are marked; how the label templates get the
readable form; which occurrence to splice if a tag appears twice in `provider.comments`
(the first is the one the readers were seen to use); the messages' wording; the privilege
objects for the review page (`_admin` read and `_demographic` read are the starting point);
how the raw-reader test scans sources (`PatientLetterArchitectureUnitTest` is a model); how
the search matches digits inside unreadable text; how the area code of a number outside
North America is taken from the library; the name and shape of the manifest section and of
the import option; where the chore of raising the library's version is written down; the
exact control for the preference (check boxes of which one may be ticked, as described, or
another control that does the same); which provider the conversion's preference rows are
attributed to; where the run record is kept and how the application learns at start that
one exists; how `apconfig.xml` marks a column and returns a list; the browser script's file and
attribute names, its messages' wording, and how the pharmacy page's AJAX save shows the
server's message; the generator for the entry file; and the case file itself, written
from this document's examples.

The prototype scripts that produced the counts in this document are kept beside it as a
reference (owner, 2026-12-10), in
`docs/superpowers/specs/2026-12-10-phone-number-normalization-prototype/`. They are
throwaway code, not a start on the product. `bc_counts.py` there prints the BC directory
counts this document gives. Its README lists where the prototype differs from this text;
this text decides.

To verify first, because the design rests on them or they could not be checked here:

- that the Flyway runner can hand `--local-area-code` to the Java migration (a Flyway
  placeholder is the first thing to try on 13.12.0);
- what the guide for Ontario's immunization repository prescribes for a telephone value,
  and that it does not exclude `rank` (the DHIR point-of-care FHIR guide, v4.0.3). If it
  names a format, that interface sends that format;
- that MariaDB 11.8 behaves as 10.11.14 did in the three runs: the converter on query
  parameters and literals, a failed Java migration rolling back its changes and being
  cleared by a repair, and widening a `varchar` without a rebuild. Also that
  `carlos-ctl db-repair` does what Flyway's `repair` did in the run;
- whether an adopted OSCAR 19 database really has contact tables in MyISAM. The design
  converts them either way; on MariaDB 10.11 the in-place widening fails on a MyISAM
  table (run), which is why the migration does not demand it;
- what `sql_mode` the migration's connection ends up with. `carlos-ctl` gives the runner
  a URL without the application's `jdbcCompliantTruncation=false`, and the run here with
  a plain URL was strict. The conversion is written to depend on neither;
- that every JSP reading a contact value still translates (none was compiled);
- that the shared script loads and runs on the eForm page under its script policy
  (`EFormContentSecurityPolicy.RENDERED_FORM`), where the toolbar's fax box is. The
  policy allows scripts from CARLOS's own origin (read, not run);
- which boxes on shipped clinical forms CARLOS fills from a contact field. Four forms limit
  such boxes to 15 to 30 characters (`formbchppg1.jsp`, `formMentalHealthForm1.jsp`,
  `formDischargeSummary.jsp`, `formbcinr.jsp`); the clinical forms were scanned, not read
  one by one;
- that the browser rules agree with the Java reader on the Ext boxes, the zeros
  placeholder and a cut-off label, which the throwaway script did not cover;
- three rules that are in this text and not in the prototype: fix B's spellings in an
  extension field (`ex 22`, `(x22)`); the log of a fix the server makes on a form post;
  and `555-1234 loc` with an area code given, which the text completes (the leftover is
  dropped first) where the prototype moved `loc` out as a note;
- that the script's wrap of `HTMLFormElement.prototype.submit` works together with the
  patched CSRFGuard client's and the eForm toolbar's, and its capture-phase listener
  with `carlosCsrfForm.js` and the three other scripts that listen the same way. All of
  it was read from source; no browser was run;
- whether shipped eForm templates carry a visible `otherFaxInput` (the templates are
  data and were not read);
- every save that never submits a form, so each can call the script's check. The sweep
  found the pharmacy page, the "add recipient" buttons and the resend prompt; it was a
  sweep, not a proof;
- that every preset fax number in `eformbox` reads as one whole number;
- how the CDS import writes the phone comment today (it was not found among the import's
  writers), and how the export treats it, so the added "as received" lines are carried in
  the prepared values and are not reported as edits;
- that the import's pristine check, its merge checks and the manifest generator accept a
  non-empty `phone_number_original` and seed rows already converted by the migration (read
  as row counts only, not run);
- that the import's `post_copy` mechanism can express "the archived original, where there
  is one" for a key/value row and for a whole-column store (read for one existing use,
  the `document` table);
- how `carlos-podman` should run the class from its image (its repository was read only
  in part);
- which of the narrow form-record columns CARLOS fills from a contact field. 29 in the
  Ontario schema and 31 in the BC one are candidates by name and width; a reviewer pointed
  at two, and I traced none of them. Also that widening them does not push a form table
  past MariaDB's row size;
- whether the REST patient record already carries every `demographicExt` key in its
  `extras` list, and so carries the preference. If it does not, a REST client cannot read
  the preference and a field is needed;
- that no REST, SOAP or CDS length limit is shorter than the longest readable form (36
  characters);
- that the import's dry run has the staged dump and the deployed application to hand, so
  the conversion class can count there, and that the class can read an OSCAR 19 schema
  that lacks CARLOS's newer columns;
- that the merge check can be given an expectation the way the copy check can (it has no
  such parameter today), and that an older `carlos-ctl` ignores a manifest section it does
  not know;
- whether a migration in Java trips any tool that assumes every migration is a `.sql` file.
  Seen to read only `.sql` files: `scripts/schema-contract.py` (the contract's migration
  hash and its comparison with the WAR), `scripts/ci/cds_war_manifest.py`, and
  `CdsExportImplementationIdentityService`. Not read: the merge-order list, the README
  list and the manifest generator;
- whether any reader depends on an empty `demo_cell`, `hPhoneExt` or `wPhoneExt` row
  existing;
- what the WCB and Teleplan formats require for a number outside North America, and
  whether they reject an extension they are already being sent;
- how often fixed-width boxes in `eformbox` templates overflow when a number that was
  `6045551234` prints as `604-555-1234`, or one with an inline extension prints with
  `ext.` (nothing was rendered);
- that a request really omits a disabled Master Record phone box, which today would wipe the
  number, and that the fix under "Saving" covers it;
- what HL7 v2.6's own chapter says of component 12 (v2.5's table and the current standard
  were read).

## Defects found on the way

Fixed here because this work rewrites the code:

- `preferredPhone` returns the home number when the work number is marked.
- `demographicsearchresults.jsp:496` shows a ten-character phone as `NNN-NNNNNNN`.
- `checkPhone` has an extension branch that can never match, and lets a short extension
  through into the digits that are dialled.
- `formatPhoneNum` rewrites any ten digits: `555-1234 x123` becomes `555-123-4123`.
- A fax number typed at send time is checked by three different rules, depending on the
  page it is typed on; the cover page's own check passes any seven characters.
- The pharmacy page's fax check counts characters after taking out `-` only, so a fax
  typed with brackets or spaces is refused.
- The provider add page limits the work phone to 20 characters; the edit page allows 50.
- The add-patient form saves its `905-` prefill as the phone when nothing is typed.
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
  save.
- Incoming HL7 patient and staff updates read only the number component HL7 withdrew, so a
  sender that uses the structured components clears the stored number.
- The CDS import does not store a patient's or a pharmacy's number over 20 characters,
  and the CDS export writes an inline extension inside the number text.
- History rows and several form records keep a copy of a number in a column narrower than
  the number's own column, so a long value is cut off there today.
- Two eForm variables remove every `;` from a site's number before joining the list.

To file separately: `CoverPage.jsp` builds its recipients' JSON by joining strings; the
legacy CDS 4 export (`DemographicExportAction42Action`) cuts an extension to five
characters without saying so; SOAP `DemographicTransfer.phone2` overwrites `phone` (in
`DemographicTransfer` and `DemographicTransfer2`); FHIR
`FhirUtils.getContactPointBySystem` returns the last telecom of any type, where it should
choose by `use` and `rank`; the ten lab handlers show a patient's phone only from the HL7
component withdrawn in v2.6; `HL7CreateFile` and the well-baby FHIR builder (`BIS`) have no
caller; WCB correction reads the work phone where the WCB view reads the home phone;
`DemographicAddRecord2Action` saves the patient row and its ext rows in separate
transactions, and its history rows take the raw request values; the provider form escapes
`&`, `<` and `>` in `comments` again on every save; HL7 patient updates and the REST
pharmacy service have no length check; `EctConAddSpecialist2Action` has no stale-form check;
`ProgramTo1` declares phone and fax but its converter never fills them; `CLAUDE.md` places
the BC specialist and pharmacy catalogues in `V1.0.2` when they are in `V1.0.6`, and gives
Hibernate as 7.2.7 when the release manages 7.4.14; `docs/database-schema-management.md` is
reported to describe the package as running a bundled Flyway command line and
`updates/*.sql`, which the maintainer scripts do not do (not re-read by me); `V1.0.59.68`
is reserved for PR #6291 while `.69` and `.70` have shipped, so it will arrive below the
highest applied version on every database already past it (a reviewer's point, not
re-read by me).

## Sources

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
[E.123](https://en.wikipedia.org/wiki/E.123) and [E.164](https://en.wikipedia.org/wiki/E.164)
(summaries, not the ITU's text);
[RFC 3966](https://www.rfc-editor.org/rfc/rfc3966.txt);
the [Ontario eReferral FHIR guide](https://simplifier.net/guide/eReferral-Ontario/ConformanceRules);
ten-digit dialling: [CRTC 2022-234](https://www.crtc.gc.ca/eng/archive/2022/2022-234.htm),
[CRTC 2023-88](https://crtc.gc.ca/eng/archive/2023/2023-88.htm) and
[CRTC 2023-141](https://crtc.gc.ca/eng/archive/2023/2023-141.htm) (read through search
results; they name the remaining exceptions, area code 867 outside Yellowknife and area
code 506);
the [SRFax Queue_Fax interface](https://www.srfax.com/api-page/queue_fax/);
the public-source corrections: the links in that table, with
[HealthLinkBC: Arbutus Family Medicine](https://www.healthlinkbc.ca/clinic/arbutus-family-medicine),
[Pathways: Westside Medical Associates](https://pathwaysmedicalcare.ca/clinic/westside-medical-associates/),
[Northern Health: Fort St. James](https://northernhealth.ca/node/2746),
[HealthLinkBC: Upstream Family Medicine](https://www.healthlinkbc.ca/clinic/upstream-family-medicine),
[Island Health medical staff: Victoria RJH](https://medicalstaff.islandhealth.ca/victoria-rjh),
[Victoria Heritage Foundation: 1900 Fort St](https://victoriaheritagefoundation.ca/HReg/Jubilee/Fort1900.html) and
[VCH: plan your visit to VGH](https://www.vch.ca/en/location/vancouver-general-hospital/plan-your-visit).
Not readable:
the [DHIR point-of-care FHIR guide, v4.0.3](https://ehealthontario.on.ca/files/public/support/Standards/Ontario_DHIR_FHIR_Implementation_Guide_Point_of_Care_v4.0.3_20200219.pdf).
