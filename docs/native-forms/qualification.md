# Native form qualification, revision 4

This report describes the initial twelve forms. For later work see the [release qualification](release-2026.08.md).

**Twelve candidate implementations, 49 pending and zero retirements.** All records used in these checks were synthetic. No clinical database was changed. Preserve existing handlers while individual workflows complete verification. Review the [six design changes and release procedure](implementation.md), [individual capabilities](capabilities.md) and [current migration matrix](matrix.md) together.

This report records the pre-FHIR builds. See [revision 5](visual-review.md) for the current build, data and live visual checks.

## Inputs and boundaries

- The reference applications are stock [CARLOS d09ece3](https://github.com/carlos-emr/carlos/tree/d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c) and OSCAR Galaxy 19 build 5036. See the [original setup and source limitations](verification.md) for the packaged schema, provincial fixtures and unavailable routes. Original GET coverage was 61/61 in CARLOS and 60/61 in OSCAR. OSCAR lacks the Rourke 2020 route. A successful GET does not establish save or print behavior.
- Reviewed content comes from [carlos-forms 88ab4cb](https://github.com/carlos-emr/carlos-forms/tree/88ab4cb656a12804c9be1a68cb069ac96f429525) and [carlos-forms-rourke 2094bc9](https://github.com/carlos-emr/carlos-forms-rourke/tree/2094bc9e42b152e804bced3e6278ed192f0457b6). All 61 package links in the matrix resolve to distinct directories. The Rourke 2017 package's initial qualification file is a historical checklist. Use the results below for the later application runs. The forms retain their respective licences.
- The [test catalogue](https://github.com/carlos-emr/carlos/blob/36936c016a907516a3030731125dd302bb19329c/docs/native-forms/qualification-catalog.json) limits the synthetic installation to ten rehabilitation forms, Rourke 2017 and BC-AR 2020. The six BC pages account for six of the 17 routes. Do not copy the fixture's provenance defaults to a clinic. The deployment policy must match the clinic's verified records and archived versions.

## Builds

| Test stage | Evidence and limitations |
|---|---|
| Earlier broad Maven selection | 416 tests reported, no failures, three skipped. The separate MariaDB CDS run passed four cases. Both H2 and MariaDB participated in eight ledger tests. The carlos-ctl 1.5.3 checks passed 38 tests and verified both provincial profiles. No carlos-ctl code changed. |
| C7 application journeys | Java 25 Maven WAR SHA-256 `6033fe25a213b0b4961b1802a2e0e6c383096cf8096538e8533ca1262afcd280`. All 204 selected tests passed. Used for the full installed workflows below. |
| C8 component follow-up | [Java 25 source 5c4996e](https://github.com/carlos-emr/carlos/commit/5c4996e05d457b8a47e9c5ab93e73bf35930d6d7), WAR SHA-256 `a37c9ce512a9bbf19ae947c9868381661e35eb6413d9fe069538a7c86359a48c`. All 335 selected tests passed with zero skips. This build includes the shared calendar, strict observation dates and revised responsive layout. All five integrity and expression tests, 13 browser groups, the installed screen audit and the full package sweep passed. The deployed files in the WAR were compared with the source scripts, styles and JSP. |

The test selections overlap. Builds skipped Checkstyle, Javadoc and coverage reporting. These results do not represent the full CARLOS test suite. The [BC integration notes](bc-ar-2020.md) describe a separate H2 schema warning. The synthetic tests do not certify all imported data, localization, physical printers, accessibility or clinical equivalence.

## What the package describes

The [dependency inventory](dependencies.md) examines 108 JSP sources and identifies calls, handlers, legacy includes, navigation and computation that need explicit replacements. The server checked all 61 package inventories. The [renderer sweep](evidence/layouts.json) exercised 63 layouts including two historical alternatives, 151 pages and 15,543 binding occurrences. Repeated displays are counted. Some layouts support read-only rendering only.

The [installed screen audit](evidence/screens.json) mounted the approved data with synthetic host contexts and checked 3,297 controls across 37 screens. It inspected actual control bindings, visibility, disabled state, action targets and event registrations. The screens contain 85 date tools, 112 shortcuts, 53 calculations, 126 dependent controls, six bulk actions, one multiple-choice helper, one explicit score, 26 measurement bindings, ten chart imports, 267 note links and 148 actions. An event listener alone does not prove its clinical effect. The application tests below exercise representative effects.

The browser tests check strict field types, malformed layouts, historical locks, missing values, mirrored controls, keyboard behavior, print omissions, retries, rule evaluation, partial groups, manual calculation, calendar boundaries and explicit saves. The Java and JavaScript interpreters share a [conformance fixture](../../src/test/resources/native-forms/expressions.json) (superseding the earlier retired `completion-rules.json` fixture). Falls History and Risk Assessment use the same completion expression. CES-D uses a validated weighted score. Formulae and clinical operations are limited to reviewed components.

## C7 installed workflows

### Ordinary questionnaires

[Rehabilitation comparison and failure cases](evidence/rehab-c7.json) contains application hashes, source and candidate outcomes, browser checks, change counts and historical integrity checks. The original Falls installation case is identified separately. Treatment Preference tested installation during a C7 session.

- Falls History, Risk Assessment, 2 Minute Walk, Internet Access and Treatment Preference completed 11 ordinary application saves. The candidate showed no answer mismatches in those journeys. Tests included source-specific Walk instructions, quoted text, selected checkboxes, completion prompts, first use, edits, history, print and simultaneous editors.
- A previously opened legacy Treatment Preference window saved once when its package was installed. Repeating that submission returned HTTP 409. A newly opened window used the structured view. On a different exercise, removing an already referenced Falls release across restart returned HTTP 503. Restoring the archived digest recovered both versions without rewriting them.
- Missing package, changed digest and malformed manifest were rejected. On separate fixtures a nontransactional table and a forced receipt insert failure each returned a visible error with no partial clinical revision. Expected rejections appear in the negative-test results.
- All five forms matched stock at 768 × 768 in the sampled states. Three forms had a height mismatch at 1280 × 960. C8 restores the relative table heights. The local CSS replay matched stock at 767 × 670, 768 × 768 and 1280 × 960 for those three forms.

### Sequential questionnaires

[OSCAR, stock CARLOS and candidate results](evidence/questionnaires-c7.json) include intentionally failing original-system checks. All five candidate cases passed. The test made 15 appends and 75 display checks. It verified 579 imported answers, all 604 non-key source columns after editing and 49 live screenshot comparisons at 768 × 768.

| Form | Compared answers | OSCAR first redisplay differences | CARLOS first redisplay differences | Candidate differences |
|---|---:|---:|---:|---:|
| Satisfaction Scale | 27 | 3 | 0 | 0 |
| HOME FAST | 63 | 25 | 0 | 0 |
| SF-36 | 204 | 37 | 1 | 0 |
| Caregiver SF-36 | 204 | 37 | 1 | 0 |
| CES-D | 81 | 20 | 0 | 0 |

OSCAR lost checked states on redisplay. Both original systems used the wrong field name for SF-36 item Q3j in two forms. HOME FAST raised an exception returning from page 3 to page 2. OSCAR CES-D used a misspelled return link and reported HTTP 404 after inserting successfully. The candidate binds Q3j correctly, preserves the previous-page path and returns to the saved result. Two CES-D cases scored 12 and 24 as expected. A correction cannot recover a value that the old system never stored.

**Key collisions in test data.** The isolated comparison retained the five original OSCAR IDs and matched all 609 columns including IDs, with times compared in UTC. The shared synthetic browser database already contained those IDs. Only those fixture copies used 975005 in place of 2 in each of the five tables. The separate BC browser fixture also used a different parent ID. No renumbering is proposed for a real import. Walk and Falls retained their original IDs. These checks do not prove a full clinic migration.

### Rourke 2017

The original ten-value test against both applications confirmed loss of the two independent immunization notes. The candidate stores those values separately without rewriting historical rows. The ON application reopened four historical records spanning earlier manifests, saved and redisplayed all ten values and verified 1,351 flag states including eight changed groups among 1,505 controls. An exact autosave replay returned the saved ID. After a newer edit the earlier replay returned HTTP 409. SQL verified no duplicate revision.

The [Rourke report review](rourke-2017.md) covers the four Letter pages, both quoted notes, formula-feeding mark, graph and note reports. The official guide has no direct space for 106 clinical controls. The candidate identifies populated omissions before printing. It does not fabricate a placement or discard the answer. The four-page template still requires clinical print review.

### BC-AR 2020

The [six-page journey](bc-ar-2020.md) opened four earlier versions, accessed the imported OSCAR fixture and appended six revisions. [SQL comparison](evidence/bc-revisions-c7.json) showed one intended change per revision and retained the remaining values, authors and timestamps. The shared BC fixture mapped parent ID 6 to 10 with corresponding children to avoid an existing test key. Printing produced six pages. Four further revisions exercised [calculations and bulk choices](evidence/bc-calculations-c7.json). All ten import controls handled the empty chart.

A separate [populated-chart trial](evidence/bc-ar-2020-chart.json) verified seven original revisions, the 178 child rows, ten chart imports, four chart measurement writes, re-selection without duplicate writes and a five-sheet attachment. The initial all-pages print refused to clip a hospital name. The corrected template passed isolated single-page and six-page rendering checks. Denial and transport failures were exercised separately using Java and browser fixtures.

## C8 installed calendar and responsive screens

[Authenticated Playwright results](evidence/calendar-and-screens-c8.json) compare each initial rehabilitation screen with the stock application. Ten of ten at 1280 × 960 and five of five at 768 × 768 matched pixel for pixel. Each returned HTTP 200 without network or browser errors. These samples cover specific states, window sizes and fonts. They establish no such claim for other pages, the antenatal record or the Rourke visit grid.

On the Rourke 2017 one-week date control, the common Flatpickr dialog refused 29 February 2023 and accepted 29 February 2024 as `29/02/2024`. Reopening preserved the local day. Manual and pointer changes stayed in the temporary input until confirmation. Cancelling retained the original answer. The test made no form submission and confirmed the database did not change.

The same component opened inside the weight dialog. A measurement read returned HTTP 200. Choosing the leap day produced the expected ISO observation date, and cancelling the measurement left the form and database unchanged. The leap day preceded the synthetic date of birth. These tests cover calendar parsing and cancellation only. They establish neither clinical plausibility nor a successful live measurement write.

## Before any removal

Finish the checks in the [per-form matrix](matrix.md). Verify a complete OSCAR import with provenance, archived packages, unknown data, mixed source editions, restored backups, side effects and site-specific overrides. Confirm the behaviour of XML archive failures after commit. A file archive failure currently requires operational reconciliation. Verify translations, printed positioning, keyboard order, multi-window access and clinical meaning on deployed editions. Keep the other 49 workflows on their existing routes until readers, writers and interaction contracts have passed the same checks. No installation requires a licence activation dialog.
