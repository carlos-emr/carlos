# Forward plan: phone number normalization

> **Recovery update.** Start with the [integration review](integration-review.md) and [proposed PR text](proposed-pull-request.md). The original handoff below describes earlier revisions and historical results.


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
   or discard it and run the task again. Use the latest ledger entry to resume an open fix round.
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
- **B1 follow-up approved.** Public commit `3f35bc4862f` limits parser work
  before it classifies a folded value as too long. The comparison fold retains
  the full value without an index array. The paired runs passed 21 methods each,
  covering 785 shared cases and 5,000 generated cases. Independent review verified
  identical original-note boundaries and acceptance after removing `tel:`.
- **B9 complete.** Independent review of `3d1307a23..8ab3f09a2` identified three
  Important issues. Fix `e1ec0c54d78` preserves native whitespace-only values on
  postback and padded unreadable specialist phone/fax values on assignment or copy.
  The CDS crosswalk now describes the native export path. Scoped re-review approved
  all three fixes. The 87 regression cases failed before the fix and all 628 scoped
  tests passed afterward. Both the original and corrected code passed tier B on
  MariaDB 11.8.8 for ON and BC, 7 schema and 5 storage-check tests per province,
  with zero failures, errors or skips. The four takeover rulings are in the ledger.
- **B5 CI follow-up complete.** Commit `c35df752206` registers the CDS phone adapter
  suite in the shared coordinated tier. All 5 inventory checks and 12 adapter cases
  passed. Independent review confirmed the suite resolves to its real class exactly once.
- **B10 complete.** Key/value rows, provider XML and clinic lists now preserve
  unchanged stored values. The AJAX extra writer preserves omitted contact values
  and records safe write audits. The initial 797-test run and fresh compilation of
  1,001 JSPs and eight fragments passed. Fix `43c33cb615a` passed 814 scoped tests.
  Final fix `b984ad73756` passed all 41 focused tests. Independent re-review
  approved classification by the saved row's key under MariaDB's collation.
- **B11 complete.** The shared form validator, five language bundles and
  transaction-bound archive writer are on the branch. Independent re-review approved
  all five findings and the clinic-default versus lab-supplied creation case in
  `58fe5032b4e`. All 861 regression tests passed. A separate MariaDB 11.8.8
  check confirmed rollback and that a finalized run report cannot be overwritten.
- **B12 complete.** All 24 interactive writers use the shared check. The initial
  consolidated run passed 1,924 tests, Jasper compiled 1,003 JSPs and eight
  fragments, and CDS verified 407 fields. Browser tests verified patient retry
  and native pharmacy values. MariaDB tests verified site/program archive keys
  and rollback. Fix `a3b74336482` preserves explicit inherited-fax clears,
  refuses a newly entered specialist Ext without a base, removes a patient ID
  from a link event and exercises the real specialist persister. Seven tests
  failed before the fix and all 156 passed afterward. Independent re-review
  accepted all four findings. The expanded Maven run passed all 574 tests
  with zero failures, errors or skips. The actual rendered preference form, with the phone script blocked, passed
  unchanged inheritance, explicit clear, reload, repeat submission and canonical
  replacement on `a3b74336482`. The reviewed JSP encoding guard fix is on
  the topic at `6ade6d51215`. All 51 tests and four Jasper pages passed.
  The independently reviewed directory alias fix `33e4f9aa02a` preserves
  professional contact names and keeps residence-phone writes within the
  checked form. The five new cases reproduced the defect and all 134 cases
  passed after correction. The signed-in replay on the combined WAR passed
  with the normal phone script and with the script blocked. Both modes kept
  the native name and omitted residence value and wrote the expected archive.
- **B13 complete.** The shared browser input is on the topic at `5f087c7923b`.
  Independent re-review verified the four original findings and the follow-up
  international trunk-zero case. The final fix passed 106 Chromium fixture
  assertions, 13 on the real rendered popup and 35 Java tests. All 5,000 Java
  answers reproduced byte-for-byte.
