<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (C) 2026 CARLOS Contributors
-->

# Demo data files

These test documents serve the legacy development profile and the BC Debian demo.
The [Ontario practice](../../../docs/ontario-demo.md) generates its own reports.

- `documents/` holds lab report PDFs. A PDF cannot carry a comment header, so their notice is here:
  Copyright (c) 2025. Magenta Health. All Rights Reserved. GPL-3.0-or-later.
- `hrm/` holds fictitious HRM report XML files. Each carries its own header.

## Material from other organizations

The Magenta Health notice does not cover material from others that four of the PDFs reproduce, such as report designs,
letters, logos, accreditation marks and signatures:

| File | Organizations shown |
|---|---|
| `AMEND-LIFELABS__TEST_LabReport.pdf` | Klinrisk |
| `TEST__FEP_LabReport.pdf` | Keel Digital Wellness, LifeLabs, Vector Health Laboratories, Accreditation Canada |
| `TEST__TEST6_LabReport.pdf` | BC Cancer |
| `TESTPAT-FN-ONE__TESTPAT-LN-REFERRAL_LabReport.pdf` | BC Cancer |

In the legacy profile, `seed_data.sh` copies the files in both folders into the document directory, so keep notes like this one outside them.
