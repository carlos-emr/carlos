<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Clinical program retirement checks for #7239

Commit [e795043c7f4f](https://github.com/carlos-emr/carlos/commit/e795043c7f4f1e92bed874e109aec5aca8c405b5) integrated #7238 into `release/2026.08`. Comparing this commit with `c991fbe6fa` confirms that the old Struts package and the six classes below were removed. Searching the production Java, XML and properties files found no remaining references to those classes or `struts-pmmodule.xml`.

| Finding | Retired code | Current behaviour to verify |
| --- | --- | --- |
| H16 | `StaffManager2Action` | `programs/ProgramAdmin` manages clinical program staff. Check permission, site eligibility and removal of the last staff member. |
| H17 | `ClientManager2Action` | `programs/ProgramReferral` and `programs/ProgramWaitlist` handle referrals. Check POST, patient lockout, membership, confidentiality and capacity. |
| M8 | `ProgramManager2Action` and `ProgramManagerView2Action` | `programs/ProgramAdmin` and `programs/ProgramReport` use the clinical program model. The old `CURRENT_PROGRAM_ID` assignment is absent from the schedule (`ProviderScheduleController`). |
| M23 | `ClientRestrictionManagerImpl` | The obsolete restriction-date query is gone. Check patient lockout in the clinical program service. |
| M23 | `WaitlistDaoImpl` | The legacy waitlist query is gone. Check allowed state transitions, waiting days, holds and the clinical program report. |

The four live routes are declared on the controllers of `io.github.carlos_emr.carlos.programs.web`. `ClinicalProgramsAndWaitlistUnitTest` covers the replacement workflows. `EctProgramUnitTest` exercises clinic mode, program selection and membership changes. `ChartProgramContextUnitTest` checks chart-window isolation. Keep the release installation, login, role, chart and printing checks open until CI completes on the integrated revisions.

## Retained preference

`/provider/ViewProviderUpdatePreference` accepts a single `case_program_id` on POST with preference write permission. The signed-in provider’s active programs come from `EctProgramManagerImpl.getProgramBeans`. Zero represents clinic mode or a provider without available programs. A rejected choice leaves the session unchanged. `casemgmt/prescriptions.jsp` verifies the saved choice against current membership before evaluating prescription permissions. If membership has changed, the provider’s current default applies. This choice has no effect on an open chart’s program context.

The effective `caisi` setting, its overrides and the installation default remain tracked separately in [#7211](https://github.com/carlos-emr/carlos/issues/7211).
