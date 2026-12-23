# What CARLOS Rx stores, and how
Working paper of the paused CARLOS Rx work, 23 December 2026, checked against `release/2026.08` at `32c5f4f151`. Where it differs from [decisions.md](../decisions.md), that page wins.

**Measured** = I ran it. **Read** = from the source, not run. **Assumed** = my judgement.

Short paths: `J/` = `src/main/java/io/github/carlos_emr/carlos/`, `DB/` = `database/mysql/migration/`,
ACTION = `J/prescript/pageUtil/RxWriteScript2Action.java`, DATA = `J/prescript/data/RxPrescriptionData.java`,
UTIL = `J/prescript/util/RxUtil.java`. "Seen live" means seen on a running test install with FAKE patients.

Three words used below. **Receipt:** a row in `rx_submission_receipt` that remembers a save was sent and how it ended.
**Stamp:** the row numbers and versions of a patient's drugs and allergies at one moment. **Fact:** a row in the one new table.

## 1. In short

1. **Same tables.** A prescription goes into `drugs` and `prescription`, as today. Charts, exports and the old page keep working.
2. **The open page holds the draft and posts all of it.** The server reads every drug again, calculates again, checks again. A copy in the
   login session serves only a reload and a second window. There is no draft table.
3. **One transaction per action.** Save, stop, delete and undo each happen completely or not at all, with their audit entry.
4. **The receipt table makes a double click or a lost answer harmless.** Two small additions close a gap that exists today.
5. **Saved prescriptions are never rewritten.** A change writes new rows and archives the old ones in the same step.
6. **One new table** keeps what has no home today: reasons given against a warning, "not checked", where a quantity came from, and which
   drug a renewal replaced.
7. **Four small cuts** free every shared class the module needs from legacy Rx (measured, section 3).

## 2. The row contract

Readers: P print, PDF, fax. L medication list. R record page. H history. C chart boxes. K "takes it now" logic. A older export. B CDS
export. Q QR code and HL7. W REST. S SOAP. E eForm tags. Reports may read every column (`carlos_report_grants.sql:250`).

### 2.1 Table `drugs`: 53 columns stay the same

| Columns | Legacy writes | Readers | CARLOS Rx |
| --- | --- | --- | --- |
| `drugid`, `demographic_no`, `provider_no`, `script_no`, `create_date`, `lastUpdateDate`, `row_version` | Identity. Prescriber = signed-in user | All | Same. The page's owner is checked too (section 4) |
| `position` | Highest + 1 | L R E, order on reprints | Same |
| `BN`, `GN`, `ATC`, `medication_components`, `dosage`, `unit` | From the drug database. Renaming clears the components (DATA:999-1002) | Nearly all | Same. Read again from the drug database or the old row, never taken from the page |
| `GCN_SEQNO` | Product code. "0" when typed by hand (ACTION:332, 810) | R B Q S E | Same. "0", never empty |
| `customName` | Typed or renamed | P L R H C A B Q W S E | Same. Length checked (120) |
| `special` | Name, directions, instructions, then "Qty: Repeats:" or "Mitte:", one per line (ACTION:2107-2130) | Everything that prints; charts cut at "Qty:" | Same layout. " LU Code: NNN" stays readable |
| `special_instruction`, `unitName`, `repeat` | Text, unit, number | P R A B Q W S | Same |
| `refill_duration`, `refill_quantity` | Blank becomes 0 | P above 0; R A B W S | Same |
| `dispense_interval`, `protocol`, `comment`, `eTreatmentType`, `rxStatus`, `drug_form`, `nosubs`, `past_med`, `patient_compliance`, `non_authoritative` | As entered; "--" becomes empty | R A B S; `nosubs` prints | Same |
| `rx_date`, `start_date_unknown` | Start date. Unknown = day of entry + mark (ACTION:2036-2041) | Nearly all | Same |
| `outside_provider_name`, `outside_provider_ohip` | Blank number becomes "0" (ACTION:2012-2017) | L R C A B W S | Same. `Drug.isExternal()` needs the "0" (`Drug.java:1289`) |
| `pharmacyId` | One for all cards, only when chosen (ACTION:1930-1932) | R | Same. Must be on the patient's list |
| `custom_note` | Note rows: no quantity, no unit | L B S, print | Same |
| `custom_instructions`, `dispenseInternal` | Favourites, import, older editor | B S, list grouping | Same: copied, else empty and false |
| `short_term` | Set when long-term is "No" | C B S | Same |
| `hide_cpp` | A tick in the list | L R C S | Same |
| `archived`, `archived_reason`, `archived_date` | Stop, delete, renewal | L R C K W S E | Same codes: the 16 of the stop box, `deleted`, `represcribed`. Checked against one list. `Drug.isDiscontinued()` learns `enteredInError`, the one code it does not know (`Drug.java:539`) |
| `archived_before_lifecycle`, `archived_date_before_lifecycle`, `archived_reason_before_lifecycle` | The state before the first archive (`DrugDaoImpl.java:121-143`) | Export evidence | Same, through the DAO. Undo leaves them |
| `cds_currentness`, `cds_dose_text`, `cds_projection_incomplete` | Import only | L B K | Never written |
| `hide_from_drug_profile`, `demographic_contact_id` | Nothing | REST filter | Default |

