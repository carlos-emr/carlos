# Task B6 report: the field list and its build tests

Status: DONE_WITH_CONCERNS (minor; see Concerns)
Commit: `20801f9de feat: list every phone field and fail the build for one that is missed`
(branch `claude/phone-normalization-2026.08`, on top of 3ca5b92ee; not pushed)

## What was implemented

- `PhoneField` record, exactly the brief's signature, with nested `Category` and `Store`. The
  compact constructor rejects malformed entries: a key exactly for KEY_VALUE, a tag exactly for
  XML_TAG, a kind for CONTACT/PROTOCOL, a label for CONTACT, a complete notes target and only on
  CONTACT, and `filledFromContact` only on RECORD. It also copies the lists so they cannot change.
- `PhoneFields`: `all()`, `contact()`, `find(table, columnOrKey)` (a key/value or XML entry is
  found by its key or tag), `isContactKey(table, key)`.
  - **The list is Java source, not a resource.** The compiler and `PhoneField`'s constructor
    check every entry when the class loads, and a reviewer reads one file. The spec also says
    "One Java list".
  - Its comments avoid "from <table>" wording, so the raw-reader scan does not match the list
    itself.
- Tests, all `@Tag("unit")`:
  - `PhoneFieldsContractUnitTest` (7 tests): the brief's three, plus four more:
    - every entry's column exists in a contract;
    - each field is listed once, and each of its entity classes loads and is an `@Entity`;
    - `find`/`isContactKey` behave as specified;
    - the five notes targets are exactly the spec's five, and each is listed as FREE_TEXT.
  - `PhoneMappingPolicyUnitTest` (1 test):
    - The converter is compared by name (`convert.converter().getName()`).
    - The test finds the attribute that maps each column with `PhonePolicySupport.locate`:
      `@Column(name)` on a field, then on a getter, then an implicit field or getter named
      after the column.
    - A getter mapping is reported as "mapped by getter, not by field".
    - `AsNumber()` must be public and return `io.github.carlos_emr.carlos.phone.PhoneNumber`,
      as the plan's B9 interface says.
  - `PhoneRawReaderPolicyUnitTest` (1 test): the scan described below.
  - `PhonePolicySupport` is a test helper. It reads the contracts with Jackson, reads the
    allowance-file sections, loads entity classes without running their static initialisers,
    and locates the attribute that maps a column.
- `src/test/resources/policy/phone-mapping-pending.txt`: `[widths]` has 19 lines and
  `[mapping]` has 39.
- `src/test/resources/policy/phone-raw-readers.txt`: 35 lines, all `pending`.

The 4 test files and 2 main files carry the CARLOS header copied from `phone/PhoneRoute.java`.
Neither allowance file has a code header; both start with the same SPDX lines as `#` comments.
No `@author`. Nothing logs a value.

## Files

- `/home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/PhoneField.java`
- `/home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/PhoneFields.java`
- `/home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhoneFieldsContractUnitTest.java`
- `/home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhoneMappingPolicyUnitTest.java`
- `/home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhoneRawReaderPolicyUnitTest.java`
- `/home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhonePolicySupport.java` (helper; not named in the brief)
- `/home/user/carlos-release/src/test/resources/policy/phone-mapping-pending.txt`
- `/home/user/carlos-release/src/test/resources/policy/phone-raw-readers.txt`

## TDD

Command (every run):
`cd /home/user/carlos-release && JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o -q test -Dtest='PhoneFields*UnitTest,PhoneMappingPolicyUnitTest,PhoneRawReaderPolicyUnitTest,Phone*UnitTest'`

**RED**: the build failed to compile, as the brief allows.
```
[ERROR] COMPILATION ERROR :
[ERROR] .../phone/PhoneFieldsContractUnitTest.java:[9,52] package io.github.carlos_emr.carlos.phone.PhoneField does not exist
[ERROR] .../phone/PhoneMappingPolicyUnitTest.java:[9,52] package io.github.carlos_emr.carlos.phone.PhoneField does not exist
[ERROR] .../phone/PhoneRawReaderPolicyUnitTest.java:[9,52] package io.github.carlos_emr.carlos.phone.PhoneField does not exist
... cannot find symbol (PhoneFields) ...
```

