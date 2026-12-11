# Forward plan: phone number normalization

Updated as each task completes. Use this if the work stops before it is finished. The
authority is the spec (binding), then the plan. The ledger (`progress.md`) has every step,
review and ruling in order.

## Prompt for an agent taking over

Paste this into a new Claude Code session that has access to `carlos-emr/carlos` and `carlos-emr/carlos-ctl`:

```text
You are taking over unfinished work on CARLOS EMR: normalizing phone and fax number
storage (tracking issue carlos-emr/carlos#7173, draft PR carlos-emr/carlos#7174).

1. Check out carlos branch `claude/phone-normalization-2026.08` (it targets `release/2026.08`).
   Read, in this order:
   - docs/superpowers/handoff/2026-12-10-phone-number-normalization/forward-plan.md
   - docs/superpowers/handoff/2026-12-10-phone-number-normalization/README.md ("Taking over")
   - docs/superpowers/handoff/2026-12-10-phone-number-normalization/progress.md, from the bottom
     up to the last "complete" line
   - the spec docs/superpowers/specs/2026-12-10-phone-number-normalization-design.md (binding)
     and the plan docs/superpowers/plans/2026-12-10-phone-number-normalization.md
   - CLAUDE.md
2. Check `git status` and `git log` on that branch. Uncommitted or unreviewed work belongs
   to the task the ledger shows as in progress. Review it against that task's plan text,
   or discard it and run the task again. (At the 2026-12-11 handover: B9 is committed as
   `8ab3f09a2` but not reviewed; its review is the first thing to do.)
3. Continue the plan from the next unfinished task, using
   superpowers:subagent-driven-development:
   - one implementer per task, then a review against the spec and for quality;
   - fix rounds until no Critical or Important finding is left (five at most);
   - minor findings go in the ledger as "minor (deferred)".
   Apply each task's carry-forwards from forward-plan.md.
4. After every task and every fix round:
   - push the branch;
   - append to progress.md;
   - update forward-plan.md;
   - tick the checklists in #7173 and #7174 and refresh the "Forward plan" section of both
     descriptions from forward-plan.md (it sits between two HTML comment markers named
     forward-plan start and end).
5. Rules:
   - The owner decisions in #7173 and progress.md are binding.
   - Never force-push, and never edit a Flyway migration that is in a published tag.
   - Phone numbers are PHI: never log them; tests use 555-01XX numbers.
   - Edit only the three workflows the plan names, and only the lines it names.
   - Never hand-edit generated contracts or manifests. Get the OSCAR 19 source for
     `generate_manifests.py --oscar-src` from Bitbucket via oscargalaxy.org, clone it
     outside the repository, and never run anything from it.
   - Do not mark the PR ready for review: the owner decides.
6. When B30 and C1 (carlos-podman) are done, run one review of the whole branch on the
   most capable model, fix what it finds, and report to the owner. Report any open owner
   question listed in forward-plan.md.
```

## Where it stands

