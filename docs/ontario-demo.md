<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Ontario synthetic family practice for release/2026.08

A fresh development database uses this fictional Hamilton practice. The Debian installer offers it for **Ontario** and **Other** when you explicitly request demo data. The charts represent **31 August 2026**. The application calculates the header age from the current clock. Interpret encounters using the patient's age on the recorded date.

## Start a development practice

Follow the [devcontainer guide](../.devcontainer/README.md) for local configuration and WAR deployment. The MariaDB image generates the practice at build time. No host Python installation is required. Use fresh volumes and one stack at a time because the repository fixes container names and host ports. From the repository root, start the development services.

```sh
docker compose -p ontario-training -f .devcontainer/docker-compose.yml up -d --build
docker compose -p ontario-training -f .devcontainer/docker-compose.yml exec -T carlos \
  sh /workspace/.devcontainer/development/setup/seed_data.sh
```

The initializer loads `carlos` and leaves `carlos_test` empty. Keep the generated `ontario-training` volume with its database. Rebuilding preserves existing databases and uploads. To try a different release, use a new Compose project with fresh volumes. The old snapshot remains available for regression tests via `CARLOS_DEMO_PROFILE=legacy` before first initialization.

## Install with Debian

On an isolated training server, choose **yes** at the demonstration dataset prompt. The default is **no**. After installation you can also run `sudo carlos-ctl demo-data` on an empty migrated database. A completed load has a marker. Repeating the command skips the SQL and restores missing packaged documents without overwriting uploads. Upgrades do not replace old charts. BC keeps its original dataset and separate documents.

Both builds run `clinic.py --split`. The first file adds the practice and histories. CARLOS links providers and installs its native Rich Text Letter (RTL). The second file resolves the installed editor and writes referrals. The Debian build checks both files against the additive import rules. The pinned CLI reads the Ontario-only file named `demo-name-sanitization-on.sql` after RTL setup. This filename is retained for compatibility and carries the generated referral SQL. Ontario names already have fictional prefixes. The package includes the generator under `/usr/share/carlos-emr/demo/scripts/ontario-clinic/`.

If setup fails between stages, read the first SQL error and start again on a fresh disposable database. Never bypass the empty-database or migration checks. The split load commits the core before the editor updates.

Keep the stack private. The dataset contains no credentials. The generator sends no email, fax, billing claims or external referrals. An outgoing letter is a saved eForm and completed consultation with simulated dispatch. Incoming reports are one-page PDF files.

## Build a standalone export

Run from a CARLOS checkout or the installed demo source directory with Python 3.11 or newer. Use a fresh output directory. Keep the reports, SQL and license together. The single-file export requires the native editor to be installed first and saves the clinic and referrals in one transaction.

```sh
python3 -m venv /tmp/ontario-venv
. /tmp/ontario-venv/bin/activate
python -m pip install -r scripts/ontario-clinic/requirements.txt
python scripts/ontario-clinic/test_clinic.py
export ONTARIO_DEMO_DIR="$(mktemp -d)"
python scripts/ontario-clinic/clinic.py "$ONTARIO_DEMO_DIR"
```

## Prior history and referrals

At intake the doctor distinguishes reported history from outside records. ID 1 has a prior chart summary dated 17 May 2022, received and reviewed on 25 July 2023. The chest film reviewed in January 2024 accompanies the March 2025 respirology letter. ID 2 has a birth summary dated 13 January 2026, reviewed at the 15 January newborn visit. Its pending hearing and metabolic screening items are resolved in the subsequent notes. ID 3 has reported history without an outside chart. Earlier events never create appointments before the practice accepted the patient.

For respirology, cardiology, orthopaedics and paediatrics, open the narrative referral in the native **Rich Text Letter** editor. The template uses the release's modernization, attachment and provider-field SQL updates. The database uses its own installed template when saving these simulated referrals, including older correspondence. Skin, eye and hearing referrals use a focused eForm. Every completed request has a type E consultation attachment. The specialist reply belongs in the patient's incoming documents and is reviewed at a later visit. It is never attached to the original outgoing request.

See the [review and defect record](ontario-demo-review.md) for findings, fixes and remaining limitations.

## How the charts were constructed

