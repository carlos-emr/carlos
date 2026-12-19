# BC INR worksheet

The native BC form still uses the 20 rows in `formBCINR`. After a chart and form access check, only the latest editable saved sheet can offer laboratory results. A new form opens without observations, as in the original editor. Read-only views contain the recorded values. The server removes suggested results and warnings before serializing a read-only response.

## Final observations

The host requires global and patient-specific laboratory read permission and the selected patient’s chart access. It checks all observation groups for final INR results linked through the patient's BCP routing. It excludes other charts, conflicting routing, multi-patient messages and preliminary results. Multiple copies of the same reading at the same instant appear once. Distinct readings on a single date require manual review because the worksheet stores only a day.

The legacy worksheet uses April 20, 2002 as its lower bound. The latest valid recorded visit date takes precedence. The comparison uses actual dates across all 20 rows, so out-of-order entries cannot cause older results to be copied again. A conflicting result on an already recorded day triggers a review warning. Invalid dates, unavailable results, ambiguous observations and lack of space also produce visible warnings.

The pink suggestions retain the original value and require a user-initiated save to become part of the chart. A row must be completely vacant, including prior doses, repeat date, notification and bill text. Opening or printing a sheet does not append a record or submit a bill. The editor fingerprint includes the offered observation identifiers, dates and values. A changed suggestion requires reopening before saving.

## Historical guidance

The original JSP displays a historical warfarin maintenance table and links to `http://www.healthservices.gov.bc.ca/msp/protoguides/gps/overanticoag.pdf`. The table remains display-only. The module never calculates or proposes a dose, change, hold or repeat interval.

The historical HTTP address is no longer a navigation target. A clinic may set the single CARLOS property `native_forms_inr_guidance` to an approved absolute HTTPS document address without credentials, a query or a fragment. The host binds only the `overanticoag` topic. Opening the document omits the referrer and opener. An absent, duplicated or invalid setting yields a visible warning when the clinician selects the reference. Verify the clinic's current guidance before using this historical form.
