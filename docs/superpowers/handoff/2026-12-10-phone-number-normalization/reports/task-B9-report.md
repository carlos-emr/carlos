# Task B9 report: the entity mapping

Branch `claude/phone-normalization-2026.08` in `/home/user/carlos-release`. BASE `3d1307a23`.
Commit: `8ab3f09a2 feat: map every phone column through the stored-form converter` (26 files). Not pushed.

## Status

DONE_WITH_CONCERNS (see "Concerns").

## What was done, per class

Every column that `PhoneFields.contact()` lists with store `COLUMN` is now mapped through the
stored-form converter. The field carries `@Access(FIELD)`, `@Convert` and `@Column(name, length)`.
`getX()` returns `PhoneColumn.shown(x)`, `setX(typed)` does `x = PhoneColumn.assign(x, typed, kind)`,
and there is a Javadoc'd `public PhoneNumber xAsNumber()`. No `hbm.xml` or `orm.xml` maps any of
these entities (checked). Copyright headers are untouched, no `@author` was added, and nothing logs
a phone value.

| Class | Columns (length) | Notes |
|---|---|---|
| `Demographic` | phone, phone2 (32) | The getter keeps `""` for NULL, because callers dereference or concatenate it. The setter keeps today's rule that it never stores null (`StringUtils.defaultString`). `validateFieldLengths` measures `phoneAsNumber().stored()` and `phone2AsNumber().stored()` against `PHONE_MAX_LENGTH`. |
| `Provider` | phone (32), work_phone (50) | Mapped by getter today. The fields now carry the mapping and the getters are `@Transient`. |
| `ProviderData` | phone (32), work_phone (50) | |
| `SecProvider` | phone (32), work_phone (50) | Same as `Provider`. The full constructor still assigns fields directly. |
| `Clinic` | clinic_phone (50), clinic_fax (32) | The delegates `getPhone`, `getFax` and `getWorkPhone` are unchanged. |
| `Site` | phone, fax (50) | |
| `Contact` | residencePhone, cellPhone (40), workPhone, fax (32), workPhoneExtension (10) | The extension uses `StoredPhoneExtensionConverter` and `assignExtension`, its getter returns the digits, and it has no `AsNumber`. `workPhoneAsNumber()` returns `number(workPhone).withFieldExtension(workPhoneExtension)`. `ProfessionalContact` inherits all of this and is unchanged. |
| `ProfessionalSpecialist` | phone, fax, privatePhone, cellPhone, pager (32) | Phone and fax keep the old `trimToNull`: a changed empty value is stored as null. |
| `PharmacyInfo` | phone1, phone2, fax (`PHONE_MAX_LENGTH`) | |
| `Billingreferral` | phone, fax (32) | The constructor is unchanged. |
| `Billing3rdPartyAddress` | telephone, fax (32) | |
| `Institution` | phone, fax (32) | |
| `Facility` | contactPhone (255) | |
| `Program` | phone, fax (255) | Mapped by getter today: the getters are now `@Transient` and the constructor uses the setters. |

Supporting changes:

- **`PhoneMappingPolicyUnitTest`** is now kind-aware. An EXTENSION column needs
  `StoredPhoneExtensionConverter`, field access, length ≥ 10, a `String` getter and no `AsNumber()`.
  A number column needs `StoredPhoneNumberConverter`, length ≥ 32 and `xAsNumber()`.
- **`phone-mapping-pending.txt`:** the `[mapping]` section is empty. B10's key/value entities were
  never listed in it.
- **New `PhoneEntityMappingIntegrationTest`** (`CarlosTestBase`, H2, `@ResourceLock`,
  `PhoneStorageState` reset in `@AfterEach`, Hibernate `Statistics` enabled only for the test). It
  runs every brief row over all 38 columns: 393 tests.
- **New `PhoneEntityBeanShapeUnitTest`:** 15 classes, 40 tests. It checks the Introspector and
  Jackson property lists, which were recorded on the untouched tree, and that Jackson reading a typed
  number stores the stored form.
- **Crosswalk:** the hashes of `Contact.java`, `Demographic.java` and `PharmacyInfo.java` were
  re-recorded in `docs/cds-spec-review.json`, with one review note appended. `ProfessionalContact.java`
  is unchanged. `python3 scripts/cds-spec-crosswalk.py` regenerated `docs/cds-spec-crosswalk.json`,
  and `--check` passes (rc=0, sha256 `389ec043…`).

## TDD

