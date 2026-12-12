# Amendment report: fixes H and L removed (owner, 2026-12-10, "no to any two area codes!!!")

Status: DONE. Documentation only. Spec, plan, prototype README and workspace copies amended
on `claude/admiring-planck-pxf5wj`. Line numbers below are in the amended files.

## Answers

1. **Clinic prefix: removed from the conversion, kept for display in carlos-ctl.**
   - Fix H was the only reader of `PhoneReadContext.clinicPrefix`, `--clinic-prefix`,
     `CARLOS_PHONE_PREFIX` and the report's `clinicPrefix`. All four are gone from the spec,
     the plan and the contract (plan contract, around line 145; `contract.md`).
   - carlos-ctl's `phoneprefix:` line and the `db-baseline` closing line have a separate
     use, so they stay. The spec shows the clinic's `phoneprefix` beside the seven-digit
     count "so the operator can decide about the area code before the real run" (spec line
     2067; added in e53a8b6fd, before fix H existed in e999bc9cb). Spec line 2492 says it is
     "shown to the operator and never used by itself", and lines 2147 and 2169 say the same
     for the dry runs.
   - carlos-ctl therefore keeps `deployed_prefix`, `bundle_prefix` and `DEFAULT_PREFIX`, and
     prints the prefix from those helpers instead of from `report["clinicPrefix"]`.
   - Rule 3 clears `905-` with no prefix value. An untouched bare-digit prefill (`604`) is
     saved as empty through "what was shown" (spec line 1181). The add-patient writer
     reads the property itself and passes it as `shown`, so the form check needs no
     `clinicPrefix` parameter. The plan's B11 signature is amended to match.
   - The follow-up commit is described in the plan, "Follow-up to Part A" (line 567). It
     touches `phones.py`, `dbops.py`, `dbadopt.py`, `o19import.py` and three test files. The
     docs (man page, `docs/carlos-ctl.md`) describe only the displayed setting, so no change
     is expected there.
   - The commit must land before Task B27's live tests. B27's CLI refuses an unknown
     option with exit status 2, and carlos-ctl as built still passes `--clinic-prefix`.

2. **`ADD_PATIENT_FORM`: removed; the add-patient form uses `FORM`.**
   - Fix H was its only difference from `FORM`. As built, `PhoneFix.allowedOn` and
     `fixH` are the only code that branches on it.
   - The `data-carlos-phone-prefill` attribute and the browser `read` option `prefill`
     went too, since only H read them. The spec's add-patient prefill paragraph (line
     1391) and plan B13 are amended.
   - Recorded in plan B2 (as-built notes), B3b and "Calls made in this plan" (line 2937).

3. **`CanadianAreaCodes` and `canadian-area-codes.json`: removed.**
   - In the spec, the area-code list appeared only in fix L's row and in the "Fix K trusts…"
     paragraph's L sentence. Both are gone.
   - The CDS rule now compares the `areaCode` element with the number's own area code as
     digits (equal: read alone; different: nothing kept). It needs no province lookup.
   - In the code, the only users were `fixL` and `PhoneFixUnitTest`'s L generator and
     allowance check. Plan B3b deletes the class, the resource and
     `CanadianAreaCodesUnitTest`.

## Sections changed

**Spec** (`docs/superpowers/specs/2026-12-10-phone-number-normalization-design.md`):
- Status: an amendment line.
- Summary point 5.
- "Settled by you":
  - the K/L row now reads "Fix K";
  - the OSCAR 19 row loses H;
  - a new dated decision row at line 114.
- "How this was checked": the BC counts change. Typo fixed goes from 36 to 35 with no L.
  Emptied goes from 28 to 29 (32 with no area code), with `250-778-716-8990` added. The
  fax count stays at 9 because that value is a phone field (`professionalSpecialists` 8272).
- "Fixing clear typos":
  - the agreeing-fixes bullet loses its H/L example;
  - the H and L rows are gone from both tables;
  - a new "There is no fix H and no fix L" paragraph (line 836), with the five values and
    their form and take-out outcomes;
  - the "Not fixed" text is updated;
  - the evidence paragraph now says K fixes 10 and `250-778-716-8990` is emptied. The H
    prefix-source text is removed.
- "Taking out what is not the number": the case 4 list and the examples now include the
  five values.
- The case file's input description loses the clinic's prefix.
- Form message table: the digit-count row now names two-area-code values.
- "The add-patient prefill" is rewritten: the value is flagged or refused, and the
  attribute is dropped.
- "CDS import and export": the parts rule is changed (equal: read alone; different: keep
  nothing, both parts to notes), and the "stray area code in front" bullet is updated.
