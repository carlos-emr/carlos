# Replaying the original OSCAR 19 native forms

The [sanitized observations](evidence/oscar-19-replay.json) account for all 61 workflows in the [migration matrix](matrix.md). Sixty have native routes in OSCAR 19.5036. **Rourke 2020 is absent.** The original application appended records for 49 distinct workflows. A write alone gives no assurance that the next clinician can read the same answers. Twelve workflows showed differences on reopening.

These measurements concern the source application. See [the release trials](release-trials.md) for the separate CARLOS migration results, [historical installations](release-2026.08.md#supplemental-historical-installations) for previously installed tables and [recovery](replay-and-recovery.md) for restore evidence. Keep the original routes available until the release checks and clinical reviews are complete.

## Verify the comparator builds

The preflight observations below were originally recorded against unmodified OSCAR 19.5036 and CARLOS WARs using the first-engine `scripts/native-forms-acceptance/check_sources.py` comparator script (retired along with `form/structured` and `src/main/resources/native-forms/catalog.json`). Current package and engine verification uses `scripts/native-forms/pack.py`, `scripts/native-forms/acceptance/`, and `io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain`.

The historical preflight verified archive integrity, application listeners, the three action-based entry points, the original JSPs, and the candidate controller, renderer and bundled catalog. It reconciled 100 named views across the 60 qualification workflows and the separate Rourke 2009 pilot. A view can delegate to other views or contain several pages. Browser captures and page counts therefore differ from the view count. File preflight alone cannot establish that a deployment starts or that a clinician can save a record.

The OSCAR comparator is pinned to the [19.5036 WAR](https://api.bitbucket.org/2.0/repositories/oscaremr/oscar/downloads/oscar-19.5036.war). The source receipt records the build and database script hashes. Compare the printed CARLOS digests with the intended build artifacts before relying on any run. The preflight ran with original CARLOS SHA-256 `f4d84411e84b42f79156d4e736f95b8d831c428a026926bf841c97ab43715328` and a candidate snapshot `adeef29db745a6d220621c7398fcf2d946c28a314a1c098bd32584aec8a1741a`. The ordinary catalog in this snapshot listed 2 Minute Walk, Internet Access and Treatment Preference. Repeat the check after rebuilding.

The [19.5040 WAR](https://api.bitbucket.org/2.0/repositories/oscaremr/oscar/downloads/oscar-19.5040.war) and the WAR from the Galaxy package had the same hash. Both contained a zero-byte `xmlParserAPIs-2.0.2.jar` and no application class files. Tomcat could not start the application even after moving the empty JAR aside in a disposable copy. **All browser tests used the working 19.5036 WAR.** The 5040 labels below identify SQL profiles only.

## Repeat the browser and database checks

For this historical replay, use [`OLIS.sql` from OSCAR 19](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/release/OLIS.sql).
Check its SHA-256 against the [replay receipt](evidence/oscar-19-replay.json) before loading it into the isolated OSCAR database.

1. Use a separate, isolated MariaDB 10.6.28 database for each profile. Load the listed provincial base, `OLIS.sql`, the specified `patch.sql` and `demo.sql` in that order. Use UTF-8 and the strict SQL modes recorded in the receipt. Create a synthetic patient and provider, a study association for the rehabilitation forms and the referral fixtures needed for Letterhead. Seed a single older Risk Assessment with a different historical date of birth and sex on each Ontario run. Keep transfer fixtures and historical-table installations separate.
2. Launch the original application on Tomcat 9 with Java 11. Use an isolated Chromium context, Canadian English and the provincial time zone. Sign in normally. Open each native route with the synthetic patient and provider. Exercise the field named in the receipt. Fill required numeric inputs and the specialist's address, phone and fax. Letterhead needs a linked referring physician and a selectable referral. Check for JavaScript errors and failed HTTP requests.
3. Record the source IDs before saving. Click Save and inspect the database after the response. Require exactly one new row for an append. Compare the selected SQL column and reopen the new ID in the browser. Check read-only text for BPMH. The field probes trim surrounding whitespace, so inspect exact strings separately. A missing HTTP observation is recorded as `null` even when SQL and a later read confirm the write.
4. For each Rourke edition present, create a record, edit `c_birthRemarks`, and reopen both IDs. Compare every column of all earlier parent rows before and after the edit. Include the 2017 flag rows in that comparison. For BC-AR 2020, save pages 1 through 5, the attachment page and then page 1 again. Trace the posted source ID to the new revision each time and inspect the detail and long-text tables.
5. For each rehabilitation form, read back the entered controls after create, edit and history navigation. Check the saved SQL fields and unchanged prior rows. Inspect the print output and report missing tokens even if the save succeeded. Falls History includes a third append. Record every mismatch separately from browser completion.

| Profile | Provincial base | Patch | Workflows exercised | Workflows with rows | Browser appends | Seeded parents |
|---|---|---|---:|---:|---:|---:|
| on5036 | OscarON19.sql | 5036 | 49 | 42 | 63 | 1 |
| on5040 | OscarON19.sql | 5040 | 49 | 42 | 63 | 1 |
| bc5040 | OscarBC19.sql | 5040 | 16 | 13 | 23 | 0 |

The Ontario runs produced identical recorded observations. Five workflows ran in all three profiles. Count a repeated workflow once when assessing coverage. The dump hashes refer to the uncompressed synthetic SQL exports for these runs. The BC export contains 22 of 23 parent rows. Its table inventory omitted the separate `wcb` table. The WCB browser trial independently confirmed the new SQL value and reopened it. Include `wcb` explicitly when exporting a new BC run.

## Source findings to retain in regression tests

| Observation | Workflows | Scope |
|---|---:|---|
| Selected field reopened | 36 | Includes four Rourke editions with both history IDs checked. Two lab requisitions have known whitespace differences. |
| Read-only text reopened | 1 | BPMH displayed the saved note. |
| Revision chain verified | 1 | BC-AR 2020 produced seven redirects, seven parents, 176 data rows and two 404-byte attachment values per profile. Page script syntax errors were observed. |
| Reopen mismatch | 12 | FDI Function, FDI Disability and all ten rehabilitation forms. Both SF-36 variants had a SQL mismatch on `Q3jYesLot`. CES-D appended records despite HTTP 404 responses. |
| No append | 5 | Annual, Annual V2, MMSE and Perimenopausal returned HTTP 500. Rh Immune Globulin returned 200 without a new row. |
| Table absent | 4 | Invoice and the three pre-2020 BC-AR tables were absent from the tested fresh installs. |
| Open error | 1 | Vascular Tracker returned HTTP 500 on this fixture. |
| Absent source | 1 | Rourke 2020 has no native route on this OSCAR release. |

The Rourke 2009 Ontario table has 1,227 columns. The BC table has 813, including 288 absent from Ontario. The original BC screen emitted 1,225 named controls and **none** for those 288 BC-only columns. A successful field edit cannot demonstrate preservation of that data. Test populated BC-only values independently and preserve undisplayed fields during conversion and edits. The original 2017 runs each produced 868 flag rows across two revisions.

Each failure or mismatch above remains visible in the receipt. Reuse the findings as regression cases for the CARLOS implementation. Never treat the original behavior alone as a clinical acceptance criterion.