1. Generate sequential chart numbers, invented birth dates and sex fields locally. The first two patients are authored together. Ten adults follow to establish potential guardians. A seeded random sequence samples the remaining age groups from two to 94 years. These weights are illustrative. Every name has a FAKE label. Addresses are invented, phone numbers and email addresses use test values, and health card numbers are blank.
2. Start with ID 1. A print shop worker registered on 25 July 2023. Trace the cough through chest imaging, recurrence, respirology letter, reply and review. A later prevention visit leads to an LDL result. In the local CARLOS UI, save the historical flu dose and sign the telephone follow-up. Reconcile the entry timestamps with the synthetic story when encoding the fixture. Check the actual eForm, prevention dates, lab popup and chart notes. The provider's physician reporting role is required for visibility in this chart.
3. Follow ID 2 from newborn weight loss through regained birth weight, hearing evaluation and routine growth visits. Check that the referral precedes the specialist response and that the two-, four- and six-month visits carry three, three and one vaccine entries respectively. ID 1 and ID 2 link to one another as father and son.
4. For subsequent patients, the generator uses a repeatable random sequence per demographic. It selects tenure, a primary provider, personal and family history, conditions, visit frequency, vitals and a recent problem. It checks the timeline before emitting each chart in numeric order. Screening, medication, vaccine, lab and consultation records depend on the scenario. The younger patients have adult contact links with age gaps of 23 to 40 years at birth. The first pair is authored separately.
5. Use database inserts for historical dates, structured records and repeatable bulk creation. Associate clinical notes with appointments, patient profiles with system issues, reports with document links and typed results with HL7 messages and routing. Verify the loaded database independently and check selected examples in the browser. The generator uses a finite library of shared clinical scenarios. It does not model every illness, vaccine received before registration or guideline exception. This is simulated test data, not a validated clinical decision aid.

## Verify the installation

The audit checks chart ownership and dates, profile links, appointment collisions, both directions of each relationship, referral text, native lab values and the text of every PDF. Run it only on a matching disposable synthetic database and its generated documents. The exported data includes chart contents.

For verification alone, use a fresh Python 3.11 or newer environment with the PDF reader. This keeps the report generator and its image libraries out of the audit environment. The standalone export instructions above already install the reader. If you used an earlier checkout, reinstall the updated requirements before running the audit again.

```sh
python3 -m venv /tmp/ontario-audit
. /tmp/ontario-audit/bin/activate
python -m pip install -r scripts/ontario-clinic/requirements-audit.txt
check_dir="$(mktemp -d)"
docker compose -p ontario-training -f .devcontainer/docker-compose.yml exec -T db sh -c \
  'MYSQL_PWD="${MARIADB_ROOT_PASSWORD:-$MYSQL_ROOT_PASSWORD}" mariadb -uroot -N carlos' \
  < scripts/ontario-clinic/audit.sql > "$check_dir/audit.tsv"
docker compose -p ontario-training -f .devcontainer/docker-compose.yml cp \
  carlos:/var/lib/CarlosDocument/carlos/document "$check_dir/reports"
python scripts/ontario-clinic/audit.py "$check_dir/reports" < "$check_dir/audit.tsv"
```

Expected full build totals are 3,000 patients, 31,097 appointments, 17,321 prevention records, 1,110 directed family contacts, 3,651 documents (including 602 prior records), 1,154 completed referrals (640 Rich Text Letters and 514 focused forms) and 912 typed laboratory reports. The documents include imaging, specialist responses, screening results and laboratory copies. Do not add the lab and PDF counts to calculate unique tests.

After the normal project npm installation and first login, run `node scripts/ontario-clinic/browser.js` with the repository Playwright harness variables `BASE_URL`, `CHROME_PATH`, `TEST_USER`, `TEST_PASSWORD` and `TEST_PIN` configured for the local development service. It samples IDs 1, 2, 3, 5, 17, 21, 23 and 3000. It is separate from the all-chart audit. No outbound delivery is tested.

## Sources and licensing

[AGPL-3.0-or-later](../LICENSES/AGPL-3.0-or-later.txt) covers the original Ontario generator, `clinic-header.sql`, generated `clinic.sql` and `referrals.sql`, `audit.sql`, tests, supporting scripts, documentation and synthetic PDF reports. Each build writes the license text and a `REUSE.toml` file alongside the SQL and reports. Keep those notices, the matching source and build instructions with the dataset. If you modify the AGPL program and users interact with that version over a network, prominently offer those users its Corresponding Source at no charge as required by section 13.

The generator creates all chart data independently. It reads no legacy roster, patient files, reports or template migrations. ReportLab generates the PDFs and pypdf reads them for verification. Table and field names, clinical codes, provider and program identifiers, lab message fields and eForm input names are used for compatibility with CARLOS.

The [GPL-3.0-or-later](https://www.gnu.org/licenses/gpl-3.0.html) components stay separate. The inherited devcontainer guide and setup scripts retain the Magenta Health and CARLOS notices, including for their Ontario changes. The release's March, June and September 2026 Rich Text Letter updates supply the editor at installation time. The generated data package contains no copy of these scripts or the editor HTML. A database export after installation can include native template HTML in saved forms. Preserve its upstream notices and terms if redistributing such an export. Third-party dependencies keep their own licenses.
