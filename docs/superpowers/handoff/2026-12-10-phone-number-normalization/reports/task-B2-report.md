# Task B2 report

**Status:** DONE_WITH_CONCERNS (the concerns are minor; see the end).
**Commit:** `a75fab272` on `phone-normalization-release` (/home/user/carlos-release), not pushed.
Subject: `feat: read phone numbers by thirteen rules, from a shared case file`.

## What was implemented

- `PhoneNumberParser` (`read`, `takeOut`, `readExtension`, `fold`, `MAX_INPUT_LENGTH = 256`):
  - rules 1 to 13 in the spec's order. The fold is a single char loop with no regex. The length
    bound is checked after the fold and before any pattern runs. "Digit" means `'0'..'9'` everywhere.
  - rule 10 takes the digit runs before the library sees the value. The library is called with
    region `CA`, and its result is used only after rules 7 to 12 hold.
  - rule 13 is reported as `rangeRecognised` (`isValidNumber`) and never used to refuse.
  - `plainAmbiguous` is set for rule 11's plain E.164, `zerosOrX` for the zeros/x placeholder,
    `leftoverDropped` for rule 4's leftovers, and `markedPreferred` for rule 2. `digitCount` is the
    digits of the number part, without the extension or a leading `1` group.
  - A refusal is given a reason, so form messages can be chosen:
    - no ASCII digit gives `NOT_A_NUMBER`;
    - one side reads as a number and the other side has 7 or more digits: `MORE_THAN_ONE_NUMBER`;
    - one side reads as a number and stands on its own, and the other side has a letter or digit:
      `NOTE_BESIDE_NUMBER`;
    - other non-number characters give `NOTE_BESIDE_NUMBER` when they include a letter, and
      `NOT_A_NUMBER` otherwise;
    - `+` or `011` at the start gives `NOT_A_NUMBER`;
    - seven digits written as a local number give `AREA_CODE_NEEDED`;
    - a count other than 10 gives `DIGIT_COUNT`;
    - anything else gives `NOT_A_NUMBER`.
  - The sides offered to the library are bounded: 7 to 18 digits and at most 64 characters.
  - `SETTER` gets no preference mark, and in this task no fix and no area code on any route.
  - `takeOut` is `read`, then (until B4) only step 8's last case: a refused value becomes `EMPTY`
    with the folded whole value as `movedText`. It never refuses.
  - `read` with kind `EXTENSION` throws `IllegalArgumentException`. Use `readExtension`.
- New types:
  - `PhoneFieldKind`, `PhoneRoute`, `PhoneFix` (A B C D E G H I J K L).
  - `PhoneRefusal`, with `messageKey()` returning `phone.error.<camelCase>`.
  - `PhoneReadContext`, with `of(kind, route)` and non-null kind and route.
  - `PhoneReading` (with `Outcome`) and `ExtensionReading`.
- `PhoneNumber`:
  - B1's `readBack` hook is replaced by `PhoneNumberParser.readsBackAs(readable, stored)`, which
    reads on the `SETTER` route and skips the range check, since that is the library's costliest
    step.
  - The shown form is computed once per instance in a final-field record (racy but safe), so
    `toString` no longer formats twice. `PhoneNumberUnitTest` passes unchanged.
- `PhoneLibraryBoundaryUnitTest` now asserts that each source root exists (controller ruling).
- `package-info.java` names the parser and the case file.

## Case file: `scripts/fixtures/phone/phone-number-cases.json`, 201 cases

| Section | Count |
|---|---|
| The stored form | 6 |
| Rule 1 | 17 |
| Rule 2 | 11 |
| Rule 3: each word in two cases, plus `-`, `--`, `.`, area codes, zeros/x, `204`/`911`/`988` | 33 |
| Rule 4: the 10 spellings, variants, telephone-shaped extensions, fax, 13 leftovers, leftovers on every route | 41 |
| Rules 5 to 13 | 4 / 13 / 3 / 4 / 2 / 4 / 5 / 1 / 3 |
| What the library does to legacy values (ten rows; `604-555-1234*` as patient phone) | 11 |
| The standards' written forms | 9 |
| Extensions under "Standards": fix-B typos `since: B3`; second number by take-out `since: B4` | 5 + 1 |
| Extension field (`operation: extension`), 3 of them fix B `since: B3` | 18 |
| Review Focus 1 / 2 | 5 / 3 |
| Take-out (`since: B4`) | 2 |

