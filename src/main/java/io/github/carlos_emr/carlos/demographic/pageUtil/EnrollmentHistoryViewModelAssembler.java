/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicArchive;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.DateUtils;

/**
 * Assembles {@link EnrollmentHistoryViewModel} for {@code demographic/EnrollmentHistory.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class EnrollmentHistoryViewModelAssembler {

    private final DemographicDao demographicDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final ProviderDao providerDao;

    /**
     * Creates a stateless enrollment history assembler.
     *
     * @param demographicDao        DemographicDao used to load the current demographic record
     * @param demographicArchiveDao DemographicArchiveDao used to load chronological archive rows
     * @param providerDao           ProviderDao used to resolve enrolled-to provider names
     */
    public EnrollmentHistoryViewModelAssembler(
            DemographicDao demographicDao,
            DemographicArchiveDao demographicArchiveDao,
            ProviderDao providerDao) {
        this.demographicDao = demographicDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.providerDao = providerDao;
    }

    /**
     * Assembles the enrollment history view model for a patient, or {@code null} when missing.
     *
     * @param demographicNo String authorized positive demographic number
     * @param locale        Locale locale used to format dates
     * @return EnrollmentHistoryViewModel populated with current status and deduplicated history, or {@code null}
     */
    public EnrollmentHistoryViewModel assemble(String demographicNo, Locale locale) {
        int demographicId = NumberUtils.toInt(demographicNo, -1);
        Demographic demographic = demographicId > 0
                ? demographicDao.getClientByDemographicNo(demographicId)
                : null;
        if (demographic == null) {
            return null;
        }
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        List<EnrollmentHistoryViewModel.Row> historyRows = buildHistoryRows(
                demographic.getDemographicNo(), effectiveLocale);

        String currentRosterStatus = StringUtils.defaultString(demographic.getRosterStatus());
        String currentEnrolledToName = StringUtils.defaultString(
                providerDao.getProviderName(demographic.getRosterEnrolledTo()));
        String currentRosterDate = StringUtils.defaultString(
                DateUtils.formatDate(demographic.getRosterDate(), effectiveLocale));
        String currentTermDate = demographic.getRosterTerminationDate() != null
                ? StringUtils.defaultString(DateUtils.formatDate(demographic.getRosterTerminationDate(), effectiveLocale))
                : "";
        String currentTermReason = resolveTermReason(demographic.getRosterTerminationReason());

        return new EnrollmentHistoryViewModel(
                StringUtils.defaultString(demographic.getFormattedName()),
                StringUtils.defaultString(demographic.getFormattedDob()),
                !currentRosterStatus.isEmpty(),
                currentRosterStatus,
                currentEnrolledToName,
                currentRosterDate,
                currentTermDate,
                currentTermReason,
                historyRows);
    }

    private List<EnrollmentHistoryViewModel.Row> buildHistoryRows(Integer demographicNo, Locale locale) {
        List<EnrollmentHistoryViewModel.Row> rows = new ArrayList<>();
        String lastStatus = null;
        String lastEnrolledTo = null;
        String lastRosterDate = null;
        String lastTermDate = null;
        String lastTermReason = null;

        List<DemographicArchive> archiveList = demographicArchiveDao.findByDemographicNoChronologically(demographicNo);
        for (DemographicArchive archive : archiveList) {
            String itemRosterStatus = archive.getRosterStatus();
            if (itemRosterStatus == null || itemRosterStatus.isEmpty()) {
                continue;
            }
            Provider enrolledToProvider = providerDao.getProvider(archive.getRosterEnrolledTo());
            String enrolledTo = enrolledToProvider != null ? enrolledToProvider.getFormattedName() : "N/A";
            String rosterDate = StringUtils.defaultString(DateUtils.formatDate(archive.getRosterDate(), locale));
            String termDate = archive.getRosterTerminationDate() != null
                    ? StringUtils.defaultString(DateUtils.formatDate(archive.getRosterTerminationDate(), locale))
                    : "";
            String termReason = resolveTermReason(archive.getRosterTerminationReason());
            String statusDisplay = statusDisplay(itemRosterStatus);

            if (statusDisplay.equals(lastStatus)
                    && enrolledTo.equals(lastEnrolledTo)
                    && rosterDate.equals(lastRosterDate)
                    && termDate.equals(lastTermDate)
                    && termReason.equals(lastTermReason)) {
                continue;
            }

            rows.add(new EnrollmentHistoryViewModel.Row(
                    StringUtils.defaultString(DateUtils.formatDate(archive.getLastUpdateDate(), locale)),
                    itemRosterStatus,
                    enrolledTo,
                    rosterDate,
                    termDate,
                    termReason));

            lastStatus = statusDisplay;
            lastEnrolledTo = enrolledTo;
            lastRosterDate = rosterDate;
            lastTermDate = termDate;
            lastTermReason = termReason;
        }
        return rows;
    }

    private static String statusDisplay(String code) {
        if ("RO".equals(code)) {
            return "ROSTERED";
        }
        if ("TE".equals(code)) {
            return "TERMINATED";
        }
        if ("FS".equals(code)) {
            return "FEE FOR SERVICE";
        }
        return code;
    }

    private static String resolveTermReason(String reasonCode) {
        if (reasonCode == null) {
            return "";
        }
        return StringUtils.defaultString(Util.rosterTermReasonProperties.getReasonByCode(reasonCode));
    }
}