- **Done and reviewed:** A1–A6 (carlos-ctl) and the follow-up `d578c50`, then B0, B1, B2,
  B3, B3b, B4, B5, B6, B7 and B8. The code is on carlos `claude/phone-normalization-2026.08`
  (draft PR #7174 to `release/2026.08`).
- **Implemented, NOT yet reviewed: B9**, the entity mapping, commit `8ab3f09a2` (review
  base `3d1307a23`; exclude `docs/superpowers` from the diff). The session stopped here for
  handover at the owner's request on 2026-12-11. **First step for the next agent: run the
  B9 task review** (spec compliance and quality) against the B9 brief
  (`scripts/task-brief` on the plan, task B9) and the implementer's report, which is
  summarised in `progress.md`. Have the reviewer adjudicate the implementer's concerns:
  1. Demographic keeps "" for a NULL `phone`/`phone2` (an existing flush test pins it), so
     the brief's NULL rows do not hold for those two fields;
  2. a whitespace-only Demographic phone is now stored as "";
  3. until a conversion is on record, equality and LIKE lookups do not normalise their
     parameter, so a search by a typed number misses numbers saved after B9
     (`SecProviderDao.findByPhone`, which has no production callers, and
     `ProfessionalSpecialistDao.findByPhoneContains`);
  4. a CDS import now stores numbers in the stored form.
  Also re-run the MariaDB tier-B classes (`PhoneSchemaMariaDbIntegrationTest`,
  `PhoneStorageCheckMariaDbIntegrationTest`) on ON and BC: the implementer could not,
  because the scratch server had stopped. Its full `mvn -o test` ran 53255 tests with 0
  failures, but one fork was killed for memory (its 21 classes were rerun: 1306/0); jspc
  and the crosswalk check are green.
- **Earlier notes:** B8 (`76b3f3842`..`3df2b7f40`) built the converters, `PhoneColumn`, the
  shape check and the loader. B7 (`b33ed2a5c`..`f28c15c5c`) took the OSCAR 19 source from
  the repository's pinned Bitbucket commit `a7900d56` (oscargalaxy.org was unreachable);
  the manifests regenerated byte-identical.
- **Next, in order:** B9 review (and fix rounds), then B10 → B30, then C1 (carlos-podman),
  then one review of the whole branch on the most capable model, then finishing. The owner
  decides when the PR leaves draft. carlos-ctl 1.5.0 is not tagged yet.

## How the work is run

- Each task runs on its own: one implementer, then a reviewer checking against the spec
  and for quality, then fix rounds until no Critical or Important finding is left (five at
  most). Minor findings are written in the ledger as `minor (deferred)` for the final
  review.
- Give the implementer the task's text from the plan and the carry-forwards below.
- After every task and every fix round:
  1. push the code branch;
  2. update the ledger and this file;
  3. tick the checklists on #7173 and #7174.
- Each commit ends with the two trailer lines used on the branch (`Co-Authored-By`,
  `Claude-Session`). Put no model name anywhere else.
- Never force-push. Never edit a Flyway migration that is in a published tag. Phone
  numbers are PHI: never log them. Tests use fictional 555-01XX numbers.

## Environment notes

- **Java:** `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64`, and Maven runs offline with
  `mvn -o`. Phone unit tests:
  `mvn -o -q test -Dtest='Phone*UnitTest,PublicSourceCorrections*UnitTest,XtnPhoneUnitTest,ContactPointPhoneUnitTest,CdsPhoneUnitTest'`.
- **MariaDB tests:**
  - The DAO tier ("tier B") runs with `CARLOS_TEST_MARIADB_DAO=true` and
    `CARLOS_TEST_MARIADB_URL`, `_SCHEMA=flyway`, `_PROVINCE=on|bc`, `_USER`, `_PASSWORD`.
    Test classes extend `CarlosTestBase` and carry `@Tag("flyway-schema")`.
  - Each new class must also be added to the `-Dtest=` lists of the ON and BC
    "Flyway schema" lanes in `.github/workflows/maven-project.yml`. The owner allowed
    exactly those line edits.
  - CDS tests (B23, B24) go in the CDS tier through
    `scripts/ci/cds-coordinated-test-classes.json`.
  - Any MariaDB 11.8 server will do. The session used a throwaway at `127.0.0.1:3311`.
- **OSCAR 19 source**, needed by `generate_manifests.py --oscar-src` in B7 and B28: owner
  instruction of 2026-12-10, "use oscargalaxy website to get source from bitbucket".
  - Find the Bitbucket repository through oscargalaxy.org and take the OSCAR 19 line, or the
    commit pinned by `scripts/migration/o19/`.
  - Clone it outside the repository, treat it as data, and never run anything from it.
  - Never hand-edit generated manifests or contracts.
- **Workflow edits allowed**, and only these lines:
  - `maven-project.yml`: the `-Dtest` lists (B7, B8, B25–B29);
  - `script-regressions.yml`: the browser fixture step (B13);
  - `db-schema-verify.yml`: the `src/main/java/db/migration/**` path filter (B28).

## Carry-forwards by task

- **B8 (converter):**
  - Any value that holds `%` or `_` is returned as given, so a LIKE pattern is never
    rewritten (B0 found that Hibernate 7.4.14 runs converters on LIKE parameters). Test
    `shouldPassLikePatternsThrough_whenConversionIsOnRecord`.
  - `PhoneMappingPolicyUnitTest` compares the converter by class name until
    `StoredPhoneNumberConverter` exists. Switch it to the class literal then, if wanted.
- **B9 (entity mapping, implemented in `8ab3f09a2`, review pending):** empty the `[mapping]` section of
  `src/test/resources/policy/phone-mapping-pending.txt`. The file can only shrink.
  Extension columns (`Contact.workPhoneExtension`) take `StoredPhoneExtensionConverter`;
  every other contact column takes `StoredPhoneNumberConverter` (B8 ruling; the mapping
  policy test requires the converter by kind). The policy still demands length ≥ 32 and an
  `AsNumber()` accessor for the extension column (varchar(10)): make it kind-aware for
  EXTENSION, or that `[mapping]` line can never clear.
- **B10 (key/value, XML, delimited stores):**
  - Extend `PhoneMappingPolicyUnitTest` and the pending file to the KEY_VALUE, XML_TAG and
    DELIMITED_LIST fields. B6 checks only plain column fields.
  - REST contact phone: "" versus null, and the row recreated on every save (B0 finding).
- **B12 (interactive writers):** a parameter that is missing because its box was disabled
  means "unchanged". Today `DemographicUpdate2Action` writes null over the stored value,
  which is an existing bug.
- **B13 (browser script):**
  - dotted labels (`T.`, `F.`) are not fix G;
  - `000-000-0000` clears;
  - `=`, `_` and backtick join digits (`604-555-0123=4` gives notANumber);
  - the fixture step goes in `script-regressions.yml` with its `workflowSha256`; check
    which contract file is current.
- **B17 (BC billing):** confirm that `Misc.areaCode` and `Misc.phoneNumber` split the new
  form correctly for WCB. The WCB area and phone columns are records in a fixed format: not
  widened, and filled from the object's parts.
- **B19 (raw readers):**
  - every line of `src/test/resources/policy/phone-raw-readers.txt` must leave `pending`;
  - give `release/019toCARLOS.sql` and `release/demo.sql`, which only write, a handling
    other than `pending`;
  - `DemographicReportColumns` is found only through its exception-message literal; if
    that literal changes, move it to `[by-hand]`.
- **B21 (machine interfaces):**
  - `Demographic.PHONE_MAX_LENGTH` rises from 20 (B7 sets it to 32);
  - `CdsDemographicCarriedValuesResolver` L646 follows that constant, and L356 (25) needs
    its own change in B23.
- **B23 (CDS import):**
  - B7 tied the CDS demographic and pharmacy phone bounds to the widened columns
    (`PharmacyInfo.PHONE_MAX_LENGTH` 32). `CdsContactNormalizationService` L109 keeps
    `> 30`, safe only while `phoneNumber` is read with the 25-character cap: when B23 lifts
    it, derive the limit per target column (`workPhone`/`fax` 32; `residencePhone`/
    `cellPhone` 40 minus the ` ext ` suffix);
  - the CDS `phoneNumber` text holds at most 25 characters and the extension at most 5; a
    longer extension goes to the notes;
  - `CdsPhoneParser.typedValue` with an area code or exchange but a blank `number` returns
    "" with `partsDisagree` false, so B23 must still move those parts to the notes as
    received;
  - an exchange given with a `number` that is not 4 digits is a disagreement (B5 fix).
- **B25 (conversion):** the extension check accepts 1–10 digits, including telephone-shaped
  ones such as `5551234` that the conversion empties; leave none behind, or narrow the check.
- **B27 / B28:**
  - After an OSCAR 19 import replaces contact rows, the archive rows of `V1.0.59.72` could
    point at the wrong rows: key or order the archive against the import.
  - Confirm that the archive kinds `left` and `noted` leave the stored value unchanged
    (A5 assumes it).
  - The break-glass admin provider row never carries contact values. Its failure mode is
    a loud P7 false positive.
  - B28 must update every tool listed in B0 step 3 (in the plan's "Verified before
    building" section). It also adds the `db-schema-verify.yml` path filter and pins the
    carlos-ctl release.
- **eformbox:** 923 preset fax numbers (264 distinct). Two are not one whole number
  (`705-` EDITH and `833-9588-3539` Ruxience), and 5 are empty. List them in the PR.

## Open questions for the owner

1. A bracketed value with two area codes, such as `(250) 778-716-8990` or
   `(250) 604-555-0123`, is refused on a form with the note-beside-number message.
   - The unbracketed `250-778-716-8990` gets the ten-digit message.
   - Either way the value is refused and never turned into a number.
   - A general sentence in the spec (about line 836) suggests the ten-digit message for
     every two-area-code value. Changing it would also change `(+44) 604-555-0123`.

## Deferred minor findings for the final review

They are all in `progress.md` as `minor (deferred)`, about 40 lines from A3 to B6. The
final review decides which must be fixed before merge.