- 9 cases are marked `since: B3` and 3 are marked `since: B4`. 183 are `browser: true`.
- By operation: 177 `read`, 20 `extension`, 4 `takeOut`.
- For extension cases, `stored` and `shown` are the digits.
- A refused case has `stored` and `shown` set to null; an empty case has `""`. `refusal` is the
  camel-case suffix of the message key.
- The file is generated from a table by a scratch script (`/tmp/claude-0/s/554167326118/scratchpad/gen_cases.py`, not committed). Invisible and dash characters are written as `\uXXXX`.

## Tests and results (all `@Tag("unit")`)

- `mvn -o test -Dtest='Phone*UnitTest'`: **Tests run: 27, Failures 0, Errors 0, Skipped 0. BUILD SUCCESS.**
- `mvn -o validate`: BUILD SUCCESS.
- No test checks registration of `scripts/fixtures` files (grep found only direct readers).
- `PhoneNumberCasesUnitTest` has 2 tests:
  - `shouldReadEveryCase_asTheCaseFileSays` uses soft assertions with the case name as the
    description. A `since` case asserts that `read`/`readExtension` refuses it.
  - `shouldHoldEveryKey_forEveryCase` checks the case file's shape.
- `PhoneNumberParserUnitTest` has 13 tests: the brief's 9, plus `zerosOrX`, `plainAmbiguous`,
  `digitCount` and `messageKey` checks.
- Generated-input times: these are on 4 shared cores and vary with load.

| Test | Seed | Time |
|---|---|---|
| `shouldNeverChangeDigits_forGeneratedAcceptedInput` (200,000 values) | 20261210 | 3.9–5.5 s |
| `shouldNotFail_forRandomStoredShapes` (300,000 values) | 7148 | 6.7–7.8 s |

  Profiling showed the time is libphonenumber's own parse and format (about 5–8 µs per parse,
  about 15 µs per international format). I trimmed per-iteration AssertJ overhead and the double
  format. It is still over "a few seconds".
- `shouldReadBack_forEveryLibraryExampleNumber`: every example in the stored shape, times 4
  extension suffixes, reads back. That is more than 1,000 checks, with no failures. `+989601` is
  among the examples, is not in the stored shape, and is refused.
- Overlong 10,000-character value: refused in under 1 ms after warm-up.
- Hostile 256-character values: the worst I found was ~3 ms, down from 23 ms before the
  side-length bound.

## TDD evidence

- RED: `mvn -o -q test -Dtest='Phone*UnitTest'` gave `COMPILATION ERROR ... cannot find symbol`
  (PhoneReadContext, PhoneNumberParser, ...), as expected.
- First GREEN run: 26 of 27 passed. The one failure was my own case `604-555-1234 5`, expected
  `noteBesideNumber` but read as `digitCount`. I settled on `digitCount` (see Spec readings) and
  corrected the case. The next run gave 27 of 27.

## Files changed

- New in `src/main/java/io/github/carlos_emr/carlos/phone/`:
  - `PhoneNumberParser.java`
  - `PhoneFieldKind.java`
  - `PhoneRoute.java`
  - `PhoneRefusal.java`
  - `PhoneFix.java`
  - `PhoneReadContext.java`
  - `PhoneReading.java`
  - `ExtensionReading.java`
- Modified: `PhoneNumber.java` and `package-info.java`.
- Tests: new `PhoneNumberCasesUnitTest.java` and `PhoneNumberParserUnitTest.java`; modified
  `PhoneLibraryBoundaryUnitTest.java`.