**Intermediate run** (classes in place, raw-reader list holding only its header): 46 tests
ran and 1 failed, `PhoneRawReaderPolicyUnitTest`, with "sources ... that phone-raw-readers.txt
does not list". 37 files were listed, matching the Python prototype exactly.
- Two of the 37 matched only on code comments ("// get chart_no from demographic table",
  "//get value from property"), so lines that start as a comment no longer anchor.
- That left 35 files, all written to the list.

**GREEN**: exit 0, 46 tests, 0 failures. Per class:
| Class | Tests |
|---|---|
| PhoneFieldsContract | 7 |
| PhoneMappingPolicy | 1 |
| PhoneRawReaderPolicy | 1 |
| PhoneFix | 7 |
| PhoneLibraryBoundary | 1 |
| PhoneNumberCases | 2 |
| PhoneNumberParser | 13 |
| PhoneNumber | 11 |
| PhoneTakeOut | 3 |

The only output was environment JVM noise (`Picked up JAVA_TOOL_OPTIONS`, and Maven/Guice/ByteBuddy `sun.misc.Unsafe` warnings). The tests printed nothing.

**Mutation check.** In one run I made four changes, and each guard failed as expected:
| Change | Test that failed |
|---|---|
| Removed `survey.dateLaunched` from the list | `shouldClassifyEveryPhoneLikeColumn` |
| Removed `formMentalHealth.c_homePhone` from `[widths]` | `shouldRequireWidth40` |
| Removed `site.fax \| …Site` from `[mapping]` | `shouldMapEveryContactColumn` |
| Removed `label.xml` from the raw-reader list | `shouldReviewEverySource` |

I then restored the files and re-ran: green.

## Contact fields: 46 in 14 tables, matching the spec

Counted row by row from the scope table:

| Table | Fields | Count | Store, entities |
|---|---|---|---|
| demographic | phone, phone2 | 2 | COLUMN; `Demographic` |
| demographicExt | demo_cell, hPhoneExt, wPhoneExt | 3 | KEY_VALUE; `DemographicExt` |
| provider | phone, work_phone; xml_p_pager, xml_p_cell, xml_p_phone2, xml_p_fax | 6 | COLUMN ×2, XML_TAG ×4; `Provider`, `ProviderData`, `SecProvider` |
| property | rxPhone, faxnumber, appointmentCardPhone, appointmentCardFax, pref.fax, APPT_CARD_PHONE, APPT_CARD_FAX | 7 | KEY_VALUE; `Property`, `UserProperty` |
| clinic | clinic_phone, clinic_fax; clinic_delim_phone, clinic_delim_fax | 4 | COLUMN ×2, DELIMITED_LIST ×2; `Clinic` |
| site | phone, fax | 2 | `Site` |
| Contact | residencePhone, cellPhone, workPhone, fax, workPhoneExtension | 5 | `Contact`, `ProfessionalContact` |
| professionalSpecialists | phone, fax, privatePhoneNumber, cellPhoneNumber, pagerNumber | 5 | `ProfessionalSpecialist` |
| pharmacyInfo | phone1, phone2, fax | 3 | `PharmacyInfo` |
| billingreferral | phone, fax | 2 | `Billingreferral` |
| billing_on_3rdPartyAddress | telephone, fax | 2 | `billing.CA.ON.model.Billing3rdPartyAddress` |
| Institution | phone, fax | 2 | `Institution` |
| Facility | contactPhone | 1 | `Facility` |
| program | phone, fax | 2 | `PMmodule.model.Program` |

Total 46. `phone_preference` is a SETTING and is not counted, as the spec says.

