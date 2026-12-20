# prescript.sig Architecture Implementation Plan (PR #7327)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `prescript.sig` a parser in which each decision about the text is made once, every answer a caller acts on comes from one code path, and every difference from the `release/2026.08` parser is a recorded choice.

**Architecture:** One pipeline: `SigText` (normalise and bound) → `SigLexer` (what each word is) → `SigClauseSplitter` (sentences, steps, clause kinds, gathered in a `SigDocument`) → clause-level parsers (route, eye site, schedule, dose, conditions, limits) → `DispenseCalculator` → `ParsedSig`. Regular expressions stay as phrase grammar inside one clause; they stop deciding what a word is or where a clause ends. `RxUtil` stays the only caller and keeps every signature.

**Tech Stack:** Java 25, JUnit 5, AssertJ, Maven. Python 3 for one comparison script. No new dependency.

**Spec:** There is no separate spec. The "Target design" section below is the spec; it comes from the review of PR #7327.

**Where the work goes:** on top of PR head `4608fea7` (`fix/7233-rxutil-review`), base `release/2026.08`. The base parser is `RxUtil` at `164ab0bb50`.

**Support files** (beside this plan, in `2026-12-20-prescript-sig-architecture/`):

| File | What it is |
| --- | --- |
| `literal-sigs.txt` | 2,739 distinct directions taken from the prescript tests on base and head. Synthetic. |
| `review-harness-inputs.py` | The input generator the review used: product contexts and the grammar lists. |
| `ReviewHarnessDriver.java.txt` | The review's output formatter: the field order Task 1 copies. |
| `base-vs-head-summary.txt` | Base against head on 67,179 inputs: 13,605 rows differ, grouped by changed fields. Seeds Task 2. |

## Owner decisions

Each has a default so the plan runs as written. Change one before its task starts.