- **Forms, fax and billing (B14–B17).** B14 page validation is on the
  topic at `2c74278db98`. B14 is complete after the reviewed fix at
  `7028a9321a6`. It covers the sanitized required fax, appointment DOB/card
  search with the shared script blocked, and clearing accessible pharmacy errors
  after changes. All 8,828 release Node tests and the four actual Chromium handler
  checks passed. B15 is complete at `0c74710473a`. Independent re-review approved native Cancel,
  pending copies and the refusal forms. Both authenticated endpoints queued no
  jobs on refusal or Cancel and queued each corrected destination exactly once.
  All 8,835 Node 22 cases passed and the generator recorded their inventory.
  Independent re-review approved `0af1dec1e8a` for the missing shared reader.
  It passed 53 focused Node tests, six JSP output policy checks and four Jasper
  pages in the combined build. All four original handler probes passed. The
  topic commit `9ccf039539b` carries all 8,845 passing Node cases and the generated
  inventory for 617 test files. All three authenticated blocked-reader fax
  workflows passed on the isolated browser clone. Independent review approved
  the ordinary cover's accessible refusal fix in `c5c859f5276`. The pinned
  Chromium 149 run passed all 134 assertions for primary and pending-copy
  fields, including focus, error messages and native fallback. The signed-in
  replay on `c156ae85f55` passed the four eForm and ordinary-cover stages with
  no queued or dispatched fax.
  B16 fax handling (`5215982d5ac`) passed
  1,162 Maven tests with zero skips. Both PDF paths retain a displayed
  extension and send only the base. B16's independent review reproduced a directory
  ambiguity and related sender and imported-line matching errors. Its first fix
  round proved safe provider grouping and the actual consultation Send covers.
  Round 2 (`3715d7f9425`) passed 216 paired tests. Independent re-review
  verified the protocol line, sender, receipt and queue results. Independent
  re-review of round 3 (`057b0f7a8b9`) verified that contact-derived preferences
  and posted sender accounts retain their own meaning across both providers.
  The broader run passed 185 Java and 25 Node tests. The separate wire policy
  awaits the owner. B17 BC billing
  (`0b82b20cba8`) passed
  978 scoped checks and 39 native checks. Both billing files were byte-identical.
  Independent review of the private integration `1fb03da5a9f` found three
  history and WCB edge cases. Scoped re-review approved all three fixes at `7b515210cad`. The final
  tests passed 78 distinct cases, including 39 native BC, and the four Jasper
  pages and both billing byte comparisons passed. The correction-action
  follow-up `278a3165fa9` passed 30 cases and covered every changed instruction
  in the work-phone assignment. Independent review verified the DAO merge and
  the area and local fields without the extension. Ordered integration remains.
- **Search, readers and intake (B18–B24).** B18 search (`64925383585`)
  passed 308 Java and 55 browser tests. Review found four exact lookup and
  combined-search issues. Independent re-review approved `5ca25eb2d89` after
  322 Java and 55 browser tests passed. Unsupported mixed-case mode already
  fails the REST allowlist. A MariaDB run passed all 26 search cases on the
  combined candidate. All 26 passed again with measured coverage and exact DAO
  class identities from the final Maven WAR. The first complete combined Node run detected the old
  two-field raw phone oracle. Independent review approved the corrected
  three-field digit search check at `2117ad9a154`. All 29 focused tests passed.
  The authenticated phone search matched three charts through home, work and
  cell. The address check matched two. The chart-number smoke case had no
  eligible seed. The complete Node run passed all 8,850 tests in 618 files.
  The official generator reproduced the inventory byte-for-byte at `2c5687e5a82`.
  B19 readers (`2e8799f9894`) classified
  all 39 paths. Its 264 native dashboard checks, seven PDF labels and 58 eForm
  cases passed. The six font configurations and Jasper passed. The one
  DAO test skipped by the H2 suite passed separately on native MariaDB.
  Scoped re-review approved fix `54d3eb72230` for dashboard predicates. All
  336 real MariaDB cases passed after the physical empty check changed.
  B20 preference (`48c7f507588`) passed 319 tests and fresh Jasper. Its
  encoding fix `67268cbedc7` passed all six policy tests, Jasper and 64 actual
  DOM checks. Independent re-review approved the scoped fix. Full B20 review
  found two remaining issues in clearing a legacy preference and showing a
  stale form difference. Independent re-review approved fix `9c5a9118571`
  after all 87 focused cases passed.
  B21 machine intake (`b692e1ba995`) passed all 271 Maven tests across 20
  suites. Independent review found four issues involving collated key lookup,
  surviving preference marks, REST extra history and metadata, and concurrent
  writes of moved notes. The first fix round passed 282 scoped cases and ten
  real MariaDB cases, including overlapping transactions. Two additional native
  tests verified rollback with the published unique index. Independent re-review
  approved the remaining exact-key corrections at `f2d5b4ba775`. The second
  round passed six adopted-schema and five published-index MariaDB checks.
  B22 HL7/FHIR (`425766dc9b5`)
  passed 300 Maven tests and seven combined ADT/MFN cases. Independent review
  reproduced a dropped separate extension in the prescription QR and an
  exposed legacy preference mark in REST and SOAP. Independent re-review
  approved round 2 at `3400c87b5c6`. Its paired tests verified the QR legacy
  spelling and the whole-chart REST echoes and explicit preference marks.
  All 339 runnable cases passed.
  B23 import (`44d456f6540`) and
  B24 export (`906062d943e`) passed their combined native import-to-export
  chart fixture on ON and BC at the preceding import checkpoint. Final B23 and B24 suites each passed on fresh Ontario and BC databases. The
  coordinated native runner passed 106 tests across 15 suites. B23 review
  found duplicate source representations, extension conflicts, multiple marks
  and multipart original spelling issues. The first repair passed the three
  native import-to-review cases in both provinces. Scoped re-review approved
  round 2 `f7c4ce2aa75` and its 123 cases, including the indexed diagnostic leaves.
  B24's qualified-selector
  collector passed independent review. Full B24 review found a patient-scoping
  risk in legacy export and three round-trip or wire-format defects. Fix
  `ad09d66869b` passed all 256 scoped tests. Independent re-review approved
  the carrier-only follow-up at `96ba3185df0`. All 257 scoped tests passed,
  including two actual import preparations across the export round trip.
  The three combined native checks passed again on both ON and BC using the
  final CDS source at `bba630a94a0`. The isolated UID-0 policy test
  passed, and UID 1000 correctly refused the same fixture. The packaged
  standalone Rourke suite passed all 12 cases with the pinned fonts, including
  both versions and their required overflow refusals. Standalone Resume passed
  against the exact Maven WAR on a freshly migrated Ontario schema. The policy
  and primary key files were UID/GID 0:0 with mode 0600. The full 441-class
  package run remains. Resume will be repeated after the contact editor fix
  because the export identity includes all packaged application classes.