- New: `scripts/fixtures/phone/phone-number-cases.json`.
- No coverage-floor or release-verification rows were added. The controller's B1 ruling assigns
  these to B30.

## Spec readings

1. **Refusal reasons** are not given by rules 1 to 13. I took them from the form message table under "Typing a number on a form".
   - `604-555-1234 (22)` is a note.
   - `604-555-1234 7785550000` and `... or 778-555-0000` are `MORE_THAN_ONE_NUMBER`.
   - `604`, `604-555-123`, `6040-555-1234` and `9-604-555-1234` are `DIGIT_COUNT`.
   - Grouping and ambiguity failures (`682-2344 201`, `+604-555-1234`, `0116045551234`), and
     `104-…` and `604-155-…`, are `NOT_A_NUMBER`.
   - A UK number without `+` (`442079460958`) is `DIGIT_COUNT` with 12.
   - A `*` in a non-patient field, `①` and other dashes are `NOT_A_NUMBER`, because a note must
     hold a letter or a digit.
   - B4 owns `shouldRefuseOnAForm_whatTakeOutWouldTakeApart` and may refine these.
2. **`604-555-1234 5` is `DIGIT_COUNT` (11), not a note.** The spec says the number "is directly
   followed by more digits" (take-out keeps nothing). So the classifier gives a note only when the
   number stands on its own, using take-out's joining rule. The same rule keeps `011 1 604 555 1234`
   from reading as "a note beside a number".
3. **Rule 13 for 310 numbers** follows the library literally. In 9.0.45 it calls `+13101234` valid,
   so `rangeRecognised` is true.
4. **`*` with nothing else** (or `n/a*`) on a patient phone is `EMPTY` and not preferred. Following
   "Preferred number", a marked value with no number sets no preference. The prototype refused it.
5. **Rule 1 folds ASCII tab, newline and other controls that `isWhitespace` covers to a space,
   along with Unicode spaces.** Removed characters are U+200B to U+200F, U+202A to U+202E,
   U+2060 to U+2064, U+2066 to U+2069, U+FEFF, U+061C and U+180E. `tel:` is removed in any
   letter case.
6. **Rule 3's zeros/x accepts upper-case `X` and any mix of `0` and `x`** with number punctuation
   (except `+`). Both `0` and `x` alone are placeholders.
7. **Rule 4's leftover includes `;ext=`** with no digits, `:` after a label, `e` (the first letter
   of "extension"), and `poste`.
8. **The 310 forms read are those the prototype reads:** `310-1234`, `3101234`, `1-310-1234` and
   `+1 310-1234`. `(310) 1234` is refused (`DIGIT_COUNT` 7).
9. **The brief's `read` comment says "steps 1, 3 to 7", but neither fixes (step 6) nor the area
   code (step 7) run in `read` in B2.** The spec says a form stops after step 6, and B4 puts step
   7 in `takeOut`. The Javadoc says so.
10. **`browser: true`** is set for routes `form` and `add-patient-form` except where the value is
    typed international and the server does not accept it (refusals, fix E, overlong values).
    Accepted international numbers are true, since the browser leaves them as typed. Fix-B
    `since: B3` cases on a form are true, since the browser applies B.
11. **`since` cases:** in B2 the test asserts `read`/`readExtension` refuses the value, including
    the `takeOut` ones. `takeOut` itself cannot refuse, so asserting through it would be vacuous.
12. **Mixed scripts:** `604-555-١٢٣٤` is refused `NOT_A_NUMBER`. Arabic-Indic digits in an
    extension box are refused.

## Self-review findings

- Rule order: the steps are in the spec's order, the bound is applied after the fold, and the
  library is not touched for overlong input (holder class).
- No `Character.isDigit` or `\d` is used; `Character.isLetter` is used only to choose a refusal
  reason.
- No PHI: only spec examples and 555-01XX values appear, and nothing is logged.
- Copyright headers match B1's SPDX form. There are no `@author` tags, all test names have exactly
  one underscore, and every test class is `@Tag("unit")`.