### 2.2 Table `drugs`: 16 columns are corrected

| Columns | Legacy today | CARLOS Rx writes | Why |
| --- | --- | --- | --- |
| `end_date` | No length known: end = start (DATA:1625-1655) | **Empty** when no length is known | The drug vanishes from lists and checks (seen live). Section 2.4 |
| `quantity` | Nothing entered: "0" (DATA:1867-1877; seen live) | **Empty** when not given | "0" is a number nobody wrote. Note rows already store it empty |
| `duration`, `durunit` | First letter of the unit; "weeks" becomes "w" = 0 days (seen live) | Unit always D, W or M before the end date is worked out | Wrong end date |
| `takemin`, `takemax`, `freqcode`, `method`, `route`, `prn` | Can differ from the printed text (live: TID stored, BID printed) | Always what the text says, or empty | Exports and lists contradict the paper |
| `regional_identifier` | A generic pick stores one brand's DIN (ACTION:1175-1179; seen live) | Empty for a generic pick, **only after** the check engine finds ingredients without a DIN. Until then the same | The allergy check uses ATC and DIN |
| `long_term` | Any repeat silently sets "Yes" (`prescribe.jsp:772-779`) | Only what the prescriber sees and leaves | A silent clinical statement |
| `written_date` | Checked against the browser's clock (seen live) | Same meaning, clinic date from the server | Evening saves are refused |
| `last_refill_date`, `pickup_datetime` | A bad date is changed or dropped; a time without a date becomes today (ACTION:1986; UTIL:499-508) | Refused with words at the field | Silent change |
| `priorRxProtocol` | Only if posted (ACTION:1983) | Copied on renewal | Lost today |

Packaged servers run MariaDB with an empty `sql_mode` (`debian/assets/mariadb/60-carlos-emr.cnf:43`). **Measured:** a name of 150 characters
is stored as 120, without an error. So the server checks every length before it writes.

### 2.3 Table `prescription` (11 columns) and the other tables

`script_no`, `provider_no`, `demographic_no`, `row_version`, `lastUpdateDate`, `date_prescribed` (day of save, DATA:751), `dates_reprinted`,
`rx_comments` and `digital_signature_id` stay the same. Two are corrected:

- **`date_printed`.** The Rx page writes "today" at every save (DATA:752), printed or not. REST leaves it empty and sets it at the first
  print (`PrescriptionManagerImpl.java:336-362`). CARLOS Rx does what REST does. Later prints go to `dates_reprinted`.
- **`textView`** (the text that reprints and eForm tags read). Same layout: 12 header lines, an empty line, the drugs. If the patient or the
  clinic cannot be read, legacy only logs it (DATA:710-757). CARLOS Rx refuses the save.

