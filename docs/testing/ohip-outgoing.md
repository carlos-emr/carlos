# CARLOS EMR Ontario solo physician outgoing file checks

The validator reads V03 health encounter files offline. It has no CARLOS, database,
third-party Python or network dependency. Use Python 3.10 or later.

## Local use

Keep originals inside the approved clinic environment. Use a private directory
of read-only copies outside source control and file synchronization. Copy only
`scripts/ohip_outgoing.py` to the offline computer. Keep reports local too.
Even counts, error frequencies and financial totals can identify a practice.

```sh
python3 -I scripts/ohip_outgoing.py /private/outgoing-copies
python3 -I scripts/ohip_outgoing.py /private/outgoing-copies/HC999997.001 --local-details --check-name
python3 -I scripts/ohip_outgoing.py /private/outgoing-copies --structure-only --local-totals
```

* The default applies v6.2 solo physician checks. A single file is always examined.
  A directory scan recurses into ordinary directories and selects non-HTML files
  starting with HEB or bearing an OSCAR-style solo filename. Renamed files with
  a damaged opening tag may therefore need an explicit single-file check.
  Do not point the tool at a general-purpose folder. Use stable copies only.
* Identical copies contribute to accepted counts and cents only once.
  `--check-name` checks every filename for the original capitalized name pattern,
  month letter A–L, six-digit provider matching the batch and three-digit sequence.
  An invalid name is reported even if another copy passes. The processing
  cycle and uniqueness within a historical submission require external context.
* JSON contains fixed issue labels and counts. `issues_by_file` counts affected
  files once per issue. Accepted records and optional cents include only files
  that pass the selected profile. No path, raw field, code, file hash or excerpt
  is printed. `--local-details` adds up to 100 one-based record and column
  locations for one file. Record zero denotes file-level findings. A service
  dependency points to the service code that triggered the requirement.
* Exit 0 means at least one file passed and none required review. Exit 1 covers
  review findings, no candidates, unreadable files and files over 32 MiB.
  Exit 2 signals command-line misuse. `--structure-only` relaxes the clinical
  field rules, EOF marker, operator and line ending checks for archive inventory.
  It still verifies record order, sizes, basic fields and trailer counts.
* The tool never edits a file. A finding calls for review. Never repair or
  submit a file solely on the strength of this tool.

## What is checked

