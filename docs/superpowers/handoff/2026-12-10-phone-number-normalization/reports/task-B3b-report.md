# Task B3b report: Remove fixes H and L

Status: DONE_WITH_CONCERNS
Commit: `201304e5a fix: never read a phone value with two area codes as one number` on
`claude/phone-normalization-2026.08` (not pushed). Base: b5aaa07dc.

## What was implemented

- `PhoneFix`: `H` and `L` removed. The values are now `A B C D E G I J K`. `allowedOn` matches
  the spec's second table: A B C D E G J are allowed on every route except SETTER; I is allowed
  except in a fax field; K is allowed except on FORM. The class Javadoc says there is no fix H or L.
- `PhoneNumberParser`: removed `fixH`, `fixL`, their `case` arms, and the helpers only they used
  (`LEADING_AREA_CODE`, `stripLeading`). `NANP_STORED`, `digitRuns`, `isGroupedThreeThreeFour`
  and `fold` stay because other code still uses them. The earliest-letter rule (`agreedFix`)
  stays.
- `PhoneReadContext`: `clinicPrefix` removed. The record is now
  `(kind, route, recordRegion, localAreaCode)`. `of(kind, route)` keeps its signature.
- `PhoneRoute`: `ADD_PATIENT_FORM` removed. The `FORM` Javadoc now says the add-patient form is a
  form and its prefill is not read as a prefix.
- Deleted `CanadianAreaCodes.java`, `src/main/resources/phone/canadian-area-codes.json` (the
  directory is gone too) and `CanadianAreaCodesUnitTest.java`.
- Tests:
  - `PhoneFixUnitTest`:
    - The table is now 9 fixes × 5 routes × 4 kinds.
    - `shouldNameTheEarlierLetter_whenTwoFixesAgree` is deleted.
    - New `shouldRefuseTwoAreaCodes_onEveryRoute`. It reads 7 values in PHONE, FAX and
      PATIENT_PHONE on FORM, MACHINE, CDS_IMPORT and CONVERSION. Each must be REFUSED with no
      fix, with an empty `fixReadings`, and with the expected reason. `takeOut` on CONVERSION
      must be EMPTY with the whole value as `movedText` and no fix.
    - The generators lost the H and L typos. `PREFIX`, `clinicPrefixDropped` and
      `sameProvinceAreaCodeDropped` are gone.
    - The 4-arg constructor is used throughout.
  - `PhoneNumberCasesUnitTest`:
    - The case file is now read without `prefix`.
    - The shape test asserts that no case has a `prefix` key and that the route is one of
      form, machine, cds-import, conversion or setter.
    - The Javadoc of `upper()` was updated.
  - `PhoneTakeOutUnitTest`:
    - 4-arg constructor.
    - `MESSAGE_TABLE` gains `250-778-716-8990` and `905-416-555-1234` → DIGIT_COUNT. The
      spec's message table names both; this was not in the brief's table but mirrors the spec.
  - `PublicSourceCorrectionsUnitTest`: 4-arg constructor.

Files changed:
- /home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/PhoneFix.java
- /home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/PhoneNumberParser.java
- /home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/PhoneReadContext.java
- /home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/PhoneRoute.java
- deleted: .../phone/CanadianAreaCodes.java, src/main/resources/phone/canadian-area-codes.json,
  src/test/.../phone/CanadianAreaCodesUnitTest.java
- /home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhoneFixUnitTest.java
- /home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhoneNumberCasesUnitTest.java
- /home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/PhoneTakeOutUnitTest.java
- /home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/conversion/PublicSourceCorrectionsUnitTest.java
- /home/user/carlos-release/scripts/fixtures/phone/phone-number-cases.json

## TDD evidence

Command, used for both runs:
`cd /home/user/carlos-release && JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o -q test -Dtest='Phone*UnitTest,PublicSourceCorrections*UnitTest'`

