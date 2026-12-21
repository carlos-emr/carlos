/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.programs.service;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.programs.dto.PatientProgramSummary;
import io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto;
import io.github.carlos_emr.carlos.programs.dto.ProgramReportRowDto;
import io.github.carlos_emr.carlos.programs.dto.WaitlistRowDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Date;
import java.util.List;

/**
 * Service interface for clinical program referrals, waitlist management, eChart/demographic
 * summaries, pending waitlist counts, and aggregate reporting.
 *
 * @since 2026-12-13
 */
public interface ProgramReferralManager {

    String CONFIDENTIAL_MASKED_LABEL = "Confidential Program (Restricted)";
    int SMALL_CELL_THRESHOLD = 5;

    void requireProgramPrivilege(LoggedInInfo loggedInInfo, String right);

    List<ClinicalProgram> getAvailableProgramsForReferral(LoggedInInfo loggedInInfo);

    List<ClinicalProgram> getAccessibleProgramsForClinicalView(LoggedInInfo loggedInInfo);

    List<ClinicalProgram> getAccessibleProgramsForReport(LoggedInInfo loggedInInfo);

    List<Provider> getSelectableProviders(LoggedInInfo loggedInInfo);

    String getPatientDisplayName(LoggedInInfo loggedInInfo, Integer demographicNo);

    ClinicalProgramReferral referPatient(LoggedInInfo loggedInInfo, ProgramReferralFormDto form);

    ClinicalProgramReferral transitionReferral(
            LoggedInInfo loggedInInfo,
            Integer referralId,
            String action,
            boolean confirmOverCapacity,
            String outcomeNotes);

    List<WaitlistRowDto> getWaitlistRows(
            LoggedInInfo loggedInInfo,
            Integer programId,
            String statusFilter,
            String assignedProviderNo);

    long countPendingWaitlistForProvider(LoggedInInfo loggedInInfo);

    List<PatientProgramSummary> getPatientProgramSummaries(LoggedInInfo loggedInInfo, Integer demographicNo);

    List<ProgramReportRowDto> buildReport(
            LoggedInInfo loggedInInfo,
            Date startDate,
            Date endDate,
            Integer programId);

    String formatReportCsv(List<ProgramReportRowDto> rows);
}
