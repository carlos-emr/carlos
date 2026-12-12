# Task B3 report: the typo fixes

Status: DONE_WITH_CONCERNS
Branch: `claude/phone-normalization-2026.08` (worktree `/home/user/carlos-release`), not pushed.
Commit: `0852f0045 feat: fix eleven clear phone number typos, one at a time`

## What was implemented

- `PhoneFix.allowedOn(PhoneRoute, PhoneFieldKind)`:
  - SETTER: no fix.
  - A, B, C, D, E, G, J: every other route and kind.
  - I: every route except SETTER, never on FAX.
  - H: CONVERSION and ADD_PATIENT_FORM, PATIENT_PHONE only.
  - K, L: CONVERSION, MACHINE and CDS_IMPORT, never on FORM or ADD_PATIENT_FORM.
- `CanadianAreaCodes.provinceOf(String)`: two-letter province, or null.
  - Loaded lazily with Jackson from the new resource `src/main/resources/phone/canadian-area-codes.json`.
  - Source: the CNA "Canadian Geographic Area Code Relief History" PDF, updated 29 May 2026, checked 2026-12-10. The file records the source, URL and check date.
  - 55 distinct in-service codes. Planned codes 273, 387, 568 and 851 are left out. The PDF's own total says 56; I count 55 distinct codes in it.
  - Codes shared by several provinces or territories (782 and 902 for NS/PE, 867 for NT/NU/YT) are listed under `shared` and answer null.
  - A code listed under two provinces makes the load fail.
- `PhoneNumberParser.read`, step 6:
  - Runs only when rules 4 to 13 give no number.
  - Each allowed fix is tried alone on the folded value, with the preference mark off. A fix's candidate must read through rules 4 to 13.
  - If every fix that reads the value gives the same stored number, the earliest letter is named. If they disagree, none is used.
  - A rule 4 leftover dropped while reading the fixed value is reported as usual. Refusal reasons are unchanged from B2.
- Per-fix code:
  - A: strays `=_\`` between digits. All separator/removal choices must agree, with at most 4 strays.
  - B: label/bracket/`#` extension forms.
  - C and J: last-group extension, and an unbroken run of digits.
  - D: `00` becomes `+`.
  - E: trunk 0 after a country code. Only for supported regions whose national prefix is 0, never cc 1.
  - G: a phone or fax label at the start, by the field's own kind.
  - H: the clinic prefix typed before a whole number.
  - I: toll-free letters by the E.161 keypad. Refused when a letter run spells one of the 20 label words.
  - K: the record's country code added. Never for NANP regions, never as cc+trunk, and refused when ambiguous.
  - L: a doubled area code. Both area codes must be in the same province.
- `readExtension` applies fix B on every route except SETTER.
- Package-private `fixReadings(raw, context)` returns each fix's reading. Tests use it.
- No logging was added. The parser never logs.

## Tests and results

- `scripts/fixtures/phone/phone-number-cases.json` now has 582 cases.
  - Every example in the two fix tables, "Not fixed" and "How they are used" is on each route its row allows, and on one route it does not.
  - `since:"B3"` is removed. No case from before B3 changed apart from that removal.
  - New non-spec values use 555-01XX numbers.
  - Browser flag: false for D and E on a foreign number, and for any K or L case.
  - `T: 555-1234` with area 604 is marked `since:"B4"` (it needs take-out).
- `PhoneFixUnitTest`, 7 tests:
  - the allowance table;
  - 200,000 seeded two-typo values are never fixed (seed 20261211);
  - two disagreeing fixes give no number;
  - two agreeing fixes name the earlier letter (H and L);
  - 60,000 seeded values: each fix changes only what it may, and each fix is seen more than 200 times;
  - fix B in an extension field;
  - no area code follows a fix.
- `CanadianAreaCodesUnitTest.shouldKnowEveryCanadianAreaCode_fromTheNumberingAdministrator`.
- Final run:
  ```
  JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='Phone*UnitTest,CanadianAreaCodes*UnitTest'
  ```
  Result: 35 tests, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS.
  - PhoneFix: 26.8 s in the full run, with the two-typo test at about 18 s when run alone.
  - PhoneNumberParser: 20.4 s.

## TDD evidence

- RED 1: a compile failure, because `fixReadings` did not exist yet.
- RED 2: with a stub `fixReadings` returning `Map.of()` and no step 6, the same command failed: case-file mismatches, and in `PhoneFixUnitTest` the fix B extension, agree, allowance and disagree tests (4 failures and 1 error out of 35).
- `CanadianAreaCodes` and `allowedOn` were written before that RED run, so their tests passed in it. That part was not test-first.
- GREEN: the same command, 35 run, 0 failures, BUILD SUCCESS.
- Problems found while getting to GREEN, and their fixes:
  - `TEL:+…` is the RFC 3966 scheme, not a label. The generator now uses `TEL: `.
  - K accepted cc+trunk+national, which is an E+K combination. That is now refused.
  - `1-877-WORK-NOW` was being read by I. I now checks letter runs for label words.
  - The library logged a warning for region `001`. E and K now check that the region is supported.
  - K typos that coincide with a value already readable in NANP are skipped by the generator. The parser refuses K when cc+0+rest is also a valid, different reading.

## Files changed

- `scripts/fixtures/phone/phone-number-cases.json`
- `src/main/java/io/github/carlos_emr/carlos/phone/CanadianAreaCodes.java` (new)
- `src/main/java/io/github/carlos_emr/carlos/phone/PhoneFix.java`
- `src/main/java/io/github/carlos_emr/carlos/phone/PhoneNumberParser.java`
- `src/main/java/io/github/carlos_emr/carlos/phone/PhoneRoute.java` (Javadoc only)
- `src/main/resources/phone/canadian-area-codes.json` (new)
- `src/test/java/io/github/carlos_emr/carlos/phone/CanadianAreaCodesUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneFixUnitTest.java` (new)

