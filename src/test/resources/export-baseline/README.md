<!--
Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

CARLOS EMR Project
https://github.com/carlos-emr/carlos
-->

# Historical Jasper exports for #5438

The [original captures from #5521](https://github.com/carlos-emr/carlos/tree/4ef47a2654f8a56b1f5dc23fceb8a8cdcefe87b4/src/test/resources/export-baseline) contain eight BC billing CSV files,
the Dx Research workbook, its extracted cell values and the manifest of response names,
content types and byte conventions. Use that commit for the exact files. The current
export tests generate their own output.

## Reproduce the exports

Use the [pre-migration source at 112feaecb7b](https://github.com/carlos-emr/carlos/tree/112feaecb7b82b4bfe381bae3d93560e9b97f9d6)
with JasperReports 7. That revision includes the fixes for the PayRefSummary CAD locale,
the summary filename and the missing orphan subreport.

1. Copy [Capture.java.txt](Capture.java.txt) to `Baseline.java` in a scratch directory.
2. Compile and run it with the old application's compiled classes, its Jasper runtime
   dependencies and H2 on the classpath. Pass the old checkout's `src/main/resources`
   directory as the first argument and an empty output directory as the second.
3. Compare the eight CSV files and the workbook with the historical captures.
   Timestamps can vary. The program produces the nine exports only. The manifest
   and `DxResearchReport.cells.json` are separate records of the original run.

## Synthetic inputs

The capture uses IDs 1, dates 20261001, name Synthetic Élodie, amount/balance -1234.50,
HIN/phone 0012345678, reason Synthetic reason and aging bucket 4. Summary parameters
include cash -1234.50. Teleplan values are 1 (one cent), date 20261001 and synthetic
clinic, adjustment and broadcast labels. The remittance summary uses an H2 JDBC
fixture with S21, S22, S23, adjustment codes and S25 rows, including the three shared
subreports. The XLSX exporter uses the old `OscarDocumentCreator` settings, including
type detection. No clinic data is used.
