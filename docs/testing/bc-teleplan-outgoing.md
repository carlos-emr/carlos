# BC Teleplan submission tests

The Check CARLOS EMR workflow runs a 20-claim H2 test with the regular Java
suite. After the Ontario file check, it runs the BC test again with 10,000
fictional claims and checks the saved files in Python. The reference is the
[BC Ministry of Health Teleplan 4.8 specification](https://www2.gov.bc.ca/assets/gov/health/practitioner-pro/medical-services-plan/teleplan_specifications_version_48_-_full_manual.pdf),
sections 2.2.4–2.2.5 and 2.4–2.6.

## What the fixture tests

The Java test inserts mapped invoices, detail rows and notes into H2, then
flushes and clears the persistence context. It uses the production invoice
selection and detail queries, TeleplanFileWriter and TeleplanSubmission.
The writer reads the invoice, claim, form and note rows under locks in the
publishing transaction. The H2 fixture uses these same DAO methods inside
its rollback transaction. Simulation uses ordinary reads.
It writes files locally without committing a submission or contacting MSP.

| Large run | Expected |
|---|---:|
| Invoices, including 1,000 with two eligible lines | 13,000 |
| Detail rows | 16,000 |
| Excluded lines on billed, deleted, private or other-provider invoices | 4,000 |
| Billed or deleted lines on otherwise eligible invoices | 2,000 |
| VS1 headers | 10 |
| C02 claims, including 1,400 reciprocal, 400 Pay Patient, 200 WC and 1,000 ICBC | 10,000 |
| N01 notes | 2,000 |
| Total billed cents | 613,325,000 |

Each practitioner has one batch of 1,201 records, below the 9,000-record
transmission limit. The series starts at 9999998 and wraps to 0000001.
For a single provider, generation takes complete invoices in invoice number
order. The header, all claim records and every note count toward the limit.
If the next invoice would exceed the limit, the page prompts the operator to
create another report for the same provider. Only the invoices in the saved
file are marked billed. Selecting multiple providers above the limit still
stops generation. Select one provider at a time to work through the backlog.

One boundary test keeps an invoice with its note for the next report when
only one record fits. Another generates a single invoice with 8,999 claims
and one VS1 header. An extra N01 on that invoice makes it too large for any
one batch, so generation stops and requests invoice review.
The Java test matches every P54 folio to an eligible stored line exactly once.
It checks complete records, validation messages and submission totals.
The Python check independently parses each file by byte position, checks
CRLF endings, sequences across files, unique folios, amounts and note
pairing, and rejects 18 deliberate mutations made only in memory.
Seven additional tests exercise missing, extra, linked and truncated batches,
duplicate folios across files and 17 more field changes. They use temporary
copies and check that each corruption fails for the expected reason.

The Pay Patient examples include 200 blank registrations that use the stored BC
PHN and 200 newborns using suffix 66. The 200 WC registrations require suffix 00.
The byte checker rejects a left-padded BC PHN and both incorrect suffixes.
A nonzero ICBC claim number must pass the P62 format and check digit tests
before it can be exported. An unused P62, including a whitespace-only value,
is sent as eight zeroes. Preview links an invalid line for correction
and gives its unused sequence number to the next valid line.
The writer folds accents and turns typographic apostrophes into the plain one
before padding the name check (P16), reciprocal names and addresses, worker
names, short comments and MSP notes. The saved chart stays unchanged. The name
check keeps the apostrophe of a surname such as O'Neil; the writer puts it back
where a stored claim holds a backslash.
In WorkSafeBC report texts each accented letter becomes a plain one, a
typographic apostrophe becomes the plain one and each line break becomes one
space, before a text is measured or cut to its field. Any other character
outside plain ASCII is sent as a question mark. This includes fractions and
raised digits: 10⁹ must not arrive as 109.
The writer checks printable ASCII and the byte widths of VS1, C02 and N01
records. If a claim or its note cannot be encoded, simulation links the
claim for correction and skips the entire service without using a sequence.
The row names the invoice, the Local ID and the patient of the skipped claim,
because it stands under the row of the claim before it.
Generation stops before publishing any part of the batch and names the invoice
to correct.

A claim for another insurer sends zeros in place of the BC health number, so
P102 is the only number that names the patient. Simulation and the claim
report show `C02:P102` when a claim names an insurer but holds no registration
number. A reprocessed claim follows the card type of the chart. When the chart has
no card type, the claim keeps its insurer and its number, unless the chart holds
another number or a valid BC health number. Then it becomes a BC claim. When the
chart names another insurer and has no number, the claim keeps the number it was
billed with for that insurer. Without one, CARLOS does not send the claim again:
Adjust Bill refuses it, and Bill Status names the invoice and saves the others.

A resubmitted ICBC claim waits under claim status `O`, like an MSP claim, and its
invoice stays an ICBC one. Claim status `I` comes only from older versions, which set
corrected ICBC claims aside. No file takes such a claim. Bill Status lists it as UNSENT
under Not Submitted, and only a user who resubmits it puts it in the next file.

A resubmitted WorkSafeBC claim waits under claim status `O` too, and its invoice stays a
WorkSafeBC one. Only a user who picks "Bill MSP" sends the claim to MSP. Resubmitting opens a
form that an older version closed, as the correction page does. The claim must have one form
for its patient, invoice and service code, and no other claim of the invoice may be waiting.
Resubmitting also writes the health number of the chart to the form, as the correction page does,
because the clinic can have corrected the chart after a refusal. The claim needs a valid BC health
number there and dependent number 00. Otherwise Adjust Bill refuses the claim, and Bill Status names
the invoice and saves the others, because one such claim stops the whole file. Neither page checks
the report itself. Simulation links a claim with an incomplete report to the correction page.

WorkSafeBC forms must belong to the patient on the claim. The writer
checks the chart PHN against any populated form and claim identifiers and
uses the same P102 in the preview and the file. When a report is required,
a blank or missing report type or clinical entry, or a missing prior-problems
value, produces a correction link in simulation and stops generation. An explicitly
empty problem still produces the “Intentionally left blank” note. Fee-only
claims do not require report notes. A form saved through correction can
carry the PHN with its chart version. Only a matching version is accepted
and the transmitted WC registration still ends in 00. Reports exceeding
the two 400-character clinical notes stop before export. The original
clinical entry stays on file for review.

The correction page and save both follow the linked form, including a
form created before its invoice number was set. Without an explicit link,
a single report can be corrected, or the unique open report alongside
closed history. Conflicting patient or invoice identifiers, ambiguous
forms and a changed link require review. A refused save leaves the
claim open and adds no history. Playwright changes the link between
display and settlement and checks that the older report stays closed.
It also tries to reuse the extra fee as the primary fee. The correction
must return HTTP 409 and leave the claim open. A distinct replacement
must reach both the claim and the report, preserving the original amount
and the extra fee.
The correction renders the PHN, area code, city and postal code as
read-only text. A missing, blank or overlong name, address, city or postal
code on the chart preserves the corresponding saved value on the form.
ICD-9, body part and nature of injury remain editable.
Settling the report preserves those codes, its middle initial and the
additional fee code omitted from the page. Corrections save the service
date and ICD-9 code on both the form and the selected claim in one
transaction. Preview and export read the claim's P30 and P36 values.

The PHN and ICBC number are worked examples from sections 1.14.2 and 1.14.5.
The fee combinations and amounts are artificial, including a 999-unit
boundary case. These tests exercise selection and formatting. They cannot
establish fee eligibility or MSP acceptance. Never submit these files.

## Reproduce the large run

Use JDK 25, Maven, Python 3 and the standard H2 test configuration. From the
repository root with a fresh build directory, run the following commands.

```sh
BC_TELEPLAN_SYNTHETIC_LARGE=true mvn -B -ntp test \
  -Dtest=BcTeleplanOutgoingSyntheticIntegrationTest -Dtest.forkCount=1 \
  -Dmaven.test.redirectTestOutputToFile=true -Dtest.reportsDirectory=target/bc-teleplan-reports
python3 scripts/check_bc_teleplan_synthetic.py
python3 scripts/test_bc_teleplan_synthetic.py
```

CI reuses compiled classes with `surefire:test`. Large runs require a fresh
`target/bc-teleplan-synthetic` directory so stale files cannot pass the check.
The Python checker accepts only the ten expected fixture files there.
Keep these files and the separate SQL logs under `target/bc-teleplan-reports`
out of version control, caches and uploaded artifacts. The smoke test uses
a temporary directory.

## Verify the browser report

Run `node scripts/billing-bc-teleplan-file-playwright-checks.js` on an isolated
BC installation. Use the repository’s Playwright
harness settings and point `HOME_DIR` at the server’s Teleplan output directory.
Run this check alone because the batch counter and sequence are clinic-wide.

The check uses two ordinary MSP claims, a Pay Patient newborn and a WC claim.
It checks a conflicting newborn suffix, a WC registration with a different
check-digit-valid PHN and a P62 number with a bad check digit (LU005214).
Each simulation must link to the affected
claim for correction and leave the other three visible. Generation must return
HTTP 400 without creating files, changing bill status, advancing the sequence
or recording a batch, submission link or log entry.

After correction, the four claims total $79.50. The check compares the displayed
health numbers and local IDs with the expected values, reads the generated C02
fields and downloads the saved batch. A second simulation must omit all four.
The check restores the original sequence and removes its files and rows.
It never sends the batch to MSP.

The separate two-claim example below shows the Ministry’s sample PHN with
the newborn suffix 66 and the WC suffix 00. Local ID identifies the claim used
for correction. The file carries its own sequence in P04.

![BC Teleplan simulation with two fictional claims totalling $54.50](../images/issue-6937/bc-teleplan-preview.png)

Repeat the file workflow with the `legacy-teleplan` profile to simulate an
upgrade where the clinic left `NEW_BC_TELEPLAN=no` in its properties. Both
installations must display Simulate Submission File, Generate Teleplan File,
Manage Teleplan and Upload Remittance Files. The profile runs the same tests
against the same writer. A saved group report bookmark opens the Activity List.
The scoped test also checks downloads of historical shared files.

Before the first generation after a group export, synchronize the sequence
with MSP through Manage Teleplan. The MariaDB tests cover a missing counter
with existing C02 history without making a network request. A second
connection tests invoice, claim and form locks after rendering and again
after a forced rollback. Another test submits a WorkSafeBC correction and
checks the saved form, preview, and the fee code, billed amount, units,
date and diagnosis in the file. H2 checks that a claim with a null
appointment number is exportable and retains that null in the database.

## Recovering an interrupted publication

Keep the output directory and its private `.carlos-bc-teleplan` journal
together on one filesystem. When hard links are unavailable, the writer
forces a complete private copy before renaming it into place. A failed copy
can leave temporary bytes only inside the journal. Recovery checks the
committed activity ID and filenames before completing or removing files.
If the files have changed or the activity evidence conflicts, preserve them
for reconciliation. Never delete the journal to force a retry.

Before reverting to a version with the old group exporter, reconcile any
pending journal with the current writer under the generation lock. The
older reader cannot parse timestamped filenames even though both use
version 2. Check the Activity List, actual files, invoice statuses and last
sequence before permitting another submission. Do not send any batch until
the outcome of the first attempt is known.

## Checking a transferred payee

Run `node scripts/billing-bc-remittance-upload-playwright-checks.js` on
the default BC installation. The S00 from the previous data centre shares
a numeric office folio with a local S03 refusal. Both remittance pages
must display the transferred folio as plain text. Only the local refusal
should link to the bill correction form. The local claim keeps its refusal
status and the billed export excludes the transferred detail.

## Checking returned refusals

The BC Flyway tests also import synthetic C12 replies. A refusal belongs to a
local claim only if its folio, payee and practitioner match. A renamed file
must leave a corrected claim alone. Separate pre-edit explanations on one
submission remain available. A reused sequence at a different originating
centre still identifies a distinct claim.

Exports record the transmitted sequence (P04) and office folio (P54)
on each C02 log entry. When older entries lack these values, the importer
reads them from the stored C02. A delayed refusal for an earlier submission
leaves the newer claim billed. History records the sequence on the incoming
C12 or S01 through S04, including leading zeros and sequence rollover.

The staged filename is locked before the first header lookup. A second
processor of the same file gets HTTP 409 while the first transaction is
open, even for a file containing only S21 summaries and S23/S24 adjustments.
Reprocessing it after commit preserves the original split summaries once.

The importer reads each payment and payee’s saved S21 IDs once, before
adding any headers for that group. Older imports could put two groups of
S23/S24 adjustments under a single S21. If the file contains more split
summaries than were stored for an existing group, the whole file rolls
back with HTTP 409. Compare all summaries and adjustments with the original
remittance before retrying.

The importer also locks adjustments by payment date and payee across files.
A matching S23 or S24 in another file causes HTTP 409 and rolls back the
entire import. The check compares the data centre, sequence, MSP control
number, record type, adjustment code and identifier. For older rows that
lack a payee, it uses the payee on the parent S21.

The mixed-file rollback test writes a valid C12 and its receipt before
a second C12 causes a conflict. It checks both receipt IDs directly after
rollback, along with both refusal rows, the payment, header and history
for every folio in the file.

Before a new rejection, the importer compares the matching C02 with the
latest C02 logged for the local claim. Log IDs order the transmissions
even across sequence rollover. A later N01 note does not supersede a C02.
A delayed first refusal for an older transmission stops for review and
leaves the newer submission unchanged. When no C02 was archived, the
legacy receipt rules below still apply.

A WorkSafeBC report has four C02 records on one folio. The importer checks
the billed service, intervening W notes and zero-dollar continuations
19333, 19334 and 19335 in transmission order, including sequence rollover.
A reply to any of these C02 records can reject the claim once. Each receipt
still references its own C02. Later replies for that report preserve a
subsequent correction. The MariaDB tests generate the actual report, import
the billed line with an unrelated payment, and exercise a continuation
arriving first, a resubmission, a damaged note and a sequence gap.

One two-connection test starts an S21 read before a competing upload
commits a refusal on a settled claim. At `READ COMMITTED`, the waiting
upload sees the current receipts after locking the claim, suppresses the
duplicate and keeps a second explanation.

A second test overlaps two uploads for a folio with no local claim. The
importer takes a MariaDB named lock for each distinct folio on the writing
connection and holds it until commit or rollback. A competing upload for
the same folio returns HTTP 409 and rolls back the whole file. After the
first upload finishes, check the reconciliation list and the claim history.
Do not resubmit posted payments. A refusal-only retry keeps two distinct
explanations and two receipts without creating local claim history.

The mixed-file test gives two uploads the same S21, C12 and S02 records.
Even under a fresh filename, an already recorded detail stops the entire
import with HTTP 409. The original $0.50 payment and its history remain
the only entries, leaving $9.50 owing on the $10 claim. Check the payment
date, data centre, record type, sequence, MSP control number, payee,
practitioner and office folio. A changed amount or explanation with the
same identifiers requires reconciliation before further processing.

Each upload runs in one database transaction. The importer records the C12
row ID and the matching outbound log ID in `teleplan_response_log` without
copying the claim. Without a matching log, identical refusals are treated
as replays. If multiple C02 submissions match all the C12 identifiers, an
extra explanation can still belong to the older submission. This ambiguity
and an eligible legacy refusal without evidence of a completed rejection
both return HTTP 409. No payment header, detail, status change, receipt or
history entry from that attempt commits.

Local edits normally archive the greatest available sequence. When that
sequence matches a legacy C12 with neither a receipt nor an archived
rejection, a local edit to rejected status leaves the sequence blank.
Reopening the claim and replaying that C12 must still return HTTP 409.
The check still applies if the payee or practitioner changes and a
payment on the same folio supplies that sequence. The Invoice List
continues to show the greatest sequence.

Reprocessing locks the invoice before its claim. The edit, any adjustment
and the history row commit together for each line. If archiving fails,
the claim and invoice must retain their previous values.

Check the submission and claim history before retrying. The original staged
file stays in the document directory. Use a fresh filename for a corrected
upload only after confirming that it contains no posted payments. The BC
Flyway test checks that records before and after a conflict import once on
retry.

The upload requires billing administration write access. An existing filename
also returns HTTP 409 and leaves the original file untouched. A stored
file can predate a failed or interrupted import. Check the payment details,
adjustments, receipts and claim history against the original remittance
before choosing another name. If posting is uncertain, reconcile first. The C12 replay,
payment detail and adjustment checks also cover renamed files. Payment summaries
still use the original filename, payment date, payee and occurrence.