- **Conversion and release routes (B25–B30 and C1).** B25 passed all 32
  Ontario checks. After the BC referral fixture correction `7873330a249`,
  both provinces passed all 32. Review found two conversion issues involving
  international trunk zero and the count of local seven-digit inputs. The
  fix `8d97f4ab96b` passed 34 native checks in each province and scoped
  re-review approved both findings. The private B26 comparison keeps the moved
  note argument with the corrected local count. Ordered integration remains. B26 `e5069c7d20d` passed all 42 tests on each province, including the
  50,000-input check, with measured JaCoCo. Independent review identified five
  issues involving patient history, large clinic SQL inventories, staged note
  destinations and native character encoding. Scoped re-review approved
  `70a8c37ed18`. Final local ON and BC each passed 43 tracked native cases
  plus the generated-input case at 10,000 synthetic patients.
  B27 CLI `7780251df62` passed all 30 unchanged
  Part A tests and all 30 against the real launcher with B26. Independent review
  approved B27. The provincial Maven run passed seven checks each on ON and BC
  with no failures or skips.
  JaCoCo measured the actual CLI and the real Part A launcher passed 30 tests. B28 completed its first real Java
  migration. It found a release-candidate incompatibility with the Java
  migration hash and an existing SQL-NULL note. The staged Part A candidate `99ab60e8bf0` passed all 2,414 pinned cases
  across its full and optional runs. Its Ubuntu 26.04 Debian asset is
  byte-identical to the earlier candidate. The original beta10 packages
  installed 101 migrations in the isolated Ubuntu systemd guest. Its OpenJDK
  crashed compiling a string method under CPU emulation. With a guest-only JVM
  profile, the original Tomcat deployment returned HTTP 200 and passed the
  pre-upgrade snapshot. The candidate apt transaction succeeded. Its maintainer
  script ran seven migrations through .72. All 102 bound entries matched the
  installed files. The candidate returned HTTP 200 with 108 successful migrations
  and passed the scripted upgrade and manifest checks. The independent package
  log audit found cold-start renderer and DrugRef timeouts. The 25-table OSCAR
  fixture passed its standalone assessment. The installed CLI also completed
  the fresh OSCAR import. P7 verified all 14 joins across both synthetic charts,
  64 import report entries and the original and converted values. In the next
  real import the Java transaction committed 13 archive changes before the
  importer recorded completion. The genuine `--resume` preserved the same run
  and the exact 13 archive rows with zero duplicates. P7 then failed because a
  fresh process lacked the archive schema setting. Independent review approved
  `72d3c38d85a` after the ON and BC regressions verified both the failure and
  the correction. Independent review also approved `6f368f9c230` after all 40
  companion note verification cases passed. Existing key spellings and exact
  original and converted bytes are checked, including new rows. The reviewed
  tree is on the companion development branch at `81998cd6234`. Two Ubuntu
  26.04 builds reproduced its local 1.5.0 Debian package. The official pin
  checkout and package verifier passed. The corrected synthetic adoption with
  the earlier package passed the already-applied warning, dry-run and final
  conversion. The installed demo route loaded 3,000 charts and archived 6,302
  changes. Apt reinstalled the exact reviewed 1.5.0 candidate and both corrected
  Python modules matched the source receipt. The normal installed `--resume`
  passed on the preserved interrupted-import checkpoint. All 13 archive rows
  retained the original run and exact bytes with zero duplicates. Both patient
  tables and property passed comparison. A separate fresh import with the same
  installed package passed P7 with all 64 report entries, 14 joins across both
  synthetic charts, two inserted extra rows and zero content discrepancies.
  All six independent content signatures matched the adopted donor. The clean
  upgrade and strict log audit on the combined application package continue.
  B29's administration page passed 17 native tests per province at `edccfc51a4d`.
  Scoped re-review approved the final signed-ID Clinic fix at `9fe89846126`.
  It passed 31 focused JVM tests and 313 authorization and mutation tests.
  MariaDB verified exact links for adopted Clinic rows with IDs −1, 0, 9 and 10.
  The normal Clinic editor opens for the server-managed positive row. The
  exact read-only view opens for the other physical rows. An authenticated
  replay opened both signed rows and refused both update attempts with 409.
  B30's isolated 3,000-chart
  clone passed the authenticated checks before conversion, after a native
  bypassed write, and after the stray number was corrected and Tomcat restarted.
  The never-converted run verified both fax providers, unchanged BC billing bytes,
  both REST routes, eForm preference and the stored value in encrypted CDS 5.2.
  The actual consultation blocked-reader flow passed. For B30, the owner
  approved 5,000–15,000 synthetic patients. The final uninstrumented run used
  the verified combined Maven WAR and 10,000 Ontario charts. Conversion took
  23.999 s, authenticated review load took 2.051 s and the startup state check
  took 0.196 s. The 7.090 s follow-up CLI check found zero unstored or skipped
  values. The archive holds 18,533 changes, two unchanged observations and
  the run marker. The authenticated browser pass found an inherited bean alias
  that appends a professional contact's last name to its first name on Save.
  MariaDB recorded the change on the first save and rejected repeated saves
  after the first name exceeded the column limit. The reviewed B12 change
  is in the rebuilt Maven WAR `ee8012cf92bc` at `f57141213ce`. Only the two
  contact action classes differ from the timed WAR. All other 11,301 package
  entries matched, including the converter. All 135 combined contact action
  tests passed against the rebuilt WAR, and the official CDS crosswalk verified
  407 fields and 130 choice arms. The full release and browser matrix continues.
  The offline Podman guest ran a real smoke container, pulled the pinned Tomcat
  image and verified the CARLOS WAR checksum in its image build. The partial
  build was saved and verified when the two guests filled the workspace disk.
  The remaining image build runs after the package guest releases space. The CARLOS image migration test
  and the whole-branch review remain. B16 onward await ordered sign-off.