| Table | Legacy writes | CARLOS Rx |
| --- | --- | --- |
| `drugReason` (11 columns) | Indication: never "primary", empty comment; a duplicate is skipped silently (ACTION:3350-3397) | Same values. A duplicate is said on screen |
| `partial_date` | Precision of Start and Written ("2026-03" only) | Same |
| `favorites` (28), `rx_favorite_group`, `rx_favorite_group_member`, `favoritesprivilege` | Drug, directions, quantity, repeats. **Not** instructions, long-term, indication, refill (DATA:2945-2973) | Same columns. The page says what a favourite does not keep |
| `allergies` (24) | Never set: `reaction_type`, `position` and the four old class codes (`RxAddAllergy2Action.java:200-277`). A change archives the old row and adds a new one in one transaction (`RxPatientData.java:264`). Delete and reactivate have no version check (:278) | Same. Delete and reactivate compare `lastUpdateDate` first |
| `demographicPharmacy` (7) | A pharmacy pushed past place 10 is switched off without a word (`DemographicPharmacyDaoImpl.java:120-123`). Moving one down takes two requests; if the second is lost, two share a place (`SelectPharmacy2.jsp:251-256`) | One request sets the whole order, under the patient lock. An 11th is refused with words |
| `pharmacyInfo` (15) | Edited in place for the whole clinic; `addDate` is reset (`RxPharmacyData.java:95`). Removing one unlinks patients one by one, no transaction (:124-133) | Same columns, one transaction, phone rules from `PhoneFields` |
| `casemgmt_note`, `casemgmt_note_link` | A signed note when a drug is stopped | Same, in the same transaction as the stop |
| `DigitalSignature`, `faxes`, `FaxClientLog` | Signature; fax job; which prescription the fax belongs to | Same |

### 2.4 The end date, in three steps

"End date = start date" today means two things: a one-day course, or "nobody knows". In the test data 59 of 75 rows look like this
(measured; many are old demo rows). A drug taken "as needed" is then missing from chart print, referral letters, decision support and the
interaction check (seen live).

I reject "end = start counts as current". It would bring back years of old prescriptions. Instead:

1. **One rule, in one neutral place:** *still taking it = not archived, and long-term, or no end date, or end date not passed.* Imported
   rows keep their own mark. Four different Java rules exist today (`Drug.java:1311`, DATA:1579, `UniqueMedicationList.java:115`,
   UTIL:4712). Legacy calls the new one.
2. **Repair the readers that break on an empty date:** `labValuesGraph.jsp:266`, `chartDrugProfile.jsp:203`,
   `TemplateFlowSheetPage.jspf:633`, `DisplayRxRecord.jsp:240`, `DSDemographicAccess.java:150-180`, `RxManagerImpl.java:326, 637`. Add "or
   empty, and not archived" to the shipped eForm tags `druglist_generic` and `druglist_line` (`apconfig.xml:1479-1499`) and the report in
   `ClinicalReports.xml:89`.
3. **Only then store the empty date.** The import already does (`CdsMedicationPersister.java:136`), so the state is not new.

A clinic's own SQL that tests `end_date > today` does not find an empty date. It finds today's "end = start" only in the first days. So
little is lost, but it belongs in the release notes.

## 3. Shared classes: reuse and cuts

**Measured:** I followed the imports of 31 shared classes the module could use (script kept with the private evidence). 17 reach legacy Rx today.

| Cut | Smallest change | Still tied after it |
| --- | --- | --- |
| 1. `DrugStrength` (used by `Drug.java:37`, `FavoriteDaoImpl.java:36` and, through the export, by seven DAOs) | Move the file to a neutral package. It has no legacy import | 9 |
| 2. `DrugListItemDTO` (`DrugDao.java:38`, `PrescriptionManager.java:37`) | Remove it with its two query methods. No caller outside tests | 9 |
| 3. `Drug` (`:35`, `:59`) | Remove the constructor that takes a legacy object (tests only). Move the dose and quantity text rules (about UTIL:3990-4330) and `PrescriptionDispensingFooter` to the neutral package. `RxUtil` keeps its names and calls them | 7 |
| 4. `CaseManagementNote.getRxFromAnnotation` (`:740`) | Move it to its one user, `ChartNotesAjax.jsp:525`. The fax and note services reach legacy only through it | 4 |

The last four need more than a cut:

| Class | What the module does |
| --- | --- |
| `PrescriptionSignatureStampService` | Uses it after a split. The guards stay (own, unsigned, right patient: `:111-178`), without the session object, and it links the signature through `PrescriptionDao` (today `PrescriptionManager`, `:230`). The loop over legacy cards moves to legacy |
| `DrugLookUpManager` | Its own client for the drug database |
| `PrescriptionManagerImpl`, `RxManagerImpl` | Not called. The REST services move to the new save before legacy is deleted |

**Reuse as they are after the cuts** (all GPL-3.0-or-later, checked file by file): the entities and DAOs for prescription, indication,
allergy, pharmacy, favourite, partial date, fax and signature; `RxSourceVersionValidator`, `RxFavoriteGroupService`,
`RxFavoriteCopyService`; `FaxManager`, `DigitalSignatureManager`, `CaseManagementManager`, `SecurityInfoManager`, `LogAction`,
`FormSubmissionGuard`.

