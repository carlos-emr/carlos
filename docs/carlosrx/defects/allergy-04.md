# Allergies: locum and psychiatrist roles can prescribe but see no allergies and get no allergy check

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 13](README.md#repair-13). Text checked by a second reader.

## What happens
The two roles "locum" and "psychiatrist" come with the right to prescribe, but without the right to see allergies. A locum who opens Rx sees no allergy list and no word that one is withheld. Every drug card says "Allergy check unavailable. Review the patient's allergies before prescribing.", but the allergy page refuses to open. The older chart leaves the allergy box out without a word, which looks like a patient without allergies. The prescription is saved without a question: on a test installation a locum saved amoxicillin for a FAKE patient with a severe penicillin allergy.

## Steps to reproduce
1. On a new installation create a login whose only role is "locum".
2. As a doctor, record a penicillin allergy with severity Severe for a FAKE patient.
3. Log in as the locum and open Rx for this patient. There is no "Active Allergies" block on the left.
4. Add AMOXICILLIN 500MG CAPSULE and RAMIPRIL 10MG. Both cards show the same "Allergy check unavailable" line.
5. Press "Save". The prescription is stored.
6. Open the allergy page: "Security Exception" (HTTP 403). Open the older chart: no allergy box.
7. Control: with the role "doctor" the list shows the allergy, amoxicillin gives the red line and ramipril gives none.

## Expected
Who may prescribe sees the allergies and gets the check. Where a clinic takes the right away on purpose, Rx and the charts say that allergies are hidden from this user. Chartspace already does this ("You do not have access to this section").

## Actual
As above. "psychiatrist" has the same rights in the shipped role data; it was not tried with a login.

## Cause
In the role data of both provinces only "doctor" has `_allergy`, while all three roles have `_rx`. No later migration corrects it. Ontario (doctor `_allergy`, locum `_rx`, psychiatrist `_rx`):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L36047
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L36190
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L36259

British Columbia:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/bc/V1.0.2__bc_data.sql#L41265
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/bc/V1.0.2__bc_data.sql#L41408
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/bc/V1.0.2__bc_data.sql#L41477

Without the right, the list beside the medications and the box of the older chart are left out without a line of text:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L88-L89
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayAllergy2Action.java#L58-L59

## Acceptance criteria
- [ ] A new migration for both provinces gives `locum` and `psychiatrist` the `_allergy` right, on new and on updated installations. It keeps a row that a clinic has set itself (`INSERT IGNORE`, as in the Ontario migration `V1.0.6__restore_reporting_privilege.sql`).
- [ ] A user with `_rx` but without `_allergy` sees in Rx and in the older chart that allergies are hidden from them. The text does not say which allergies, or whether there are any.
- [ ] Unchanged: roles without `_rx` do not get the right through this migration.
- [ ] A test reads the migrated role data of both provinces and fails when a role has `_rx` but not `_allergy`. (`CdsTransferPermissionSeedMariaDbIntegrationTest` tests such rows today. It also expects exactly 537 rows for Ontario, a number that changes with the migration.)
- [ ] `scripts/allergy-rx-alert-playwright-checks.js` gets a case with a locum login: list visible, red line on amoxicillin.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data ("locum"; "psychiatrist" was read in the role data).
- Also on `develop` at `01eeb01d95`: yes, the role data of both provinces is unchanged and no later migration grants the right.
- Related: #7336 (changes of rights must not silently hide clinical data; a limited or failed view must never imply "none known"), #6915 (umbrella for prescriptions). That a prescription is saved without a question while the check is unavailable is reported separately.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a role that may prescribe can also read allergies, and missing access is shown as a message with its own look, not as an empty list.
