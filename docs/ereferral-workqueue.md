<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Ontario eReferral and eConsult workqueue

The workqueue lists the referrals and eConsults that partner systems send to CARLOS through its
FHIR address. This guide says where to find it, what it shows and what it does not do. It is for
clinic staff and for the administrator who connects a partner system.

The workqueue exists only on Ontario installs (`billregion=ON`). Elsewhere its pages answer 404 and
CARLOS shows no links to them.

## Who may open it

| Page | Where | Security object |
|---|---|---|
| Workqueue and details | **eReferral / eConsult Workqueue** on the consultation list, or Administration > Ontario SMART & eReferral | `_con` read, and access to the patient's chart |
| Send a message, convert, reconcile, revoke | The details page | `_con` write, and access to the patient's chart |
| Settings | Administration > Ontario SMART & eReferral > eReferral / eConsult Settings | `_admin.ereferral` |
| Partner applications and keys | Administration > Ontario SMART & eReferral > SMART-on-FHIR Clients & Keys | `_admin.smart` |

## Where referrals are created

CARLOS has no form of its own that creates a referral in this workqueue. An entry appears when a
partner system sends one.

- **New eReferrals** are created with the Ocean button on the consultation request form. It is
  there when `cme_js=ocean` is set in `carlos.properties`.
- **New eConsults** are created in OTNhub. A clinician opens it for one patient, from the
  **eConsult** box in the patient's eChart, and signs in with ONE ID. From ChartSpace, choose
  **Open legacy eChart** first. OTNhub opens only when all of these are set up:
  - on the settings page, **Enable Ontario eReferral / eConsult platform** and **Enable OntarioMD
    Contextual Launch (OTNhub)** are on;
  - on the same page, **OTNhub Contextual Launch URL (HTTPS)** holds the OTNhub address, and
    **Allowed Partner Origins (HTTPS, comma-separated)** includes it;
  - the clinic's ONE ID profile is active, with the gateway enabled
    ([ONE ID profile](oneid-identity-profile.md)).

## What the workqueue shows

- Open referrals, the last changed first, 50 to a page. A referral is open until it is completed
  or revoked, so a rejected one, and one that waits for a data correction, stay on the list.
- The patient's name, date of birth and chart number, from the CARLOS chart, on every row. They are
  also at the top of the details page and in the question asked before a referral is revoked. A
  dash stands for a value the chart does not have. Revoking erases the referral, not the chart, so
  a revoked referral still shows whose it was.
- **Show completed and revoked as well** adds the closed ones after the open ones.
- When there are more, the page says so and **Next page** leads to them. Every page continues after
  the last referral of the page before it, so a referral that did not change is never skipped,
  even when others change in the meantime. A referral that did change moves to the top of the
  first page.
- Only referrals of patients whose charts the user may open. The others are left out before the
  page is filled, so a page is short only at the end of the list.

`/ereferral/viewWorkqueue?demographicNo=<number>` shows the referrals of one patient.
