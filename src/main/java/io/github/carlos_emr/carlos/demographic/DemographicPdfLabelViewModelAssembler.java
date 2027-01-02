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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicpdflabel.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingList;

/**
 * Assembles {@link DemographicPdfLabelViewModel} for {@code demographicpdflabel.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicPdfLabelViewModelAssembler {

    private static final int SHORT_NAME_LEN = 20;

    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final ProviderDao providerDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final WaitingListDao waitingListDao;
    private final WaitingListNameDao waitingListNameDao;

    /**
     * Creates an assembler for the demographic PDF summary sheet.
     *
     * @param demographicDao DemographicDao to load the authorized patient record
     * @param demographicCustDao DemographicCustDao to load care team, alert, and notes
     * @param providerDao ProviderDao to resolve active provider names
     * @param professionalSpecialistDao ProfessionalSpecialistDao for referral doctor options
     * @param waitingListDao WaitingListDao for waiting list membership
     * @param waitingListNameDao WaitingListNameDao for waiting list labels
     */
    public DemographicPdfLabelViewModelAssembler(
            DemographicDao demographicDao,
            DemographicCustDao demographicCustDao,
            ProviderDao providerDao,
            ProfessionalSpecialistDao professionalSpecialistDao,
            WaitingListDao waitingListDao,
            WaitingListNameDao waitingListNameDao) {
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
        this.providerDao = providerDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.waitingListDao = waitingListDao;
        this.waitingListNameDao = waitingListNameDao;
    }

    /**
     * Assembles the demographic PDF summary view model for an authorized patient identifier.
     *
     * @param rawDemographicNo String raw request parameter (returns not-found model when absent)
     * @param session HttpSession current session (nullable) used for waiting list group preference
     * @return DemographicPdfLabelViewModel ready for HTML and PDF rendering
     */
    public DemographicPdfLabelViewModel assemble(String rawDemographicNo, HttpSession session) {
        String canonicalNo = PatientRecordAccess.canonicalizePositiveDemographicNo(rawDemographicNo);
        if (canonicalNo == null) {
            return notFound();
        }
        int demoId = Integer.parseInt(canonicalNo);
        Demographic demo = demographicDao.getDemographicById(demoId);
        if (demo == null) {
            return notFound();
        }

        String resident = "";
        String nurse = "";
        String alert = "";
        String notes = "";
        String midwife = "";
        DemographicCust demographicCust = demographicCustDao.find(demoId);
        if (demographicCust != null) {
            resident = StringUtils.defaultString(demographicCust.getResident());
            nurse = StringUtils.defaultString(demographicCust.getNurse());
            alert = StringUtils.defaultString(demographicCust.getAlert());
            midwife = StringUtils.defaultString(demographicCust.getMidwife());
            notes = StringUtils.defaultString(DemographicCust.patientNotesText(demographicCust.getNotes()));
        }

        String rd = "";
        String rdohip = "";
        if (demo.getFamilyDoctor() != null) {
            rd = StringUtils.defaultString(SxmlMisc.getXmlContent(demo.getFamilyDoctor(), "rd"));
            rdohip = StringUtils.defaultString(SxmlMisc.getXmlContent(demo.getFamilyDoctor(), "rdohip"));
        }

        String ageText = "";
        int dobYear = birthPart(demo.getYearOfBirth());
        int dobMonth = birthPart(demo.getMonthOfBirth());
        int dobDate = birthPart(demo.getDateOfBirth());
        if (dobYear != 0 && dobMonth != 0 && dobDate != 0) {
            ageText = String.valueOf(MyDateFormat.getAge(dobYear, dobMonth, dobDate));
        }

        List<Provider> providers = providerDao.getActiveProviders();
        String doctorName = findShortProviderName(providers, demo.getProviderNo());
        // Nurse under Nurse and resident under Resident (#6919).
        String nurseName = findShortProviderName(providers, nurse);
        String midwifeName = findShortProviderName(providers, midwife);
        String residentName = findShortProviderName(providers, resident);

        boolean useRefDocSelectList = "true".equals(
                CarlosProperties.getInstance().getProperty("isMRefDocSelectList", ""));
        List<DemographicPdfLabelViewModel.RefDocOption> refDocOptions = new ArrayList<>();
        if (useRefDocSelectList) {
            List<ProfessionalSpecialist> specialists = professionalSpecialistDao.findAll();
            if (specialists != null) {
                for (ProfessionalSpecialist specialist : specialists) {
                    if (specialist != null && StringUtils.isNotEmpty(specialist.getReferralNo())) {
                        String value = specialist.getLastName() + "," + specialist.getFirstName();
                        String label = Misc.getShortStr(value, "", SHORT_NAME_LEN);
                        refDocOptions.add(new DemographicPdfLabelViewModel.RefDocOption(
                                value, label, specialist.getReferralNo(),
                                specialist.getReferralNo().equals(rdohip)));
                    }
                }
            }
        }

        String enrolmentRaw = MyDateFormat.getMyStandardDate(demo.getRosterDate());
        String enrolmentDate = enrolmentRaw.isEmpty() ? "" : formatDateParts(enrolmentRaw, " ");

        boolean waitingListFound = new WaitingList(waitingListNameDao).getFound();
        String waitingListName = "";
        String waitingListNote = "";
        if (waitingListFound) {
            String listId = "";
            for (io.github.carlos_emr.carlos.commn.model.WaitingList entry : waitingListDao.search_wlstatus(demoId)) {
                listId = String.valueOf(entry.getListId());
                waitingListNote = StringUtils.defaultString(entry.getNote());
            }
            ProviderPreference preference = session == null ? null
                    : (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
            if (preference != null) {
                for (WaitingListName name : waitingListNameDao.findCurrentByGroup(preference.getMyGroupNo())) {
                    if (name.getId() != null && name.getId().toString().equals(listId)) {
                        waitingListName = StringUtils.defaultString(name.getName());
                    }
                }
            }
        }

        String patientStatus = resolvePatientStatus(demo.getPatientStatus());

        return new DemographicPdfLabelViewModel(
                true,
                demo.getDemographicNo() == null ? canonicalNo : demo.getDemographicNo().toString(),
                StringUtils.defaultString(demo.getLastName()),
                StringUtils.defaultString(demo.getFirstName()),
                StringUtils.defaultString(demo.getSex()),
                ageText,
                ageText.isEmpty() ? "" : ageText + " years",
                StringUtils.defaultString(demo.getAddress()),
                StringUtils.defaultString(demo.getCity()),
                StringUtils.defaultString(demo.getProvince()),
                StringUtils.defaultString(demo.getPostal()),
                StringUtils.defaultString(demo.getPhone()),
                StringUtils.defaultString(demo.getPhone2()),
                StringUtils.defaultString(demo.getEmail()),
                StringUtils.defaultString(demo.getYearOfBirth()),
                StringUtils.defaultString(demo.getMonthOfBirth()),
                StringUtils.defaultString(demo.getDateOfBirth()),
                StringUtils.defaultString(demo.getHin()),
                StringUtils.defaultString(demo.getVer()),
                formatDateParts(demo.getFormattedEffDate(), "/ "),
                StringUtils.defaultString(demo.getHcType()),
                doctorName,
                nurseName,
                midwifeName,
                residentName,
                useRefDocSelectList,
                rd,
                rdohip,
                refDocOptions,
                StringUtils.defaultString(demo.getRosterStatus()),
                enrolmentDate,
                patientStatus,
                StringUtils.defaultString(demo.getChartNo()),
                waitingListFound,
                waitingListName,
                waitingListNote,
                formatDateParts(demo.getFormattedDateJoined(), " "),
                formatDateParts(demo.getFormattedEndDate(), " "),
                alert,
                notes);
    }

    private String resolvePatientStatus(String pacStatus) {
        String value = StringUtils.defaultString(pacStatus);
        List<String> statuses = demographicDao.search_ptstatus();
        if (statuses != null) {
            for (String status : statuses) {
                if (status != null && status.equals(value)) {
                    return status;
                }
            }
        }
        return value;
    }

    private static String findShortProviderName(List<Provider> providers, String providerNo) {
        if (providers == null || StringUtils.isEmpty(providerNo)) {
            return "";
        }
        for (Provider provider : providers) {
            if (providerNo.equals(provider.getProviderNo())) {
                return Misc.getShortStr(provider.getLastName() + "," + provider.getFirstName(), "", SHORT_NAME_LEN);
            }
        }
        return "";
    }

    private static String formatDateParts(String standardDate, String separator) {
        DecimalFormat yearFormat = new DecimalFormat("0000");
        DecimalFormat partFormat = new DecimalFormat("00");
        String year = yearFormat.format(MyDateFormat.getYearFromStandardDate(standardDate));
        String month = partFormat.format(MyDateFormat.getMonthFromStandardDate(standardDate));
        String day = partFormat.format(MyDateFormat.getDayFromStandardDate(standardDate));
        return year + separator + month + separator + day;
    }

    private static int birthPart(String value) {
        try {
            return value == null ? 0 : Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static DemographicPdfLabelViewModel notFound() {
        return new DemographicPdfLabelViewModel(
                false, "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "",
                "", "", "", "", false, "", "", List.of(), "", "", "", "", false, "", "", "", "", "", "");
    }
}
