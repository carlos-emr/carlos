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

### `/prop/` - Form Print Configuration
CARLOS 2026.08 removes 61 bundled files that placed answers and plotted measurements on clinic PDFs.
Only `CounselingNotePrint.txt`, `PositionHazardPrint_pg1.txt` and `PositionHazardPrint_pg2.txt` remain in
`/prop/`. These three layouts still require a clinic PDF. A clinic's own layout takes precedence.

The original pages of the BC Antenatal Record 2020 and of the medication history (BPMH) have no print list. They print only from
their packages.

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
An installed package handles the original form address and prints from its own report definitions and pages.
For forms that still use `FrmPDFServlet`, opening and saving remain available without a package. If a required
PDF, layout or graph file is missing, printing stops with HTTP 422 before the servlet sends a PDF.

**Before upgrading a clinic that prints on its own PDFs**, check every edition and print option in use, including
combined pages and reprints of saved records.

1. Back up the directory configured by `pdfFORMDIR`. Identify layouts the clinic used from the previous
   installation's `WEB-INF/classes/oscar/form/prop/`.
2. Put each clinic PDF and all its matching layout and graph files in `pdfFORMDIR`. Preserve site overrides and
   check permissions for any files you retain. The original form's `__template` names the PDF, and each
   `__cfgfile` and `__cfgGraphicFile` names a text file. Add `.pdf` and `.txt` respectively.
3. Print with synthetic records in staging and verify every page, answer and plotted measurement against the
   matching edition before switching over.

| Original print option | PDF in `pdfFORMDIR` | Required text files in the same directory |
|---|---|---|
| Laboratory requisition 2010 | `labReqForm2010.pdf` | `labReqPrintEncounterForm2010.txt` |
| Boys' stature and weight | `growthChartBoyStatureWeight.pdf` | `growthChartBoyPrint.txt`, `growthChartBoyGraphic.txt`, `growthChartBoyGraphic2.txt` |

### Version Management
Forms maintain multiple versions because:
- Medical forms evolve with new standards and requirements
- Historical patient data must be printable with original form versions
- Different provinces update forms at different times
- Regulatory compliance requires maintaining specific form versions

## Important Notes

1. Keep each clinic PDF together with its matching layout and graph files for **historical reprints**.
2. **Dynamic Loading**: Files are loaded by name at runtime, not compile time
3. **Province-Specific**: Many forms are specific to BC (British Columbia) or ON (Ontario)
4. **Licensed forms**: The Rourke Baby Record, its charts and its notes are licensed work. They come only with the
   packages of [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke) and must not be added to CARLOS
5. **Pictures and printed pages**: They belong into the form's package, also when the form is not licensed work
6. **Coordinate Precision**: Print lists contain precise coordinates, and each belongs to one PDF

## Related Code
- [FrmPDFServlet](../src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmPDFServlet.java) prints on clinic PDFs.
- [Original form pages](../src/main/webapp/WEB-INF/jsp/form/) specify the PDF, layout and graph filenames.
- [Form business logic](../src/main/java/io/github/carlos_emr/carlos/form/) and [model classes](../src/main/java/io/github/carlos_emr/carlos/commn/model/)

## Adding New Forms
Make a package in the forms repository. It brings its pages, pictures and prints, and CARLOS needs no new code or file for it.

## Maintenance
- Test print configurations when upgrading PDF libraries
- Maintain backward compatibility for all form versions
- Document any coordinate system changes
