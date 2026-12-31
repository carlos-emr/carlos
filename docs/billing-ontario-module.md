# Ontario Billing Module (`billings/ca/on`)

For the web pattern shared with ChartSpace, see the [CARLOS MVC standard](architecture/mvc.md).

> **Audience**: developers extending or maintaining the Ontario MOH/OHIP billing
> workflow in CARLOS EMR. Frontend (JSP) details for the bill-entry form
> itself are out of scope here — see the JSP layer notes below.

> **Last refreshed**: 2026-05-03. Codebase changes after that date should be
> verified against the current source before relying on this document.

## 1 — At a glance

The Ontario billing module captures, persists, corrects, and submits OHIP
claims for Ontario-resident patients. It implements:

- **Bill entry** (`billingON.jsp`) — interactive claim creation tied to a
  demographic and (optionally) an appointment, including service-code lookup,
  diagnostic code, and referral-doctor selection.
- **Bill review** (`billingONReview.jsp`) — per-bill review of items before
  save, including dx-code persistence and total recomputation.
- **Bill correction** (`billingONCorrection.jsp`) — full lifecycle edits on
  an already-saved bill: status changes, item edits, third-party payment
  entry, audit-snapshot writes to `billing_on_repo`.
- **Bill status** (`billingONStatus.jsp`) — paginated, filtered list of all
  bills with sort/search.