- **Earlier notes:** B8 (`76b3f3842`..`3df2b7f40`) built the converters, `PhoneColumn`, the
  shape check and the loader. B7 (`b33ed2a5c`..`f28c15c5c`) took the OSCAR 19 source from
  the repository's pinned Bitbucket commit `a7900d56` (oscargalaxy.org was unreachable);
  the manifests regenerated byte-identical.
- **Next, in order:** B16 → B30, then C1 (carlos-podman),
  then one review of the whole branch on the most capable model, then finishing. The owner
  decides when the PR leaves draft. The owner assigned publication of carlos-ctl
  1.5.0 to the release maintainer. B28 is testing the minimum compatible
  follow-up to Part A `d578c5081`. Verify the actual published tag, commit and
  Debian artifact before recording the release-pin check as passed.

## How the work is run

- Each task has its own implementer and branch when work overlaps. After implementation,
  a fresh reviewer checks against the spec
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
  - The current workspace has the pinned Bitbucket commit in
    `/workspace/work/oscar19`. On 2026-12-11 oscargalaxy.org returned HTTP 403.
    The CARLOS generator's read-only `--check` passed against this data and the
    carlos-ctl Part A checkout at `d578c508`.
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
- **B9 (entity mapping):** the plain-column mapping pending list is empty. Demographic’s
  public phone getters keep showing an empty string for database NULL. An explicit
  setter call retains legacy writer behavior. B11/B12 must omit unchanged fields before
  the setter. Newly entered blank text reads as empty.