## Self-review findings

- No value is logged or put in an exception message. libphonenumber stays inside the phone package. The new files have the SPDX CARLOS header. All test names have exactly one underscore. No `@author`.
- Javadoc that said "not applied yet" is updated in `PhoneNumberParser` (class and `read`) and in `PhoneRoute`.
- `takeOut` is still B2's stand-in, with its contract unchanged.
- Patterns run only on input capped at `MAX_INPUT_LENGTH`. Fix A's combinations are capped at 2^4.

## Concerns

1. The disagree test uses C against K, not A against C. A and C can never both read the same value: A's candidate has no stray left, and C's keeps it, which rule 5 refuses. The test uses `639-555-0123-45` on a PH record. C gives `+16395550123;ext=45` and K gives `+639555012345`, so the value is refused. With no country on the record it reads by C.
2. Shared area codes (782, 902, 867) answer null from `provinceOf`, so fix L never applies to them, even within one province.
3. `allowedOn` follows the brief literally for the EXTENSION kind: A–G, J, I, K and L answer true there. Only B is ever tried on an extension field.
4. H's browser flag is true on the add-patient form. The spec has the browser do H there, and I read "K/L never run on a form" as covering only K and L.
5. Runtime: `PhoneFixUnitTest` takes about 27 s in the full parallel run, under the one-minute budget. Coverage-floor and verification rows are left to B30, as in B2.
6. The CNA total of 56 does not match the 55 distinct codes counted from the same PDF. Worth a second look when the list is next refreshed.

## Fix round 1

Commit: `63f7cc7dc fix: hold phone typo fix G to the spec's colon labels` (on FIX_BASE 0852f0045, not pushed)

| Finding | Change | Covering tests |
|---|---|---|
| I1: G accepted `T.` / `.:` labels | `PHONE_LABEL` is now `(phone\|tel\|ph\|t): ?` and `FAX_LABEL` is now `(fax\|f): ?`. The test generator's `"ph. "` became `"ph: "` and `"PHONE:"`. | Case file: `T. 604-555-0123` (form, conversion), `Tel. 604-555-0123` (conversion) and `F. 604-555-0123` on a fax (form, conversion) are refused with `noteBesideNumber` and no fix. |
| M1: add-patient-form cases | Case file entries only. | A (`604=875-8223`, `604_555_0123`), B (`604-684-5794 ex 2`, `604-555-0123 (x22)`), G (`T: 604-560-0143`, `Phone: 604-555-0123`) and I (`1-800-FLOWERS`), each on add-patient-form in a patient phone with prefix `905-`. |
| M2: preference mark plus a fix | Case file entries only. | `*604=555-0123` and `604_555_0123*` in a patient phone on form, add-patient-form and conversion read as A with `preferred: true`. |
| M4: I's whole-run label check | A comment on why whole runs are compared; the behaviour is unchanged. | `1-800-MYCELL1` reads as I (`+18006923551`). `1-800-PRESENT` reads as I (`+18007737368`): it contains RES but is not refused. `1-800-555-CELL` is refused with `noteBesideNumber`. Each is on form and conversion. |
| M5: deprecated `fields()` | `JsonNode.properties()` replaces it in `CanadianAreaCodes` and its test, and the test's `fieldNames()` loop is gone too. | Existing test. |
| M6: shared block checked at load | Package-private `CanadianAreaCodes.parse(JsonNode)` fails when a shared code is also under a province, or a code is under two provinces. | `CanadianAreaCodesUnitTest.shouldRefuseTheList_whenASharedCodeIsAlsoUnderAProvince` and `shouldRefuseTheList_whenACodeIsUnderTwoProvinces`. |
| M7: H/L allowance too loose | `clinicPrefixDropped`: the dropped digits must equal the clinic prefix's. `sameProvinceAreaCodeDropped`: the dropped area code must be Canadian and in the same province as the result's area code. | `PhoneFixUnitTest.shouldChangeOnlyWhatTheFixAllows_forGeneratedInput`: still more than 200 values each for H and L, and no failures. |

The case file went from 582 to 606 cases. No earlier case changed; the only removed line is the old last case, which changed only to gain a trailing comma.

RED: the parser's labels were temporarily put back to the old patterns, and only the case file and area-code tests were run:
```
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='PhoneNumberCasesUnitTest,CanadianAreaCodes*UnitTest'
[ERROR] Tests run: 2, Failures: 1 ... in phone number case file
[fix G drops only labels with a colon: T. 604-555-0123 on form: outcome] expected: "REFUSED"
[fix G drops only labels with a colon: T. 604-555-0123 on form: fix] expected: null
... (the same for conversion, and for Tel.)
```
M6's tests were written together with `parse`, so they were not red first.

GREEN, with the code restored:
```
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='Phone*UnitTest,CanadianAreaCodes*UnitTest'
Tests run: 11 ... PhoneNumber
Tests run: 1  ... libphonenumber boundary
Tests run: 3  ... CanadianAreaCodes
Tests run: 2  ... phone number case file
Tests run: 13 ... PhoneNumberParser (19.08 s)
Tests run: 7  ... PhoneFix (28.95 s)
Tests run: 37, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

Left as instructed: shared area codes get no fix L (the owner is deciding), and the C-vs-K disagree test stays.