**RED.** I wrote the tests first and made a temporary substitution so the test file compiled
against the untouched entities. Command:
`mvn -o test -Dtest='PhoneEntityMappingIntegrationTest,PhoneEntityBeanShapeUnitTest,PhoneMappingPolicyUnitTest'`.

```
[ERROR] Tests run: 40, Failures: 39, Errors: 1 -- in Phone entity bean shape
[ERROR] Tests run: 13, Failures: 12, Errors: 0 -- in Phone entity mapping
[ERROR] Tests run: 54, Failures: 51, Errors: 1
  33 x PhoneEntityBeanShapeUnitTest.shouldStoreTheStoredForm_whenJacksonReadsATypedNumber:346 (typed text kept)
  10 x PhoneEntityMappingIntegrationTest.targets:255 [Provider.phone is mapped by field]
  shouldAcceptLongNumbers_inThePatientLengthCheck:481, shouldJoinTheExtensionField_inTheWorkPhoneNumber:493
```

The mapping IT has 13 failures because the targets factory fails as long as `Provider` is mapped by
getter.

**GREEN.** Command:
`mvn -o test -Dtest='PhoneEntityMappingIntegrationTest,PhoneEntityBeanShapeUnitTest,PhoneMappingPolicyUnitTest'`.
Result: mapping IT 393/0, bean shape 40/0, policy 1/0. After the Demographic fix described below,
the mapping IT was 393/0 again.

**Mutation check** (`/tmp/claude-0/s/554167326118/scratchpad/b9-mut.log`): 40 failures.

- A `Provider` getter that returns the raw value makes `shouldStoreTheStoredForm` fail.
- A converter without the passive guard makes `shouldRewriteNothing` fail for 37 number columns.
- A NULL-rule mutation makes `shouldStoreNullAndEmpty` fail twice.

All mutations were reverted. One mutation was not detected: a setter that assigns a new but equal
`String`. Hibernate's dirty check uses `equals`, so that mutation is harmless.

## Existing tests

I ran the existing tests of all 14 classes plus every `Phone*`/`StoredPhone*` test (3415 tests). I
then ran a second batch of 102 further classes that call a phone getter or setter, or touch CDS phone
fields (2357 tests). Every expectation change is listed here.

- **`DemographicNullableFieldsFlushIntegrationTest.assertWrittenValues`:** a blank `" \t "` typed
  into phone/phone2 is now stored as `""`, not verbatim. `PhoneColumn.assign` (B8) reads blank as
  EMPTY. Only the phone columns changed; the other seven columns keep the old expectation.
  **This is not "the readable form of the same number".** See Concerns.
- **`SecProviderDaoIntegrationTest`**, `FindByPhone` and `FindByWorkPhone`: no expectation changed.
  These two nested classes now record a conversion (`PhoneStorageStateTestSupport.activate()`, with
  `@ResourceLock` and a reset in `@AfterEach`). The setter stores `+16045550199`, and an equality
  parameter `604-555-0199` is only normalised once a conversion is on record. See Concerns.
- **`CdsDemographicCarrierRoundTripUnitTest`:** `getPhone()` changed from `905  555 0100` to
  `905-555-0100` (readable form).
- **`FrmCustomedPDFServletUnitTest`** (all readable forms of the same numbers):
  - the pharmacy fax in the PDF text changed from `4165551212` to `416-555-1212` (3 places);
  - the patient line changed from `Tel: 9055550101` to `Tel: 905-555-0101`;
  - `clinicPhone` changed from `9055550000` to `905-555-0000`, and `clinicFax` from `9055550009` to
    `905-555-0009`;
  - the offered satellite-clinic block literals changed from `7055551111`/`7055552222` to
    `705-555-1111`/`705-555-2222` (4 places).
- **`RxPharmacyDataComposePhoneUnitTest`:**
  - `(416) 269-4820` changed to `416-269-4820`;
  - `(604) 707-5989 14162694819` changed to `604-707-5989 416-269-4819`;
  - `416.555.0000 x12` changed to `416-555-0000 ext. 12`;
  - `ext 123` changed to `ext. 123`.

  The test name `shouldPreserveStoredFormatting_forMixedFormats` was kept, with a comment added.
- **`RxSatelliteClinicAddressUnitTest`:** `7055551111`/`7055552222` changed to
  `705-555-1111`/`705-555-2222`.