- **B11 (form validation):** identify the add-patient home prefill through the
  caller's create context. The same characters can be an existing legacy value
  on edit. Skip a missing request field before any setter, including one disabled
  on the page, and keep all writes and form-fix archive rows in the same transaction.
- **B12 (interactive writers):** compare the stored `demo_cell`, `hPhoneExt` and
  `wPhoneExt` rows under the chart lock. Skip omitted or unchanged inputs and an
  absent row with nothing typed. Explicitly clearing a populated contact extra
  writes the empty string. A disabled input is omitted. The Master Record currently
  recreates these rows and can erase a value on an unrelated edit. Keep the original
  stored fields in history and validate provider edits before persistence.
  For provider XML and clinic lists, coalesce the validator's individual control fixes
  into one archive row per physical column per request. Keep the whole before and
  after strings and describe the fixed tags or entry positions in the detail.
  Pass the row's own physical key to the archive, including for patient extras.
  The add-patient JSP draws home phone from the lab search when `prefill_phone` is
  populated and from the clinic setting otherwise. Pass the matching
  `NewPatientHomeSource` when saving. Persist a valid lab phone and clear only an
  untouched clinic default. Preserve the existing registration claim and chart locks.
  The older provider appointment-card keys are read-only. Preserve historical
  fallback when an upgraded installation already has a blank newer row. A deliberate
  clear of the displayed legacy phone or fax must survive reload. Record that
  choice for that provider and line, without changing the legacy number.
- **B20/B21 (REST contact selection):** both public contact methods currently return
  `""` for absent and empty-string cell extras when home and work are empty. A
  cell row containing SQL NULL can yield null. Verify a related patient's preferred
  number using distinct chart and contact IDs. Both current fallbacks query the chart ID.
  With no preference, REST checks populated home, then populated work, then the
  existing cell fallback. When a complete checkbox group deliberately clears a
  legacy preference, remove only the effective native star and archive the whole
  original in that transaction. Preserve the other characters. A partial or
  unchanged group leaves the native value alone.
- **B13 (browser script):**
  - dotted labels (`T.`, `F.`) are not fix G;
  - `000-000-0000` clears;
  - `=`, `_` and backtick join digits (`604-555-0123=4` gives notANumber);
  - the fixture step goes in `script-regressions.yml` with its `workflowSha256`; check
    which contract file is current.
  Pin the B12 specialist joined-column Ext refusal in the shared browser check
  and localized messages. The same JSP also edits a contact with an independent
  extension column, and patient extensions have their own storage.
- **B15/B16 (fax queue):** the shared typed path passes the number object's
  dial digits, omitting an extension. Keep ten domestic digits for legacy
  middleware. Preserve SRFax's compact international queue form for long
  country numbers, so its existing transmission boundary expands `011` once.
  At the old middleware string entry point, retain the existing seven-digit
  fallback when the typed reader refuses it. Typed international numbers use
  their dial digits. Count separately the directory values that the owner’s
  country repair (fix K) makes dialable and any old transport-accepted values
  for which that repair changes the digits. In the full BC corpus, all 16,132
  ordinary fax values kept the same SRFax wire digits. The legacy middleware
  previously retained an optional domestic `1` in 236 of those cases. Two
  emptied inputs passed the old SRFax length check and six passed the old
  middleware check. The ledger records the country, notes and preset counts.
  These are local queue and transport checks, with no fax transmitted.
- **B17 (BC billing):** confirm that `Misc.areaCode` and `Misc.phoneNumber` split the new
  form correctly for WCB. The WCB area and phone columns are records in a fixed format: not
  widened, and filled from the object's parts.
- **B18 (mixed-format search):** cover the live specialist referral LIKE lookup and the
  patient equality lookup with canonical and legacy rows in *both* storage states.
  Include `SecProviderDao.findByPhone` and `findByWorkPhone` in the equality tests;
  both bind raw strings today. Keep the B8 passive converter and wildcard contract.
  Equality on a full number without an extension finds a row with that base
  number. If the caller supplies an extension, match it too. Preserve the
  existing prefix and contains semantics of their respective entry points.
  A complete Canadian `310-XXXX` number also finds its `+1310XXXX` stored
  form. Preserve ordinary seven/eight-digit behavior and area-code 310
  prefix matches for full NANP numbers.
