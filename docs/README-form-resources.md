<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2025. Magenta Health. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; either version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program; if not, write to the Free Software
  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

  This software was written for
  Magenta Health
  Toronto, Ontario, Canada

  Modifications by CARLOS Contributors, 2026.
-->

# CARLOS Form Resources Directory Documentation

This document describes the `/oscar/form/` directory which contains resources for CARLOS's comprehensive medical forms system, supporting various Canadian provincial health forms and clinical assessments. The system dynamically loads these resources at runtime based on form requirements.

CARLOS holds no picture and no printed page of any form. They travel with the form's package
([carlos-forms](https://github.com/carlos-emr/carlos-forms), or
[carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke) for the Rourke Baby Record), which prints the form
itself. `LicensedFormContentPolicyUnitTest` fails when one is added here.

## Directory Structure

The former `/prop/` directory has been retired. Native form packages include the page layouts, backgrounds
and chart definitions needed for [printing](#printing).

### `/dataFiles/` - Mental Health Form Data
Mental health forms load dropdown options and standardized responses from
`src/main/resources/oscar/form/dataFiles/`. Put one option per line without
a heading, numbering or blank lines. Preserve the order of existing options.
`EctFileUtil.loadData` reads only the first 50 lines of each file.

#### `/mhAssessment/` - Assessment Form Data
- `MedPhyIssues.txt` - Medical/physical issues checklist
- `PsychiatricSymptoms.txt` - Psychiatric symptom options
- `PsychosocialIssues.txt` - Psychosocial concern categories
- `TreatmentPlan.txt` - Treatment planning options

#### `/mhOutcome/` - Outcome Form Data
- `Disposition.txt` - Patient disposition options
- `PatientNotSeen.txt` - Reasons for missed appointments
- `ProblemsEncountered.txt` - Treatment barriers/issues
- `ServicesProvided.txt` - Service delivery options

#### `/mhReferral/` - Referral Form Data
- `AdviceRegardingManagement.txt` - Management recommendations
- `InterventionsRequested.txt` - Requested intervention types
- `MedPhyIssues.txt` - Medical issues for referral
- `PsychiatricSymptoms.txt` - Psychiatric symptoms for referral
- `PsychosocialIssues.txt` - Psychosocial factors for referral

## How It Works

### Printing
Native form PDF printing requires the matching installed form package. CARLOS no longer reads clinic PDFs,
print layouts or chart definitions from `pdfFORMDIR`. Files left in that directory cannot enable printing.
This change does not affect eForm or prescription printing.

Where the original editor remains available, clinicians can still open and save records without the package.
The original `/form/createpdf` endpoint returns HTTP 422 with an explanation and sends no PDF. Some forms
save before requesting a print. Check the saved record before trying again.

**Before upgrading**, identify each form and edition the clinic needs to print, including historical reprints.
The [public forms repository](https://github.com/carlos-emr/carlos-forms#readme) labels its current
definitions for review and testing with invented records only. Confirm clinical approval and printing rights
for the intended edition before deploying it in a clinic.

1. Review the package's licence, clinical review status and requested permissions. Keep the exact package
   versions and manifests referenced by saved records.
2. Preview the installation with `carlos-ctl forms install --dry-run` and the selected ZIP files. Install the
   approved packages with `carlos-ctl forms install`.
3. Reopen each form from the chart so the installed package handles it. In staging, use synthetic records to
   verify every page, answer and plotted measurement, including reprints of earlier revisions.

### Version Management
Forms maintain multiple versions because:
- Medical forms evolve with new standards and requirements
- Historical patient data must be printable with original form versions
- Different provinces update forms at different times
- Regulatory compliance requires maintaining specific form versions

## Important Notes

- Use the form edition for the clinic's province and the version associated with the record.
- The Rourke Baby Record, its charts and its notes are licensed work. They come only with the
  packages of [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke).
- Keep pictures and printed pages in the form package, including for forms without special licensing terms.

## Related Code
- [NativeFormAddressFilter](../src/main/java/io/github/carlos_emr/carlos/form/engine/web/NativeFormAddressFilter.java) routes installed forms to the native engine.
- [PdfReportRenderer](../src/main/java/io/github/carlos_emr/carlos/form/engine/report/PdfReportRenderer.java) prints the package's reports.
- [Form business logic](../src/main/java/io/github/carlos_emr/carlos/form/) and [model classes](../src/main/java/io/github/carlos_emr/carlos/commn/model/)

## Adding New Forms
Make a package in the forms repository. It brings its pages, pictures and prints, and CARLOS needs no new code or file for it.

## Maintenance
- Test print configurations when upgrading PDF libraries
- Maintain backward compatibility for all form versions
- Document any coordinate system changes
