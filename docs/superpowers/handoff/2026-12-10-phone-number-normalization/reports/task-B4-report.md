# Task B4 report: taking out what is not the number; the corrections file

Status: DONE_WITH_CONCERNS (minor; see Concerns)
Branch: `claude/phone-normalization-2026.08` (worktree `/home/user/carlos-release`), not pushed.
Commit: `ddb3644ce feat: take out what is not the number; add the reviewed corrections`

## What was implemented

- `PhoneNumberParser.takeOut(raw, context)` is complete. The signature and the `PhoneReading`
  contract are unchanged.
  - It calls `read` first. A number or an empty answer is returned as it is.
  - **Step 7** runs only on `CONVERSION`, only in `PHONE` or `PATIENT_PHONE`, and only with an area
    code shaped `[2-9]XX` that is not N11.
    - The value, without its mark, must be exactly seven digits grouped as a local number once rule 4
      has removed its extension or leftover (`LOCAL_SEVEN`).
    - The exchange may not be N11.
    - It is completed as `area-local tail` and read by rules 4 to 13. Fixes are never involved.
  - **Step 8** looks for the first stretch from the left that reads as a whole number and stands on
    its own.
    - A stretch starts at a digit, `(` or `+`. It ends at a digit, at `)`, or at the end of the value,
      so rule 4 still drops a leftover label there. Its brackets must pair up within it.
    - For each start the longest stretch is tried first, so an extension stays with its number.
    - The stretch is read by rules 4 to 13. In a second pass it may instead be read by step 7, so a
      full number is preferred over seven digits plus the area code.
    - "Stands on its own" follows the spec's definition. The joining characters are a space, `-`, `.`
      and `=`, `_`, `` ` ``. A `+`, or a `+` followed by one joining character, before the stretch
      also disqualifies it. A bracket directly before or after the stretch is looked through, so
      `1 (778) 555-0153` and `(250` cut out of `(250) 555-…` are not kept.
  - **`movedText` is the value as sent.** Rule 1 now records, for each folded character, its index in
    the raw value (`Folded`).
    - Each moved piece (before and after the kept stretch) is trimmed in folded coordinates and cut
      from the raw value. The trim removes spaces; `, ; / -` at either edge; `.` at the leading edge
      only, so `Dr.` keeps its period; an enclosing bracket pair; and an unpaired edge bracket. `:` is
      kept, so `T:` and `Cell:` stay as written.
    - Pieces are joined by one space.
    - With no number kept, the whole value moves as sent (ends trimmed), including any `*`.
  - The preference mark is taken off first, so `555-1234*` is completed and marked. A kept number
    never moves its mark.
- Classifier change (B2): the joining characters used to choose a refusal reason now include fix A's
  strays, as the spec's "stands on its own" says. `604-555-0123=4` on a form is now `notANumber`, not
  `noteBesideNumber`. No B2 or B3 case changed.
- `PublicSourceCorrections` (`phone.conversion`):
  - `load()` reads `phone/public-source-corrections.json` from the classpath.
  - `find(table, key, field, storedExactly)` returns `Optional<Correction>`, matching all four exactly.
  - `record Correction(corrected, error, source, checkedOn)`.
  - Added because the test must iterate: `entries()` and `record Entry(table, key, field, stored, correction)`.
  - The load fails on a missing field, or on a correction that is not in the stored form. Nothing is
    logged.
- `pom.xml` has a new resource entry that copies only `scripts/fixtures/phone/public-source-corrections.json`
  to `phone/`, unfiltered. It does not collide with B3's `src/main/resources/phone/canadian-area-codes.json`.
- `scripts/fixtures/phone/public-source-corrections.json`:
  - The eleven rows are verbatim from the spec, each with `checkedOn: "2026-12-10"`.
  - `source` is the link.
  - `sourceTitle` holds the spec's Source text, including "(listed at 108-4330, the record says 4336)".
  - The two "the same switchboard" rows carry the link of the switchboard they refer to: RJH for
    05788 and VGH for 8117.
  - `error` drops the spec's backticks (`a doubled 2`).

## Case file (606 → 713 cases)

- `since: "B4"` was removed from 4 cases; none remain. `PhoneNumberCasesUnitTest` now asserts that no
  case has `since`, and its pending-case path is gone.
- Every take-out case carries `completed` (asserted against `areaCodeAdded`) and `formRefusal`.
- 107 new `takeOut` cases (all `browser: false`):
  - **Spec examples, on route `conversion`, each in a phone and a fax field, with and without area
    code 604** (variants identical to an existing case are not repeated). The examples:
    - from the take-out section: `unlisted`, `604`, `911`, `604-555-123`, `6040-870-3277`,
      `604-555 CELL`, `555-1234`, `604-555-1234 (mom)`, `Dr Smith 604-555-1234 x22`,
      `604-555-1234 or 778-555-0000`, `250-519-7700 x1-2789`, `604-555-1234 (22)`, `021-913-6660`,
      `604-555-1234 5`, `604-555-1234 7785550000` and `+604-555-1234`;
    - from "stands on its own" and the fix rules: `T: 604=555-1234`, `555=1234` and `T: 555-1234`;
    - from the conversion table: `555-1234 (mom)` and `604-555-1234 x 7785550000`.
  - **Seven-digit completion**:
    - Completed with an extension or with a leftover: `555-1234 x22`; `555-1234 loc`, completed with
      `leftover: true` (the spec decides).
    - Completed spec examples: `682-2344 x201`, and the BC directory's `520-4000`,
      `370-8111 ext 141` and `985-8053`. `1-999-9999` is emptied.
    - Groupings: `5551234`, `555 1234`, `555.1234`.
    - Not completed:
      - service-code exchanges 211, 411 and 911;
      - a 310 number, whether alone (`310-1234`, which `read` already gives) or beside a note
        (`310-1234 (mom)` keeps `+13101234`);
      - on machine, CDS import or setter routes;
      - with an operator area code of `911`.
    - `555-1234*` and `*555-1234` on a patient phone are completed and marked. With no area code the
      value is emptied, not marked, and its `*` moves. In a fax field it is emptied.
    - `*555-1234 (mom)` is completed and marked, and moves `mom`.
    - Next to a full number, the full number is kept: `555-1234 or 604-555-0123`. Of two seven-digit
      values, the first is completed.
  - **Value as sent**: full-width `６０４－５５５－１２３４ (ｍｏｍ)` with a no-break space moves `ｍｏｍ`;
    `un  listed`, with no-break spaces, moves whole as sent.
  - **Other**:
    - Notes on both sides of a number are moved and joined by a space.
    - `Cell:` in a home phone moves out as a note.
    - A `+` or `011` in front is never left off: `+ 604-555-0123` and `011 604-555-0123 x` are emptied.
    - `604-555-0123=4` is emptied, because a stray joins digits.
    - A leftover at the value's end is dropped, but a label inside the text moves.
    - A marked number beside a note keeps its mark.
    - `+44 20 7946 0958 (London office)` keeps the London number.
- **B3's `T: 604=555-1234` take-out cases** (phone, with and without 604, `empty`, moving the whole
  value) were re-checked against the real take-out. They are correct per the spec: `555-1234` is joined
  to `604` by `=`. They are unchanged apart from the two new keys.
- **Two-area-code values** (`250-778-716-8990`, `905-416-555-1234`, `905-905-555-1234`,
  `604604-555-1234`, `902-782-555-0123`): per the updated brief they are left to B3b. None were added.

## Form refusals (B2 reasons settled)

`shouldRefuseOnAForm_whatTakeOutWouldTakeApart` first checks the spec's message table, value by value,
on a `FORM` phone field:

| Values | Refusal |
|---|---|
| `555-1234` | `AREA_CODE_NEEDED` |
| `604`, `604-555-123`, `6040-555-1234`, `9-604-555-1234` | `DIGIT_COUNT` |
| `(mom)`, `(22)`, `604-555 CELL` | `NOTE_BESIDE_NUMBER` |
| `or 778-555-0000`, `7785550000` | `MORE_THAN_ONE_NUMBER` |

It then checks every take-out case:

- A case whose own route refuses it must be refused on `FORM` with its `formRefusal`. That reason must
  be one of the five, and must equal the table's reason where the value is in the table.
- A case with no `formRefusal` (only `310-1234`) must read as a number already, and take-out must give
  the same answer.

All of B2's and B3's recorded refusal reasons agreed with the table, so no existing case's reason
changed. The one classifier change (strays as joining characters) is described above.

Readings recorded in `formRefusal`, where the table is silent:

- A number beside a note: `noteBesideNumber`. This covers `Dr Smith … x22` and `250-519-7700 x1-2789`.
- Seven digits beside a note: `noteBesideNumber`. This covers `T: 555-1234` and `555-1234 (mom)`.
- `604-555-1234 5` and `1-999-9999`: `digitCount`.
- `021-913-6660`, `+604-555-1234` and `555=1234`: `notANumber`.
- `T: 604=555-1234`: `noteBesideNumber`.

## Tests and results

Command:

```
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='Phone*UnitTest,CanadianAreaCodes*UnitTest,PublicSourceCorrections*UnitTest'
```

Output:

```
Tests run: 11 ... PhoneNumber
Tests run: 1  ... libphonenumber boundary
Tests run: 2  ... public-source phone corrections (5.3 s)
Tests run: 3  ... CanadianAreaCodes
Tests run: 2  ... phone number case file
Tests run: 3  ... taking out what is not the number (15.4 s)
Tests run: 13 ... PhoneNumberParser (20.2 s)
Tests run: 7  ... PhoneFix (24.8 s)
Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

`scripts/cds-spec-crosswalk.py --check` passes.

### `PhoneTakeOutUnitTest`

It generates 100,000 values with seed 20261212. Each is built from fictional numbers (`555-01XX` in
several NANP groupings, seven-digit locals, the spec's London number), extensions, leftovers, words,
digit runs, `+`/`011`/`00`/brackets, and joiners that include the strays and a no-break space. Each
value is read on conversion, machine or CDS import, in a phone, fax or patient field, with area code
604 or none. The take-out results are computed once and shared by the two property tests.

- `shouldNeverCutANumber_outOfALongerRunOfDigits` checks every number kept with no fix, using an oracle
  written independently of the parser.
  - The number's digits must appear as typed: with or without a leading `1`, with `011`, or as the seven
    typed digits when the area code was added.
  - Only number punctuation may sit between them, and the extension run must follow.
  - Nothing may join them to more digits. A `+` (with at most one joiner) and adjacent brackets count as
    the number's own.
  - More than 5,000 of the samples are take-out keeps.
- `shouldNeverReturnRefused_fromTakeOut` checks two things.
  - No outcome is `REFUSED`.
  - For readings without a fix, the moved text and the kept number account for every non-separator
    character typed. In multiset terms: the moved text is a part of the input; what remains has exactly
    the number's typed digits plus its extension; and the only other characters left are `+`, the mark,
    and label letters where an extension or leftover was read. Readings with a fix are left to
    `PhoneFixUnitTest`, which already pins what each fix may change.
- `shouldRefuseOnAForm_whatTakeOutWouldTakeApart`: as described under "Form refusals".

### `PublicSourceCorrectionsUnitTest`

- `shouldHoldOnlyReviewedCorrections_inTheFile` checks that there are exactly eleven entries, and for
  each one that:
  - its source starts with `https://`, it has an error, and its date is 2026-12-10;
  - its correction matches the grammar verbatim and `isStoredShape`;
  - `takeOut(stored)` on `CONVERSION`, with area code 604 and with none, does not give the correction;
  - `find` returns it.
- `shouldMatchOnlyTheExactStoredValue_whenLookingUpACorrection`:
  - `9038` / `604-682344` is present.
  - `604-682-2344`, a leading space, field `fax` and table `billingreferral` are all empty.
  - Key `5788` (without the leading zero) is empty; `05788` is present; null is empty.
- What the rules make of each stored value:
  - `875-4111 (63711)` with 604 gives `+16048754111` and moves `63711`. That differs from the correction
    `+16048754111;ext=63711`, so the property holds.
  - Every other stored value is emptied.

## TDD evidence

- **RED 1.** The test classes were written before `PublicSourceCorrections` existed. The run failed with
  `COMPILATION ERROR … cannot find symbol class PublicSourceCorrections`.
- **RED 2.** After `PublicSourceCorrections` and the pom entry were added, `takeOut` was still B2's
  stand-in:
  - `phone number case file` failed every take-out number case: outcome, stored, shown, moved and
    completed. Examples: `604-555-1234 (mom)`, `seven digits with the operator's area code`,
    `Dr Smith 604-555-1234 x22`.
  - `shouldRefuseOnAForm` failed: `604-555-0123=4` expected `notANumber` but was `noteBesideNumber`.
  - `shouldNeverCutANumber` failed: too few keeps.
  - Overall: 42 tests run, 3 failures. `shouldNeverReturnRefused` passed against the stand-in, which
    empties every refused value.
- **GREEN, first implementation.** The case file and form tests passed. The cut-out property found 25+
  values where a stretch started just after `(` (for example `1 (778) 555-0153` from `1 (250) … 1 (778) …`).
  - Fix: a bracket directly before or after a stretch is looked through, and a stretch's brackets must
    pair up. This also stopped `+-788195814878 (250` taking `250` out of `(250) 555-0165`.
  - The oracle was also wrong in one place: it did not accept `+ 1-…` / `+-1 …`, which rule 5 and the
    library read as the number's own `+`. It was corrected to accept them.
- **GREEN.** The full set passed: 42 tests, 0 failures.

## Files changed

- `pom.xml` (resource entry)
- `scripts/fixtures/phone/phone-number-cases.json`
- `scripts/fixtures/phone/public-source-corrections.json` (new)
- `src/main/java/io/github/carlos_emr/carlos/phone/PhoneNumberParser.java`
- `src/main/java/io/github/carlos_emr/carlos/phone/conversion/PublicSourceCorrections.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneNumberCasesUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneTakeOutUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/phone/conversion/PublicSourceCorrectionsUnitTest.java` (new)

Coverage-floor and release-verification rows are left to B30, as in B1 to B3.

## Self-review

- **Completeness:** every example in the take-out section and in "stands on its own" is covered, with
  and without 604, in phone and fax. The completion rules, the brief's `555-1234 loc` and the eleven
  corrections are covered.
- **Digit safety:** take-out never joins digits, never invents digits (completion adds only the
  operator's area code, flagged `areaCodeAdded`), and never leaves a `+` off. The independent oracle
  holds over 100,000 values.
- **No PHI:** nothing is logged and no exception message holds a value. Test failure messages print
  only generated fictional values.
- **Header and naming:** new files carry the SPDX CARLOS header; there are no `@author` tags; every test
  name has exactly one underscore; all test classes are `@Tag("unit")`. The new class sits in
  `phone.conversion`, inside the library boundary, and does not import the library.
- **Encoding:** the fold now writes the full-width, dash and minus bounds as `\uXXXX` escapes instead of
  literal characters. The behaviour is unchanged, and the rule-1 cases pass.
- **YAGNI:** `Entry`/`entries()` exist only because the brief's test must iterate the file.
  `sourceTitle` keeps the spec's verbatim Source text, which the review page will need.

## Concerns

1. **The worst-case time for a hostile 256-character take-out is about 27 ms** (`(1)` repeated): there
   are many bracket-balanced stretches that each go to the library. Typical values take under 1 ms.
   Input is bounded by `MAX_INPUT_LENGTH`.
2. **Two readings the spec does not settle:**
   - A full number is preferred over completed seven digits when both stand on their own.
   - Seven digits beside a note get `noteBesideNumber` on a form, not `areaCodeNeeded`.
3. **The source links for the two "same switchboard" rows** are taken from the rows they refer to (RJH
   for 05788, VGH for 8117), because the spec's own Source cell for those rows has no link.
4. **The commit trailer names the model,** because the dispatch prescribed the exact `Co-Authored-By`
   line. That conflicts with the instruction not to put a model name in commits.

## Fix round 1

Commit `02a2f82f6` on `claude/phone-normalization-2026.08` (base `ddb3644ce`), not pushed.

### What changed

- **Critical 1 (bracketed area code).** In `PhoneNumberParser.standsOnItsOwnBefore`, a group in round or square brackets that holds a digit or a `+` now joins like a digit (`joinsLikeADigit`). This applies when the group is directly before the stretch or one joining character away. An opening bracket (round or square) directly before is still looked through, and a closing one directly after. `(604) 555-0123` alone and `1 (778) 555-0153` still read as they are, and `(250` is not cut. Bracket groups after a number do not join, because the spec keeps `604-555-1234 (22)` and moves `22`.
- **Important 1 (prefix through joiners).** `prefixInFront` skips any run of joining characters and opening brackets before checking for `+`, or for `011` or `00` standing as digits of their own.
- **Important 2 (oracle).** The take-out property in `PhoneTakeOutUnitTest` was rewritten without the parser's helpers.
  - `standingSpans` puts the design's words into code. A `+`, `011` or `00` in front, through joiners or opening brackets, is allowed only when the kept digits are all of the number (its international reading). A seven-digit completion never allows one.
  - A NANP number may be typed without its `1` only when no prefix is in front. The `) ` leniency and the `+ - ` leniency are gone.
  - `accountedFor` now needs a standing span of the kept number. Everything outside that span, with the preference mark taken off, must equal the moved text. Separators and brackets are not counted. So an unmoved `+` or label letter counts only when it sits inside the kept number's own text: its digits, its prefix as rule 5 reads it, its extension and label, or a dropped leftover.
  - The generator now also makes square-bracket groups, `9`, `[`, `]`, `+ -`, `--` and ` -- `.
- **Minors.**
  - `addNote` keeps a `-` directly before digits (`604-555-0123 / -28775216` moves `-28775216`).
  - `Folded.whole()` keeps a `tel:` that the fold took off, so `tel:+abc` moves `tel:+abc`.
  - `addNote` and `closingBracket` treat square brackets as they treat round ones. Without this, the number's own `[ ]` was moved as the note `[ ]`.
  - The `takeOut` Javadoc now says: "The archive always keeps the whole original value; the moved text is the note as typed."
- **Case file (+35 take-out cases, all CONVERSION, PHONE).**
  - With area code 604 and with none: `9-(250) 555-0123`, `+ (250) 555-0123`, `011 (250) 555-0123`, `9 (250) 555-0123`, `[250] 555-0123`, `(+44) 604-555-0123`, `(011) 604-555-0123`, `+ - 604-555-0123`, `+--604-555-0123`, `011 - 604-555-0123` and `00 - 604-555-0123`. Each is emptied with all of the value moved.
  - Also with 604 and with none: `604-555-0123 / -28775216` (kept; moves `-28775216`), `tel:+abc` (emptied; moves `tel:+abc`), and `(604) 555-0123` and `1 (778) 555-0153` (read as they are).
  - With no area code: `6040-870-3277`, `604-555 CELL`, `604-555-1234 (22)` (keeps `+16045551234`, moves `22`), `021-913-6660` and `604-555-1234 5`.
  - Each case has its form refusal.
- Left as ruled: the 11240 correction test and the 05788/8117 links.

### Covering tests

- `PhoneNumberCasesUnitTest.shouldReadEveryCase_asTheCaseFileSays`: the 35 new cases.
- `PhoneTakeOutUnitTest.shouldNeverCutANumber_outOfALongerRunOfDigits`: the new oracle (seed 20261212, 100,000 values).
- `PhoneTakeOutUnitTest.shouldNeverReturnRefused_fromTakeOut`: the new accounting check.
- `PhoneTakeOutUnitTest.shouldRefuseOnAForm_whatTakeOutWouldTakeApart`: the form refusal of each new case.

### Command

`JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='Phone*UnitTest,CanadianAreaCodes*UnitTest,PublicSourceCorrections*UnitTest'`

**RED: the final tests and case file against the pre-fix parser** (`git show ddb3644ce:…/PhoneNumberParser.java`, restored afterwards):

```
[ERROR]   PhoneNumberCasesUnitTest.shouldReadEveryCase_asTheCaseFileSays:51   (21 of the new cases)
[ERROR]   PhoneTakeOutUnitTest.shouldNeverCutANumber_outOfALongerRunOfDigits:77 [3025 numbers cut out of longer runs]
  "[[+ -] +1 778 555 0188  +44 20 7946 0958 x22`1] PHONE CDS_IMPORT 604 -> NUMBER +17785550188",
  "[(+44 20 7946 0958)_1 (250) 555-0150  (2505550110)] FAX CDS_IMPORT 604 -> NUMBER +12505550150",
  "[030, 6 1 (416) 555-0131`n/a] PATIENT_PHONE CONVERSION 604 -> NUMBER +16045550131", ...
[ERROR]   PhoneTakeOutUnitTest.shouldNeverReturnRefused_fromTakeOut:104 [3100 failures]
[ERROR] Tests run: 42, Failures: 3, Errors: 0, Skipped: 0
[INFO] BUILD FAILURE
```

**GREEN: after the fix:**

```
Tests run: 11 -- in PhoneNumber
Tests run: 1 -- in libphonenumber boundary
Tests run: 2 -- in public-source phone corrections (5.5 s)
Tests run: 3 -- in CanadianAreaCodes
Tests run: 2 -- in phone number case file
Tests run: 3 -- in taking out what is not the number (15.1 s)
Tests run: 13 -- in PhoneNumberParser (20.1 s)
Tests run: 7 -- in PhoneFix (25.2 s)
Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

### Notes for review

- The bracket-group rule is applied only before a number. The spec keeps `604-555-1234 (22)` and moves `22`, so a group after a number does not join it.
- The spec's words are "a group that holds a digit". Taken literally, a bracketed note with a digit in it, one joining character or less before a number, now empties the field. For example, `(after 5pm) 604-555-0123` is emptied.
- Rule 5 still reads `+ / 1 (250) 555-0194` as one number, including its `+`, because `/` is number punctuation for rule 5. The accounting allows that `+` as the number's own. `/` is not a joining character, so `+ / 604-555-0123` keeps `+16045550123` and moves `+ /` as a note.

## Fix round 2

Commit `5be80e258` on `claude/phone-normalization-2026.08` (base `02a2f82f6`). Not pushed. Spec: amended "stands on its own" and case 2 (carlos `8d6100519`).

### What changed

- **"Stands on its own" now looks past a run of joining characters.** Before the number, `standsOnItsOwnBefore` skips any run of joining characters. It then refuses a digit, a `+`, or the closing bracket of a group (round or square) that holds a digit or a `+`. After the number, `standsOnItsOwnAfter` looks through the number's own closing bracket, skips any run of joining characters, and refuses a digit. A bracketed group after a number is still a note.
  - Nothing is kept from `[250] - 555-0123`, `[250] -- 555-0123`, `9 -- 555-0123` or `9 - (250) 555-0123`.
- **Step 7, case 2.** `bracketedDigitsAfter` stops a completion when a group in brackets holding a digit or `+` follows the seven digits, directly or after joining characters. This applies in both completion paths: the whole value, and the second pass of `firstStandingNumber`.
  - `555-0123 (250)` and `555-0123 [250]` are emptied.
  - `555-0123 / 250` is still completed with 604 and moves `250`.
- **Javadoc narrowed.** The `takeOut` Javadoc now states the exact conditions, before and after the number. It replaces "an area code typed in brackets is never replaced" with: an operator's area code is never used for seven digits that a bracketed group holding a digit stands beside, before or after, directly or through joining characters. A group parted from them by anything else (`555-0123 / 250`) is a note.
- **Oracle.** The oracle's own `aloneBefore` and `endAfter` checks were changed the same way, without using the parser's code. A new `bracketedDigitsAfter` check refuses a completed number that a bracketed group with a digit follows. The property also reads 19 reviewed values, among them `[250] - 555-0123` and `9 -- 555-0123`, in every field kind, route and area-code context, alongside the 100,000 generated values.
- **Cases (+22, CONVERSION, with 604 and with none).**
  - PHONE: `[250] - 555-0123`, `[250] -- 555-0123`, `9 -- 555-0123`, `9 - (250) 555-0123`, `555-0123 (250)`, `555-0123 [250]`, `555-0123 / 250` (completed with 604, moves `250`; emptied with none), and `(after 5pm) 604-555-0123` (emptied, all moved).
  - FAX: `9-(250) 555-0123` and `(+44) 604-555-0123`.
  - `(250) - 555-0123`: rule 5 still reads it as `+12505550123`.
- **Unchanged.** `(604) 555-0123`, `604-555-1234 (22)` (keeps the number, moves `22`) and `Dr Smith 604-555-1234 x22` (keeps it with its extension, moves `Dr Smith`) give the same results as before, and no earlier case changed.

### RED: the new tests and cases against the round-1 parser

```
[ERROR]   PhoneNumberCasesUnitTest.shouldReadEveryCase_asTheCaseFileSays   (7 of the new cases)
[ERROR]   PhoneTakeOutUnitTest.shouldNeverCutANumber_outOfALongerRunOfDigits:77 [6377 numbers cut out of longer runs]
  among them: "[[250] - 555-0123] PHONE CONVERSION 604 -> NUMBER +16045550123"
              "[[250] -- 555-0123] PHONE CONVERSION 604 -> NUMBER +16045550123"
              "[9 -- 555-0123] PHONE CONVERSION 604 -> NUMBER +16045550123"
[ERROR]   PhoneTakeOutUnitTest.shouldNeverReturnRefused_fromTakeOut:104 [6400 failures]
[ERROR] Tests run: 42, Failures: 3, Errors: 0, Skipped: 0
BUILD FAILURE
```

### GREEN

`JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='Phone*UnitTest,CanadianAreaCodes*UnitTest,PublicSourceCorrections*UnitTest'`

```
Tests run: 11 -- in PhoneNumber
Tests run: 1 -- in libphonenumber boundary
Tests run: 2 -- in public-source phone corrections (5.4 s)
Tests run: 3 -- in CanadianAreaCodes
Tests run: 2 -- in phone number case file
Tests run: 3 -- in taking out what is not the number (14.2 s)
Tests run: 13 -- in PhoneNumberParser (18.1 s)
Tests run: 7 -- in PhoneFix (22.8 s)
Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

### Note

Read literally, case 2's guard also covers a bracketed extension after seven digits, such as `555-0123 (ext. 22)`: that group holds a digit, so those seven digits are not completed. Such a value would need fix B anyway, and step 7 never runs after a fix.