- Unchecked library failures (`RuntimeException`) are caught alongside `NumberParseException`.

## Concerns

- **Run time:** the 300,000-value test runs about 7 s and the 200,000-value test about 4–5 s,
  above the "few seconds" target. The time is the library's, and lowering the counts would weaken
  the brief's property.
- **Refusal reasons are my reading** of the form message table (Spec readings 1 and 2). B4's test
  will pin them.
- **`takeOut` is a stand-in until B4:** it moves the whole of any refused value, including
  `604-555-1234 (mom)`. Nothing calls it yet.
- **Shown form of an NA number with a 7-digit extension starting `1`** (e.g. `;ext=1234567`): B1
  treated this as telephone-shaped and showed it as stored. It now shows the readable form, which
  reads back by rule 4.

## Fix round 1

1. **`tel:` is removed only as the RFC 3966 scheme** (rule 1).
   - `fold` now drops `tel:` (any letter case) only when `+` follows directly, with no space
     between. A `Tel:` label is left in place, so fix G can drop it and record what it dropped.
   - New cases: `TEL:+16045551234` and `tel:+1-604-555-1234` are read.
   - `Tel: 604-555-1234` in a fax field is refused (`noteBesideNumber`).
   - The same value in a phone field, and `Tel:604-555-1234` in a patient phone on `machine`, are
     marked `since: "B3"`, with the answer +16045551234 and fix G.
   - `TEL: 604-555-1234` on `setter` is refused (`noteBesideNumber`).
2. **The digit checker now matches rule 8.**
   - In `PhoneNumberParserUnitTest`, `digitsAllowed(typed, extension, result)` allows only a leading
     `1` (North America) or `011` (other countries).
   - The `(0)` allowance is tried only when the folded value contains a literal `(0)`: that `(0)`
     is removed and the digits are compared again. A bare trunk `0` dropped without a fix now
     fails the check.
3. **Two `browser` flags corrected.**
   - `+41 0768125976` (fix E) is now `false`: the generator leaves another country's number and its
     fixes to the server.
   - `000-000-0000` is now `true`: the generator had read its leading `00` as the international
     prefix, and now does so only when a digit 1–9 follows.
   - Checked against the committed file: no other flag changed.
4. **Rule 3 follows the owner's decision.** For a while this item was held at the controller's
   request; the owner then settled it (spec commit 8e82465eb).
   - An area code with an optional single space before the dash is the same placeholder:
     `AREA_CODE_ONLY` is now `\(([2-9][0-9]{2})\)(?: ?-)?|([2-9][0-9]{2}) ?-`, which matches exactly
     the shapes `905-`, `905 -`, `(604)`, `(604)-` and `(604) -`.
   - Nothing broader matches: `911 -` and `211 -` end in 11, and `905 - 1` has a digit after the dash.
   - New cases: `905 -` and `(604) -` read EMPTY (`(604)-` was already a case).
     `911 -` and `905 - 1` are refused (`digitCount`), not cleared.
   - Logging a clear belongs to the conversion in later tasks.
5. **The fold no longer turns control characters into spaces.**
   - Only Unicode space separators (category Zs: the space, no-break spaces, U+2000–U+200A,
     U+202F, U+205F, U+3000) become a space.
   - A tab, a newline, or HL7 framing (U+001C to U+001F) stays in the value, and rule 5 refuses it.
   - New cases: `604\u001c555\u001c1234` and `604\t555\t1234` are refused (`notANumber`).

The new cases pin each change: under the old code, the `Tel:` fax case, the setter `TEL:` case, the
framing case, the tab case and `911 -` would have read differently.

The case file now has 213 cases.

Command: `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='Phone*UnitTest'`
```
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- in PhoneNumber
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in libphonenumber boundary
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in phone number case file
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 15.57 s -- in PhoneNumberParser
[INFO] Tests run: 27, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```
Files changed: `PhoneNumberParser.java`, `PhoneNumberParserUnitTest.java`, `scripts/fixtures/phone/phone-number-cases.json`.