The reference is the Ontario Ministry of Health
[Interface to Health Care Systems Technical Specifications v6.2, chapter 4](https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf#page=12)
(April 2023, PDF SHA-256
`549033700d20e3a5c083d5652fc4fe87580371bac8646f8617d9a355bb73f8a7`).
The database test uses CARLOS 2026 entities. The file specification has its own version.

| Reference | Coverage |
|---|---|
| §§4.1–4.7 | Printable uppercase ASCII, 79-byte records, CR or CRLF, terminal Ctrl-Z or Ctrl-D, solo HEB, HEH, immediate RMB HER, one or more HET and exactly one HEE per batch |
| §§4.6–4.7 | Identity, versions, birth and admission dates, payer, referral and facility fields, manual review, location, reserved spaces, RMB names and registration, numeric sex and province format |
| §§4.7, 4.9–4.11 | Both item slots, service syntax, diagnostic presence and format, service dates, fees in cents, divisibility, 01–99 units, B/C exceptions, referral, master and admission requirements |
| §§4.13–4.17 | Location codes and selected relationships, health number MOD 10, payment combinations, WCB prefix exclusions |

HEE counts HEH, HER and HET **records**. Two services on one HET increase
the service count by two and the T count by one. Submitted fees are already line totals.
The §4.10 lists use the explicit Yes cells on pages 40–63. H985A repeats,
H100A has an ambiguous referral cell, and T---A is a wildcard.
§4.7 excludes prefix U even though §4.9 mentions some U codes. The format
check follows §4.7. Category-specific exceptions may need manual review.

An HCPP header with all identity fields blank is counted as a possible
non-patient claim. Confirm its eligibility independently. A missing version
is flagged for review on patient HCP/WCB claims. Reserved OOC content is flagged
because authorization cannot be inferred. These checks cannot verify an active
health card, registration, specialty, province-specific numbering, clinical
eligibility, a complete diagnosis catalogue, all conditional SLI rules,
prior authorization, current price, rate changes, timeliness or Ministry acceptance.
Laboratory, group and institutional submissions are outside this profile.
This tool cannot detect a missing database invoice just by examining a file.

## Reproduce the synthetic CI check

Use a clean CARLOS development checkout with JDK 25, Maven, Python and
the standard H2 test configuration. Run the following from its root.

```sh
python3 scripts/test_ohip_outgoing.py
OHIP_SYNTHETIC_LARGE=true mvn -B -ntp test \
  -Dtest=OhipOutgoingSyntheticIntegrationTest -Dtest.forkCount=1 \
  -Dmaven.test.redirectTestOutputToFile=true -Dtest.reportsDirectory=target/ohip-reports
python3 scripts/check_ohip_synthetic.py
```

The Java test requires a fresh `target/ohip-synthetic` path for each large
run. Use a fresh build directory for a repeat. Without the environment flag
it runs a 20-claim smoke case and uses only a JUnit temporary directory.
The existing Check Carlos EMR workflow reuses compiled H2 tests through
`surefire:test` and runs the independent parser in the dev container.

The test persists real mapped batch, claim and item rows in a rolled-back
transaction. It flushes and clears persistence state before the production
DAOs and writer read it. Chart, site and fee catalogue lookups are mocked.
The health number is the Ministry's MOD 10 worked example. Amounts and
encounter combinations are artificial test inputs. Never submit these files.

| Large run | Expected |
|---|---:|
| H2 billing headers | 13,000 |
| H2 billing items | 18,000 |
| Open PAT and OCF exclusions | 2,000 |
| Deleted or previously billed header exclusions | 1,000 |
| Deleted or settled items on otherwise eligible claims | 2,000 |
| Files and batches | 10 |
| Exported claims including 1,000 incentives | 10,000 |
| Reciprocal headers | 1,000 |
| Item records | 13,000 |
| Submitted cents | 69,331,000 |

Java compares every expected record, including account IDs, each detail
and the trailer, and checks the amount. Python re-parses the raw disk bytes,
reconciles counts and cents and injects a one-byte trailer error in every batch in memory.
It also checks that simulated private program, card, service code, diagnosis
and reciprocal sex errors are detected.
Any unexpected finding, missing output, amount discrepancy or undetected
mutation fails the job. The CI step never uploads these files or SQL logs.

Two current differences are visible as GitHub warnings. The writer leaves
HEB columns 20–25 as six spaces (§4.7 specifies zeros) and omits the terminal
marker (§4.2). The standalone validator fails these files in its default
profile. Only the synthetic CI check recognizes these two precise differences,
checks an in-memory copy with standard framing, and requires that copy to pass.
The check accepts future fixes to either difference. No live writer behaviour
is changed by this test. There is no clinic input, transmission, database
migration or historical replay in this workflow.

## Comparing the fixture with OSCAR 19

An isolated comparison used [OSCAR 19 build 5040](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/)
and CARLOS `release/2026.08` at `e4ffd7c628`. It exercised each version's
claim writer and billing DAOs on H2 using the same fictional fixture plan.
This was a headless experiment outside CI. It did not exercise the browser,
a production installation, finalizing billed statuses or any transmission.

Keep the requested date range separate from the set of claims selected.
With both dates set to the same day, CARLOS selected the 1,000 eligible
claims for that day. OSCAR 19 wrote only a batch header and trailer.
The OSCAR 19 query used an exclusive lower bound when both dates were present.
In a second run, moving only the OSCAR start back one day selected the
same accounts. All ten corresponding outgoing files then matched byte for
byte, including the two framing differences described above. No line endings
or identifiers were rewritten for this comparison.

[Investigation #7204](https://github.com/carlos-emr/carlos/issues/7204)
tracks confirmation of the intended date convention at the UI boundary.
Do not silently shift dates in a replay. File equivalence also does not imply
identical validation messages. A smaller control run showed OSCAR 19 reporting
health number warnings on the synthetic incentive claims with blank identities.