I suggest `io.github.carlos_emr.carlos.medication` for the neutral package. Moved files keep their licence notice. New files are
AGPL-3.0-or-later. Import tracing does not see Spring XML or reflection. The arrow test ([tests.md](tests.md) 3) repeats it in the build.

## 4. Drafts

| Question | A. Page posts everything, session copy | B. Table for drafts |
| --- | --- | --- |
| Two windows, one patient | One draft, one version number. The older window is told | The same check is needed |
| Two people, one patient | Two drafts. The save sees the other's drugs | The same |
| Session ends, server restarts | The open page still has all. Sign in, save | Kept, also after the page is closed |
| Several servers | Save needs only the database. Reload copy is per server | Works everywhere |
| Health data at rest | None | Unsigned prescriptions in the database and every backup |
| Drafts that come back after days | Not possible after a sign-out | Old doses return and look valid |
| Upkeep | None | Clean-up job, export ruling, reporting rights, test clean-up |

**Decision: A.** The project already turned off writing sessions to disk, for this reason: such a file "holds authenticated PHI context" and
"gets backed up" (`debian/assets/tomcat/context.xml:24-30`; `src/main/webapp/META-INF/context.xml:72`). A draft table would undo that. What
A loses: a draft is gone when the page is closed **and** the session has ended. Today it is gone when the session ends. The page warns
before it closes.

**How it works.** A draft has a random number, a version, its owner and its patient. Every check request carries the whole draft. The server
answers with the calculated result and keeps a copy under one session name per patient. Models: `BcBillStaging`, `ChartSessionKeys`. A draft
is never dropped silently to make room, as today (`RxSessionBeanResolver.java:83`). Each request names the version it started from. If the
stored one is newer, nothing is written, and the page offers "Load the other version" or "Keep mine". It never mixes the two.

| Case | What happens |
| --- | --- |
| Another person signs in on the same browser | The page still names its owner, so the server refuses. Without this, the prescription would be saved under the wrong name |
| Page left open for days | "Today" is kept as "not typed" and set at save. Drugs, checks and old rows are read again |
| One window saved, the other still shows the draft | The receipt answers "already saved as number N" |

**Unsaved entries on both pages.** The two pages do not share drafts, and the new module may not read the old session. So legacy reports one
number, "unsaved entries for this patient", to a small register that the new module owns. It has one place to do so: the end of each request
(`RxSessionBeanResolver.java:348-362`), and must cope there with a session that has just ended. It can also ask the register. Both pages
then show "You have 2 unsaved entries on the other Rx page", and the switch link warns. If both are saved, each writes its own prescription.
The version check stops a second renewal of the same row.

## 5. Save, change, stop, undo

### 5.1 Save

1. Check rights, owner, lengths, dates. Read the drugs again. Calculate. Run the safety checks. This is outside the transaction, because it
   calls the drug database. A new or worse warning: nothing is written, and the page shows it.
2. Open the receipt (`RxSubmissionReceiptService.java:45`).
3. One transaction. **Claim** the receipt, **lock the patient row** (`DemographicDao.findFreshForUpdate`), compare the stamp. If another
   person changed the drugs or allergies since step 1: undo everything and check again. Then lock the old rows and compare their versions,
   write all rows, archive the replaced ones, write the audit entry, close the receipt.
4. Answer with the prescription number.

**Two additions to the receipt service.** `claim` is the first statement of the transaction: the receipt must still belong to this attempt.
`settle` ends an unclear save: it waits for a running one, then answers "saved as N" or releases the draft. An attempt that lost its claim
asks the receipt again. So both clicks of a double click get the same number (this follows from the second and fourth case below).

I ran the statements on a private MariaDB 11.8.6 with the installed table definitions and FAKE rows (scripts kept with the private evidence):

| Case (measured) | Result |
| --- | --- |
| Server or connection lost after the receipt is opened | Today the receipt refuses that draft for ever. After `settle` it can be saved |
| Answer lost while the save still runs | `settle` waits, then says "saved". One row |
| Save cut off half way | `settle` waits, finds nothing. No row. It can be saved again |
| `settle` comes before the save really starts | The late save finds its claim gone and writes nothing |
| Two people save together, patient lock is the **first** read | The second sees the first one's drug |
| The same, but **anything** is read before the lock | The second does **not** see it |
| Stop or undo with an old version number | No row changes |