- **Disk creation + MOH submission** (the OHIP claim-file generators) —
  assemble batches, write the MOH HL7 / fixed-
  width file format, track disk IDs. The provider's billing group number is
  free text in `provider.comments`; every read goes through
  `support/BillingGroupNumber.normalize` (trim, ASCII upper-case, zero-pad a
  one-to-three-digit value, blank means `0000`) so the batch header, the disk
  file name and the batch counter share one four-character key. A value that
  still is not well formed is reported per provider by Generate OHIP File
  before any disk is written (issue #4277). The provider's OHIP billing number
  and specialty code (also free text, the specialty read as `00` when blank)
  must fill their numeric six- and two-digit batch-header fields (MOH format
  N; `support/OhipProviderFields`). A run that includes a provider whose
  stored value has another length, or a character that is not an ASCII digit,
  is refused the same way, naming the provider and the field. Before that
  check, the wrong-length header stopped the run on that provider after its
  disk was allocated, a non-digit was written into a file MOH rejects, and
  the simulation only showed an error line.
  New and regenerated claim files and legacy extracts end with one Ctrl-Z
  (hex `1A`) after the final trailer's carriage return, as specified in
  [Ministry §4.2](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf#page=12).
  Group batches meet at a bare carriage return. An empty group placeholder
  contains zero bytes.
  The claim file name (`H`, month letter, group or OHIP number, `.NNN`)
  restarts at `.001` each month and so recurs every year, while
  `billing_on_diskname.ohipfilename` is unique. Disk allocation therefore
  takes the first sequence number that no existing disk holds: once an
  earlier year has a disk for the same month letter, the month's first new
  disk continues after that year's numbers instead of colliding, which used
  to stop generation with "Unable to allocate unique … disk name" while the
  simulation (which allocates no disk) still worked. The HTML companion names
  (`billing_on_filename.htmlfilename`, also unique) carry the same number, so
  a number counts as taken when the claim file name or any of its HTML names
  is. The MOH specification leaves the sequence number to the provider and
  only requires it to be unique within a submission (Interface to Health Care
  Systems Technical Specifications, §4.2). A skipped number never comes back,
  so the 999 numbers of a month letter are shared by every year of a provider's
  or group's history; when none is left, generation stops with a message that
  names the file name.
  Generation also writes into `HOME_DIR`, which the simulation never
  touches. `Startup` creates that folder only when it derives the value from
  `BASE_DOCUMENT_DIR`; a deployment that sets `HOME_DIR` itself must create
  the folder (the Debian package ships it in its document skeleton). A
  missing, non-folder or read-only `HOME_DIR` is reported before anything
  runs as "The OHIP output folder (HOME_DIR) is missing or CARLOS cannot
  write to it" (`BillingOutputLock`), not as a lock failure.
  **Provider eligibility is by design, not a fault:** generation only ever
  considers *billable* providers (`ProviderDao.getBillableProviders`:
  `status = '1'` and a non-empty `ohipNo`), both for "all providers" and
  for a group disk's members. A provider who is inactive, or whose OHIP
  number is blank, is never written to a claim file, and the claims billed
  under that provider stay `O`/`W`/`I` and remain visible on the bill status
  and simulation pages until the provider is reactivated or given an OHIP
  number. Selecting such a provider explicitly is refused ("Selected
  provider is not billable"); the "all providers" and group paths report
  nothing because an ineligible provider is simply not in the set.
  Regeneration of an existing disk is the one place the omission is
  reported: a member who has since become ineligible is named in a
  generation warning, and a disk with no eligible member left is refused
  (`reportOmittedMembers`). This matches
  OSCAR 19 and is the intended behaviour: billing under an inactive or
  numberless provider would produce a file the MOH rejects. Do not
  "fix" it by widening the provider query; reactivate the provider.
- **Remittance advice import** — pull MOH RA messages, settle headers,
  reconcile payments and rejects. The Ministry names an RA after the month,
  group and a sequence, so a later RA can arrive under the name of one already
  stored, and the RA views read a stored RA's file again by name.
  `DocumentUploadServlet` therefore stores an upload under its own name only
  when that name is free or already holds the same bytes (a repeated upload,
  which the import treats as already imported); otherwise it stores it as
  `name-2`, `name-3`, … within the 30-character `raheader.filename`, claims
  each name with an exclusive create, and passes the import the name it used.
  A stored RA file is never overwritten. An upload that cannot be stored
  names no file, and the RA page shows its import-failed warning (issue #7028),
  also when another file in the same request was stored; so does a named
  Ministry file that cannot be found or stored, or whose name has a null byte.
  With Ministry file management on, the upload is also copied to `ONEDT_INBOX`;
  when that copy fails (or no inbox is set) the import still runs and the RA
  page shows a separate warning (`raInboxCopyFailed`).
  The provider's RA error report checks each service line separately. It shows
  the invoice name only when the service date matches the billing date and both
  records have the same nonblank health number. The comparison ignores field
  padding and the separate card version, preserves the full reciprocal billing
  number and withholds the name on a conflict between Ontario and reciprocal
  billing. Unmatched lines still show the error and amounts.
  In RA Summary, the OB and colposcopy totals include payments for the
  selected provider's matching service codes (for example, P006A and A004A).
  Generating the summary stores both totals on the RA header; Report displays
  both amounts. A blank HR4 accounting number is stored as 0. A value such as
  `12-3` is stored as -1, leaving the item unlinked and allowing the import to
  continue.
  Before the RA importer checks for duplicates or writes a group, it takes a
  database lock for each payment date in the file. If another RA import holds a
  lock and the wait expires, the RA page asks the operator to retry. If CARLOS
  cannot confirm a lock, the page also directs the operator to the administrator
  if the problem continues. Either refusal leaves the RA database rows unchanged.
  The import keys a header by file name and payment date. A re-import under a
  known name reuses that header, even an empty one (a zero-claim RA), and
  writes no detail twice. CARLOS recognises a copy under another name by the
  saved source hash for each payment date. It hashes the original bytes of
  each record, using one LF per record and skipping blank lines. For legacy
  headers without a hash, matching payment date, payee, total, claim and record
  counts identify a possible copy. CARLOS imports a distinct advice when the
  original stored accounting transaction or balance-forward table proves a
  different adjustment. When the available evidence leaves the match uncertain,
  the page asks the operator to verify the files. Both refusals roll back every group
  of the file and the page shows a "Remittance advice not imported" banner naming the
  previous file (`raAlreadyImported`, #7154 B4). For a confirmed duplicate,
  CARLOS removes only copies created by this request in the document directory
  or MOH inbox that still match the complete original byte for byte (#7168).
  A single matching payment date can occur alongside new data. A partial match,
  an unverifiable original, a possible legacy duplicate, or a copy reused by
  another request on this server leaves the affected file in place.
  The billing report upload stores the same way (`MohFileStore`, shared with
  `DocumentUploadServlet`): an unsupported prefix or a missing folder writes
  nothing, and an inbox name holding a different file is reported, never
  overwritten.
- **MCEDT download** — a file downloaded into `ONEDT_INBOX` never replaces a
  different file of the same name either: it takes the next free numbered name
  (`name-2`, `name-3`, …; a final `.zip` or `.xml` stays last), and the page
  names both files.
  The automatic download keeps the newest file it has fetched for each billing
  number (`MailboxCheckpoint`) and reads every page of a list before it fetches
  the first file, so a list that failed is offered again on the next run.
- **OBEC eligibility responses** — codes 90–99 describe the health-card
  validation system; 9A–9M refer to the user's authorization. The apply report
  counts skipped rows, gives their reasons and reports how many charts were
  updated. These rows preserve the patient's version code and existing alert.
  Parsing is all-or-nothing. A truncated row can signal a damaged transfer.
  CARLOS counts all nonblank records, reports the first malformed record by
  number and applies none. An I/O failure can only report how many records
  were read. The chart updates for a parsed file remain transactional.

  The [Ministry validation manual](https://github.com/carlos-emr/carlos/blob/865f57cb67d97d3d6defec9d63a53e73a65b43ca/docs/billing/external/ohipvalid_manual_mn.md#L737-L746)
  lists returned information and [response categories](https://github.com/carlos-emr/carlos/blob/865f57cb67d97d3d6defec9d63a53e73a65b43ca/docs/billing/external/ohipvalid_manual_mn.md#L983-L986).
  It does not establish an exact output width. For compatibility CARLOS reads
  10 health-number characters, two version characters and a two-character
  response (ASCII digits or 9A–9M). A short record can end there or have
  space padding. Extended records must reach column 105. Expiry occupies
  columns 28–35 and second name 86–105. Trailing fields are ignored.
- **RA Summary** opens on the first provider matched to this remittance's
  details. An initial view or legacy All Providers request leaves the stored
  header untouched. Generate with a named provider retains the existing
  totals merge, including separate OB and colposcopy amounts.
- **Claims errors** repeat the claim details on every service line, including
  items after explanation records. The Rejected report confirms a saved
  status with the checkbox. Each row waits for its own reply, leaving the
  Ministry filename visible. If confirmation fails, the box reverts and the
  operator is prompted to reload to verify the stored status.
- **Service-code admin** — manage the `billing_service` table, including the
  underscore-prefixed "private" billing codes.

Provincial scope: **Ontario only**. The British Columbia analogue lives in
`billings/ca/bc` and is intentionally out of scope for this document. The
shared cross-province billing entry router lives at `billings/ca/pageUtil`
(see §4 below).

## 2 — Package map

```
src/main/java/io/github/carlos_emr/carlos/billings/
├── ca/
│   ├── pageUtil/                          ← cross-province router (Billing2Action)
│   ├── bc/                                ← BC implementation (out of scope)
│   └── on/                                ← Ontario implementation (this doc)
│       ├── BillingAmounts.java              top-level utility (legacy BigDecimal money bridges)
│       ├── BillingDates.java                top-level utility (date parsing / formatting)
│       ├── BillingMoney.java                top-level utility (BigDecimal money helpers)
│       ├── FeeCodeSuffixExceptions.java     top-level SOB §4.11 list: fee codes whose B/C suffixes are flat
│       │                                    fees of their own, priced from the fee schedule file (#7154 D2)
│       ├── MohFileStore.java                top-level utility (stores MOH return files in DOCUMENT_DIR and the
│       │                                    MOH inbox without overwriting; shared with DocumentUploadServlet)
│       ├── OhipDateTokens.java              top-level OHIP date-token utility
│       ├── OhipScheduleDates.java           top-level Schedule of Benefits date normalizer
│       ├── assembler/                       *ViewModelAssembler classes + composers/loaders
│       ├── command/                         typed write/validation commands
│       ├── dto/                             persistence/query transfer DTOs (incl. FeeSchedule* records)
│       ├── reports/                         JasperReports JRXML templates (Y/E statement only); RA + disk-creation logic lives in service/
│       ├── service/                         services / loaders / parsers / persisters / calculators
│       ├── support/                         dependency-free support utilities
│       ├── validator/                       input-validator classes + typed exception
│       ├── viewmodel/                       immutable presentation records
│       └── web/                             *2Action Struts gates

src/main/webapp/WEB-INF/jsp/billing/CA/ON/    ← JSP views (incl. shared jspf fragments)
src/main/webapp/WEB-INF/classes/struts-billing.xml  ← Struts mappings (one entry per public route)
```

### 2.1 Java identifier abbreviations

Class and member names use Java-style acronym casing:

| Official/domain term | Identifier form | Example |
|---|---|---|
| Ontario / ON | `On` | `ViewBillingOn2Action` |
| OHIP | `Ohip` | `OhipClaimFileService` |
| RA / remittance advice | `Ra` | `BillingOnRaService` |
| MOH | `Moh` | `MoveMohFiles2Action` |
| INR | `Inr` | `InrBillingUpdate2Action` |
| GST | `Gst` | `GstSettingsService` (shared CA service) |
| MRI | `Mri` | `BillingOnMriViewModel` |
| EDT / OBEC | `Edt`, `Obec` | `BillingEdtObecOutputSpecificationParser` |
| diagnosis | `Diag` | `BillingOnReviewDiagPersister` |

This casing rule applies to Java identifiers only. Prose, JSP labels, external
protocol names, and Ministry/OHIP document references may keep official forms
such as `OHIP`, `RA`, and `MOH`. Avoid legacy compressed names (`3rd`, `Dig`,
`Db`, `Obj`, `Hlp`, `Bean`, `Handler`) and spell out normal domain words such
as `ThirdParty`, `Specialist`, `Payment`, `Address`, and `Report`.

## 3 — Architecture

The module is organised in three layers, top to bottom:

```
┌──────────────────────────────────────────────────────────────────────┐
│ HTTP boundary (Struts 7.1.1)                                         │
│   *2Action gates  ───────────►  authn/authz, request validation,     │
│   (web/)                       single-method per HTTP verb           │
└──────────────────────────────────────┬───────────────────────────────┘
                                       │
┌──────────────────────────────────────▼───────────────────────────────┐
│ Presentation layer                                                   │
│   *ViewModelAssembler  ─►  *ViewModel  ─►  JSP                       │
│   (assembler/)              (viewmodel/, immutable records)          │
│   Compose data for the view; no DAO writes; no HTTP semantics.       │
└──────────────────────────────────────┬───────────────────────────────┘
                                       │
┌──────────────────────────────────────▼───────────────────────────────┐
│ Domain / data layer                                                  │
│   *Loader / *Persister / *Calculator / *Service                      │
│   (service/)                                                         │
│        ↓                                                             │
│   *Dao    →    Entity  ←──── domain methods (rich-domain partial)    │
│   (commn/dao)  (commn/model: BillingONCHeader1, BillingONItem, …)    │
└──────────────────────────────────────────────────────────────────────┘
```

### 3.1 Suffix grammar (the layer-naming policy applied)

Every class in the module obeys the project-wide policy in
[`docs/architecture/layer-names.md`](architecture/layer-names.md). The
shortest version: pick the most specific role-suffix; fall back to `*Service`
only when nothing more specific applies.

| Role | Suffix | Examples in this module |
|---|---|---|
| HTTP entry point | `*2Action` | `BillingOnSave2Action`, `ViewBillingOnReview2Action` |
| View-model builder | `*ViewModelAssembler` | `BillingOnFormViewModelAssembler`, `BillingOnCorrectionViewModelAssembler` |
| Immutable presentation DTO | `*ViewModel` | `BillingOnFormViewModel`, `BillingOnStatusViewModel` |
| Typed write/validation input | `*Command` | `BillingCorrectionSubmitCommand`, `BillingSpecialistClaimCommand` |
| Persistence/query transfer DTO | `*Dto` | `BillingClaimHeaderDto`, `BillingClaimItemDto` |
| Sub-assembler / partial composer | `*RenderComposer` | `BillingOnCorrectionRenderComposer` |
| Pure-read query service | `*Loader` | `BillingOnClaimLoader`, `BillingOnDiskLoader`, `ServiceCodeLoader` |
| Pure-write persistence service | `*Persister` | `BillingOnClaimPersister`, `BillingOnReviewDiagPersister`, `DiagCodeDescriptionPersister`, `RaHeaderTotalsPersister`, `ServiceCodePersister` |
| Pure calculation | `*Calculator` | `BillingOnNewReportTotalsCalculator` (pure arithmetic only; DAO-backed balance loading belongs in a `*Service` / `*Loader`.) |
| Input validator | `*Validator` | `BillingOnReviewValidator` for composable result objects; command/value coercers may use `BillingValidationException` for fail-fast write paths |
| Mixed read/write orchestration | `*Service` | `BillingCorrectionService`, `BillingOnHeaderCreationService`, `BillingOnLookupService` |
| Data access | `*Dao` | `BillingONCHeader1Dao`, `BillingONPaymentDao`, `BillingServiceDao` |

DAOs do **not** orchestrate other DAOs — cross-DAO operations live in a
service. Static-utility classes use a domain noun with no suffix and live
either at the top of `billings/ca/on/` (`BillingDates`, `BillingMoney`)
or, for module-internal helpers, under `support/` (`BillingDateOfBirths`,
`BillingDomIdTokens`).

Forbidden in new code (and currently absent from this module): `*Prep`,
`*Manager`, `*Helper`, `*Utils`, compound suffixes like `*ServiceManager` or
`*LoaderService`.

### 3.2 Spring wiring

- All non-DAO components are registered with `@org.springframework.stereotype.Service`.
- Constructor injection is used in the `service/` and `assembler/` layers.
  The `web/` (Struts2 action) layer still has legacy
  `SpringUtils.getBean(...)` compatibility shims. New 2Actions should prefer
  constructor injection where the Struts2 wiring permits; treat new field-init
  `getBean` calls as a regression.
- `@Lazy` is **not** used anywhere in `billings/ca/on`. It was carried
  forward from a long-since-resolved circular-dependency workaround and was
  stripped in 2026-04-27. If you reintroduce a real cycle, Spring will fail
  at boot — fix the cycle, don't paper over it with `@Lazy`.
- `@Transactional` (or `@Transactional(readOnly = true)`) is applied at the
  service layer, not on assemblers or actions. Assemblers and actions stay
  outside the transaction boundary and delegate to services for read/write
  units of work.

### 3.3 DTO compatibility policy

Ontario billing still has DAO, parser, and JSP contracts that consume mutable
bean-style DTOs. Those classes should stay boring at the boundary but strict
inside it:

- Fields stay `private`; callers use accessors so validation and normalization
  cannot be bypassed.
- Money-bearing DTO fields normalize through `BillingMoney` or `BigDecimal`
  as soon as the setter receives raw parser/DAO text. Legacy string getters
  may remain when fixed-width import code or JSPs still need them, but they
  should return normalized decimal text.
- Class JavaDoc should explain legacy field names, fixed-width report shapes,
  and compatibility behavior. Do not add mechanical JavaDoc to every trivial
  bean accessor.
- Immutable records/builders are preferred for new DTOs, but convert old beans
  only after the parser, DAO, and JSP callers are pinned by focused tests.

### 3.4 Design rationale

Three constraints drove the layered shape:

1. **JSPs as views, not controllers.** Older billing JSPs hand-loaded data
   via inline scriptlets calling `SpringUtils.getBean(SomeDao.class)`. Every
   such pattern in `billing/CA/ON/` has been replaced by a ViewModelAssembler +
   ViewModel chain so the JSP renders from `${model.xxx}` only. The recipe is
   in [`docs/JSP-REFACTORING-GUIDE.md`](JSP-REFACTORING-GUIDE.md).
2. **Single-purpose classes over catch-alls.** The legacy `BillingONService`
   grew to 30+ unrelated methods and was deleted; its responsibilities now
   live across `BillingOnClaimLoader`, `BillingOnClaimPersister`,
   `BillingOnInvoiceTotalsService`, and several others.
3. **Pure queries on the entity, cross-DAO work in services.** Pure-state
   checks (`isOhipBill`, `isPaidInFull`, `isActive`, `recomputeTotalFromItems`)
   sit on `BillingONCHeader1` and `BillingONItem`. Cross-DAO operations
   (`calculateBalanceOwing` needs both header and payments) sit in a
   service. This is "rich-domain partial DDD" — see §5.

## 4 — Cross-province routing

The struts mapping `name="billing"` is the public entry point for both BC
and ON billing flows. It dispatches via a **router → chain → setup**
pattern:

```
GET/POST /carlos/billing?billRegion=ON&demographic_no=…
  │
  ├─► Billing2Action (ca.pageUtil) ◄── tiny router, no province imports
  │     ├── _billing r privilege check
  │     ├── reads request param billRegion (falls back to billregion property)
  │     └── returns "ON" or "BC"
  │
  ├─► result name="ON"  type="chain"  →  billing/CA/ON/billingView
  │     └── ViewBillingOn2Action  →  /WEB-INF/jsp/billing/CA/ON/billingON.jsp
  │
  └─► result name="BC"  type="chain"  →  billing/CA/BC/billingSetup
        └── BillingBCSetup2Action   →  /WEB-INF/jsp/billing/CA/BC/billingBC.jsp
```

Why the router lives at `ca.pageUtil` and not `ca.bc.pageUtil`: the cross-
province decision must not have BC-specific imports. The dedicated BC
setup action carries the BC-only coupling (`BillingSessionBean`,
`BillingGuidelines`, `BillingCreateBilling2Form`), and the ON path chains
through its own `ViewBillingOn2Action`.

Region resolution rules (`Billing2Action.execute`):

1. If `billRegion` request parameter is present and non-empty, use it.
2. Otherwise, fall back to the `billregion` value stored in
   `CarlosProperties`, read raw rather than through `getProperty()`. The
   override logs a WARN on every miss, and `billregion` is legitimately
   absent on an install that never set it. The value it hands back on a
   miss is the same either way — the substitution it attempts comes from
   `PROPERTY_DEFAULTS`, which registers only `hibernate.dialect` and
   `ColourClass`, so an unregistered key like `billregion` still resolves
   to null. The reason to read raw is the log noise, not a wrong value.
3. Anything not equal to `"ON"` (including null) routes to BC. Historical
   behaviour: BC was the original deployment.

The router still null-checks `CarlosProperties.getInstance()` before reading
the property, but that is a defensive guard rather than a state production
reaches: the singleton is eagerly initialized (`private static CarlosProperties
carlosProperties = new CarlosProperties();`), so the instance itself is never
null. What is genuinely absent is the `billregion` *value*, which reads back
null on an install that never set it — rule 3 then routes to BC.

**Every Ontario link into `/billing` must carry `billRegion=ON`.** Rule 3 above
means an omitted region routes to BC, and on an Ontario install `billingBC.jsp`
queries BC-only tables (`billingvisit`, …) that the Ontario schema does not
have — the operator sees "CARLOS Error: 500" with a `Table … doesn't exist`
trace. The fall-back to the `billregion` property is the safety net, not the
contract: it was dead for one release because the action read a same-named
properties holder in `carlos.util.plugin` whose static field nothing ever
populated, and the only surfaces that broke were the ones that had also dropped
the parameter — the bill-type dropdown on `billingON.jsp` (3rd Party / Bonus
Codes re-open the form through the router) and the "Bill" links on the unbilled
reports. Keep the parameter on both sides.

Privilege check: `_billing r`. Province-specific gates also enforce
`_billing r` or `_billing w` as appropriate; the router doesn't grant; it
funnels.

## 5 — Entity model

Four entities carry the bulk of Ontario billing state:

| Entity | Table | Role |
|---|---|---|
| `BillingONCHeader1` | `billing_on_cheader1` | One row per claim — provider, demographic, totals, status, dates |
| `BillingONItem` | `billing_on_item` | Line items per claim — service code, fee, dx code, status |
| `BillingONPayment` | `billing_on_payment` | Payment records (3rd party, OHIP RA settlement) |
| `BillingONExt` | `billing_on_ext` | Extension key/value rows attached to either claim or payment |

### 5.1 Domain methods (rich-domain partial)

Pure-state queries live on the entity, where they belong:

```java
// BillingONCHeader1
public boolean isOhipBill();              // payProgram == "HCP"
public boolean isSettled();                // status == SETTLED ("S")
public boolean isActive();                 // status != DELETED ("D")
public boolean isDeleted();                // status == DELETED
public void    markSettled();              // setStatus(SETTLED) — single home for settle-side effects
public boolean isPaidInFull(BigDecimal paidTotal);   // paidTotal.compareTo(total) >= 0
public Optional<BigDecimal> recomputeTotalFromItems();  // sum of active items' fees

// BillingONItem
public boolean isActive();
public boolean isDeleted();
```

These methods reason about the entity's own fields only — no DAO calls,
no cross-aggregate state. They are unit-tested at
`src/test/java/io/github/carlos_emr/carlos/commn/model/BillingONCHeader1UnitTest.java`.

### 5.2 Setter invariants

`BillingONCHeader1.setTotal` enforces that invoice totals are non-negative
(refunds belong on the payments table). A negative argument indicates a
calling-side bug or corrupt import data, so the setter fails fast with
`IllegalArgumentException` rather than silently changing the amount.

The invariant is bypassable via field-level access (Hibernate load,
direct constructors), so it is not a structural guarantee on every read.
Import flows that need tolerant normalization must do that before calling
the entity setter. See the JavaDoc on `BillingONCHeader1.setTotal` for the
full contract; the unit test that pins it is
`BillingONCHeader1UnitTest.shouldRejectNegativeValues`.

Other setters are unchanged from the legacy shape and accept any input
(including null) — invariant tightening is incremental and only added
when a real bug history justifies it.

### 5.3 Soft-delete convention

`status = "D"` is the soft-delete marker for both `BillingONCHeader1` and
`BillingONItem`. **Never check the literal `"D"` in callers** — use
`entity.isActive()` / `entity.isDeleted()`. Callers that need filtered
lists use `BillingONCHeader1Dao.findActiveItems(invoiceNo)` (which queries
`BillingONItem` directly, not via the parent collection — see §6).

When a correction deletes a bill, each retained line records its open or settled
status in `status_before_bill_delete` before taking status D. The correction page
shows those lines in their original order so saving again preserves the total.
Reopening the bill restores the lines as edited and clears the marker. A line
removed separately stays deleted. Older deleted bills can still have active
lines, which remain editable. The migration leaves previously deleted lines
alone because their deletion history cannot be inferred.

The legacy Ontario correction review reads the separate `billing` and
`billingdetail` tables. Submit checks the review snapshot under the invoice
lock before changing either table or writing the recycle bin. Reopen a stale
review to see intervening changes.

`status` values you'll see in the data:
- `null` or empty — open / unsubmitted
- `"O"` — open / billable
- `"B"` — billed (written to an OHIP claim file)
- `"S"` — settled (per RA import)
- `"D"` — soft-deleted
- Other codes (`"N"`, `"R"`, …) appear in correction workflows; treat them
  as opaque unless the specific value is what you care about.

A `B` or `S` claim was sent to the Ministry, so it is never unbilled, deleted
or replaced: sending the service again would bill it twice.
`BillingStatus.isSubmittedOrSettled` is the one rule, applied to the status
*stored* on the claim and read under a row lock, never to a status the browser
posts (issue #4538).

- Billing History ▸ Unbill posts the invoice ID and the displayed patient number.
  Reload history pages opened before this change to include the patient number.
- When a corrected bill is saved, `billNo_old` identifies an Ontario claim in
  either billing mode. A missing or mismatched claim rolls back the new bill.
- The schedule's "-B" link calls `unbillAppointmentClaims`, which locks every
  claim of the appointment and changes nothing if any live one is `B` or `S`.

Both paths that name a claim require billing write permission and access to
the patient record. `BillingCorrectionRecordService.unbillClaimOfPatient`
checks the patient under the claim lock before checking the status. A repeat
request for that patient's deleted claim succeeds without a second audit row.

Only a replacement form with no claim number, a positive appointment number
and `isNewONbilling` off can select a legacy bill by appointment. The selected
bill must belong to the patient on the form. The two tables allocate IDs
independently, so looking up a claim ID in `billing` can select another
patient's bill (issue #7950).

The bill save and the schedule's "-B" unbill both lock the appointment row
(`BillingOnLookupService.lockAppointment`, `OscarAppointmentDao.findForUpdate`)
before they touch its claims. The save takes it before it inserts the claim;
the unbill takes it before it reads the appointment's claims, and deletes them
and reopens the appointment in that one transaction, from the status the
appointment has under the lock. A save and an unbill of one appointment
therefore run one after the other: the unbill can no longer miss a claim
being saved and reopen the appointment it bills. Lock the appointment before
any claim header, as both do, so the two never wait on each other in opposite
order.

### 5.4 Cross-aggregate calculations

Calculations that need data beyond a single entity live in a service:

```java
// service/BillingOnInvoiceTotalsService
public BigDecimal calculateBalanceOwing(Integer invoiceNo);
//   total - netPaid - discounts + credits (BillingPaymentLedger.balance), with the
//   ledger read from BillingONPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems.
```

`BillingPaymentLedger.balance(total)` is the one balance rule for a third-party
invoice: total - netPaid - discounts + credits, rounded to cents, with a missing
total counted as zero. Net paid is payments less refunds, so a refunded payment is
owed again. The payments window (its page balance, running rows and item rows), the
correction page, Billing History and the PDF `balance_owing` all use it (#7154 C1).
The correction page's Payment figure is net paid less credits. The third-party
invoice page shows the header's `paid`, which is already net.

This stays in a service because it joins two aggregates (claim + payments).
The single-aggregate sum-of-items recompute lives on the entity as
`recomputeTotalFromItems()`.

### 5.5 Money and claim-file rules

These are the rules the issue #7028 fixes settled. Each has focused tests; keep
them when changing the code around them.

- **A claim with no item to send stays out of the claim file.** The Ministry
  rejects the whole batch when a claim header has no item record after it, so
  `OhipClaimFileService` leaves such a claim (every item deleted or settled)
  out of the file, reports it, and leaves it unbilled. The per-provider file
  (real run and simulation) and the site-grouped file follow the same rule.
- **A WCB claim for an out-of-province card, or an RMB claim for a health-card
  type that takes no reciprocal claims, stays out of the claim file.** Sent as it
  is, the WCB claim would go out as RMB. RMB is accepted for AB, BC, MB, NB, NL,
  NS, NT, NU, PE, SK and YT (`reasonNotReciprocal`; an older chart's NF is sent as
  NL). The Ministry refuses Quebec, "Other", US and unknown codes, and a type that
  is not two letters would write a Header 2 of the wrong length, which is fatal
  for the whole provider file. The claim is named on the generation report, with
  what to do about it, and keeps its status; the rest of the file is written. The
  Outaouais program, the one exception for Quebec, is not supported.
- **Both simulation reports give the same verdict.** The single-site and the
  multi-site report show Pass only when `OhipClaimFileService` recorded neither
  an ordinary nor a fatal error (`buildVerdictTable`). Both check the provider's
  billing fields and the service location code (SLI) that some services need.
- **A site that no longer exists does not stop the site-grouped file.** A
  claim stores its site by name, and a site can be renamed afterwards. The
  site-grouped file colours each claim's row from its site; a claim whose site
  is blank or no longer exists gets a plain row.
- **A changed unit count is priced from the unit fee.** The correction page
  shows each line's stored total. When only the units change,
  `BillingCorrectionService.lineTotalForChangedUnits` prices the line as stored
  total ÷ stored units × new units, rounded half-up to cents. An amount the
  user typed is taken as given.
- **Settling collects the corrected total.** A correction that also settles the
  bill settles it after the items are repriced; if the payments already exceed
  the corrected total, the save is refused (HTTP 409,
  `billingCorrectionRefused.jsp`) and nothing is written.
- **Payment totals live in the invoice-level `billing_on_ext` row of each key.** The
  account keys (`BillingONExtDao.ACCOUNT_KEYS`: `payment`, the header's paid
  amount, `refund`, `discount`, `credit`, `total`, `payDate`, `payMethod`) hold
  running totals. Invoice creation (`BillingOnClaimPersister.add3rdBillExt`) links
  its rows to the creation payment; the first later write adds an invoice-level row
  (no `payment_id`) beside them, and later writes update it, so an invoice can hold
  a linked and an invoice-level row of one key. `BillingONPaymentDao.createPayment`
  writes the `billing_on_payment` row (creator, payment type, payment or refund)
  and adjusts the header's `paid`. `BillingCorrectionService.createPaymentAndMergeHeader`
  then updates the totals with `setExtItem`. Never add ext rows for each payment,
  and never take the oldest row of a key, or the sum of its rows, as the invoice's
  value.
- **OSCAR 19 payment history is read in place.** OSCAR 19's correction page
  recorded a payment as a zero-total `billing_on_payment` row with the amount on
  `billing_on_ext` rows linked by `payment_id` (one set per payment), and still
  added it to the header's `paid`; imported invoices keep that shape. So:
  - Anything that sums an invoice's payments reads `BillingPaymentLedger`, built
    from `find3rdPartyPaymentsByBillingNoWithExtItems`: settling, the
    third-party-to-Ministry reversal, payment deletion, the payments list and
    payment page, Billing History, the correction page and the payment report.
    A zero-total row with a linked `payment` or `refund` amount counts that amount
    when the invoice's payments, read that way, equal the header's `paid`, and no
    zero-total row links both keys. OSCAR 19 rewrote linked amounts with running
    totals on later saves. A correction-page save recorded a payment or a refund,
    never both, whereas a creation payment whose `payment` and `refund` rows hold
    running totals adds up to the header whenever the payments are twice the
    refunds, so a row linking both is never read as amounts. When either test
    fails the ledger lists those payments with no amount,
    `netPaid()` falls back to the header's `paid`, and `paid()`/`refunds()` count
    what those payments add up to, so balances stay right. Deleting such a payment
    is then refused, since its amount is unknown; deleting another payment keeps
    the invoice's own `refund` value less that payment's refund, never below zero
    (`getAccountVal` refuses a negative value). Any deletion also takes the
    payment's discount and credit off the invoice's `discount` and `credit` rows
    (never below zero, and only when it carried one), and is refused, before
    anything is written, when it would leave the invoice's net paid below zero
    ("Delete the refunds recorded after this payment first.", listed on the payments
    window). The payment report
    lists payments by date, so it cannot show those amounts; it reads every invoice
    that needs the whole ledger in one query
    (`find3rdPartyPaymentsByBillingNosWithExtItems`).
  - The account-key reads (`getAccountVal`, `getClaimExtItem`) take the newest
    invoice-level row, or the newest linked row when there is none, and never fail
    on the repeated rows. The writes (`setExtItem`,
    `BillingThirdPartyService.updateKeyValue`) change invoice-level rows only, adding
    one when needed, and never rewrite a payment's linked rows. Active ext items
    are listed with invoice-level rows last, so a map built from them shows the
    invoice's value. Billing History's settle date
    (`BillingOnClaimLoader.getBill`/`getBillWithSorting`) is the `payDate` row
    `getClaimExtItem` returns.
  - The refunds to date that a new refund is added to (the payments window, the
    correction page's payment and the third-party-to-Ministry reversal) and that the
    third-party invoice shows come from `BillingOnRefundTotalResolver`: the
    invoice-level `refund` row when there is one, otherwise the ledger's `refunds()`
    when it confirms the linked amounts (OSCAR 19 linked one `refund` row to each
    correction-page refund, so the newest linked row is only the last refund), and
    otherwise the newest linked row, which OSCAR 19 had rewritten with the running
    total. Read it before recording the payment and moving the header's `paid`.
    OSCAR 19 never linked `discount` or `credit` rows to a correction-page payment
    (`addPaymentItems` linked `provider_no`, `payDate`, `payment`/`refund` and
    `payMethod`), and it wrote those keys by rewriting every row with the running
    total, so `getAccountVal` already reads them right.
  - When the ledger cannot confirm some OSCAR 19 amounts, the payments list shows
    those payments with no amount, takes what they add up to off the running
    balance at the last of them, so the last row matches the page balance, and says
    so under the list.
  - The eForm database fields `payment_total`, `refund_total` and `balance_owing`
    (`apconfig.xml`) take the newest invoice-level row of each key when there is
    one, and otherwise sum the active rows, as before for OSCAR 19 invoices.
  - A CARLOS invoice created unpaid and paid before this rule has a zero-total
    creation payment whose linked `payment` holds the running total. The ledger
    lists its payments with no amount and keeps the invoice totals right; deleting
    that creation payment is refused.
  - The third-party invoice and Edit Appointment show the header's `paid`, which
    CARLOS keeps equal to the `payment` row and which is current on OSCAR 19
    invoices too.
- **The invoice PDF prints the stored Bill-To, and item text as typed** (#7154
  C2). `BillingInvoiceTemplate.jrxml` prints the bill's stored `billTo`
  (`billext_billto`) under "Bill To:" whenever it holds text, as the on-screen
  invoice does, and then leaves out the patient's name, address, email, phone
  and chart number. With no stored Bill-To it prints the patient block, unless
  `useBillTo` (`use_billext`) is `on`: the user chose to leave the Bill-To blank,
  so "Bill To:" prints empty. A missing parameter counts as not set. The six
  item columns are styled text joined by `<br/>`;
  `StyledReportText.escapeKeepingBreaks` escapes `&`, `<` and `>` and keeps only
  those breaks, so "Forms & letters" prints as typed and a stored tag is
  printed, never applied. A custom `billing_template_file` is not changed.
- **A private bill saved from the review page records its typed payment.**
  The payment is recorded when `billingAction` is `SAVE`, `SAVE_ADD_ANOTHER` or
  `SAVE_PRINT`, or when the post carries a legacy submit label
  (`BillingClaimSubmissionService`).
- **The payments window accepts payments on active third-party bills.** Saving
  or deleting a payment on a Ministry or deleted bill returns a refusal.
  Settle is the only status change offered by the payment endpoint, and it
  requires an open (`O`), patient-billed (`P`) or blank starting status.
  After a deletion commits, CARLOS writes a `delete` audit entry for
  `billing` with the bill ID, patient number and `paymentId`. A refused or
  missing payment produces no deletion entry. When the first payment carries
  the invoice's Bill-To, Remit-To, total, physician or GST fields, deleting
  that payment preserves those invoice fields and removes its receipt details.
- **The payments window records each payment once.** `BillingOnPayments2Action`
  issues a `BILLING_ON_PAYMENT` submission token bound to the invoice and claims
  it on save, so a repeated Save (or Save then Save & settle) of one rendering
  writes nothing more and is answered `{"ret":0}`. The correction-page endpoint
  `Add3rdPartyPayment`, which no page posts to yet, refuses a post without a
  `BILLING_ON_THIRD_PARTY_PAYMENT` token. Settling an invoice from the correction
  page records only the amount still outstanding, under the claim's row lock, so
  a repeat finds nothing left to record. See
  [`form-submission-guard.md`](form-submission-guard.md).
- **A fee schedule import changes fees, not code settings.** Updating a code
  carries the local percentage, SLI, GST and anaesthesia settings from the
  latest exact Ontario code on or before the file date. If all dated versions
  start later, the latest exact version supplies the settings. Percentage premiums
  (fee `.00` or blank and a rate in the percentage column, such as E409A and
  E410A) are never priced from the file, which lists them at a $0.01 placeholder (`FeeScheduleImportService.isPercentageCode`).
- **A fee schedule import keeps one row per code and effective date, and writes
  terminations** (#7154 D3). A file line is compared with the row already stored
  for its effective date when there is one (the newest by id if older imports
  left two), so re-uploading the same file, or a future-dated file, proposes
  nothing. A same-date fee correction, or a different end date on that row,
  updates that row in place. A Ministry termination with an unchanged fee (for
  example A765 ended `20260400`) is listed under "Show new codes", "Show codes
  with changed fees" and "Force update" alike, and applying it writes the end
  date onto the matching fee period; the result line says "terminates on".
  The end date is exclusive: `20260400` ends billing on April 1, so March 31
  is the last billable day. If the file starts a missing historical period,
  the import inserts a dated row and preserves later rates. An undated row
  cannot establish eligibility. A changed fee on a new date starts a new row.
  Selected rows posted back with a date that is not a `yyyyMMdd` date are
  refused before anything is applied, and the page names each refused change by
  its fee code. A file line whose effective or termination date (or fee) cannot
  be read is named on the upload page by its file line number and reason, and
  nothing from that file is previewed or applied, "Force update" included.
  Both Apply modes take the same write lock as manual Ontario fee maintenance
  before reading dated fees. Concurrent imports or manual saves therefore see
  the committed fee for that date before deciding which row to update.
- **Manual service-code saves target the selected fee row** (#7154 D6).
  Enter the issued date as `YYYY-MM-DD`. An invalid date retains the entered
  values and selected row so it can be corrected without writing fee or limit
  changes. An existing undated fee can be edited with its date blank if no
  percentage limits are submitted. Adding a fee or moving one to an occupied
  date shows the applicable refusal before saving. If Add finds an existing
  fee for the requested date, its next Save updates that exact row.
- **Schedule of Benefits §4.11 exception codes take their B and C fees from the
  file** (#7154 D2). A B or C claim normally counts time units, so the import
  proposes the operator's flat "Update assistant/anaesthetist fees" values for
  B and C rows (R441B and R441C still do; the file's B/C columns for such a
  code hold base units priced at the unit fee, e.g. R441 103.28 = 8 × $12.91
  and 127.68 = 8 × $15.96). The codes §4.11 of the MOH technical specification
  exempts from that rule (`FeeCodeSuffixExceptions`: every X code, J100-J399,
  E450/E451, G176 B, P015 C and the rest of the list) bill B and C as flat
  technical and professional fees, so their B row is priced from positions
  32-42 of the Fee Schedule Master line and their C row from positions 65-75,
  never from the flat values. Such rows are proposed even when the flat-fee
  boxes are left unticked, and a code whose file amount for that suffix is zero
  gets no row for it. The A row takes the first non-zero GP or specialist fee.
  When both are zero, a §4.11 exception for either suffix gets no A proposal,
  even on a forced import. This leaves a local A price intact. Ordinary codes
  retain the fallback to positions 32-42 (#7168).
  The column mapping is empirical because the published Fee Schedule Master
  record layout could not be obtained. In the
  2026-11-09 Fee Schedule Master text (lines effective 2026-04-01), positions
  32-42 equal the Schedule of Facility Costs technical fee and positions 65-75
  the Schedule of Benefits professional (P) fee for every exception code
  sampled (J102 26.00/28.50, J103 51.00/38.05, X001 37.40/14.45, X091
  27.40/11.70, J135 56.65/28.85, J894 80.10/49.90, E450 15.45/8.95; C998, a
  special-visit premium, 96.80/60.00 as the Schedule of Benefits lists C998B
  and C998C), from <https://www.ontario.ca/page/ohip-schedule-benefits-and-fees>:
  the 2026-04-01 Schedule of Benefits and the 2026-08-14 Schedule of Facility
  Costs PDFs. Positions 54-64 (anaesthetist) are empty for X codes, so they
  cannot be the C source.

## 6 — Hibernate fetch policy

Two `@OneToMany` collections were `FetchType.EAGER` historically and have
been flipped to `LAZY`:

- `BillingONCHeader1.billingItems`
- `BillingONPayment.billingONExtItems`

EAGER loading meant every header lookup paid for the items join, even when
the caller only wanted header scalars (status updates, totals, payments).
With LAZY:

### 6.1 Use the right find method

| Need | DAO method | Reason |
|---|---|---|
| Header only | `BillingONCHeader1Dao.find(id)` | scalar-only paths, status updates, persistence |
| Header + items, single bill | `BillingONCHeader1Dao.findWithItems(id)` | renders, correction loads — JOIN FETCH for one query |
| Headers + items, demographic-scoped | `BillingONCHeader1Dao.findByDemoNoWithItems(demoNo, off, size)` | REST `BillingDetailConverter`, history pages — JOIN FETCH per row |
| Just the active items for a bill | `BillingONCHeader1Dao.findActiveItems(invoiceNo)` | direct JPQL on `BillingONItem` — bypasses the parent collection |

If you call `find(...)` and then access `.getBillingItems()` outside an
open Hibernate session (e.g., in a non-`@Transactional` assembler or a
REST converter), Hibernate throws `LazyInitializationException`. Use
`findWithItems` instead.

### 6.2 The pagination-safe DISTINCT pattern in `findByDemoNoWithItems`

```java
"SELECT h.id FROM BillingONCHeader1 h "
+ "WHERE h.demographicNo = ?1 AND h.status != 'D' "
+ "ORDER BY h.billingDate DESC, h.billingTime DESC, h.id DESC"
// setFirstResult(offset), setMaxResults(pageSize)

"SELECT DISTINCT h FROM BillingONCHeader1 h "
+ "LEFT JOIN FETCH h.billingItems "
+ "WHERE h.id IN :ids"
// sort the fetched headers back into id-query order
```

Pagination happens on a header-id query first. The second query fetches only
that page of headers with their items using `LEFT JOIN FETCH`. This avoids
Hibernate paging over the multiplied join rows. `DISTINCT` is still required
on the fetch query because `LEFT JOIN FETCH` produces one SQL row per child
item; the final in-memory sort restores the original id-query order.

### 6.3 Tested invariants

`src/test/java/io/github/carlos_emr/carlos/commn/dao/BillingONCHeader1DaoIntegrationTest.java`
contains nested classes `FindWithItems` and `FindByDemoNoWithItems` that
lock in the JOIN FETCH behaviour against H2. They use
`entityManager.clear()` after persisting test data to prove that the
returned entity's collection survives session detachment.

### 6.4 Percentage limits are read by code, never through `BillingService`

`BillingService` (one dated `billingservice` fee row) maps no association.
Until issue #5307 it carried an EAGER `billingPercLimit` collection with
`mappedBy = "service_code"`. Because `service_code` is a plain string on
`BillingPercLimit`, Hibernate joined `billingperclimit.service_code` to the
fee row's numeric `billingservice_no`. Two things followed:

- every list of fee rows ran one extra `billingperclimit` query per row
  (21 statements for 20 rows; 1 now);
- the collection never held the code's limits, so the batch-bill total in
  `BillingOnHeaderCreationService` never applied a configured min/max.

Percentage limits belong to a service code and are effective-dated. Read the
limit in effect on the bill's service date with
`BillingPercLimitDao.findByServiceCodeAndLatestDate(code, serviceDate)`. That
is what `BillingOnClaimLoader` does for the interactive bill, and what the
batch-bill total now does. A configured limit the batch cannot apply (a blank,
non-numeric or negative bound, or a minimum above the maximum) refuses the
batch with a `BillingValidationException` naming the code, rather than billing
the percentage unclamped or outside its range. Write them through `ServiceCodePersister`. Do not
re-map them onto `BillingService`: a limit row is shared by every dated fee
row of its code, so a cascade from one fee row would be wrong in both
directions.

Tests: `BillingServiceDaoIntegrationTest$FetchPlan` (statement count, reads
with limit rows present, detached JSON serialization),
`BillingOnHeaderCreationServiceIntegrationTest` (clamp by code and service
date against the real tables), and `FetchPlanMappingUnitTest`.

## 7 — Services / Loaders / Persisters reference

The service classes cover loaders, parsers/importers, persisters, calculators,
and business workflows. Use this table to find the right type when you need a
known operation.

| Class | Role | What it does |
|---|---|---|
| `BatchBillingRemovalService` | Service | Transactional removal of selected batch-billing rows |
| `BatchBillingSubmissionService` | Service | Transactional batch-billing submission |
| `BillingAdmissionDateLoader` | Loader | Admission-date lookup for inpatient billing defaults |
| `BillingClaimBatchAcknowledgementReportParser` | Parser | Fixed-width batch acknowledgement report parsing |
| `BillingClaimSubmissionService` | Service | Save-side orchestration (legacy; mixed) |
| `BillingClaimsErrorReportImportService` | Import service | Claims error report upload/import workflow |
| `BillingClaimsErrorReportParser` | Parser | Fixed-width claims error report parsing |
| `BillingCodeLookupService` | Service | Legacy billing-code search and admin edit facade |
| `BillingDataLoadException` | Exception | Typed read/load failure with phase and PHI-safe context |
| `BillingCorrectionRecordService` | Service | Loads correction-record graph and applies operator edits |
| `BillingCorrectionReviewPreparationService` | Service | Builds correction-review draft state after validation |
| `BillingCorrectionService` | Service | `updateInvoice` + `addThirdPartyPayment` workflows |
| `BillingCorrectionSubmissionService` | Service | Transactional correction submission persistence |
| `BillingDiskCreationService` | Service | OHIP disk creation lifecycle |
| `BillingEdtObecOutputSpecificationParser` | Parser | EDT OBEC output report parsing |
| `BillingFileImportException` | Exception | Typed import failure for transactional rollback and user-facing upload errors |
| `BillingFileWriteException` | Exception | Typed OHIP/MOH file write failure with sanitized filename context |
| `BillingFormConfigurationService` | Service | Billing form/service/diagnosis/location configuration writes |
| `BillingObecOutputApplyService` | Service | Applies parsed OBEC output records to charts; skips 50-59 (no update needed), 90-99 (system information) and 9A-9M (unauthorized user) with a reason |
| `BillingOnAuditLogService` | Service | Audit log writes |
| `BillingOnClaimLoader` | Loader | Bulk + filtered claim queries, history, code/fee lookups |
| `BillingOnClaimPersister` | Persister | Header/item/ext record inserts and updates |
| `BillingOnCorrectionPersister` | Persister | Correction lifecycle writes + colocated reads (split into `*Loader` is a candidate follow-up) |
| `BillingOnDiskLoader` | Loader | Disk record queries, batch header reads, MRI list |
| `BillingOnDiskService` | Service | Disk operations facade |
| `BillingOnDiskTransactionService` | Service | Disk batch transaction-state updates |
| `BillingOnErrorReportService` | Service | RA error-report generation |
| `BillingOnHeaderCreationService` | Service | Header creation orchestration (`@Transactional`) |
| `BillingOnHistoryBalanceService` | Service | DAO-backed patient-bill balance lookup and partial-state reporting |
| `BillingOnInvoiceTotalsService` | Service | `calculateBalanceOwing` — reads `BillingONCHeader1Dao` + `BillingONPaymentDao` (cross-DAO ⇒ `*Service` per layer-names rule 4) |
| `BillingOnLookupService` | Service | Provider/team/site lookups + a few status writes (mixed) |
| `BillingOnNewReportTotalsCalculator` | Calculator | BigDecimal totals accumulator for the new-report view model |
| `BillingOnRaService` | Service | RA import + status updates |
| `BillingOnReviewDiagPersister` | Persister | Diagnostic-code persistence on review save |
| `BillingPaymentDeletionService` | Service | Transactional third-party payment deletion and balance refresh |
| `BillingPaymentSaveService` | Service | Transactional third-party payment save and balance refresh |
| `BillingRaLookupService` | Service | RA detail lookup, error-code checks, and typed amount-paid totals |
| `BillingRaReportService` | Service | RA summary/desc report data prep |
| `BillingReviewLoader` | Loader | Review-page service-code + percentage/dx queries |
| `BillingShortcutPg2Service` | Service | Shortcut page 2 assembly, validation, and persistence workflow |
| `BillingSiteIdService` | Service | Site-list and suggested-site lookup helpers |
| `BillingSpecialistClaimService` | Service | Specialist-billing workflow |
| `BillingStatusLoader` | Loader | Param-normalising facade over `BillingOnClaimLoader` for the status page |
| `BillingThirdPartyService` | Service | Third-party billing workflow |
| `BillingThirdPartyRecordService` | Service | Third-party record lifecycle |
| `CssStyleDeletionService` | Service | Transactional CSS style deletion with billing-service cleanup |
| `DiagDescriptionUpdateException` | Exception | Typed diagnostic-code description update failure |
| `DiagCodeDescriptionPersister` | Persister | Diagnostic-code description update writes for `billingDigUpdate.jsp` |
| `FeeScheduleImportService` | Service | Schedule of Benefits preview/apply workflow |
| `FluBillingPersistenceService` | Service | Transactional flu billing header/detail persistence |
| `GstReportService` | Service | GST report query workflow |
| `GstSettingsService` | Shared CA service | Cross-province GST percent settings read/write workflow |
| `OhipClaimExtractService` | Service | OHIP claim extract rendering/state carrier |
| `OhipClaimFileService` | Service | OHIP fixed-width claim file generation |
| `OhipReportGenerationService` | Service | OHIP report generation |
| `OnRaImportService` | Service | RA document-bean import facade |
| `OnRaSettlementService` | Service | RA settlement workflow |
| `OnRaSummaryTotalsService` | Service | RA summary local/pay total merge workflow |
| `PatientEndYearStatementService` | Service | Year-end statement generation |
| `RaAlreadyImportedException` | Exception | Renamed copy of an imported RA; rolls the import back |
| `RaDescriptionFileParser` | Parser | Fixed-width OHIP RA description file parsing and RA content XML fragment generation |
| `RaHeaderTotalsPersister` | Persister | RA header totals/content writes and lazy RA premium population for RA description/summary pages |
| `ServiceCodeLoader` | Loader | `billing_service` table reads (code attrs, dropdown desc) |
| `ServiceCodePersister` | Persister | `billing_service` writes (admin add/update/delete of private codes) |

### 7.1 When to add which type

- **Adding a pure-read query?** Add a method to an existing `*Loader`, or
  create a new one if the surface doesn't fit. Annotate with
  `@Transactional(readOnly = true)`.
- **Adding a pure-write?** Add to an existing `*Persister`, or create a new
  one. Annotate with `@Transactional`.
- **Adding pure arithmetic?** First check if it fits on the entity (rich-
  domain). If it needs cross-aggregate state but no DAO writes and no
  cross-DAO reads, create or reuse a `*Calculator` such as
  `BillingOnNewReportTotalsCalculator`. If it does cross DAOs, fall back to
  `*Service`.
- **Adding a multi-step lifecycle?** That's a `*Service` — put it on the
  most relevant existing one if it's small, else create a new service.

Avoid creating a new `*Service` whenever a more specific suffix fits. The
goal is for the suffix to advertise the role.

## 8 — Web layer (Struts 7.1.1)

Every billing entry point is a `*2Action` extending `org.apache.struts2
.ActionSupport`. The ON actions in `web/` follow a
consistent shape:

`ViewBillingOnReview2Action` is the canonical shape — the example below is the
real source, lightly trimmed (see `web/ViewBillingOnReview2Action.java`):

```java
public class ViewBillingOnReview2Action extends ActionSupport {

    private final SecurityInfoManager securityInfoManager;
    private final BillingOnReviewDiagPersister dxPersister;
    private final BillingOnReviewViewModelAssembler assembler;

    public ViewBillingOnReview2Action(SecurityInfoManager securityInfoManager,
                                       BillingOnReviewDiagPersister dxPersister,
                                       BillingOnReviewViewModelAssembler assembler) {
        this.securityInfoManager = securityInfoManager;
        this.dxPersister = dxPersister;
        this.assembler = assembler;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            // RFC 7231 §6.5.5: 405 responses MUST include the Allow header.
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String userNo = loggedInInfo.getLoggedInProviderNo();
        if (userNo == null || userNo.isEmpty()) {
            throw new SecurityException("missing provider in session");
        }
        dxPersister.persistIfRequested(request, userNo);
        BillingOnReviewViewModel model = assembler.assemble(request, loggedInInfo);
        request.setAttribute("reviewModel", model);
        return SUCCESS;
    }

    public BillingOnReviewViewModel getReviewModel() { /* ... */ }
}
```

Notes on this template:

- Review2Action is **POST-only** because it triggers a clinical-write side
  effect (`BillingOnReviewDiagPersister`). Read-only actions
  (e.g., `ViewBillingOn2Action`) accept GET/HEAD/POST instead and emit
  `Allow: "GET, HEAD, POST"`.
- The null-session guard runs **before** `hasPrivilege` because
  `SecurityInfoManagerImpl.hasPrivilege` dereferences `loggedInInfo` and
  emits a noisy "Error checking privileges" stack-trace before returning
  false on null. Failing fast keeps the log signal clean.
- The 405 path uses `response.sendError(...)` (which commits the response)
  rather than `setStatus(...)` so framework dispatch stops cleanly.

### 8.1 Action conventions

- **One method per action.** Most multi-method "router" actions
  (`?method=...`) have been split into single-purpose actions over the
  course of this refactor. Don't add new method-dispatch actions; see the
  [remaining method-dispatch cleanup](#remaining-method-dispatch-cleanup)
  follow-up, tracked by
  [carlos-emr/carlos#1751](https://github.com/carlos-emr/carlos/issues/1751),
  for the known remainders.
- **Constructor injection.** No `field = SpringUtils.getBean(...)` shims.
  Legacy Struts-created routers that still need a no-arg constructor may keep
  the `SpringUtils.getBean(...)` lookup inside that constructor and expose a
  package-private test constructor.
- **Privilege check first.** `_billing r` for read, `_billing w` for write.
  Throw `SecurityException` (the global Struts exception mapping renders
  the access-denied page).
- **HTTP method gate.** Mutation actions reject non-POST with
  `405 Method Not Allowed` and an `Allow` response header. Read actions
  accept GET/HEAD/POST (the billing form self-posts on titlesearch).
  View actions that only forward to a render JSP (no side effect) accept
  any method; gating them with POST-only breaks the navigation link.
- **Throw or `return NONE`.** Never silently swallow validation failures.

### 8.2 Struts mapping

All Ontario billing action mappings live in
`src/main/webapp/WEB-INF/classes/struts-billing.xml`. Conventions:

- All routes are extensionless (`struts.action.extension=""`).
- All views live under `/WEB-INF/jsp/billing/CA/ON/` — never expose JSPs
  directly.
- Read actions return `SUCCESS` to a JSP forward. Mutation actions either
  forward to a confirmation JSP or chain to a sibling read action's result
  (e.g., `<result name="closeReload" type="chain">...</result>`).
- Cross-province dispatch uses `type="chain"` (preserves request, session,
  and original query params; no extra HTTP hop).
- Direct-response billing actions that write PDF/CSV/XLS/JSON bytes to
  `response.getOutputStream()` or `response.getWriter()` must return
  `ActionSupport.NONE` after writing. Returning a named result after the
  response is written lets Struts forward a JSP into the same response and can
  corrupt downloads; in CARLOS' Struts 7 direct-response paths, use explicit
  `NONE` rather than a bare `null`. Prefer separate page and download action
  routes when touching legacy mixed actions; broader cleanup is tracked in
  GitHub issue #2064.
- Single and list invoice printing require POST. GET and HEAD return HTTP 405
  with `Allow: POST`. The status page accepts up to 100 selected invoices;
  the server refuses a larger list with HTTP 400 before generating PDFs.
- Invoice PDF actions should generate and validate PDF bytes before setting
  response headers. Post-download bookkeeping, such as writing the "printed"
  billing comment, is non-critical to the browser response; run it before the
  response is committed or catch/log failures after writing so Struts cannot
  render an HTML error page into the PDF download.
- If invoice PDF generation fails before any bytes are streamed, send an
  explicit HTTP error and return `ActionSupport.NONE`. Returning an unmapped
  `failure` result from a direct-response route lets Struts render the generic
  error JSP; PR #2043 showed this appears as `CARLOS Error: 0` when no actual
  HTTP status is set.

### 8.3 CSRF & encoding

- All POST forms get a CSRF-TOKEN auto-injected by CSRFGuard 4.5
  (configured in `Owasp.CsrfGuard.properties`). AJAX `fetch()` calls must
  read the token from `input[name="CSRF-TOKEN"]` and set it as the
  `CSRF-TOKEN` header. Pages without a real `<form>` use the bootstrap
  fragment at `/WEB-INF/jspf/csrf-token.jspf` — see
  [`docs/csrf-protection-architecture.md`](csrf-protection-architecture.md).
- All user data rendered to the JSP must use the CARLOS null-safe
  encoder: `<carlos:encode value="${...}"/>` for HTML body,
  `${carlos:forJavaScript(...)}` for JS strings, etc. CI fails the build
  if new code uses the unsafe `<e:forXxx>` / `${e:forXxx()}` /
  `Encode.forXxx(...)` forms — those return the literal string `"null"`
  for null inputs.

## 9 — Presentation layer (ViewModelAssembler + ViewModel)

Each JSP-backed page has exactly one ViewModelAssembler and one ViewModel:

```
ViewBillingOnReview2Action          ← gate
  └─► BillingOnReviewViewModelAssembler  ← composes data
        └─► BillingOnReviewViewModel ← immutable record consumed by the JSP
              └─► billingONReview.jsp
```

### 9.1 ViewModel conventions

- Java `record` (or a Lombok `@Builder` for nested-collection cases).
- All fields immutable. Lists are unmodifiable.
- Includes a `builder()` for ergonomic construction in the assembler.
- Fields named for their JSP-rendered shape (e.g., `formattedTotal`, not
  `total`). The view does no formatting — it just displays.

### 9.2 ViewModelAssembler conventions

- `@Service` Spring bean, constructor-injected dependencies.
- Single public method: `ViewModel assemble(HttpServletRequest, LoggedInInfo)`
  (or a more specific signature if the assembler needs domain inputs).
- No HTTP semantics — never returns an HTTP status code. If the request
  is malformed, the assembler fails fast with a typed exception or
  populates a per-field error flag on the view model. The action layer
  decides what HTTP code to send.
- No DAO writes. If the page submission triggers a write, the action
  delegates to a service (e.g., `BillingCorrectionService.updateInvoice`)
  before calling the assembler to render the post-write view.

### 9.2.1 Partial-load signalling — `partial` flag vs `LOAD_FAILURE_MARKER`

Two patterns coexist for "the loader caught an exception mid-iteration and
the result is incomplete":

- **`partial` flag on the ViewModel** (preferred): a `boolean partial` field
  on the immutable view model, set by the assembler in its catch branch.
  The JSP renders a "data may be incomplete" banner via
  `<c:if test="${model.partial}">…</c:if>`. Type-safe, out-of-band, no
  pollution of the row stream, count-correct.
- **`LOAD_FAILURE_MARKER` sentinel row** (legacy): a sentinel `Properties`
  row appended to the returned `List` with the marker key set to `"true"`.
  Callers must filter the marker before iterating and bump a partial flag
  themselves. Used in `BillingOnRaService.getRASummary` and
  `getRAErrorReport` because their return type is `List<Properties>` with
  no view-model layer of their own.

**When introducing a viewmodel for a path that currently uses
`LOAD_FAILURE_MARKER`, migrate to a `partial` flag.** Do not add new
`LOAD_FAILURE_MARKER` sites; the sentinel is a transitional shape.

### 9.2.2 Ontario billing documentation standard

Documentation-only passes in this module should be comment-only changes: no
behavioral rewrites hidden inside a comment sweep.

- `assembler`: class-level Javadoc, public entrypoint Javadoc, and targeted
  section comments where request normalization, precedence chains, or
  partial-load behavior would otherwise be opaque.
- `command`: record/class-level docs describing accepted legacy inputs,
  normalization rules, and validation semantics; helper methods are documented
  only when they encode non-obvious parsing contracts.
- `dto`: carrier types get class-level contract docs; method-level Javadoc is
  reserved for behavioral conversion helpers such as JSP map serialization or
  request-token parsing.
- root/support helpers: document null/blank/fallback/error semantics and any
  legacy formatting assumptions. Do not add mechanical comments to trivial
  getters, setters, or tiny private helpers.

Inline comments in billing-on code should explain the why: ministry file
offsets, PHI/security constraints, transaction boundaries, legacy JSP
compatibility, and invariants that a junior maintainer might otherwise infer
incorrectly from old names alone.

### 9.3 The JSP itself

After the refactor, every billing JSP under `WEB-INF/jsp/billing/CA/ON/`
should:

- Declare the `<%@ taglib uri="carlos" prefix="carlos" %>` taglib once.
- Render exclusively from `${model.xxx}` — no `<%= ... %>` scriptlets,
  no `SpringUtils.getBean(...)` calls, no `<%@page import>` of model
  classes.
- Use `<carlos:encode>` (or the corresponding EL function) for every
  user-data interpolation.

The largest remaining JSP, `billingON.jsp`, follows the same recipe as the
other fat ON JSPs (`billingONCorrection.jsp`, `billingONReview.jsp`,
`billingONStatus.jsp`, `billingShortcutPg1.jsp`): move data access into
services/loaders and render encoded view-model fields only.

The recipe itself is documented in
[`docs/JSP-REFACTORING-GUIDE.md`](JSP-REFACTORING-GUIDE.md).

## 10 — Adding a new feature (recipe)

Suppose you're adding a new "void claim" page. Follow this checklist:

1. **Database changes** (if any) go to a Flyway forward migration under
   `database/mysql/migration/on/` for Ontario-only changes, or
   `database/mysql/migration/common/` for shared changes. Use the next global
   `V1.0.N__void_claim.sql` version (`V1.0.7` at the time of this document).
   Do not add new files to the frozen `database/mysql/updates/` directory.
2. **DAO method**, if a new query is needed. Add to the relevant
   `*Dao.java` interface and `*DaoImpl.java`. Use parameterised JPQL.
   Cover with a `*DaoIntegrationTest`.
3. **Service / Loader / Persister method.**
   - Pure read? → `*Loader`.
   - Pure write? → `*Persister`.
   - Multi-step → `*Service` (annotate with `@Transactional`).
   - Use the entity's own domain methods where applicable.
4. **ViewModel** under `viewmodel/` — immutable record, constructed via
   builder. Field names match the JSP's render needs.
5. **ViewModelAssembler** under `assembler/` — `@Service`, constructor-injected,
   single `assemble(...)` method.
6. **Action** under `web/` — `*2Action` extending `ActionSupport`. Privilege
   check, HTTP method gate, delegate to assembler/service, set
   `request.setAttribute("model", vm)`, return result string.
7. **Struts mapping** in `struts-billing.xml`. Choose the convention that
   matches similar actions; prefer extensionless routes.
8. **JSP** under `/WEB-INF/jsp/billing/CA/ON/`. Render from `${model.*}`
   only. Encode all output via `<carlos:encode>`.
9. **Tests:**
   - DAO method → `*DaoIntegrationTest` (extends `CarlosTestBase`,
     tagged `@Tag("integration") @Tag("dao") @Tag("billing")`).
   - Service method → unit test extending `CarlosUnitTestBase`, mock the
     DAO. Or integration test if real persistence behaviour matters.
   - ViewModelAssembler → unit test mocking the loaders/services it consumes.
   - Action → unit test asserting the privilege check, the method gate,
     and the success delegation pattern.
10. **Wire to navigation.** Add the link in the appropriate JSP nav
    fragment. Don't link to the JSP — link to the action route.

### 10.1 Naming the class

Pick the suffix that best advertises the role (see §3.1). If you find
yourself reaching for "FooSomething" and it has both reads and writes,
ask: does this orchestrate a lifecycle, or is it just a misnamed grab
bag? A grab bag should be split.

## 11 — Testing patterns

The module has 200+ tests across unit and integration tiers. Tagging:

```bash
mvn test -Dgroups="billing"            # all billing tests
mvn test -Dgroups="billing,unit"       # billing unit tests only
mvn test -Dgroups="billing,integration"  # billing integration tests
```

### 11.1 Unit test base classes

- `CarlosUnitTestBase` — for tests that mock `SpringUtils.getBean(...)`.
  Provides `registerMock(Class, Object)`.
- `CarlosTestBase` — for tests that need a Spring context + H2 database.
  Provides `entityManager`, `hibernateTemplate`, transactional rollback.

For an `*Action` test that needs `ServletActionContext`, the pattern is:

```java
private MockedStatic<ServletActionContext> servletActionContextMock;
private MockedStatic<LoggedInInfo> loggedInInfoMock;

@BeforeEach
void setUp() {
    mockitoCloseable = MockitoAnnotations.openMocks(this);
    mockRequest = new MockHttpServletRequest();
    mockResponse = new MockHttpServletResponse();
    mockRequest.setMethod("POST");

    servletActionContextMock = mockStatic(ServletActionContext.class);
    servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
    servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

    loggedInInfoMock = mockStatic(LoggedInInfo.class);
    loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);

    when(mockSecurityInfoManager.hasPrivilege(any(), eq("_billing"), eq("r"), isNull()))
            .thenReturn(true);
}

@AfterEach
void tearDown() throws Exception {
    if (loggedInInfoMock != null) loggedInInfoMock.close();
    if (servletActionContextMock != null) servletActionContextMock.close();
    if (mockitoCloseable != null) mockitoCloseable.close();
}
```

`Billing2ActionUnitTest` is a good template — it exercises the privilege
gate, the region-resolution matrix, and the null-safe `CarlosProperties`
fallback.

### 11.2 BDD naming

The convention is `should<Action>_<preposition><Condition>()` with one
underscore separator. Examples in this module:

```java
void shouldReturnON_whenBillRegionParamIsON()
void shouldReturnSuccess_whenAuthorizedGetWithoutMutationIntent()
void shouldThrowSecurityException_whenMissingBillingReadPrivilege()
void shouldReturn405WithAllowHeader_onUpload_whenGet()
```

### 11.3 Hibernate test traps

The `CarlosTestBase` integration tests share a JDBC connection across the
JPA `EntityManager` and the legacy Hibernate `Session`. Common pitfalls
(documented at length in CLAUDE.md):

- Use `hibernateTemplate.flush()` after a `HibernateDaoSupport`-based
  DAO write. `entityManager.flush()` only flushes the JPA context.
- HBM property names are case-sensitive — check the `.hbm.xml` before
  writing HQL.
- Always quote H2 reserved words in HBM column attributes
  (`column="`value`"`).
- `entityManager.clear()` before asserting on a freshly-loaded entity if
  you want to confirm true LAZY/JOIN-FETCH behaviour rather than first-
  level cache return.

## 12 — Open follow-ups

Things this module would benefit from but which are not yet done:

- **`billingON.jsp` JSP refactor (Phase 2A).**
  The largest remaining ON JSP is being decomposed into Assembler +
  ViewModel + JSP includes — same recipe as the four other ON billing
  JSPs that are already done.
- **BC parity.** This module structure has not been mirrored into
  `billings/ca/bc`. The BC analogue still has the legacy patterns
  (multi-method actions, scriptlet JSPs, mixed-role services). Out of
  scope for the ON refactor branch; tracked separately.
- **Uppercase ON package migration.** Some legacy `billing/CA/ON` DAO/model
  classes are still shared by the lowercase `billings/ca/on` module
  (`BillingONDiskName`, `BillingONFilename`, `EDTFolder`, etc.). Keep new
  module code in lowercase packages and migrate the shared legacy classes in a
  dedicated compatibility pass.
- **Mixed-role services.** A handful of pre-existing services
  (`BillingOnLookupService`, `BillingDiskCreationService`,
  `BillingClaimSubmissionService`, `BillingOnCorrectionPersister`) carry
  both reads and writes. They legitimately orchestrate mixed lifecycles
  today, but if any one of them grows further, splitting into
  `*Loader` + `*Persister` is the next step.
- **Service-grid query batching.** `BillingOnFormServiceGridComposer` still
  has documented `TODO(perf)` N+1 lookups while preserving the legacy billing
  form output. Track any optimizer pass as a separate performance issue with
  before/after query counts.
- **DTO modernization beyond compatibility.** The highest-risk legacy DTO
  fields are now private and normalize money at the setter boundary, but some
  classes intentionally remain mutable beans because DAO, parser, and JSP
  contracts still depend on that shape. Convert individual DTOs to records or
  builders only after their parser, DAO, and JSP callers are pinned by focused
  compatibility tests.
- **Presentation assembler coverage.** High-branching report assemblers
  should continue to receive focused unit tests as they are touched. Cover
  failure banners, partial-data flags, and money/date parsing before changing
  rendering behaviour.
- **Layer test tags.** The current test suite is mostly tagged `unit` and
  `billing`; module-specific tags such as `service`, `assembler`, `loader`,
  `persister`, `calculator`, and `action` should be added in a mechanical pass
  so filtered Maven runs match the documented architecture vocabulary.

<a id="remaining-method-dispatch-cleanup"></a>
- **Remaining method-dispatch cleanup.** Active method-param dispatch remains
  in `BatchBill2Action`, `ManageCss2Action`, and `BillingOnPayments2Action`;
  keep new routes single-purpose and track any explicit exceptions in code
  review.
- **JSP guardrail.** `scripts/lint/check-jsp-size.sh` fails CI on any JSP
  under `WEB-INF/jsp/billing/**` that exceeds the byte/scriptlet/getBean
  thresholds. Cheap insurance against the page-buffer workaround returning.
- **Regeneration claim selection (issue #4475, #7154 A20).** Regenerating a disk
  selects every `B` claim for the provider dated on or before the disk and
  narrows it by the claim ids found in the existing `.txt` file. It writes
  only claims still linked to this batch (`billing_on_cheader1.header_id`
  equals the batch id) or never linked (`header_id` 0 or null). A claim that
  was corrected and filed again in a later batch is named on the report and
  left out, so the old file does not re-send it. Finalizing refuses to move a
  billed claim from one batch to another. Group regeneration checks the
  original claim numbers for a batch on a different disk even if the claim
  is now settled, outside the original date range, or assigned to a different
  provider. Regeneration replaces the old download when the last claim was
  refiled to a disk still recorded in the database and keeps the current claim
  links. If that disk record is missing and there are no claims to regenerate,
  the existing download is kept and the report names the unverified claims.
  If every original claim was refiled or explicitly left out by claim
  validation, regeneration replaces the download with an empty file and
  refreshes the billable members' previews. An unaccounted original claim
  prevents that empty replacement.
  When the two-member group and its
  claims are unchanged, regeneration preserves the generated bytes, including
  the separator between the members' batches and the end of the file.
- **Privacy roles on generation (issue #4476).** The OHIP simulation page
  filters "all providers" by `_team_billing_only`, `_team_access_privacy` and
  `_site_access_privacy`; Generate OHIP File filters only its dropdown and
  bills every billable provider when `all` is submitted. OSCAR 19 parity; the
  fix is to pass the resolved provider set from the action into
  `BillingOnDiskService`.

- **RA settlement by accounting number (issue #7027).** RA import settles a
  claim found by accounting number alone, whatever its status. On a group RA
  that also carries another billing system's claims, or in the first months
  after switching from another EMR, an accounting number can name a different
  CARLOS claim. This is OSCAR 19 behaviour, kept until that issue is investigated.

## 13 — Cross-references

- Layer-naming policy: [`docs/architecture/layer-names.md`](architecture/layer-names.md)
- JSP refactoring recipe: [`docs/JSP-REFACTORING-GUIDE.md`](JSP-REFACTORING-GUIDE.md)
- Struts action inventory: [`docs/struts-actions-detailed.md`](struts-actions-detailed.md)
- Struts URL conventions: [`docs/struts-web-endpoints.md`](struts-web-endpoints.md)
- CSRF protection: [`docs/csrf-protection-architecture.md`](csrf-protection-architecture.md)
- File path validation: [`docs/path-validation-utils.md`](path-validation-utils.md)
- Test framework: [`docs/test/modern-test-framework-complete.md`](test/modern-test-framework-complete.md)
- Test writing patterns: [`docs/test/test-writing-guide.md`](test/test-writing-guide.md)

Provincial siblings (out of scope here):

- BC billing: `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/`
- BC Teleplan upload: `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/Teleplan/`
- Cross-province MSP: `src/main/java/io/github/carlos_emr/carlos/billings/MSP/`

## 14 — Refactor Rules

Keep this document focused on current module rules. Historical commit
references belong in Git history and PR descriptions, not in architecture
docs that future maintainers read as the source of truth.

- Prefer thin Struts actions that enforce HTTP method, privilege, and request
  binding before delegating to services.
- Keep write workflows inside explicit `*Service` or `*Persister`
  transactional boundaries.
- Keep JSPs rendering from view models, with all user-controlled values
  encoded at the rendering boundary.
