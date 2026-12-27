<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later -->
# Provenance of vendored OSCAR 19 fixtures

The source for the vendored fixtures and for the editor asset copied
during rehearsal fixture generation is the upstream OSCAR EMR repository.

- Source repository: `https://bitbucket.org/oscaremr/oscar.git`
- Branch/commit: `master` @ `a7900d569d3faf741993e5e1da8c14021bbefede`
  (2020-03-09 — the OSCAR 19 line; release tag `OSCAR_19_RC1`)

| File here | Upstream path | License |
|---|---|---|
| `demo-data/demo.sql` | `release/demo.sql` | GPL-2.0-or-later (relicensed from GPL v2 under copyright holder Peter Hutten-Czapski's grant; see `docs/legal/relicensing/phc-gpl2-plus-grant.md`). Upstream's synthetic demonstration dataset: invented patients, providers and encounters for training installs — no real person or clinic. |
| `properties/oscar_mcmaster.properties` | `src/main/resources/oscar_mcmaster.properties` | GPL (upstream project license; file header preserved). Byte-identical except that every secret value (passwords, API keys, conformance keys) reads `<redacted-in-fixture>`; upstream's placeholder account names (`db_username=root`, `OMD_HRM_USER=mcmu`, …) are upstream's own published values rather than a clinic's credentials, so they are kept byte-identical. That is a statement about this fixture, not a classification of the keys: the toolchain treats those key NAMES as credential-shaped (`o19map_props.SECRET_DEFAULT_KEYS`), so no value for them ever reaches the generated `O19_DEFAULTS` baseline and a clinic's real value is always surfaced for review instead of being diffed against a stock one. Re-vendoring must preserve both halves: the fixture may carry upstream's placeholder, the shipped manifest carries no value for these keys at all. `faxIdentifier` is kept as shipped for the same reason: it is upstream's stock value for the OSCAR fax relay, which O19 ships disabled (`faxEnable=no`) and CARLOS does not carry at all — the props manifest classifies it `dropped-flag`. Keeping it also keeps it in the generated `O19_DEFAULTS` baseline, so a clinic that never touched the value is still recognised as unmodified rather than reported as a clinic override. |

The separate `galaxy-native-tables.sql` supplement contains the database
identifiers, column declarations and keys of five optional native form tables
from `/usr/share/oscar-emr/patch.sql` in two OSCAR Galaxy packages. The five
definitions agree. The SHA-256 digests below identify the full source scripts.

| Galaxy package build | patch.sql SHA-256 |
|---|---|
| 19-99~5036 | `0badc7adef438887fad55fec4770288a13b4eb64c41da773569c5b44cba2cc89` |
| 19-99~5040 | `f91e15c860fbd65f88a6dfbf9101c8364428d2b994ccbfaa224b3d801a65e81a` |

For reproduction, take the CREATE declarations for formRourke2017,
form_boolean_value, formBCAR2020, formBCAR2020Data and formBCAR2020Text
in that order. Omit the IF NOT EXISTS guard and storage engine options.
Normalize indentation and keep the original column and key spellings.
This parser fixture carries no clinical text, answers or patient data.
Do not execute it against a clinical database. The target schema comes
from CARLOS migrations.

`stable-tables.sql` contains schema declarations from the same repository's
`stable` branch at `b425be066fa17f7dff0a4e0ee58e41bf89b83d81` (2026-06-13,
GNU GPL v2 per upstream `COPYING`). It contains no rows. To reproduce it,
take the CREATE TABLE statements listed in `STABLE_COPY_TABLES` in source
order from `database/mysql/oscarinit.sql` (common) and
`database/mysql/oscarinit_bc.sql` (BC), through the closing parenthesis.
The one extra ALTER includes `DHIRSubmissionLog.contentLocation` from
`database/mysql/updates/update-2018-07-23.sql`. The init file lacks that
column, so a fresh install and a patched database can differ.

The following files are synthetic CARLOS-authored fixture
content (clearly-fake values only — no real clinic or patient data):

- `drug-special.sql` — isolated-schema encoding regression data for the
  SQL semantics verifier. It includes the two reported C1 byte sequences,
  correct Unicode/NULL/empty controls and unknown, mixed, extra-layer and
  partial sequences that must stay blocked. The fixture uses synthetic
  drug IDs and a binary source collation; it is not a clinic UPDATE recipe
  or part of the vendored demo database.
- `properties/oscar-clinic-example.properties` — a fabricated
  "clinic-modified" O19 properties file driving the props-phase tests.
- `demo-data/roles.sql` — synthetic role/privilege and legacy-data cases for
  the roles post-step rehearsal (a clinic-custom role, two NULL `activeyn`
  assignments (a `doctor` row the import activates and a dormant `admin`
  row it leaves), an `indicatorTemplate` row whose template carries an
  embedded line break, an expired login, a document-queue object, a patient-scoped
  lockout, a clinic override of a stock grant, a grant on an object CARLOS
  no longer checks, legacy prevention codes `Flu` and `dTaP` next to the
  valid `DTaP`, a removed-module property key). Fake providers
  `999901`–`999903`, fake logins `fixture.*` with the upstream O19 seed
  clinician's legacy password hash (also quoted in `docs/Password_System.md`;
  not a secret). The rows this file adds carry fixed timestamps; the
  fixture dump itself is not byte-reproducible (the upstream seed writes
  NOW() values and mysqldump stamps its completion time), nor are the
  bundles that embed it — only the documents tar is.