- **B19 (raw readers):**
  - every line of `src/test/resources/policy/phone-raw-readers.txt` must leave `pending`;
  - give `release/019toCARLOS.sql` and `release/demo.sql`, which only write, a handling
    other than `pending`;
  - `DemographicReportColumns` is found only through its exception-message literal; if
    that literal changes, move it to `[by-hand]`.
  The two `clinic_multi_*` eForm variables return a physical pipe-delimited
  cell. Their explicit `delimited:|` mark formats each entry. It preserves empty
  positions and separators. The multisite variables separately join SQL rows.
  Keep the printed contents of labels that select an unused phone field.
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
- **B24 (CDS export):** the demographic exporter reads captured native-column strings.
  Verify readable re-emission from the object, the 25-character/5-character bounds,
  and byte comparison to the B23 prepared payload on an untouched imported chart.
- **B25 (conversion):** the extension check accepts 1–10 digits, including telephone-shaped
  ones such as `5551234` that the conversion empties; leave none behind, or narrow the check.
  For a compound column with a cleared placeholder and otherwise simple formatting,
  classify the row as cleared. Retain every tag or entry outcome in the detail and
  apply the precedence in Originals to higher-priority changes.
  A valid long clinic list can produce more JSON than the archive's TEXT column
  holds. B25 retains ordinary JSON and losslessly encodes only oversized entry
  detail, with exact expansion tested. B29 uses that decoder for per-entry
  display. Dry-run and conversion apply the same limits.
  Count incomplete seven-digit local numbers and successful local completions
  in sevenDigit. Completed 310 service numbers and separate extensions are
  excluded. All-zero and all-x placeholders belong to zerosOrX.
  Clinic lists and provider comments are MEDIUMTEXT on the shipped schema.
  Exercise the full 16,777,215-byte limit on the dedicated test server with the
  project's 64 MiB packet allowance, restoring its prior setting afterward.
  Shared-server tests use their connection's existing packet allowance.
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
- **B30 (release evidence):** the Release Verification Tooling job on
  `5a3eaee2439` reports stale coverage source hashes and unreviewed zero floors.
  Refresh the release records from measured evidence and run that gate again.
- **eformbox:** 923 preset fax numbers (264 distinct). Two are not one whole number
  (`705-` EDITH and `833-9588-3539` Ruxience), and 5 are empty. List them in the PR.

## Owner decision on the form message

On 2026-12-11 the owner confirmed the note-beside-number message for a value with
two area codes when the first is in parentheses. The unbracketed form uses the
ten-digit message. Both are refused. The spec, plan and existing
`PhoneFixUnitTest.shouldRefuseTwoAreaCodes_onEveryRoute` agree.

## Owner decisions pending

- **B28 package-smoke checkout.** Its literal companion source still points to
  1.3.9. The existing contract test requires an exact match with the 1.5.0 pin.
  The owner will decide whether to authorize that single workflow line. The
  official Node inventory has been regenerated from the complete passing
  integrated run. The release maintainer handles publication.
- **B16 fax wire acceptance.** The binding parity requirement conflicts with
  the canonical representation and the conversion's specified repairs and
  refusals. Published evidence includes the optional domestic prefix change in
  236 ordinary directory rows and 418 full-number eForm preset occurrences,
  plus the smaller reviewed repair, note and empty-input groups. The owner
  will decide whether to accept canonical wire behavior with documented
  exceptions or retain exact legacy wire strings with additional provenance.
  Independent re-review approved the separate recipient identity fixes.
- **B30 release scope.** The official fixed-baseline audit already reported
  3,742 unowned production paths on the pre-feature `998bbf0d5` tree. On the
  early combined candidate, 3,665 of those paths were byte-for-byte untouched.
  Later tasks affected 83 of those paths and their verified bindings removed
  them from that set. The newer composed audit `44ce9f7e79f` has bindings for
  all 357 changed production paths. The remaining 3,577 paths are all inherited.
  The owner will decide whether to record that inherited audit result or
  expand the release audit. Final feature binding and the final audit still run.

## Deferred minor findings for the final review

They are all in `progress.md` as `minor (deferred)`, about 40 lines from A3 to B6. The
final review decides which must be fixed before merge.
