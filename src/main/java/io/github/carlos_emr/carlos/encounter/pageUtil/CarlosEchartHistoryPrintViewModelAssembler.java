/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/echarthistoryprint.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.Objects;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EChart;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link CarlosEchartHistoryPrintViewModel} for a single requested patient and legacy
 * chart revision without reading or mutating any session-scoped {@code EctSessionBean} (issue #4673).
 */
@Component
public class CarlosEchartHistoryPrintViewModelAssembler {

    private final EChartDao eChartDao;
    private final DemographicManager demographicManager;
    private final ProviderDao providerDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler with the data and security collaborators needed for historical chart printing.
     *
     * @param eChartDao           EChartDao used to load the requested historical revision
     * @param demographicManager  DemographicManager used to load patient header fields
     * @param providerDao         ProviderDao used to resolve the family physician's formatted name
     * @param securityInfoManager SecurityInfoManager used to verify patient-record access before reads
     */
    public CarlosEchartHistoryPrintViewModelAssembler(
            EChartDao eChartDao,
            DemographicManager demographicManager,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager) {
        this.eChartDao = eChartDao;
        this.demographicManager = demographicManager;
        this.providerDao = providerDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the view model for one patient and optional historical revision. A missing, unknown,
     * or cross-patient revision yields empty clinical text with only the requested patient's header.
     *
     * @param user           LoggedInInfo authenticated clinician
     * @param printedPatient String canonical positive demographic identifier
     * @param echartid       String optional historical {@code eChart} identifier
     * @return CarlosEchartHistoryPrintViewModel ready for rendering
     * @throws IllegalArgumentException if {@code printedPatient} is not a positive integer identifier
     * @throws SecurityException        if the user may not access the requested patient record
     */
    public CarlosEchartHistoryPrintViewModel assemble(LoggedInInfo user, String printedPatient, String echartid) {
        int patientId = requirePatientId(printedPatient);
        if (user == null || !securityInfoManager.isAllowedAccessToPatientRecord(user, patientId)) {
            throw new SecurityException("Patient record access denied");
        }

        String timeStamp = "";
        String socialHistory = "";
        String familyHistory = "";
        String medicalHistory = "";
        String ongoingConcerns = "";
        String reminders = "";
        String encounterText = "";

        int revisionId = ConversionUtils.fromIntString(echartid);
        if (revisionId > 0) {
            EChart ec = eChartDao.find(revisionId);
            if (ec != null && ec.getDemographicNo() == patientId) {
                timeStamp = ec.getTimestamp() == null ? "" : ec.getTimestamp().toString();
                socialHistory = emptyIfNull(ec.getSocialHistory());
                familyHistory = emptyIfNull(ec.getFamilyHistory());
                medicalHistory = emptyIfNull(ec.getMedicalHistory());
                ongoingConcerns = emptyIfNull(ec.getOngoingConcerns());
                reminders = emptyIfNull(ec.getReminders());
                encounterText = emptyIfNull(ec.getEncounter());
            }
        }

        String patientLastName = "";
        String patientFirstName = "";
        String patientSex = "";
        String familyDoctorNo = "";
        String yearOfBirth = "";
        String monthOfBirth = "";
        String dateOfBirth = "";

        Demographic demo = demographicManager.getDemographic(user, printedPatient);
        if (demo != null) {
            patientLastName = emptyIfNull(demo.getLastName());
            patientFirstName = emptyIfNull(demo.getFirstName());
            patientSex = emptyIfNull(demo.getSex());
            familyDoctorNo = emptyIfNull(demo.getProviderNo());
            yearOfBirth = normalizeDatePart(demo.getYearOfBirth());
            monthOfBirth = normalizeDatePart(demo.getMonthOfBirth());
            dateOfBirth = normalizeDatePart(demo.getDateOfBirth());
        }

        String patientAge = emptyIfNull(UtilDateUtilities.calcAge(
                UtilDateUtilities.calcDate(yearOfBirth, monthOfBirth, dateOfBirth)));
        String familyDoctorName = resolveProviderName(familyDoctorNo);

        return new CarlosEchartHistoryPrintViewModel(
                timeStamp,
                patientLastName,
                patientFirstName,
                patientSex,
                patientAge,
                familyDoctorName,
                socialHistory,
                familyHistory,
                medicalHistory,
                ongoingConcerns,
                reminders,
                encounterText);
    }

    private String resolveProviderName(String providerNo) {
        if (providerNo.isEmpty()) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerNo);
        return provider == null ? "" : emptyIfNull(provider.getFormattedName());
    }

    private static int requirePatientId(String printedPatient) {
        if (printedPatient == null || !printedPatient.matches("[0-9]{1,10}")) {
            throw new IllegalArgumentException("Invalid demographicNo");
        }
        int patientId = Integer.parseInt(printedPatient);
        if (patientId <= 0) {
            throw new IllegalArgumentException("Invalid demographicNo");
        }
        return patientId;
    }

    private static String normalizeDatePart(String value) {
        return "null".equals(value) ? "0" : emptyIfNull(value);
    }

    private static String emptyIfNull(String value) {
        return Objects.toString(value, "");
    }
}