| # | Question | Default | Task |
| --- | --- | --- | --- |
| D1 | Two routes written ("SC or IM"): which is saved? | The base priority order (IM). | 5 |
| D2 | A number in the dosing clause that no parser read | Withhold the quantity suggestion only. If the Task 13 gate cannot be met, delete the audit instead. | 13 |
| D3 | Directions longer than 8,000 characters | Saved as written, nothing parsed, save not blocked. | 6 |
| D4 | Unit and IU doses with no Take, Apply or Rub well in (#7335) | Unchanged here. Recorded in the ledger as pending #7335. | 2 |

## Target design

### What is wrong today (measured at `4608fea7`)

- `SigLexer.tokenize` reaches one consumer, `SigParser.auditResidualNumericTokens`, whose result no caller reads. Run as a gate, that audit would withhold 1,170 of 14,769 suggested quantities, including 7 corpus rows such as "three times daily": it does not know what the parsers read.
- The same question is answered in several places: `ou` as eye site or French "or" (lexer, `frenchAlternativesAsOr`, `hasEyeAbbreviation`, the route alternation); where a sentence ends (`SigToken.isSentenceBreak`, `isSentenceBreakAt`, `firstSentenceBreak`). Three of the four review regressions are two answers disagreeing.
- Classes call back into `SigClauseSplitter` with raw strings and re-derive the dosing clause. Regions are hidden from later regexes by overwriting them with spaces.
- `parse`, `eyeDirectionClarification` and `quantitySuggestionSites` are three code paths. On the harness one input already gets a save blocker and a suggestion multiplier of 1.
- Nothing lists where the new parser intentionally differs from the base parser.

### Rules, each enforced by a named test

| Rule | Enforced by |
| --- | --- |
| R1. Outputs change only on purpose. | `SigPinnedOutputUnitTest` (Task 1), ledger `--check` (Task 2) |
| R2. Input is normalised and bounded before any scan. | `SigTextUnitTest`, bound-length budget tests (Task 6) |
| R3. What a word is, is decided only in `SigLexer`. | `SigArchitectureUnitTest` (Task 11) |
| R4. Where a sentence, step or clause ends is decided only in `SigClauseSplitter`, once per document. | `SigArchitectureUnitTest` (Tasks 9, 12) |
| R5. Every facade answer is a field of `ParsedSig`. | `SigArchitectureUnitTest`, `ParsedSigInvariantUnitTest` (Task 8) |
| R6. No `Pattern`, `Matcher` or `MatchResult` crosses a class boundary; results are built by the builder. | `SigArchitectureUnitTest` (Task 7) |
| R7. One class, one concept; no dependency cycle. | `SigArchitectureUnitTest` (Task 10) |
| R8. No quantity is suggested while a number in the dosing clause is unread. | `ResidualNumberValidatorUnitTest` (Task 13) |

### File map (`src/main/java/io/github/carlos_emr/carlos/prescript/sig/`)

| File | After this plan | Task |
| --- | --- | --- |
| `SigParser` | Orchestrates one parse. No text scanning of its own. | 6, 8, 9 |
| `SigText` (new) | Normalised, bounded directions. | 6 |
| `SigLexer`, `SigToken` | The only place a word's class is decided. Takes a `LexContext`. | 11 |
| `SigClauseSplitter`, `SigClause` | The only place boundaries and clause kinds are decided. | 4, 9, 10, 12 |
| `SigDocument`, `SigStep` (new) | What the front end produced, computed once. | 9, 11, 12 |
| `RouteResolver` (new) | The route, by the base priority chain. From `EyeSiteResolver`. | 5 |
| `EyeSiteResolver` | Eye site, per-eye doses, site multiplier. | 3, 5, 11 |
| `ScheduleParser`, `DoseParser` | Frequency, intermittent course, duration; dose and method. Typed spans. | 7, 13 |
| `DoseConditionParser` (new) | Holds, dose changes, thresholds, extra doses. From `SigClauseSplitter`. | 10 |
| `DailyLimitParser` (new) | Daily ceilings. From `SigClauseSplitter`. | 10 |
| `DispenseCountParser` (new) | Written dispensing counts. From `DispenseCalculator`. | 10 |
| `DispenseCalculator` | Arithmetic only. | 10 |
| `ResidualNumberValidator` (new) | Numbers no parser read. From `SigParser`. | 13 |
| `SigClarification` (new) | The eight clarification messages, as an enum. | 7 |
| `ParsedSig` | Result with a builder, `saveBlocker`, `suggestionSites`. | 7, 8 |
| `TextSpan` (new file) | Was nested in `SigVocabulary`. | 7 |
| `SigVocabulary` | Word lists and shared pattern fragments, each declared once. | 10 |
| `SigScan` (new) | The character-level helpers now in `SigVocabulary`. | 10 |
| `ProductContext`, `ExactAmount` | Unchanged. | |
| `package-info.java` (new) | The pipeline and the rules above. | 14 |

## Global Constraints

- Tasks 6, 7, 9, 10, 12 and 14 change no output: `SigPinnedOutputUnitTest` passes without regenerating digests.
- Tasks 3, 4, 5, 8, 11 and 13 change output only as their task lists; regenerate digests, then update the ledger (end of Task 2).
- Every public and package-private `RxUtil` signature is unchanged.
- `prescript.sig` imports only `java.*`. Only `RxUtil` imports `prescript.sig`.
- No `Pattern.compile` outside a `static final` field. Quantifiers on whitespace, digit and word classes are possessive. `Locale.ROOT` for every case change.
- New class names use `*Parser`, `*Resolver`, `*Validator`, `*Calculator` or a domain noun (`docs/architecture/layer-names.md`). No `*Reader`, `*Helper`, `*Utils`.
- New files carry the CARLOS copyright header (`docs/copyright-header-carlos.md`), class Javadoc and `@since 2026-12-20`. No `@author`.
- Tests: `@Tag("unit")`, names `should<Action>_<context>` with exactly one underscore, AssertJ. Follow `SigParserUnitTest` for class setup.
- Test snippets use two local helpers; add them to a test class that lacks them. `prescription(sig, form, dosage)` returns a `RxPrescriptionData.Prescription(0, null, 0)` with those three set, quantity `"0"`, route `""`, no unit name. `tablet(sig)` returns `new SigOutputFormat.Case(sig, "TABLET", "500.0mg", "", "", "", "", false)`.
- Synthetic directions only. No patient data in tests, logs or commit messages.
- A coverage floor is never lowered. Code moved to a new class takes its tests with it.
- Commits: Conventional Commits, signed off (`git commit -s`), ending `(#7327)`.
- Focused run: `mvn -q test -Dtest='io.github.carlos_emr.carlos.prescript.**.*UnitTest'`. Expected: zero failures.

## Review Focus

Each line names an input class the design implies and the task whose tests pin it.

1. Directions in French, or any wording with `ou` or `os` as a word, on a product that is not an eye product: the quantity must not double. Task 3.
2. A trailing note in a later sentence with a number and a unit ("Max. 8 tablets/day", "Total: 14 tablets", "Strength: 500 mg"): route, frequency and quantity must survive. Task 4.
3. Pasted text with long runs of blank lines, CRLF or tabs, or longer than the bound: the parse must return in milliseconds with the same result as the tidy text. Task 6.
4. Two routes written in one direction: the saved route must be the one the base parser saved. Task 5.
5. The page's own suggestion and the server's answer for the same directions: no multiplier above zero while a save blocker exists, and no quantity without a dose, a frequency and a course. Task 8.

---

## Phase A: Safety net

### Task 1: Pin today's outputs

**Files:**
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/util/SigOutputFormat.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/util/SigPinnedInputs.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/util/SigPinnedOutputUnitTest.java`
- Create: `src/test/resources/prescript/sig/pinned/literal-sigs.txt` (copy of the support file)
- Create: `src/test/resources/prescript/sig/pinned/output-digests.txt` (generated)

**Interfaces:**
- Produces: `record SigOutputFormat.Case(String sig, String form, String dosage, String unit, String unitName, String quantity, String route, boolean customNote)`.
- Produces: `static String SigOutputFormat.describe(Case c)`: one line, fields in this order, each `name=value` separated by one space, `null` written `<null>`, tab and newline escaped: `min max ex exmin meth route freq dur durSpec prn qty unitName viol sites clar findDur whole`. Sources: a prescription built from the case and passed to `RxUtil.instrucParser`; then `quantitySuggestionSites(rx)`; `eyeDirectionClarification(sig, form)`; `findDuration` on a second prescription whose blank quantity is `30`; `wholeDurationUnits("30", rx, "D")`. A thrown exception is written as `EX=<simple class name>` for that field. `ReviewHarnessDriver.java.txt` has every field but `whole`.
- Produces: `static List<Case> SigPinnedInputs.all()`: in order, (a) every corpus row with its own product fields; (b) every line of `literal-sigs.txt` in the 8 `ctxs` of `review-harness-inputs.py`, then with unit name `bottle` and quantity `1` on `TABLET`/`500.0mg`, then with quantity `30`, then as a custom note; (c) 10,000 grammar cases from the lists and branch weights of `review-harness-inputs.py`, drawn with `new java.util.Random(7327L)`. Duplicates dropped, first kept.
- Produces: system properties `carlos.sig.writePinned=true` (rewrite the digest file) and `carlos.sig.dumpTo=<path>` (write `input<TAB>=><TAB>line` for every case and skip the assertion).
- Digest: first 8 hex characters of SHA-256 over the UTF-8 line. One per line of `output-digests.txt`, in input order.

- [ ] **Step 1: Write the tests**

```java
@Test
void shouldMatchPinnedDigest_forEveryPinnedInput() {
    List<SigOutputFormat.Case> cases = SigPinnedInputs.all();
    List<String> pinned = readDigests();                       // output-digests.txt
    assertThat(pinned).hasSameSizeAs(cases);
    List<String> changed = new ArrayList<>();
    for (int i = 0; i < cases.size(); i++) {
        String line = SigOutputFormat.describe(cases.get(i));
        if (!digest(line).equals(pinned.get(i))) changed.add(i + "\t" + cases.get(i) + "\t" + line);
    }
    assertThat(changed.stream().limit(20).toList()).as("%d outputs changed; first 20 shown", changed.size()).isEmpty();
}

@Test
void shouldProduceTheSameInputs_forEveryCall() {
    assertThat(SigPinnedInputs.all()).isEqualTo(SigPinnedInputs.all()).hasSizeGreaterThan(30_000);
}
```

- [ ] **Step 2: Run them.** `mvn -q test -Dtest=SigPinnedOutputUnitTest`. Expected: FAIL, digest file missing.
- [ ] **Step 3: Implement the two helpers and the property handling, then generate.** `mvn -q test -Dtest=SigPinnedOutputUnitTest -Dcarlos.sig.writePinned=true`.
- [ ] **Step 4: Run again without the property.** Expected: PASS, in under 60 seconds. If it is slower, lower the grammar count, never the literal set.
- [ ] **Step 5: Commit.** `test(rx): pin SIG parser outputs on a fixed input set (#7327)`

### Task 2: Ledger of differences from the base parser

**Files:**
- Create: `scripts/rx/sig-base-diff.py`
- Create: `docs/rx/sig-parser-behaviour-changes.md` (generated)

**Interfaces:**
- Consumes: `carlos.sig.dumpTo` from Task 1.
- Produces: `python3 scripts/rx/sig-base-diff.py <base.tsv> <head.tsv> --write docs/rx/sig-parser-behaviour-changes.md` and the same with `--check` (exit 1 when a differing row matches no rule, or the document differs from a fresh one).
- The script holds an ordered rule list. A rule is `id`, `title`, `reason`, `issue`, and a predicate over the input fields and the two parsed output lines. The first matching rule claims a row. The document has one table row per rule: id, title, reason and issue, row count, three examples as `input / base / now`.

Seed rules, from `base-vs-head-summary.txt` (counts are for the review's input set and will differ a little):

| Id | Rows | What changed | Reason to record |
| --- | --- | --- | --- |
| B01 | 2,501 | `ex`/`exmin` are `0/1`, were `null`, when no dose is read | Representation. Confirm `whole=` is the same on both sides. |
| B02 | 1,949 | Dotted `p.o.` saves route `PO` | PR item 3. |
| B03 | about 1,500 | Units or IU with no Take, Apply or Rub well in: no dose, no quantity | OSCAR 19 alignment, pending #7335. |
| B04 | 772 | Days per week, on/off cycles, every other week: frequency and quantity as the cycle rules give | #7223. |
| B05 | 748 | Hourly dosing restricted to daytime, and on/off eye cycles: clarification | #7223. |
| B06 | 1,192 | `Inject`, `Insert` and the other methods are read, with their dose | PR item 2. |
| B07 | 332 | A hold or dose change anywhere in the directions: no frequency | #7223. |
| B08 | about 430 | Bare `OU`, `O.U.`, `OS` with a blank drug form is an eye site | #7223. Narrowed by Task 3. |
| B09 | 127 | `INR = 3` is a threshold, not a dose | #7223. |
| B10 | 1,030 | `sites` 0 to 1 for a dose restated in parentheses | Confirm intended. |
| B11 | about 280 | French numeric `ou` is an alternative ("1 ou 2"), not an eye site | #7223. |

- [ ] **Step 1: Dump both sides.**

```bash
git worktree add /tmp/sig-base 164ab0bb50
mkdir -p /tmp/sig-base/src/test/resources/prescript/sig
cp -r src/test/resources/prescript/sig/. /tmp/sig-base/src/test/resources/prescript/sig/
cp src/test/java/io/github/carlos_emr/carlos/prescript/util/Sig{OutputFormat,PinnedInputs,PinnedOutputUnitTest}.java \
   /tmp/sig-base/src/test/java/io/github/carlos_emr/carlos/prescript/util/
(cd /tmp/sig-base && mvn -q test -Dtest=SigPinnedOutputUnitTest -Dcarlos.sig.dumpTo=/tmp/sig-base.tsv)
mvn -q test -Dtest=SigPinnedOutputUnitTest -Dcarlos.sig.dumpTo=/tmp/sig-head.tsv
```

Expected: two files with the same number of lines as `output-digests.txt`.

- [ ] **Step 2: Write the script with the seed rules and run `--write`.** Expected at first: a non-zero count under `UNCLASSIFIED`.
- [ ] **Step 3: Classify every unclassified row.** Each is one of three things: an intended change (add a rule with its reason and issue), one of the four regressions fixed in Tasks 3 to 6 (add rules `R1` to `R4` marked "fixed in Task N", whose count must reach zero), or a new defect. For a new defect, add a failing test beside the nearest existing test, fix it, regenerate the digests. Do not write a rule whose reason is "differs".
- [ ] **Step 4: Run `--check`.** Expected: exit 0, zero unclassified.
- [ ] **Step 5: Commit.** `docs(rx): record every SIG parser difference from the 2026.08 base parser (#7327)`

After any later task that regenerates digests: repeat Step 1 for head, run `--write`, review the diff of the document, run `--check`, and commit the document with that task.

## Phase B: The four regressions

### Task 3: Bare `ou` and `os` are an eye site only on a blank drug form, in capitals

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/prescript/sig/EyeSiteResolver.java` (`isEyeDirection`, `hasEyeAbbreviation`)
- Test: `src/test/java/io/github/carlos_emr/carlos/prescript/util/RxUtilEyeDirectionsUnitTest.java`

**Interfaces:** `isEyeDirection(String instructions, String drugForm)` keeps its signature.

- [ ] **Step 1: Write the failing test** (values are the base parser's, measured):

```java
@ParameterizedTest(name = "{0} [{1}] suggests {3} at {4} site(s)")
@CsvSource(delimiter = '|', value = {
    "Take 1 tablet twice daily for 7 days ou as directed | TABLET  | 500.0mg | 14 | 1",
    "'Take 1 capsule TID x 10 days, matin ou soir'       | CAPSULE | 250.0mg | 30 | 1",
    "1 co OD x 30 days ou selon avis                     | ''      | ''      | 30 | 1",
    "1 ou BID x 7 days                                   | ''      | ''      | 14 | 1",
    "1 OU BID x 7 days                                   | ''      | ''      | 28 | 2",
    "Instill 1 drop ou bid x 7 days                      | OPHTHALMIC SOLUTION | '' | 28 | 2"
})
void shouldReadEyeSite_onlyWhereTheProductOrSpellingAllowsIt(String sig, String form, String dosage, String quantity, int sites) {
    RxPrescriptionData.Prescription rx = prescription(sig, form, dosage);
    RxUtil.instrucParser(rx);
    assertThat(rx.getQuantity()).isEqualTo(quantity);
    assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(sites);
}

@Test
void shouldAskNothing_whenOuJoinsTwoFrequenciesOnATablet() {
    assertThat(RxUtil.eyeDirectionClarification("Take 1 tab PO BID ou TID for 10 days", "TABLET")).isNull();
}
```

- [ ] **Step 2: Run.** `mvn -q test -Dtest=RxUtilEyeDirectionsUnitTest`. Expected: rows 1 to 4 and the second test FAIL (28, 60, 60, 28; a clarification).
- [ ] **Step 3: Implement.** In `isEyeDirection`, the abbreviation alone makes an eye direction only when `drugForm` is blank and the spelling is `OU`, `OS`, `O.U.` or `O.S.` in capitals. An ophthalmic form or eye wording decides as before.
- [ ] **Step 4: Run the focused suite; regenerate digests; update the ledger.** Expected: `B08` shrinks to capital spellings on a blank form; `R1` is zero.
- [ ] **Step 5: Commit.** `fix(rx): read a bare OU or OS as an eye site only on a blank drug form (#7327)`

### Task 4: A note in a later sentence is not a second dose

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/prescript/sig/SigClauseSplitter.java` (`hasLaterSentenceDose`, abbreviation dots, `classifyClause`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/prescript/sig/ScheduleParser.java` (`readSchedule`)
- Test: `src/test/java/io/github/carlos_emr/carlos/prescript/util/RxUtilOralDirectionsUnitTest.java`

**Interfaces:** `hasLaterSentenceDose(String dosing)` keeps its signature.

- [ ] **Step 1: Write the failing test** (base values, measured; product `TABLET`, `500.0mg`):

```java
@ParameterizedTest(name = "{0} keeps {1} {2}, quantity {3}")
@CsvSource(delimiter = '|', value = {
    "Take 2 tablets PO QID prn pain x 5 days. Max. 8 tablets/day     | PO | QID | 40",
    "Take 1 tablet PO BID x 7 days. Total: 14 tablets                | PO | BID | 14",
    "Take 1 tablet PO BID x 7 days. Strength: 500 mg                 | PO | BID | 14",
    "Take 1 tablet PO Q6H prn x 5 days. Max. 2 tablets per 24 hours. | PO | Q6H | 0",
    "Take 1 tab PO BID x 7 days. Take 2 tabs QHS x 7 days            | PO | '' | 0"
})
void shouldKeepTheSchedule_whenALaterSentenceIsANote(String sig, String route, String frequency, String quantity) {
    RxPrescriptionData.Prescription rx = prescription(sig, "TABLET", "500.0mg");
    RxUtil.instrucParser(rx);
    assertThat(rx.getRoute()).isEqualTo(route);
    assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
    assertThat(rx.getQuantity()).isEqualTo(quantity);
}
```

Replace the existing row for "... Max. 2 tablets per 24 hours." that asserts only the quantity.

- [ ] **Step 2: Run.** Expected: all five FAIL on the route, the first four on the frequency.
- [ ] **Step 3: Implement.** (a) A dot after `max` is an abbreviation dot. (b) A later sentence counts as a dose only when `classifyClause` gives it `ADMINISTRATION`, `HOLD` or `MODIFICATION`; a sentence that opens with `Max`, `Maximum`, `Total` or `Strength` followed by `.` or `:` is `DAILY_LIMIT`, `SUPPLY` or `COUNSELING`. (c) In `readSchedule`, when only `hasLaterSentenceDose` fired, keep the route read from the first sentence and return no frequency. This is the first production use of clause kinds.
- [ ] **Step 4: Run the focused suite; regenerate digests; update the ledger.** Expected: `R2` is zero.
- [ ] **Step 5: Commit.** `fix(rx): keep the schedule when a later sentence is a limit, total or strength note (#7327)`

### Task 5: `RouteResolver` with the base priority order (D1)

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/prescript/sig/RouteResolver.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/sig/RouteResolverUnitTest.java`
- Modify: `EyeSiteResolver.java` (remove `readRoute`, `namesRoute`; take a `RouteResolver`), `ScheduleParser.java` (line 470 call), `SigParser.java` (wiring)

**Interfaces:**
- Produces: `public final class RouteResolver` with `public static final RouteResolver DEFAULT`, `public String resolve(String routeText)` (was `EyeSiteResolver.readRoute`), `public boolean namesRoute(String instructions)` (moved unchanged).

- [ ] **Step 1: Write the failing test** (base values, measured):

```java
@ParameterizedTest(name = "{0} resolves to {1}")
@CsvSource(delimiter = '|', value = {
    "Take 1 tab SL or PO q4h prn       | PO",
    "Inject 1 mL SC or IM weekly       | IM",
    "Insert 1 supp PO QHS              | PO",
    "Apply 1 patch SC weekly x 4 weeks | SC",
    "Take 1 tab PO BID                 | PO",
    "Take 1 tab BID                    | ''"
})
void shouldResolveRoute_byThePriorityChain(String text, String route) {
    assertThat(RouteResolver.DEFAULT.resolve(text)).isEqualTo(route);
}
```

- [ ] **Step 2: Run.** Expected: FAIL, class missing. After the move alone, rows 1 to 4 give `SL`, `SC`, `supp`, `patch`.
- [ ] **Step 3: Implement.** Move the two methods. The code tried first wins, in the base order: `PO, SL, IM, SC, PATCH, TOP., INH, SUPP, O.D., O.S., O.U., OD, OS, OU`, first for a code at the end of the text, then for a code followed by whitespace. `OD` stays excluded as now, and the written-eye and single-mention fallbacks stay after the chain. One pass that records each code's first position, then picks by priority.
- [ ] **Step 4: Run the focused suite; regenerate digests; update the ledger.** Expected: `R3` is zero. If D1 is changed to "first written wins", skip the order change and record the four rows as rule `B12`.
- [ ] **Step 5: Commit.** `fix(rx): resolve the written route by the base priority order in RouteResolver (#7327)`

### Task 6: `SigText`: normalise and bound the input (D3)

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/prescript/sig/SigText.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/sig/SigTextUnitTest.java`
- Modify: `SigParser.java` (all three public entry points), `ParsedSig.java`
- Test: `src/test/java/io/github/carlos_emr/carlos/prescript/util/RxUtilComprehensiveParserUnitTest.java`

**Interfaces:**
- Produces: `public record SigText(String raw, String text)`, `public static final int MAX_LENGTH = 8_000`, `public static SigText of(String raw)` (`null` gives empty), `public boolean tooLong()` (`text.length() > MAX_LENGTH`).
- Normal form: `\r\n` and `\r` become `\n`; a run of whitespace that holds a line break becomes one `\n`; any other run of two or more horizontal whitespace characters becomes its first character. Nothing else changes.
- Produces: `public static ParsedSig ParsedSig.unparsed(String rawText, boolean customNote)`: no dose, route, frequency or duration; `suggestedQuantity` `null`; `MANUAL_ONLY`; no clarification.
- `ParsedSig.rawText()` stays the raw text.

- [ ] **Step 1: Write the failing tests**

```java
@Test
void shouldCollapseWhitespaceRuns_toOneSeparator() {
    assertThat(SigText.of("Take 1 tab\r\n\r\n \n  BID  x 7\t\tdays").text()).isEqualTo("Take 1 tab\nBID x 7\tdays");
}

@Test
void shouldReportTooLong_aboveTheBound() {
    assertThat(SigText.of("a".repeat(8_000)).tooLong()).isFalse();
    assertThat(SigText.of("a".repeat(8_001)).tooLong()).isTrue();
}

@ParameterizedTest
@ValueSource(strings = {"\n", "\r\n", "\t", " ", " \n"})
void shouldParseARunLikeOneSeparator_withinTheBudget(String separator) {
    String tidy = "Take 1 tab PO BID x 7 days" + separator + "with food";
    String padded = "Take 1 tab PO BID x 7 days" + separator.repeat(64_000) + "with food";
    String expected = SigOutputFormat.describe(tablet(tidy));
    String actual = assertTimeoutPreemptively(Duration.ofMillis(500), () -> SigOutputFormat.describe(tablet(padded)));
    assertThat(actual).isEqualTo(expected);
}

@ParameterizedTest
@ValueSource(strings = {"1 tab. ", "a.b.", "on ", "if SBP 100-110 or ", "(", "1,", "Take 1 tab BID. ", "then ", "hold ", "x 7 days "})
void shouldParseWithinTheBudget_forEachFamilyAtTheLengthBound(String unit) {
    String sig = unit.repeat(8_000 / unit.length());
    assertTimeoutPreemptively(Duration.ofMillis(500), () -> SigOutputFormat.describe(tablet(sig)));
}

@Test
void shouldLeaveEverythingUnread_whenDirectionsExceedTheBound() {
    RxPrescriptionData.Prescription rx = prescription("Take 1 tab PO BID x 7 days. " + "Counsel. ".repeat(1_000), "TABLET", "500.0mg");
    RxUtil.instrucParser(rx);
    assertThat(rx.getFrequencyCode()).isEmpty();
    assertThat(rx.getRoute()).isEmpty();
    assertThat(rx.getQuantity()).isEqualTo("0");
}
```

- [ ] **Step 2: Run.** Expected: FAIL. The 64,000 line-break case takes seconds today.
- [ ] **Step 3: Implement.** `SigParser.parse`, `eyeDirectionClarification` and `quantitySuggestionSites` start from `SigText.of(...)`. When `tooLong()`: `ParsedSig.unparsed`, `null`, `0`. Otherwise every later stage reads `text()`. `RxUtil.instrucParser` also hands the raw text to `RxInstructionPolicy.checkInstructions`; if that call is what exceeds a budget, hand it the normalised text.
- [ ] **Step 4: Run the focused suite and the pinned test.** Expected: pinned test PASS with no regeneration. If a pinned row changes, narrow the normal form; do not accept the change. Existing 60,000-character tests now exercise only the bound: keep them, and note in their Javadoc that the families at the bound are the scan tests.
- [ ] **Step 5: Commit.** `fix(rx): normalise whitespace runs and bound directions before parsing (#7327)`

## Phase C: Structure (no output change)

### Task 7: Typed results

**Files:**
- Create: `SigClarification.java`, `TextSpan.java` (in `prescript/sig/`)
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/sig/SigArchitectureUnitTest.java`
- Modify: `ParsedSig.java`, `SigVocabulary.java`, `ScheduleParser.java`, `SigClauseSplitter.java`, `SigParser.java`, `DoseParser.java`, `EyeSiteResolver.java`, `RxUtil.java`

**Interfaces:**
- Produces: `public enum SigClarification { OD, SEPARATE_EYES, ALLOCATION, FREQUENCY, TAPER, COURSE, DISPENSING, REVERSED_BOUNDS; public String message() }`. Each message is the current `SigVocabulary.CLARIFY_*` text, character for character. The constants are deleted.
- Produces: `ParsedSig.clarifications()` returns `List<SigClarification>`. `RxUtil` adds `message()` of each to the policy violations.
- Produces: `public record TextSpan(int start, int end)`, top level.
- Produces: `ParsedSig.builder(String rawText, boolean customNote)`, `ParsedSig.toBuilder()`, `ParsedSig.Builder` with one setter per component and `build()`. `refused` and `unparsed` use it.
- Produces: `ScheduleResult(String route, TextSpan frequencySpan, String frequencyCode, SigClarification clarification, IntermittentCourse intermittent)`; `frequencySpan` is `null` when no frequency was read. `SigClauseSplitter.dailyLimits` becomes private.
- Removes: the `lexer` parameter and field of `SigParser`; the `null` to `DEFAULT` fallbacks in the four component constructors.

- [ ] **Step 1: Write the failing architecture tests.** Read main sources the way `PatientLetterArchitectureUnitTest` does.

```java
@Test
void shouldKeepRegexTypesInsideEachClass_forEveryNonPrivateMember() {
    // reflection over every class in prescript.sig: no non-private method parameter or return type,
    // and no record component, is Pattern, Matcher or MatchResult
}

@Test
void shouldBuildResultsThroughTheBuilder_forEverySource() {
    // source scan: "new ParsedSig(" appears only in ParsedSig.java
}

@Test
void shouldImportOnlyTheJdk_forEveryPackageSource() {
    // source scan: every import in prescript/sig starts with "java." or is the package itself
}
```

- [ ] **Step 2: Run.** Expected: the first two FAIL (`ScheduleResult.frequency`, `dailyLimits`; five `new ParsedSig(` in `SigParser`).
- [ ] **Step 3: Implement the interfaces above.**
- [ ] **Step 4: Run the focused suite and the pinned test.** Expected: PASS, no regeneration.
- [ ] **Step 5: Commit.** `refactor(rx): give the SIG parser typed clarifications, spans and a result builder (#7327)`

### Task 8: One code path for the three facade answers

**Files:**
- Create: `src/test/java/io/github/carlos_emr/carlos/prescript/sig/ParsedSigInvariantUnitTest.java`
- Modify: `ParsedSig.java`, `SigParser.java`, `RxUtil.java` (`eyeDirectionClarification`, `quantitySuggestionSites`), `SigArchitectureUnitTest.java`

**Interfaces:**
- Produces: `ParsedSig.saveBlocker()`: `SigClarification`, `null` when saving is not blocked. It is what `SigParser.eyeDirectionClarification` returns today for the same text and form.
- Produces: `ParsedSig.suggestionSites()`: `int`, what `SigParser.quantitySuggestionSites` returns today, and `0` whenever `saveBlocker()` is not `null`.
- Removes: `SigParser.eyeDirectionClarification` and `SigParser.quantitySuggestionSites`.
- `RxUtil.eyeDirectionClarification(instructions, drugForm)`: `null` for `null` directions, else the message of `SigParser.DEFAULT.parse(instructions, ProductContext.ofForm(drugForm)).saveBlocker()`.
- `RxUtil.quantitySuggestionSites(rx)`: `SigParser.DEFAULT.parse(trimSpecial(rx), ProductContext.ofForm(rx.getDrugForm())).suggestionSites()`.

- [ ] **Step 1: Write the failing tests**

```java
@Test
void shouldOfferNoSuggestion_whileSavingIsBlocked() {          // over SigPinnedInputs.all()
    for (SigOutputFormat.Case c : SigPinnedInputs.all()) {
        ParsedSig parsed = SigParser.DEFAULT.parse(c.sig(), ProductContext.ofForm(c.form()));
        if (parsed.saveBlocker() != null) assertThat(parsed.suggestionSites()).as(c.sig()).isZero();
    }
}

@Test
void shouldSuggestAQuantity_onlyWithDoseFrequencyAndCourse() {  // over SigPinnedInputs.all(), full product context
    // when suggestedQuantity() > 0: maxDose is not zero, frequencyCode is not empty,
    // durationSpecifiedByUser is true, clarifications is empty, eligibility is CALCULABLE
}
```

Add to `SigArchitectureUnitTest`: `shouldAnswerEveryFacadeQuestionFromParse_forSigParser` (reflection: `SigParser` declares no method named `eyeDirectionClarification` or `quantitySuggestionSites`).

- [ ] **Step 2: Run.** Expected: FAIL to compile (`saveBlocker` missing).
- [ ] **Step 3: Implement.** Compute the blocker and the multiplier inside `parseInternal` from the values it already holds (eye context, schedule result, taper result, course check), in place of the second and third derivations.
- [ ] **Step 4: Run the focused suite and the pinned test.** Expected: the only changes are rows that had a save blocker and `sites` above zero, now `sites=0`. The review set has one: `Qty:30 tabs,30,NONE,Qty:45 tabs,45,NONE` on `OPHTHALMIC SOLUTION`. Regenerate, add ledger rule `B13` ("no suggestion while saving is blocked"). Any other change is a defect in this task.
- [ ] **Step 5: Commit.** `refactor(rx): answer the save blocker and suggestion sites from the one SIG parse (#7327)`

### Task 9: `SigDocument`: derive the text views once

**Files:**
- Create: `SigDocument.java`, `SigStep.java` (in `prescript/sig/`)
- Modify: `SigParser.java`, `ScheduleParser.java`, `EyeSiteResolver.java`, `SigArchitectureUnitTest.java`

**Interfaces:**
- Produces: `public record SigStep(int index, String text, String dosing, boolean endMarker, boolean laterSentenceDose)`: one taper segment, its dosing clause (`dosingClause(text)` of today), whether it is an end marker, and `hasLaterSentenceDose(dosing)` of today.
- Produces: `public record SigDocument(SigText source, String administration, boolean eyeContext, List<SigStep> steps)`. `administration` is the text after `normalizeFractions`, so every later offset refers to one string; `parseSingleStep` stops calling `normalizeFractions`.
- Produces: `private SigDocument SigParser.document(SigText text, ProductContext product, boolean inheritedEyeContext)`: the only caller of `SigClauseSplitter.administrationText`, `splitTaperSteps`, `isTaperEndMarker`, `hasLaterSentenceDose` and the one-argument `dosingClause`. A taper step is parsed as its own document.
- Changes: `ScheduleParser.readSchedule(SigStep step, boolean eyeContext)`, `hasSeparateParenthesizedDose(SigStep step, ScheduleResult schedule, ProductContext product)`, `EyeSiteResolver.isEyeDirection(List<SigStep> steps, String drugForm)`. They read `step.dosing()` and `step.laterSentenceDose()` and stop calling the splitter for them. `ScheduleParser` and `EyeSiteResolver` lose their segmentation calls.

- [ ] **Step 1: Write the failing architecture test**

```java
@Test
void shouldSegmentOncePerDocument_inSigParserOnly() {
    // source scan: outside SigClauseSplitter.java, the calls "administrationText(", "splitTaperSteps(",
    // "isTaperEndMarker(", "hasLaterSentenceDose(" and "dosingClause(" appear only in SigParser.java
}
```

- [ ] **Step 2: Run.** Expected: FAIL, naming `ScheduleParser.java` and `EyeSiteResolver.java`.
- [ ] **Step 3: Implement.** The two-argument `dosingClause(instructions, frequencyEnd)` stays, called from `SigParser` only.
- [ ] **Step 4: Run the focused suite and the pinned test.** Expected: PASS, no regeneration.
- [ ] **Step 5: Commit.** `refactor(rx): derive administration text, steps and dosing clauses once in SigDocument (#7327)`

### Task 10: One class, one concept

**Files:**
- Create: `DoseConditionParser.java`, `DailyLimitParser.java`, `DispenseCountParser.java`, `SigScan.java` (in `prescript/sig/`)
- Create: `DoseConditionParserUnitTest.java`, `DailyLimitParserUnitTest.java`, `DispenseCountParserUnitTest.java` (in the `sig` test package)
- Modify: `SigClauseSplitter.java`, `DispenseCalculator.java`, `SigVocabulary.java`, `SigLexer.java`, `ScheduleParser.java`, `SigParser.java`, `RxUtil.java` (line 773), `SigClauseSplitterUnitTest.java`, `SigArchitectureUnitTest.java`

**Interfaces:**
- `DoseConditionParser.DEFAULT`, moved unchanged from `SigClauseSplitter` with their private helpers and patterns: `hasDoseHold(String, int, int)`, `hasDoseModification(String, int, int)`, `findMeasurementCondition(String, int, int)`, `findMeasurementCondition(String)`, `findAdditionalDose(String, int, int)`, `hasConditionalRate(String, int, int)`.
- `DailyLimitParser.DEFAULT`: `public record DailyLimit(String amount, String unit)`, `List<DailyLimit> limits(String written)`, `boolean hasLimit(String written)`, `boolean within(String written, ExactAmount dose, String frequencyCode)` (was `withinDailyLimit`).
- `DispenseCountParser.DEFAULT`: `boolean conflicts(String written, BigDecimal proposed, String unit)`, `boolean hasWrittenCount(String written)`, from `DispenseCalculator.conflictingDispenseCount` and `hasWrittenDispenseCount`.
- `SigScan`: static, the character-level helpers of `SigVocabulary` (`wordAt`, `wordBefore`, `wordBeforeStart`, `wordsOf`, `skipWhitespaceForward`, `skipWhitespaceBackward`, `hasTokenBoundaryAt`, `hasTokenBoundaryBefore`, `decimalEndAt`, `replaceRegionWithSpaces`, `stripTrailingCommas`, `isDigit`, `isWordCharacter`).
- `SigVocabulary`: each word list declared once. The private sets of `SigLexer` (`WORD_NUMBERS`, `FREQUENCY_WORDS`, `ROUTE_CODES`, `EYE_SITE_CODES`, `TIME_UNITS`, `MEASUREMENT_WORDS`, `DOSE_UNITS`, `METHOD_VERBS`, `CONNECTORS`) move here; the duplicate `WORD_NUMBERS` goes.
- Allowed collaborators (fields of a package type): `SigParser` any; `ScheduleParser` → `DoseConditionParser`, `RouteResolver`, `EyeSiteResolver`; `EyeSiteResolver` → `RouteResolver`; `SigClauseSplitter` → `SigLexer`, `DoseConditionParser`, `DailyLimitParser`; all others none. A class that needs a boundary, a clause or a step and may not hold the splitter receives it as an argument.

- [ ] **Step 1: Write the failing architecture tests**

```java
@Test
void shouldHoldOnlyAllowedCollaborators_forEveryParserClass() {
    // reflection: instance fields whose type is in prescript.sig, compared with the table above
}

@Test
void shouldDeclareEachWordListOnce_inSigVocabulary() {
    // reflection: no class but SigVocabulary declares a static Set<String> or Map<String, String>
    // holding "po", "bid", "tab" or "one"
}

@Test
void shouldKeepArithmeticFreeOfTextScanning_inDispenseCalculator() {
    // source scan: DispenseCalculator.java has no "Matcher" and no "Pattern"
}
```

- [ ] **Step 2: Run.** Expected: all three FAIL.
- [ ] **Step 3: Move the code.** Move each test method with the code it covers. `SigClauseSplitter` should end under 600 lines.
- [ ] **Step 4: Run the focused suite and the pinned test.** Expected: PASS, no regeneration.
- [ ] **Step 5: Commit.** `refactor(rx): give dose conditions, daily limits and dispensing counts their own SIG classes (#7327)`

## Phase D: One answer per question

### Task 11: The lexer decides `ou` and `os`

**Files:**
- Create: `LexContext.java` (in `prescript/sig/`)
- Modify: `SigLexer.java`, `SigDocument.java`, `SigParser.java`, `EyeSiteResolver.java`, `RouteResolver.java`, `SigVocabulary.java`, `SigLexerUnitTest.java`, `SigArchitectureUnitTest.java`

**Interfaces:**
- Produces: `public record LexContext(boolean eyeForm, boolean eyeWording, boolean blankForm)` and `public static final LexContext NONE`. `eyeWording` is today's `EYE_DIRECTION` test on the whole text.
- Produces: `List<SigToken> SigLexer.tokenize(String text, LexContext context)`. The one-argument form calls it with `NONE`.
- Rule for `ou`, `os`, `o.u.`, `o.s.` in any case:
  1. Between two amounts, where the second is not an administration count ("1 OU 2 times daily" keeps its site): `CONNECTOR`, normalised `or`, when the spelling is lower case, or when neither `eyeForm` nor `eyeWording` holds.
  2. Otherwise `EYE_SITE` when `eyeForm` or `eyeWording` holds, or when `blankForm` holds and the spelling is capital or dotted.
  3. Otherwise `WORD`.
- Produces: `SigDocument` gains `List<SigToken> tokens`, from one `tokenize` call on `administration`.
- Removes: `SigVocabulary.frenchAlternativesAsOr`, `OU_BEFORE_AMOUNT`, `ADMINISTRATION_COUNT_AHEAD`, `EyeSiteResolver.resolveNumericAlternatives`, `hasEyeAbbreviation`. The administration text handed to the parsers is written from the tokens, a `CONNECTOR` `or` printed as `or` (same length). `SigVocabulary.ROUTE_CODE_ALTERNATIVES` loses `O\\.S\\.`, `O\\.U\\.`, `OS` and `OU`.
- Changes: `RouteResolver.resolve(String routeText, List<SigToken> eyeSites)`: the chain of Task 5 for the other codes, then the text as written of the first `EYE_SITE` token, or no route when two different sites are written. `EyeSiteResolver` reads sites from `EYE_SITE` tokens. `isEyeSite(String route)` still tests a route value.

- [ ] **Step 1: Write the failing tests**

```java
@ParameterizedTest(name = "{0} / eyeForm={1} eyeWording={2} blankForm={3} gives {4}")
@CsvSource(delimiter = '|', value = {
    "Take 1 ou 2 tabs daily     | false | false | false | CONNECTOR",
    "1 OU 2 TABS                | false | false | true  | CONNECTOR",
    "1 OU 2 times daily         | false | false | true  | EYE_SITE",
    "1 OU BID x 7 days          | false | false | true  | EYE_SITE",
    "1 ou BID x 7 days          | false | false | true  | WORD",
    "Instill 1 drop ou bid      | true  | false | false | EYE_SITE",
    "Take 1 tab BID ou TID      | false | false | false | WORD",
    "matin ou soir              | false | false | false | WORD"
})
void shouldClassifyOu_byProductAndSpelling(String text, boolean eyeForm, boolean eyeWording, boolean blankForm, SigToken.Kind kind) {
    List<SigToken> tokens = SigLexer.DEFAULT.tokenize(text, new LexContext(eyeForm, eyeWording, blankForm));
    assertThat(tokens).filteredOn(t -> t.lower().equals("ou")).extracting(SigToken::kind).containsExactly(kind);
}

@Test
void shouldSaveNoRoute_whenOuIsAWordOnATablet() {
    RxPrescriptionData.Prescription rx = prescription("Take 1 tablet twice daily for 7 days ou as directed", "TABLET", "500.0mg");
    RxUtil.instrucParser(rx);
    assertThat(rx.getRoute()).isEmpty();
    assertThat(rx.getQuantity()).isEqualTo("14");
}
```

Add to `SigArchitectureUnitTest`: `shouldDecideEyeAbbreviations_inSigLexerOnly` (source scan of `prescript/sig`: none of `frenchAlternativesAsOr`, `resolveNumericAlternatives`, `hasEyeAbbreviation`, `OU_BEFORE_AMOUNT`, `ADMINISTRATION_COUNT_AHEAD` is named anywhere, and `ROUTE_CODE_ALTERNATIVES` holds neither `OS` nor `OU`).

- [ ] **Step 2: Run.** Expected: FAIL. The base and head both save route `ou` on the tablet.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the focused suite; regenerate digests; update the ledger.** Allowed changes, as rule `B14` ("`ou` or `os` as a word is not a route"): rows whose saved route was `ou`, `os`, `o.u.` or `o.s.` on a product that is neither an eye product nor blank, plus lower-case spellings on a blank form. Any other changed row is a defect in this task.
- [ ] **Step 5: Commit.** `refactor(rx): decide OU and OS once, in the SIG lexer (#7327)`

### Task 12: One segmentation

**Files:**
- Modify: `SigClauseSplitter.java`, `SigDocument.java`, `SigParser.java`, `SigToken.java`, `SigClauseSplitterUnitTest.java`, `SigArchitectureUnitTest.java`

**Interfaces:**
- Produces: `SigDocument` gains `List<SigClause> clauses`, built by `SigClauseSplitter.splitClauses(String administration, List<SigToken> tokens)` from the document's tokens (no second `tokenize`).
- One sentence-boundary rule: `firstSentenceBreak` and `splitClauses` both use `isAbbreviationDot`; `isSentenceBreakAt` and `SigToken.isSentenceBreak` are removed.
- `hasLaterSentenceDose(String dosing, List<SigClause> clauses)`: true when a clause after the first sentence of the dosing clause has kind `ADMINISTRATION`, `HOLD` or `MODIFICATION`. `SigParser.document` passes the document's clauses.

- [ ] **Step 1: Write the failing tests**

```java
@ParameterizedTest
@ValueSource(strings = {
    "Take 1 tab. PO BID x 7 days. Take with food.",
    "Take 2 tablets PO QID x 5 days. Max. 8 tablets/day",
    "Instill 1 gtt O.U. b.i.d. x 7 days; then stop",
    "Take 1 tab BID x 7 days (hold if SBP < 100). Check BP weekly"
})
void shouldEndClauses_atEverySentenceBreakTheParserUses(String text) {
    SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;
    List<SigClause> clauses = splitter.splitClauses(text, SigLexer.DEFAULT.tokenize(text, LexContext.NONE));
    for (int at = splitter.firstSentenceBreak(text, 0, text.length()); at >= 0;
            at = splitter.firstSentenceBreak(text, at + 1, text.length())) {
        int breakAt = at;
        assertThat(clauses).as("break at %d", breakAt)
                .noneMatch(c -> !c.parenthesized() && c.start() < breakAt && c.end() > breakAt + 1);
    }
}
```

Add to `SigArchitectureUnitTest`: `shouldTokenizeOncePerDocument_inSigParserOnly` (source scan: `tokenize(` is called only in `SigParser.java`; `SENTENCE_PUNCTUATION` and `isAbbreviationDot` are named only in `SigClauseSplitter.java`).

- [ ] **Step 2: Run.** Expected: FAIL on at least "Max." and on the scan.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the focused suite and the pinned test.** Expected: PASS, no regeneration.
- [ ] **Step 5: Commit.** `refactor(rx): use one sentence and clause segmentation per SIG document (#7327)`

### Task 13: `ResidualNumberValidator` (D2)

**Files:**
- Create: `ResidualNumberValidator.java`, `src/test/java/io/github/carlos_emr/carlos/prescript/sig/ResidualNumberValidatorUnitTest.java`
- Modify: `SigParser.java` (remove `auditResidualNumericTokens`, `isBenignProseNumber`, `isStandaloneSuspiciousNumber`, `NON_DOSING_PROSE_PREFIXES`), `ScheduleParser.java`, `DoseParser.java`, `EyeSiteResolver.java`, `DailyLimitParser.java`, `DoseConditionParser.java`, `ParsedSig.java`

**Interfaces:**
- Consumed spans, all as offsets into `SigDocument.administration` of the step's own document (Task 9): `ScheduleResult.frequencySpan` (Task 7); `DurationResult` gains `TextSpan span`; `IntermittentCourse` gains `TextSpan span`; `DoseResult` gains `List<TextSpan> spans` (dose, range, strength, concentration); `EyeDoseClause` gains `List<TextSpan> spans` (per-eye doses, drop totals); `DailyLimit` gains `TextSpan span`; measurement conditions are already `TextSpan`.
- Produces: `ResidualNumberValidator.DEFAULT.unexplainedNumbers(SigDocument document, List<TextSpan> consumed)`: the numeric tokens of `document.tokens()` inside the text the schedule and dose parsers were given that lie in no consumed span and are not benign prose (the existing prefix list: `type 2`, `stage 3`, ...).
- Wiring in `SigParser`: when the list is not empty, `suggestedQuantity` is `null`, `eligibility` is `MANUAL_ONLY`, `suggestionSites` is `0`. No clarification is added and no parsed field changes. `ParsedSig.residualNumericTokens()` carries the list.

- [ ] **Step 1: Write the failing tests**

```java
@ParameterizedTest
@ValueSource(strings = {
    "Take 1 tablet by mouth three times daily for 10 days",
    "Take 1 tablet 4 times per day x 7 days",
    "1 OU 2 times daily x 7 days",
    "Take 1-2 tabs PO Q4-6H prn x 5 days",
    "Take 1 and 1/2 tabs BID x 7 days"
})
void shouldExplainEveryNumber_whenAParserReadIt(String sig) {
    assertThat(SigParser.DEFAULT.parse(sig, ProductContext.ofForm("TABLET")).residualNumericTokens()).isEmpty();
}

@ParameterizedTest
@ValueSource(strings = {
    "Take 1 tab BID x 7 days 3",      // today: quantity 14, the 3 ignored
    "Take 1 tab 2 BID x 7 days"       // today: dose 2, quantity 28, the 1 ignored
})
void shouldWithholdTheQuantity_whenANumberIsUnread(String sig) {
    ParsedSig parsed = SigParser.DEFAULT.parse(sig, ProductContext.ofForm("TABLET"));
    assertThat(parsed.residualNumericTokens()).isNotEmpty();
    assertThat(parsed.suggestedQuantity()).isNull();
    assertThat(parsed.frequencyCode()).isEqualTo("BID");
}

@Test
void shouldWithholdNoCorpusQuantity_forTheValidationCorpus() {
    // every corpus row whose expectedQty is above zero still gets that quantity
}
```

- [ ] **Step 2: Run.** Expected: the first test FAILS on rows 1 to 3 (today's audit flags `three`, `4`, `2`).
- [ ] **Step 3: Implement the spans, the validator and the wiring.**
- [ ] **Step 4: Apply the gate.** Run the pinned test with `carlos.sig.dumpTo` and list every row whose quantity was withheld. Gate: zero corpus rows; every pinned row on the list has a number a prescriber would agree was not read. A row that fails the gate means a parser is not reporting a span: fix the span. If the gate cannot be met, take D2's fallback: delete the validator, `residualNumericTokens` and this task's wiring, keep the spans.
- [ ] **Step 5: Regenerate digests, add ledger rule `B15` ("no quantity while a number is unread") with its count, run `--check`.**
- [ ] **Step 6: Commit.** `feat(rx): withhold the suggested quantity while a number in the directions is unread (#7327)`

## Phase E: Close out

### Task 14: Documentation, coverage floors, PR description

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/prescript/sig/package-info.java`
- Modify: `docs/rx/prescribing-quantity-calculation.md`, `docs/testing/coverage-floor-policy.md`, `scripts/coverage/floors/src/main/java/io/github/carlos_emr/carlos/prescript/**`, `scripts/coverage/evidence/`, `CLAUDE.md`

- [ ] **Step 1: Write `package-info.java`.** The pipeline in order, the eight rules with the test that enforces each, and the instruction that a behaviour change regenerates the digests and the ledger.
- [ ] **Step 2: Update `docs/rx/prescribing-quantity-calculation.md`.** Add the length bound, the capital-spelling rule for bare `OU` and `OS`, the route priority order and the unread-number rule. Link the ledger.
- [ ] **Step 3: Add a short "SIG Parser" section to `CLAUDE.md`.** Four lines: where the pipeline is described, the pinned-output test and its regenerate property, the ledger script, and "a word's class is decided in `SigLexer`, a boundary in `SigClauseSplitter`".
- [ ] **Step 4: Rebind coverage floors.** Follow the PR #7327 paragraphs of `docs/testing/coverage-floor-policy.md`: the same focused lane, an import with `scripts/coverage/manage-coverage-floors.py --import-from` for every changed or new source under `prescript/sig`, `RxUtil` and `RxInstructionPolicy`, one evidence file, one new paragraph. Then `python3 scripts/coverage/check-coverage-floors.py --freshness-only --floors scripts/coverage/release-coverage-floors.json`. Expected: exit 0, no floor lowered.
- [ ] **Step 5: Run the full checks.**

```bash
mvn -q test -Dtest='io.github.carlos_emr.carlos.prescript.**.*UnitTest'
python3 scripts/rx/sig-base-diff.py /tmp/sig-base.tsv /tmp/sig-head.tsv --check
python3 scripts/cds-spec-crosswalk.py --check
bash scripts/lint/check-encoder-null-safety.sh
```

Expected: zero failures; ledger check exit 0 with zero unclassified.

- [ ] **Step 6: Rewrite the PR description.** Replace "single-pass lexer" and "FHIR-aligned AST" with what the code does after this plan, state the four regressions fixed, and link the ledger with its row counts per rule.
- [ ] **Step 7: Commit.** `docs(rx): describe the SIG parser pipeline and rebind its coverage floors (#7327)`

---

## Order and stopping points

Tasks run in the order written. The branch is shippable after Task 6 (regressions fixed, differences recorded), after Task 10 (structure), and after Task 13. Task 14 runs at whichever point the work stops.