Full suite (`mvn -o test`): 53255 run, 0 failures, 0 errors, 567 skipped, but the build exited 1. Under the shared
memory limit the kernel killed one surefire fork, which never reported back ("The forked VM terminated
without properly saying goodbye"). Comparing `target/surefire-reports` with every test class showed
which classes that fork had not run: the 20 classes in `utility.xml` and
`ServiceRequestTokenDaoMariaDbIntegrationTest`. A rerun of exactly those passed: 1306 run, 0
failures. Logs: `/tmp/claude-0/s/554167326118/scratchpad/b9-full2.log` and `b9-xml.log` in the
same folder. The first full run, from before the container restart, was lost.

The run left an untracked file, `id_file`, containing `3200`, at the repository root. I did not
commit it and did not delete it.

## jspc

I deleted `target/jspc` and `target/jspc-fragments`, then ran
`JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o -B -ntp package -Pjspc -DskipTests=true`.
Result: **BUILD SUCCESS** in 4:37 min. Log: `/tmp/claude-0/s/554167326118/scratchpad/b9-jspc.log`.

## Self-review

- **Every COLUMN contact field is mapped:** yes. The policy test reads `PhoneFields.contact()`.
- **`[mapping]`:** empty.
- **Bean shape:** unchanged. No `…AsNumber` appears to Introspector or Jackson; the lists were
  recorded from the untouched tree.
- **NULL→'' drift:** none from the conversion. The passive state rewrites nothing
  (`shouldRewriteNothing`, more than 50 legacy styles from the case file per column).
- **Pristine output:** no phone values are logged. Fixtures use 555-01XX or the brief's literals.
  The SecProvider and other pre-existing tests keep their own literals.
- **MariaDB tier not re-run after server stop.** B9's tests run on H2, so tier-B was not needed.

## Concerns

1. **Demographic and the NULL rows of the brief.**
   - `getPhone()`/`getPhone2()` have always shown NULL as `""`. Callers rely on that:
     `PhoneComparator`, `PreventionReporting.jsp:351/353`, `DemoSearchEndYearStatement2Action:86`,
     `PatientEndYearStatementService:208`, `OscarChartPrinter:300` and `PdfRecordPrinter:290`.
   - `DemographicNullableFieldsFlushIntegrationTest` pins both this getter behaviour and that
     `setPhone("")`/`setPhone(null)` over NULL store `''`. The spec also says this work never changes
     which of NULL/'' a writer stores.
   - So for Demographic, `setX(getX())` over NULL stores `''` (an UPDATE), exactly as on the untouched
     branch. The brief rows "getX() of a NULL column is null" and "setX(getX()) leaves NULL with no
     update" therefore do not hold for these two columns. The IT asserts the legacy behaviour for them
     (`NULL_SHOWN_AS_EMPTY`).
   - The alternative is a null getter plus fixes to those callers, which would be a later task's
     call.
   - I first tried "keep NULL for an empty value". That broke the pinned flush test, so I reverted it.
2. **Blank text over a phone column is stored as `''`.** One existing-test expectation changed for
   this (DemographicNullableFieldsFlush, `" \t "`). It follows from B8's `PhoneColumn.assign`, but it
   is not a readable-form change.
3. **The passive state is asymmetric.** Setters store the stored form at once, but equality
   parameters are normalised only once a conversion is on record. Until then:
   - `SecProviderDao.findByPhone("604-555-0199")` misses a number saved after B9. It has no
     production callers.
   - LIKE searches such as `ProfessionalSpecialistDao.findByPhoneContains` (used by
     `ViewSearchRefDocAjax2Action`) with a formatted fragment miss newly saved numbers.

   Search wiring is presumably a later task's job, but it should be checked before release.
4. **CDS:**
   - Import persisters call the setters, so an imported number is stored in the stored form. The
     carrier round-trip now restores `905  555 0100` as `+19055550100`, shown as `905-555-0100`.
   - Export reads the getters, so a stored number exports in its readable form, and legacy text is
     unchanged.
   - This is recorded in the crosswalk review note.
5. **`BeanUtils`/Jackson copies.** A legacy readable value written past the entity (for example
   `(604) 555-1234`) is stored in the stored form in the target. The setter reads typed values in any
   state. The brief covers numbers and unreadable text, and both copy exactly.
6. **`Billing3rdPartyAddress` on H2.** Its H2 schema, built from the entity, has nullable
   telephone/fax (no `nullable=false`), so the NOT NULL insert row is checked as "holds '' in both"
   rather than against a NOT NULL constraint.
7. **Constructors that assign fields directly were left alone:** `SecProvider`, `Billingreferral`,
   and the `Facility`/`Provider` copy constructors. The copy constructors copy stored values. The
   `SecProvider` and `Billingreferral` field constructors have no callers in `src/main`, but a future
   caller passing typed text would store it as typed.
8. **Deferred to B30:** floors and `pathBindings`.

## Fix round 1 (Codex continuation)

Status is DONE for the three Important findings. Local commit
`e1ec0c54d78db201eb30b1b3514facfb5004971b` follows `2347b737247`. The controller
owns the scoped re-review, the MariaDB ON and BC runs, and push.

- A postback of a stored whitespace-only phone or extension keeps its original text and causes
  zero Hibernate entity updates. A newly entered blank clears a populated field, and a placeholder
  entered over stored whitespace clears it. The regression checks the getter, setter, flush,
  native bytes and update count in both converter states across all 39 mapped entity-column pairs.
  The existing tests verify the explicit null and empty setter rules, including Demographic.
- Specialist phone and fax assignments keep all whitespace in unreadable text. A changed empty
  value still stores SQL NULL. Direct setter tests and `BeanUtils` copies from native database
  rows cover both fields.
- The CDS crosswalk now describes the captured native `demographic.phone` and `phone2` values.
  The mapper collapses whitespace for the 25-character `phoneNumber` element and carries exact
  native values when the element cannot hold them or whitespace collapsing changes them. No
  pinned implementation source changed, so the generated crosswalk updates the review digest.

The red run used this selector:

```sh
mvn -B -ntp -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 \
  '-Dtest=PhoneColumnUnitTest#shouldKeepStoredWhitespace_whenTheShownValueIsPostedBack+shouldEmptyTheField_whenPlaceholderReplacesStoredWhitespace+shouldEmptyTheField_whenWhitespaceReplacesANumber,PhoneEntityMappingIntegrationTest#shouldWriteNothing_whenStoredWhitespaceIsPostedBack+shouldCopyUnreadableTextExactly_fromANativelySeededSpecialist,ProfessionalSpecialistProfessionalContactUnitTest#shouldKeepUnreadableTextExactly_whenPhoneAndFaxAreAssigned' test
```

The green run used these classes:

```sh
mvn -o -B -ntp -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 \
  '-Dtest=PhoneColumnUnitTest,PhoneEntityMappingIntegrationTest,DemographicNullableFieldsFlushIntegrationTest,ProfessionalSpecialistProfessionalContactUnitTest,ProfessionalSpecialistAddressUnitTest,ProfessionalSpecialistDaoIntegrationTest,ProfessionalSpecialistsManagerUnitTest,SpecialistContactEditPersisterIntegrationTest,PhoneMappingPolicyUnitTest,PhoneEntityBeanShapeUnitTest,CdsExportDemographicMapperUnitTest,CdsExportDemographicPhonesMapperUnitTest,CdsExportDemographicPhoneProjectionServiceUnitTest' test
```

The JDK 25 focused Maven run before the code changes reproduced 87 failures in 87 invocations,
with zero errors and skips. The scoped run after the changes passed all 628 invocations, with
zero failures, errors and skips.

| Suite | Passed |
|---|---:|
| `PhoneColumnUnitTest` | 13 |
| `PhoneEntityMappingIntegrationTest` | 473 |
| `DemographicNullableFieldsFlushIntegrationTest` | 19 |
| `PhoneMappingPolicyUnitTest` | 1 |
| `PhoneEntityBeanShapeUnitTest` | 40 |
| `ProfessionalSpecialistAddressUnitTest` | 14 |
| `ProfessionalSpecialistProfessionalContactUnitTest` | 5 |
| `ProfessionalSpecialistDaoIntegrationTest` | 6 |
| `ProfessionalSpecialistsManagerUnitTest` | 6 |
| `SpecialistContactEditPersisterIntegrationTest` | 4 |
| `CdsExportDemographicMapperUnitTest` | 22 |
| `CdsExportDemographicPhoneProjectionServiceUnitTest` | 10 |
| `CdsExportDemographicPhonesMapperUnitTest` | 15 |

The CDS crosswalk generator and `--check` both passed for 407 fields. Crosswalk SHA-256 is
`fa68e31257fc2c60a904470575538d79bb8676f5dd445169f1806db7c72153f2`. Maven logs are in
`/workspace/work/carlos-b9-red.log` and `/workspace/work/carlos-b9-green.log`.

The constructor minor remains deferred to whole-branch review. B18 owns digit search, B23
and B24 own CDS import provenance and export behavior, and B30 owns floors and path bindings.

Independent re-review approved all three fixes. On the corrected commit, MariaDB 11.8.8 tier B passed on both ON and BC, with seven schema and five storage-check tests per province and zero skips, failures or errors.