**RED**, before any main-code change. The case file had been rewritten and the test changes
that compile against the old API were made: table, new test, deleted test, H/L typo generators
removed. The 5-arg constructor still took a null prefix at that point.
```
Tests run: 39, Failures: 5, Errors: 0
PhoneFixUnitTest.shouldAllowEachFix_onlyWhereItsRowSays:58   Expected size: 11 but was: 9
PhoneFixUnitTest.shouldChangeOnlyWhatTheFixAllows_forGeneratedInput:201 [values fixed by H]
PhoneFixUnitTest.shouldRefuseTwoAreaCodes_onEveryRoute:165
  e.g. [250-778-716-8990 in PHONE on MACHINE] ... (fix L read it as a number)
PhoneNumberCasesUnitTest.shouldReadEveryCase_asTheCaseFileSays:51
  [two area codes: 905-416-555-1234 (home phone) on conversion: outcome] expected "REFUSED" but was "NUMBER"
  [...: fix] expected null but was "L"
  [... taken out: stored] expected "" but was "+14165551234"
PhoneTakeOutUnitTest.shouldRefuseOnAForm_whatTakeOutWouldTakeApart:144
```
These failures are expected: fix L (and H, on the generator) still read every two-area-code
value as one number. The table has 11 fixes, not 9. The H generator no longer exists, so H was
seen only on soup input. The `[values fixed by H]` failure was incidental and went away when H
was removed.

**GREEN**, after the code change and the constructor arity changes: `exit=0`, no failures. The
surefire reports for this run:
```
PhoneFixUnitTest 7, PhoneLibraryBoundaryUnitTest 1, PhoneNumberCasesUnitTest 2,
PhoneNumberParserUnitTest 13, PhoneNumberUnitTest 11, PhoneTakeOutUnitTest 3,
PublicSourceCorrectionsUnitTest 2  — all Failures: 0, Errors: 0 (39 tests)
```
An intermediate run failed only on the bracketed refusal reason; see Concerns. The output has
only the JDK's `sun.misc.Unsafe` warnings from Maven/Guice and ByteBuddy, which are not from
this code.

Greps:
- `grep -rn "CanadianAreaCodes\|clinicPrefix\|ADD_PATIENT_FORM\|add-patient-form" src scripts/fixtures/phone`
  → nothing.
- `grep -rn "fixH\|fixL\|PhoneFix.H\|PhoneFix.L\b" src` → 48 hits, none of them in `phone/`.
  Every hit is an unrelated substring: `prefixLength`, `PrefixLookup`, `HL7VersionFixer.fixHL7Version`,
  `fixHeightOfTheText` in scratch/index.jsp. The word-bounded forms find nothing:
  `grep -rnw "fixH\|fixL" src` and `grep -rn "PhoneFix\.[HL]\b" src`.

## Case file rewrite (770 → 785 cases; take-out cases 174 → 194)

- Cases with fix H: 10. All refused now. The conversion cases each got a take-out twin; the
  add-patient-form cases were deleted as repeats (see below).
- Cases with fix L: 9. 905-416/905-905 patient-phone on machine; 250-778-716-8990 and
  905-416-555-1234 phone on machine, cds-import and conversion; 250-778 fax on conversion. Each
  read became `refused`/`digitCount` with no fix, plus a take-out twin.
- Other cases that named fix H or L ("is not used on a form, machine or setter") kept their
  outcome and were renamed. I also gave the machine reads in this group take-out twins
  (604604, 905-604, 905-011).
- Take-out twins: 17 in total. Each is `empty`, `stored`/`shown` `""`, the whole value in
  `moved`, `completed: false`, `formRefusal: "digitCount"`, `browser: false`, and has no
  `since` key.