**Kinds.**
- PATIENT_PHONE: demographic phone/phone2 and demo_cell.
- EXTENSION: hPhoneExt, wPhoneExt and `Contact.workPhoneExtension`.
- FAX: every fax, including `xml_p_fax`, `faxnumber`, `appointmentCardFax`, `pref.fax`,
  `APPT_CARD_FAX` and `clinic_delim_fax`.
- PHONE: all the rest.

**Notes targets** (the spec's "Whatever is not the number" table):
- Patient (the 5 demographic/demographicExt fields): `demographicExt.value[phoneComment]`
- Contact (5): `Contact.note`
- Specialist (5): `professionalSpecialists.annotation`
- Pharmacy (3): `pharmacyInfo.notes`
- Institution (2): `Institution.annotation`
- All other contact fields: none.

**Labels.** Patient numbers: Home phone, Work phone, Cell phone, Home phone extension, Work
phone extension. For the rest:

| Field | Label |
|---|---|
| `xml_p_pager` | Pager |
| `xml_p_cell` | Cell phone |
| `xml_p_phone2` | Other phone (the provider form's "Other Phone") |
| `rxPhone` | Prescription phone |
| `faxnumber` | Prescription fax |
| `appointmentCardPhone` and `APPT_CARD_PHONE` | Appointment card phone |
| `appointmentCardFax` and `APPT_CARD_FAX` | Appointment card fax |
| `pref.fax` | Fax |
| `clinic_delim_phone` | Other phones |
| `clinic_delim_fax` | Other faxes |
| `Contact.residencePhone` | Residence phone |
| specialists' private, cell, pager | Private phone, Cell phone, Pager |
| `pharmacyInfo.phone1`, `phone2` | Phone 1, Phone 2 |
| `Facility.contactPhone` | Contact phone |
| everything else | Phone or Fax |

**Spellings checked.** I confirmed the property keys in code:
- `"pref." + UserProperty.FAX` is stored as the name `pref.fax`.
- `AppointmentCardContact` falls back to `APPT_CARD_PHONE` and `APPT_CARD_FAX`.

The scope table's rows are written out in `SCOPE_TABLE` of the contract test.

## Every entity table has an entity

All 14 contact tables are mapped by JPA annotations: `packagesToScan`, with no `hbm.xml`.
- **Mapped by getter today:** `Provider`, `SecProvider`, `Program`.
- **Mapped by field (explicitly or implicitly):** all the other entity classes.
- `Contact` and `ProfessionalContact` share one table (SINGLE_TABLE).
- **The protocol value:** `fax_config.faxNumber` is mapped by `FaxConfig`.
- **Tables with no entity:** none.

## Counts per category (226 entries)

| Category | Entries | What they are |
|---|---|---|
| CONTACT | 46 | the scope table above |
| SETTING | 1 | `demographicExt` `phone_preference` |
| PROTOCOL | 1 | `fax_config.faxNumber` (FAX) |
| FREE_TEXT | 8 | see below |
| RECORD | 89 | see below |
| NOT_A_PHONE | 81 | see below |

**FREE_TEXT.**
- The five notes targets: `demographicExt[phoneComment]`, `Contact.note`,
  `professionalSpecialists.annotation`, `pharmacyInfo.notes`, `Institution.annotation`.
- Three more: `program.emergencyNumber`, `property[invoice_payee_info]`,
  `SystemPreferences[invoice_custom_clinic_info]`.

**RECORD: 48 filled from a contact field, 41 not.**
- Pattern-matched columns, plus these listed by hand:
  - `demographicExtArchive` demo_cell/hPhoneExt/wPhoneExt;
  - `providerArchive.comments` with the 4 `xml_p_*` tags;
  - `formBCAR2020Data.val` with keys `t_patientPhone`, `t_patientPhoneWork`, `t_patientPhoneCell`;
  - `faxes.destination`.
- **Filled from a contact field.** I checked each record class or page for a prefill:
  - archives;
  - consultation letterheads;
  - BCAR/BirthSum/NewBorn `c_phone*` (`FrmRecord.setDemoProperties`);
  - `formBCHP.pg1_phone`;
  - `formBCINR.c_phone1`/`2`;
  - `formBPMH` family doctor phone/fax (`BpmhForm2Handler`, from specialist or contact);
  - all 5 `formConsult` columns;
  - `formCounseling.cl_phone`/`cl_fax` (hidden inputs filled with the clinic's);
  - `formIntakeInfo.phone` (`RehabStudyFormService`);
  - `formLabReq`/`07`/`10.phoneNumber`;
  - `formMentalHealth.c_homePhone`;
  - `formBCAR2020Data` keys.
- **Not filled from a contact field.** Typed or received columns:
  - `dataExport.contactPhone` (typed on the Rourke export page);
  - `faxes.destination` and `faxline`, which hold dialable digits or the fax account's line
    (`FaxDestination.forQueue`);
  - HL7, MDS and lab rows;
  - WCB, explained under Concerns.
- **`[widths]`.** 19 of the filled record columns are under 40 today:
  - `demographicArchive.phone`/`phone2`, `providerArchive.phone`;
  - `formBCINR` ×2, `formBPMH` ×2;
  - `formConsult` ×5, `formCounseling` ×2;
  - `formIntakeInfo.phone`;
  - `formLabReq`/`07`/`10` `phoneNumber`;
  - `formMentalHealth.c_homePhone`.

**NOT_A_PHONE (81).** Name-pattern false positives:
- `*Completely`, `*Moderately`, `*Varicella`, `retellsStory*`;
- ids and counts: `*_number`, `lotNumber`, `healthNumber`, `remoteLinkId`, `siteLogoId`,
  `dateLaunched`;
- `fax_config.faxUser`/`faxPasswd`/`faxReply` (`faxReply` is a dead store);
- `specialistsJavascript.javascriptString`, listed by hand as a dead store.

**The name scan.** It matches 191 distinct `table.column` pairs across `on.json` and
`bc.json`, and every one is classified.

## Raw-reader heuristic (35 lines)

For each contact table the scanner builds two word sets from `PhoneFields.contact()`.

**Names.** The table name plus the simple names of its entity classes, which are the JPQL names.

**Columns.**
- Each contact column. For KEY_VALUE and XML_TAG fields this is the column that holds them:
  `demographicExt.value`, `property.value`, `provider.comments`.
- The Java attribute that maps each column, found by reflection (`workPhone`, `phoneNumber`,
  `faxNumber`, `clinicPhone`, ...).

**When a file matches.**
1. A line anchors a statement when it holds `FROM`, `JOIN`, `UPDATE` or `INTO` followed by
   one of the table's names. Case is ignored, a backtick or quote may surround the name, and
   the name must end there.
2. A line that starts as a comment (`//`, `*`, `/*`, `<!--`, `<%--`) never anchors.
3. The file matches when one of the table's column words appears as a whole word within 5
   lines before or 20 lines after the anchor.
   - "Whole word" means no letter, digit, `$` or `-` touches it; a `.` before it is allowed.
   - The window catches statements built from several string literals.
   - It also catches `rs.getString("phone")` shortly after a `SELECT *`.

**Roots scanned.**

| Root | File types |
|---|---|
| `src/main/java` | `.java` |
| `src/main/webapp` | `.jsp`, `.jspf`, `.js`, `.html`, `.htm` |
| `src/main/resources` | `.xml` (includes `apconfig.xml`), `.jrxml` |
| `release/` | `.sql`, `.js`, `.rtl`, `.xml`, `.html`, `.htm`, `.jsp` |

**Result: 35 files.**
- 5 `release/*.sql`.
- 22 Java:
  - DAOs: Demographic, DemographicExt, Property, UserProperty, PMmodule `ProviderDaoImpl`
    (which reads the `UserProperty` value as a fax), PharmacyInfo, ProfessionalSpecialist,
    OscarAppointment, `CdsExportPrintedFormReadDao`, BC `BillingmasterDAO`;
  - 11 `Frm*Record` prefills;
  - `RptDownloadCSVServlet`.
- 8 resource XMLs: `apconfig.xml`, the label/report XMLs, `DocXferConfig.xml`.

Every line is `pending` with a note saying what it reads.

**Known noise.**
- `release/019toCARLOS.sql` matches on `property.value` rows for non-phone keys. This follows
  the spec's "reads property.value".
- `release/demo.sql` writes rather than reads. The spec's rule is "naming a contact column".
- No jrxml matched: the phone fields in templates are parameters, not SQL.

## Self-review

- **Scope table.** All 46 rows are present, each with the right kind, store, notes target and
  entity classes. `SCOPE_TABLE` pins them in the spec's order, and there are 14 distinct tables.
- **Notes targets.** Exactly the five in the spec's free-text paragraph, each listed as FREE_TEXT.
- **Classification.** Every contract match is classified. Every entry names a column that
  exists in a contract.
- **Allowance files.**
  - Both are full today: all 39 COLUMN (field, entity) pairs fail mapping, and all 19 narrow
    filled columns are listed.
  - Both are shrink-only: a listed pair or column that now passes fails the test.
  - A line that names nothing real fails the test.
  - The raw-reader list is two-way: a file that is found but not listed fails, and a listed
    file that is no longer found fails.
- **Test names.** All use one underscore.
- **No docs or database changes.** Nothing under `docs/superpowers/` or `database/` was touched.

## Concerns

1. **WCB columns.**
   - What they are: `wcb.w_area`/`w_phone` and `formWCB.w_area`/`w_phone` (BC).
   - How they are filled: with the patient's number split by `Misc.areaCode` /
     `Misc.phoneNumber` into Teleplan's 3 + 7 digits, so they are filled from a contact field.
   - What I did: classified them RECORD with `filledFromContact = false`. They never hold the
     readable form, and widening a 3-character area code to 40 would be meaningless.
   - Please confirm. Later tasks must keep feeding them digits.
2. **B9 and the `[mapping]` section.**
   - The plan's B9 says `[mapping]` keeps "only the key/value entities of Task B10".
   - As specified, the mapping test checks COLUMN fields only, so I listed only COLUMN pairs.
   - B10 will need to extend both the test and the section if key/value entities are to be
     pinned there.
3. **`formBCAR2020Data` keys.** The key column there is `field`, not `key_val`.
   `PhoneField.key` records the key value; the key column itself is not modelled.
4. **Records the list does not enumerate.** The spec names `eform_values`, `billing_on_ext`,
   logs and CDS import ledgers as records. They have no fixed keys to list, so they are not
   entries.
5. **Labels are my choice.** Most follow the UI wording. "Prescription phone/fax",
   "Other phones/faxes" and "Sending fax number" (the protocol entry) are mine.

---

# Fix round 1

Commit: `14e4ecc51 fix: mark every record filled from a contact field; let the raw-reader list carry what the scan cannot see`
(on top of the coordinator's 9a059f311; not pushed)

## 1. `formCounseling.p_phone` is now marked as filled from a contact field

- `PhoneFields`: `record("formCounseling", "p_phone", PATIENT, true)`. The comment now says the
  page fills the box with `Demographic.getPhone()`: `formCounseling.jsp:191-193`.
- `phone-mapping-pending.txt` `[widths]`: added `formCounseling.p_phone`, which is
  `varchar(16)` in both contracts. The section now has 20 lines.

### The sweep: what I searched and what I found

1. **Every record column marked not filled** (27 columns). I searched JSP, JSPF, JS and Java
   under `src/main/webapp` and `src/main/java` for each column name in quotes, and read how
   each input gets its value.
   - Only `formCounseling.p_phone` is filled from a contact field.
   - Typed: every other input is filled only with `props.getProperty("<col>")`, the form's
     own saved value, or a bound form bean. That covers:
     - `formBCHP` md/emergency contact;
     - `formBCINR.c_phone3`;
     - `formCounseling` `t_phone`/`t_fax`;
     - `formDischargeSummary` 1-4;
     - `formLabReq07`/`10` `b_*TelNo`;
     - `formMentalHealthForm1`, `formPositionHazard`, `formreceptionassessment`;
     - `formRhImmuneGlobulin` ×4;
     - `dataExport.contactPhone`.
   - WCB columns: get Teleplan digits (unchanged concern 1).
2. **Contact getter reads in the form JSPs, `Frm*Record` classes and form services.** Pattern:
   - getters: `getPhone`, `getPhone2`, `getPhone1`, `getWorkPhone`, `getFax`, `getFaxNumber`,
     `getPhoneNumber`, `getClinicPhone`, `getClinicFax`, `getClinicDelim*`, `getCellPhone`,
     `getResidencePhone`, `getContactPhone`, `getTelephone`, `getPrivatePhoneNumber`,
     `getCellPhoneNumber`, `getPagerNumber`, `getWorkPhoneExtension`;
   - keys and tags: `demo_cell`, `"rxPhone"`, `"faxnumber"`, `xml_p_*`, `PHONE_CELL`/`PHONE_EXT`,
     appointment card keys.

   41 hits in 13 files. Every hit either feeds a column already marked filled, or goes
   somewhere that is not a record column:
   - `FrmPositionHazardRecord` `"phoneNumber"`: there is no such column.
   - `FrmCustomedPDFServlet`: a prescription PDF or fax job.
   - `formCounseling.jsp`: the miss, now fixed.
3. **Raw-SQL prefills in form code** (`getString("phone"|"phone2"|"comments"|...)`). Every hit
   feeds a column already marked filled, or a property or table that is not in the contracts:
   - `formRhImmuneGlobulin` `"phone"`;
   - `c_phone` of `formAdfV2`, `formInvoice`, `formBCClientChartChecklist`;
   - `*_cur` display values.
4. **JavaScript lookups in the 11 form pages with phone boxes** (`search(`, `opener`, `.value =`).
   The only lookups are `formConsultant`'s referral search into `t_phone`/`t_fax`, already
   marked filled, and `formbcinr`'s `*_cur` copy into `c_phone1`/`2`, also already filled.
5. **Contact getters copied into a setter, `setProperty` or `put` anywhere else in
   `src/main/java`** (144 hits in 47 files). None writes a record table:
   - views, PDFs, DTOs and REST converters (`EmbeddedRecordSnapshots` builds response
     snapshots and does not store them);
   - contact-to-contact copies (`DemographicContactCreator`, specialist actions);
   - `faxes.fax_line`, which gets `fax_config.faxNumber`, the protocol value;
   - the Rourke export's own `dataExport.contactPhone` round trip.

**Result:** one miss, `formCounseling.p_phone`, now fixed. The filled record count goes
from 48 to 49, and `[widths]` from 19 lines to 20.

## 2. Raw readers: a wider scan, plus a by-hand route

### (a) Rule 2, "column lists" (Java files only)

A Java file matches a contact table when all three of these hold:

1. **It builds or runs queries.** It calls `createNativeQuery`, `createQuery`,
   `createSQLQuery`, `prepareStatement`, `executeQuery`, `getPreparedResultSet` or
   `searchDBRecord`, or uses `JdbcTemplate`. Or its class name contains `Dao`, `DAO`, `Query`,
   `ReadSupport` or `Columns`.
2. **A string literal names the table.** The SQL name or an entity simple name, as a whole
   word, with case kept.
3. **A string literal names one of the table's columns.** The literal is exactly a contact
   column, attribute, key or tag (`"workPhone"`, `"demo_cell"`). Or it holds one after an alias
   of one to three lowercase letters (`"d.phone"`, `"pro.faxNumber"`). The generic holders
   `value` and `comments` are left out of this rule.

### (b) The `[by-hand]` section

- The format is unchanged: `<path> | <handling> | <note>`.
- A by-hand line is exempt from the still-matches rule. But the file must exist, must contain
  a contact column, attribute, key or tag as a whole word, and must not be found by the scan.
  If the scan finds it, the test asks for the line to move to the scanned list.
- Any section name other than `[by-hand]` is reported as malformed.
- Both routes are documented in the test's Javadoc and in the list file's header.
- The test also pins that both rules keep matching what they exist for: `apconfig.xml`,
  `DemographicReportColumns.java` and `ContactDaoImpl.java` must always be found.

### What the widened scan added

**6 new lines**, all caught by rule 2. The scanned list grows from 35 to 41 lines. Adding
keys and tags to the literal words brought in nothing extra.

The three files the review named:
- `report/data/DemographicReportColumns.java`. Its note names the two builders that run its
  projections; they contain no column word themselves.
- `commn/dao/CdsExportPatientTableReadSupport.java`.
- `commn/dao/ContactDaoImpl.java`.

Three more, all real readers:
- `commn/dao/ProfessionalContactDaoImpl.java`: the same allowlists as `ContactDaoImpl`.
- `commn/dao/Billing3rdPartyAddressDaoImpl.java`: a search allowlist with `telephone` and `fax`.
- `commn/dao/ServiceSpecialistsDaoImpl.java`: JPQL `pro.faxNumber`, whose `FROM` is more than
  20 lines away.

**1 by-hand line:** `daos/security/SecProviderDao.java`, which holds the `PHONE`/`WORK_PHONE`
property names. `SecProviderDaoImpl.findByPhone`/`findByWorkPhone` pass them to
`findByProperty`, which builds JPQL on `SecProvider`.
- I found it by listing every query-building file that holds a contact-column literal but
  that rule 2 drops for lack of a table literal; it was the only one.
- Neither rule can see it: the interface has no table literal, and the Impl has no column word.

All 42 lines are `pending`.

## Test runs

**Command:**
`cd /home/user/carlos-release && JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o -q test -Dtest='PhoneFields*UnitTest,PhoneMappingPolicyUnitTest,PhoneRawReaderPolicyUnitTest,Phone*UnitTest'`

**First run after the change:** exit 1. Only the raw-reader test failed, listing the 6 new
files. The width test already passed, with the new `[widths]` line in place.

**Final run:** exit 0. 46 tests, 0 failures, 0 errors. Apart from the environment's
`Picked up ...` and `WARNING: sun.misc.Unsafe` lines there was no output.

| Class | Tests |
|---|---|
| PhoneFieldsContract | 7 |
| PhoneMappingPolicy | 1 |
| PhoneRawReaderPolicy | 1 |
| PhoneFix | 7 |
| PhoneLibraryBoundary | 1 |
| PhoneNumberCases | 2 |
| PhoneNumberParser | 13 |
| PhoneNumber | 11 |
| PhoneTakeOut | 3 |

### Mutation checks

Each check used the three policy test classes; the files were restored after each run. The
raw-reader guards share one test method and AssertJ stops at the first failed assertion, so
they needed separate runs.

| Run | Mutation | Result |
|---|---|---|
| A | removed `survey.dateLaunched` from the list | `shouldClassifyEveryPhoneLikeColumn` failed |
| A | removed `formCounseling.p_phone` from `[widths]` | `shouldRequireWidth40` failed |
| A | removed `site.fax \| …Site` from `[mapping]` | `shouldMapEveryContactColumn` failed |
| A | removed the `ContactDaoImpl.java` line (rule 2) | raw reader failed: "does not list above [by-hand]" |
| B | pointed the by-hand line at a missing file | raw reader failed: "[by-hand] lines that cannot be checked" |
| C | pointed the by-hand line at `utility/SafeEncode.java`, which has no contact word | same failure as B |

After restoring, `git diff` showed only the intended changes, and the final green run above
was made on that tree.

## Remaining concerns

Concerns 1-5 of the first report are unchanged. One addition:

6. Rule 2 attributes a table loosely: a string literal anywhere in the file that names the
   table. So the "reads ..." tables can over-report, for example `program` for
   `DemographicDaoImpl`. File-level matching was precise: all 6 new files are real readers.