- `demo-data/clinical-on.sql`, `demo-data/clinical-bc.sql` — the
  provincial half of the same dataset, split out when the fixture became
  province-aware: neither province's billing tables exist in the other's
  OSCAR 19 database, so a shared file cannot load into both. Ontario adds
  the OHIP claim headers and items; BC adds the MSP claims and their
  `billingmaster` service lines, a WorkSafeBC report, a BCAR antenatal
  form, one clinic-added `billingvisit` type (which is what the merge
  ruling has to append past the CARLOS seed's 21) and a `formRourke2009`
  record whose BC-only columns hold answers — that last one because those
  288 columns are preserved in `o19_archive` only (see
  `ARCHIVE_TWINS_EXEMPT`), a capture that records non-default rows, so
  without a row that answers some of them the rehearsal would exercise
  the ruling while preserving nothing. Amounts differ between the two
  claims and are not round, so a totals aggregate that dropped a row,
  double-counted one or summed the wrong column cannot still match.
- `demo-data/clinical.sql` — synthetic clinical rows the vendored dataset
  does not carry, and the three text encodings the import's charset path
  exists for. The vendored file populates demographics, labs, drugs,
  preventions and messages and nothing else, so eight of the fourteen
  chunked tables, the provincial billing copy paths, the tickler zero-date
  `value_exprs`, the `fk_remap` indirection through an appended merge
  parent and every `CHARSET_SCAN` column were unexercised by the
  rehearsal. This file adds encounter notes (`casemgmt_note`,
  `casemgmt_note_ext`, `casemgmt_issue`), appointments, ticklers on both
  branches of the `creation_date` expression (a zero `update_date`, and
  a row where both candidate dates are absent), a clinic-defined
  consultation service with two requests that reference it, allergies and
  a custom demographic sheet.
  Two invented patients carry accented names — one correctly encoded, one
  deliberately double-encoded (`Ã©` for `é`) so the per-row repair and
  the `charset-repair` sign-off are actually exercised. Every value is
  latin1-representable, because the fixture database is latin1; every
  INSERT names its columns, so a patch-level difference in column order
  cannot shift a value into the wrong field. It is a CARLOS file and is
  loaded after the vendored one, which stays verbatim.
- `documents/` contains the manifest and generator for a deterministic
  OscarDocument tree and the matching fixture database rows. The generator
  copies `src/main/webapp/share/javascript/eforms/editControl.js` from the
  selected checkout during a full rehearsal. At the upstream revision above
  its SHA-256 is `1222ba3f900b6a16a3d9f0a5cca10bd721e5279f9f1cdd2ffa6b9a351c1b1847`.

One fixture is neither upstream nor synthetic:

- `oscar15-site/` is the schema of one clinic's OSCAR 15 database, taken
  from the schema export that clinic's migration supplied
  (`Database_Schema.xlsx`, SHA-256
  `af2693a1f8ca6c036b92d25edaca2c8030130c0049b5c8a9c78dc884989ce2a5`).
  It holds names and declarations only: no rows, no patient, provider or
  clinic values, and no credentials. Its defaults were reviewed one by one,
  and each is a stock OSCAR value. The clinic is not named on purpose; keep
  it that way.
  - The TSV files are a mechanical conversion of the workbook's three
    sheets. Do not edit them by hand.
  - `expected/` is generated by the directory's `reproduce.py`.
  - The directory's README gives the conversion rules, the assumptions the
    rebuild makes, and how to re-run and troubleshoot the check.

`demo-data/demo.sql` and `properties/oscar_mcmaster.properties` carry no
CARLOS header on purpose: they are upstream files, kept as close to verbatim
as the redaction above allows, so that re-vendoring is a copy rather than a
merge. Do not edit the vendored files: re-vendor from upstream and update the
commit hash above instead.

## Optional personal Invoice

The column list and widths in `legacy-invoice.sql` represent the historical
`src/main/webapp/form/formInvoice.jsp` declaration at OSCAR
`a7900d569d3faf741993e5e1da8c14021bbefede`, with the schema used by the
[historical installation trial](../../../../docs/native-forms/release-2026.08.md#supplemental-historical-installations).
The JSP in the 19.5036 trial had SHA-256
`a63cf3e923b4565f60fe0182ce659cac1e0ef21b8215d33975303ebac0410ba9`.
The stock database did not create this table. Treat a missing table as
absent and reject a present table whose clinical columns do not match.