- Conversion table: the "No number in it" row gains the two-area-code examples.
- "OSCAR 19 data": the "What OSCAR 19's forms add" bullet is updated.
- "Calls made":
  - the Fix H bullet is replaced by a "No value with two area codes is fixed" bullet;
  - the forms-fix-slips bullet drops H and L;
  - the CDS bullet is rewritten and the "Fix L in fax fields" bullet removed;
  - the "eleven typo fixes" bullet becomes "nine (A to E, G, I, J and K)";
  - the Fix L sentence in the K bullet is removed.
- carlos-ctl PR paragraph: `phoneprefix` is now read "to show beside the seven-digit count".
- Acceptance checklist:
  - the add-patient item is updated;
  - the K/L item becomes K only, plus a new two-area-codes item;
  - the CDS item is updated;
  - the Fix H item is replaced.
- Risks: the Fix H row is replaced, and "Eleven fixes" becomes "Nine fixes".
- "Left to the builder": the Flyway item no longer mentions `phoneprefix`.

**Prototype README** (`…-prototype/README.md`): difference item 5 now says the prototype
still has H and L, and gives the design's counts.

**Plan** (`docs/superpowers/plans/2026-12-10-phone-number-normalization.md`):
- Contract:
  - the command loses `--clinic-prefix` and its row;
  - the report loses `clinicPrefix`;
  - `byFix` loses H and L. B is now 5, so typo-fixed still sums to 12;
  - "the migration's one input";
  - a new "No clinic prefix" paragraph.
- Part A:
  - A1: interfaces and the `test_launch_adds_each_option_once` code;
  - A2: `test_dry_run_changes_nothing`, and `test_convert_passes_area_code_and_prefix`
    renamed to `test_convert_passes_the_area_code`;
  - A3: Produces, `test_db_migrate_sets_the_area_code_only_when_given` (renamed), demo-data,
    db-baseline lines and Step 3;
  - A4: `bundle_prefix`, `test_step_passes_route_area_code_and_stale_tables` (renamed) and
    the dry-run test.
- New "Follow-up to Part A" subsection, after A6.
- File structure: the `CanadianAreaCodes` row is removed.
- B2: the enum and record are marked "as amended by Task B3b", with as-built notes. The
  case-file shape loses `prefix`, and `browser` loses `add-patient-form`.
- B3: rewritten as amended:
  - 9 fixes × 5 routes;
  - no agree test and no `CanadianAreaCodesUnitTest`;
  - an as-built note.
- **New Task B3b, "Remove fixes H and L", right after Task B3 (around line 1234).**
- B4: Step 1 note that the two-area-code take-out cases belong to B3b.
- B5: the CdsPhoneParser cases. 905 + `416-555-1234` now gives `partsDisagree`.
- B11:
  - `check` loses `clinicPrefix`;
  - the route text is updated;
  - `shouldSaveThePrefillAsEmpty_onTheAddPatientForm` now expects `DIGIT_COUNT` for
    `905-416-555-1234`.
- B13: the `prefill` option and the `data-carlos-phone-prefill` attribute are removed.
- B23: the parts rule, and the test renamed to
  `shouldReadPartsSentTwice_onlyWhenTheAreaCodesAgree`.
- B25: `Options` loses `clinicPrefix`.
- B28: the migration call loses `CARLOS_PHONE_PREFIX`. The BC counts test now expects 35
  typo-fixed, 29 emptied and 32 with no area code.
- Part C: `--clinic-prefix` is removed.
- "Calls made": a new bullet on the prefix being shown but never used.

**Workspace:**
- `contract.md`: the same contract edits.
- `task-B4-brief.md`: the Step 1 note.
- `task-B5-brief.md`: the CdsPhoneParser cases.
- No change was needed in `task-B6-brief.md` or `global-constraints.md`, which carry
  nothing on H, L or the prefix.
- No B3b brief was written; that is the controller's.

## Not decided / for the owner or controller

- **Display of `phoneprefix`.** Kept, on the spec's own pre-H reason (answer 1). If the
  owner wants it gone too, carlos-ctl also drops `deployed_prefix`, `bundle_prefix` and the
  two lines. The spec's lines 2067, 2147, 2169 and 2492 would then go as well.
- **The agreeing-fixes test.** `shouldNameTheEarlierLetter_whenTwoFixesAgree` loses its
  only value pair, so B3b deletes it. The earliest-letter rule stays in the spec and the
  parser, with nothing in the tests to check it.
- **carlos-ctl version.** If 1.5.0 is already tagged, the follow-up raises the version, and
  the B28 pin and floor follow. The plan says so, but I did not check the tag.
- **B4 in flight.** If B4 lands before B3b, B3b adds the take-out twins as real cases.
  Otherwise they carry `since: "B4"`. The plan covers both orders.
- **Prototype counts.** `bc_counts.py` still prints the L-including counts. The README
  states the difference; the script is unchanged, since it is throwaway reference code.
