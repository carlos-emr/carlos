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
Text files with the place of each answer on the printed page (`*PrintCfg*.txt`, `*Print*.txt`) and with the curves of the growth
charts (`*Graphic*.txt`). `FrmPDFServlet.java` reads them when the original page of a form is printed.

The servlet prints on a PDF that the clinic keeps in the folder of the property `pdfFORMDIR`, for example
`bcar1_2012.pdf`. Without that PDF it answers 422 with the message `error.refusal.formPrintedPageMissing`: the printed page comes
with the form's package. A clinic's own print list in the same folder is used before the one in `/prop/`.

**Naming Convention:** `[formName]PrintCfg[Page/Version].txt`
- Example: `bcar1PrintCfgPg1_2012.txt` = BC Antenatal Record, Page 1, 2012 version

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
1. An installed package answers the address of the original form and prints from its own pages.
2. Without the package, `FrmPDFServlet` looks for the clinic's own PDF in the folder of `pdfFORMDIR`.
3. It writes the answers on that PDF at the places of the print list, from the same folder or from `/prop/`.
4. When there is no PDF, it says that the printed page is not installed.

### Version Management
Forms maintain multiple versions because:
- Medical forms evolve with new standards and requirements
- Historical patient data must be printable with original form versions
- Different provinces update forms at different times
- Regulatory compliance requires maintaining specific form versions

## Important Notes

1. **DO NOT DELETE** old print lists - a clinic's own PDF of an old edition needs them
2. **Dynamic Loading**: Files are loaded by name at runtime, not compile time
3. **Province-Specific**: Many forms are specific to BC (British Columbia) or ON (Ontario)
4. **Licensed forms**: The Rourke Baby Record, its charts and its notes are licensed work. They come only with the
   packages of [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke) and must not be added to CARLOS
5. **Pictures and printed pages**: They belong into the form's package, also when the form is not licensed work
6. **Coordinate Precision**: Print lists contain precise coordinates, and each belongs to one PDF

## Related Code
- `/src/main/java/oscar/form/pdfservlet/FrmPDFServlet.java` - Main PDF generation servlet
- `/src/main/java/oscar/form/` - Form business logic
- `/src/main/webapp/form/` - Form JSP pages
- Form model classes in `/src/main/java/org/oscarehr/common/model/`

## Adding New Forms
Make a package in the forms repository. It brings its pages, pictures and prints, and CARLOS needs no new code or file for it.

## Maintenance
- Test print configurations when upgrading PDF libraries
- Maintain backward compatibility for all form versions
- Document any coordinate system changes