The sixth line is a trap for the programmer. It needs a test on MariaDB, not on the in-memory test database.

### 5.2 Which rows change

| Action | New rows | Changed rows |
| --- | --- | --- |
| New prescription | 1 `prescription`; per drug 1 `drugs`, its facts and, if given, `drugReason` and `partial_date`; 2 receipts; 1 audit | None |
| Change one just saved | A complete new prescription | Old drugs archived `represcribed`. The old header stays. The page warns if it was printed or faxed |
| Renew | As new | Old row archived `represcribed`; `archived_date` = `create_date` of the new row, because the export pairs them by that time (ACTION:2883, issue #6480) |
| "Already takes it, replace it" (same ingredient) | As new | As renew |
| Replace by another drug | As new, plus the rows of a stop | Old row stopped, with a reason |
| Stop | 1 signed chart note, 1 link, 1 audit | Row archived with the reason. `end_date` stays |
| Delete (row made by mistake) | 1 audit | Row archived `deleted`. If it was a renewal, the page asks whether the old drug is active again (today it stays archived) |
| Undo a stop or delete, same day | 1 signed note, 1 audit | Row active again, only if nothing touched it since |
| Long-term on or off | 1 audit with old and new value | The row itself. Legacy makes a copy and archives the old row |
| Hide from chart, change order | 1 audit | `hide_cpp` or `position` |

**What a renewal copies** is decision 10 of the [plan](../plan.md#before-carlos-rx-is-offered), and its list counts. This paper started from a shorter one: directions, quantity, repeats, long-term, no-substitution, indication; not
pickup, status, last refill, outside prescriber. I add instructions, refill values and protocol, because they print or are lost today. An
imported row that cannot be copied safely is refused, as today. That rule sits in legacy (DATA:2148), so it moves to the neutral package
too.

A stop and its chart note can share one transaction, because the note service joins an open one
(`CaseManagementManagerImpl.java:76`).

`FormSubmissionGuard` lives in the session and fits the small forms (allergy, pharmacy, favourite). It is too weak for a prescription, which
must survive a restart.

## 6. New facts

| Fact | Existing place? | Decision |
| --- | --- | --- |
| Reason given against a severe allergy or major interaction | None. The audit log can be purged | New table |
| "Not checked": typed by hand, no code, drug database down, checks switched off | None | New table |
| Where a quantity came from | Only on the card in PR #7327 | New table, one row for each drug |
| Which drug a renewal replaced | Only equal seconds in two rows; unclear when several are renewed at once | New table |
| Printed | `date_printed`, `dates_reprinted` | Existing |
| Faxed | `FaxClientLog` (prescription number, type RX) joined to `faxes.status` | Existing |

**One table, `drug_prescribing_fact`** (DDL kept with the private evidence, measured): `drug_id`, `demographic_no`, `fact_type`
(QUANTITY_SOURCE, NOT_CHECKED, WARNING, REPLACES; the database refuses others), `fact_code`, `severity`, `related_id` (the allergy or the
other drug), `shown_text`, `reason_code`, `reason_text`, `provider_no`, `created_at`, `lastUpdateUser`, `lastUpdateDate`. The name is
neutral, because the table outlives the module.

| Project rule for a new table | Where |
| --- | --- |
| Next free number, one file for ON and BC, never edited after a release | `DB/common/V1.0.59.93__drug_prescribing_fact.sql`; `DB/README.md:207`; `scripts/flyway-merge-order.txt` |
| Can run twice; has `lastUpdateUser` and `lastUpdateDate` | `docs/database-schema-management.md:37-40` |
| Physical contract regenerated for both provinces | `database/mysql/schema-contract/on.json`, `bc.json` |
| Reporting rights: one line, `reportable`, as `drugs` and `allergies` | `src/main/resources/db/reporting/carlos_report_grants.sql` |
| CDS export: ruling `DOCUMENT`, scope Reports, one registry entry, new hashes | `cds-export/source-catalogue.json`; model `CdsExportDataSummaryRegistry.java:505-511` |
| OSCAR 19 import lists | Nothing for a new table. A new **column** on `drugs` would need the lists, the export contract and its paths |
| Test clean-up, test `persistence.xml`, coverage record | `scripts/lib/owned-patient.js:37, 54` |
| Documentation | `docs/carlosrx/`, both migration READMEs, release notes |

## 7. Audit log

| Event | Entry of CARLOS Rx |
| --- | --- |
| Open Rx, allergies, profile | `read` with the patient |
| Save | `add prescription`, drug numbers |
| Replace | `represcribe`, old and new number |
| Stop, delete | Content `medication`, `drugId=N`, same transaction |
| Undo | One entry |
| Long-term, hide from chart, order | One entry each |
| Print | `print` or `reprint` |
| Fax | With the patient and the prescription number |
| Signature set or removed | One entry |
| Pharmacy link, add, edit, order | One entry each |
| Answer to a warning | Codes and row numbers only. The words stay in the fact |

Entries for writes are strict: if the entry fails, the action fails (`LogAction.java:241`). No entry holds a drug name or a reason.

## 8. For the owner to decide

1. May an unknown end date stay empty? It changes what charts and clinic reports show.
2. Is a reason required against a severe allergy or major interaction, and which reasons are offered?
3. May "printed" mean really printed? "1 Print(s)" after a save disappears.
4. Who may undo a stop, and for how long? I suggest: anyone with the right to stop, on the same day.
5. Charts that were merged: today the drugs of the old chart are listed but cannot be renewed or stopped (read). I suggest treating both as
   one patient: rights are checked on both charts, the old row keeps its chart number, the new row gets the open chart's.
6. Is one new table accepted?

## 9. Decided against

| Idea | Why not |
| --- | --- |
| Draft table, or browser storage | Unsigned health data at rest, on the server or on a shared computer |
| New columns on `drugs` | Export contract, import lists and every raw reader change. A side table touches none |
| Facts in `drugs.comment`, `drugReason`, a chart note or the audit log | Editable; exported as the indication; cannot be searched; can be purged |
| Rewriting a saved prescription | The paper may already be at the pharmacy |
| `RxManager` for the save | It needs legacy and has its own rules for copying and dates |
| Sharing the legacy draft | Breaks the rule of arrows |

## 10. Risks

| Risk | Guard |
| --- | --- |
| A reader breaks on the empty end date | One test per reader in 2.4 on MariaDB; step 3 only after step 2 |
| The save reads before it locks | Two-connection test on MariaDB |
| A legacy save in the same second is missed, because legacy does not lock the patient | One line in legacy's transaction takes the same lock; else the next check finds it |
| A new column, or a column nobody compared | Parity harness takes its column list from the database ([tests.md](tests.md) 4) |
| Hidden tie to legacy | Arrow test with a closed list that may only shrink |
| Undo brings back a wrong drug | Version, same day, and a duplicate check first |

## 11. New findings

1. After a save with an unclear end the receipt stays open, and `start` refuses that draft for ever (measured). `record` also does not check
   which attempt it closes (`RxSubmissionReceiptService.java:67-73`).
2. Seven shared DAOs reach legacy Rx through the export code, and the fax service reaches it through the chart note entity (measured).
3. Every imported drug is stored without an end date (`CdsMedicationPersister.java:136`). If it is marked current, the lab graph and the
   chart drug profile read the missing date and fail (`labValuesGraph.jsp:266`, `chartDrugProfile.jsp:203`; read). This is a fault today,
   not a new one.
4. Drugs of a merged chart are listed, but renew, stop and delete answer 403 (`RxDeleteRx2Action.java:521`, `RxRePrescribe2Action.java:980`;
   read; the test database has no merged chart).
5. `date_printed` has two meanings: the Rx page writes it at every save, REST at the first print (2.3).
6. `drugs.script_no` has no index (measured). A search by prescription number alone reads the whole table.
7. The pharmacy order faults in 2.3 (read).
8. REST refuses two stop reasons that the page offers: `doseChange` and `enteredInError` (`RxManagerImpl.java:70-74`).
9. `PharmacyManager.removePharmacy` has no caller and looks a pharmacy number up as a link number. Do not build on it.

## 12. Not checked

- The new Java does not exist. I tested the SQL, not a save through Hibernate.
- Merged charts and the empty end date were not tried in the running system.
- The importer in the `carlos-ctl` repository. I assume a table it does not know is left alone. That is also why there is no foreign key to
  `drugs`.
- The SQL that clinics wrote themselves.
- The allergy check without a DIN. The engine area decides when `regional_identifier` may be empty.
- The final code of PR #7327 and PR #7318.
- The live reports on output, profile, roles and safety (kept with the private evidence). I used their results only as quoted in the working notes.