- Add-patient-form cases: 16.
  - 7 moved to `form`: the rule 3 prefix case, and fix A 604=875-8223, B ×2, G ×2, I
    (patient-phone).
  - 9 deleted as repeats of form cases: 5 fix H add-patient-form cases; rule 2
    `604-555-1234*`, which repeats "rule 2: a star after a patient's number marks it
    preferred"; fix A `604_555_0123`; and the two fix A preference-mark cases. The script
    checked that each deleted case had the same outcome, stored value, preferred flag, fix and
    moved value as the case it repeats.
- 2 further cases deleted as repeats once `prefix` was gone: "fix H: not in a work phone" and
  "fix H: not with another prefix". Without a prefix both are identical to the rewritten
  conversion read of `905-604-555-1234`.
- `prefix` key: removed from all 770 cases. 30 cases had a non-null value.
- The rule 3 cases: `905-` stays `empty` on `form` and `conversion`, renamed "rule 3: the
  clinic's prefix 905- alone is empty in a home phone on a form / on the conversion".
- Names: "fix H"/"fix L" are gone. The cases are named "two area codes: <value> [(home phone) |
  (fax)] on <route>[, taken out]". The exception is `905-011 44 20 7946 0958`, named "a prefix in
  front of a whole number: …", which is the spec's own wording at line ~1405, because that value
  is not two area codes.
- New cases: 9.
  - `902-782-555-0123`, kind phone: form (`refused`/`digitCount`, browser true), conversion
    read (`refused`/`digitCount`), conversion take-out (`empty`, whole value moved).
  - `(250) 778-716-8990` and `(250) 604-555-0123`: the same three cases each, with refusal
    `noteBesideNumber` (see Concerns).
  - The brief's `250-778-716-8990` and `905-416-555-1234` (patient-phone) form and conversion
    cases already existed after the rewrite, so they were not added again.
- Existing `browser` flags were kept. The bracketed values in the new test use only 555-01XX
  numbers besides the ones the spec names.
- Lines not otherwise changed differ only by the removed `"prefix": null`. Their non-ASCII
  escapes were kept byte for byte.

## Self-review

- No H, L, prefix or ADD_PATIENT_FORM references remain in `src/` or the phone fixture,
  including Javadoc and comments. The remaining mentions are the deliberate "There is no fix H
  and no fix L" in `PhoneFix` and the add-patient note on `PhoneRoute.FORM`.
- `docs/superpowers/` was not touched. It still mentions these names in the plan and handoff,
  which is the controller's to update.
- A stale build output `target/classes/phone/canadian-area-codes.json` remains. It is untracked
  and harmless. `mvn clean` removes it.

## Concerns

1. **The bracketed two-area-code shapes refuse with `noteBesideNumber`, not `digitCount`.**
   `(250) 778-716-8990` and `(250) 604-555-0123` are REFUSED with no fix on every route, and
   take-out on the conversion empties them with the whole value moved, as asked. The refusal
   reason, though, is `NOTE_BESIDE_NUMBER` on FORM, MACHINE, CDS_IMPORT and CONVERSION.
   - The cause is the B4 classifier `numberBesideSomething`. `778-716-8990` reads alone, and
     the `(250)` group is not "joined", because `joinedDigits` needs a digit directly on each
     side of the space. B4's own cases `(+44) 604-555-0123` and `011 (250) 555-0123` get the
     same reason, `formRefusal: noteBesideNumber`.
   - The spec's message table names only the unbracketed shapes. However, "Fixing clear typos"
     (spec line ~836) says in general that a value with two area codes "On a form … is refused
     with the message for the wrong number of digits".
   - Following the instruction not to force it, I recorded the parser's actual reason
     (`noteBesideNumber`) in the case file and in the new test, with a comment. If the owner
     wants `digitCount` for the bracketed shapes, the classifier needs a rule for a bracketed
     area code in front of a whole number. That would also change B4's `(+44)` and
     `011 (250)` cases.
2. The task's second grep is not literally empty, because of unrelated substrings; see the
   Greps section. The word-bounded forms are empty.
