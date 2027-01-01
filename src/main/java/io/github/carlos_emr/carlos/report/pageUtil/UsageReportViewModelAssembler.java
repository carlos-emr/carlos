/*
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/UsageReport.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.report.UsageReportSupport;
import io.github.carlos_emr.carlos.report.pageUtil.UsageReportViewModel.AgeBandRow;
import io.github.carlos_emr.carlos.report.pageUtil.UsageReportViewModel.ProviderOption;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Computes demographic distribution and activity counts for {@code admin/UsageReport.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class UsageReportViewModelAssembler {

    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final OscarAppointmentDao appointmentDao;
    private final BillingONCHeader1Dao billingOnHeaderDao;
    private final CaseManagementNoteDAO caseManagementNoteDao;
    private final DocumentDao documentDao;
    private final DrugDao drugDao;
    private final TicklerManager ticklerManager;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;

    /**
     * Creates the assembler.
     *
     * @param providerDao             ProviderDao active provider list
     * @param demographicDao          DemographicDao patient roster lookup
     * @param appointmentDao          OscarAppointmentDao scheduled appointment counts
     * @param billingOnHeaderDao      BillingONCHeader1Dao Ontario invoice counts
     * @param caseManagementNoteDao   CaseManagementNoteDAO encounter/CPP note counts
     * @param documentDao             DocumentDao stored document counts
     * @param drugDao                 DrugDao prescription counts
     * @param ticklerManager          TicklerManager tickler counts
     * @param providerInboxRoutingDao ProviderInboxRoutingDao received lab counts
     */
    public UsageReportViewModelAssembler(
            ProviderDao providerDao,
            @Qualifier("demographicDao") DemographicDao demographicDao,
            OscarAppointmentDao appointmentDao,
            BillingONCHeader1Dao billingOnHeaderDao,
            @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO caseManagementNoteDao,
            @Qualifier("documentDao") DocumentDao documentDao,
            @Qualifier("drugDao") DrugDao drugDao,
            TicklerManager ticklerManager,
            ProviderInboxRoutingDao providerInboxRoutingDao) {
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.appointmentDao = appointmentDao;
        this.billingOnHeaderDao = billingOnHeaderDao;
        this.caseManagementNoteDao = caseManagementNoteDao;
        this.documentDao = documentDao;
        this.drugDao = drugDao;
        this.ticklerManager = ticklerManager;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
    }

    /**
     * Assembles the provider selector and, when {@code providerNo} is provided, the full usage report.
     *
     * @param loggedInInfo LoggedInInfo acting administrator
     * @param providerNo   String selected provider number, or {@code null} when not submitted
     * @param rawStartDate String requested start date text
     * @param rawEndDate   String requested end date text
     * @return UsageReportViewModel immutable view model
     */
    public UsageReportViewModel assemble(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String rawStartDate,
            String rawEndDate) {
        List<Provider> activeProviders = providerDao.getActiveProviders();
        List<ProviderOption> options = new ArrayList<>();
        if (activeProviders != null) {
            for (Provider provider : activeProviders) {
                if (provider == null) {
                    continue;
                }
                String currentProviderNo = Objects.toString(provider.getProviderNo(), "");
                String formattedName = Objects.toString(provider.getFormattedName(), "");
                options.add(new ProviderOption(currentProviderNo, formattedName,
                        providerNo != null && providerNo.equals(provider.getProviderNo())));
            }
        }

        String startDateText = Objects.toString(rawStartDate, "");
        String endDateText = Objects.toString(rawEndDate, "");

        if (providerNo == null) {
            return new UsageReportViewModel(options, "", startDateText, endDateText,
                    false, 0, List.of(), 0, null, 0, 0, 0, 0, 0, 0L);
        }

        List<Demographic> demoList = demographicDao.getDemographicByProvider(providerNo);
        int total = demoList == null ? 0 : demoList.size();
        int[] bandCounts = new int[5];
        int[] bandMales = new int[5];
        int[] bandFemales = new int[5];

        if (demoList != null) {
            for (Demographic demo : demoList) {
                if (demo == null) {
                    continue;
                }
                int band = ageBandIndex(demo.getAgeInYears());
                bandCounts[band]++;
                String sex = demo.getSex();
                if ("M".equalsIgnoreCase(sex)) {
                    bandMales[band]++;
                } else if ("F".equalsIgnoreCase(sex)) {
                    bandFemales[band]++;
                }
            }
        }

        List<AgeBandRow> ageBands = List.of(
                ageBandRow("0 -19", total, bandCounts[0], bandMales[0], bandFemales[0]),
                ageBandRow("20-44", total, bandCounts[1], bandMales[1], bandFemales[1]),
                ageBandRow("45-64", total, bandCounts[2], bandMales[2], bandFemales[2]),
                ageBandRow("65-84", total, bandCounts[3], bandMales[3], bandFemales[3]),
                ageBandRow("85+", total, bandCounts[4], bandMales[4], bandFemales[4]));

        Date startDate;
        Date endDate;
        try {
            startDate = UtilDateUtilities.StringToDate(rawStartDate);
            endDate = UtilDateUtilities.StringToDate(rawEndDate);
        } catch (Exception ignored) {
            startDate = null;
            endDate = null;
        }

        Date exclusiveEndDate = UsageReportSupport.exclusiveEnd(endDate);
        Date inclusiveEndDate = UsageReportSupport.inclusiveEnd(endDate);

        List<?> appointments = appointmentDao.findByDateRangeAndProvider(startDate, exclusiveEndDate, providerNo);
        int scheduledAppointments = appointments == null ? 0 : appointments.size();
        Integer billingCount = UsageReportSupport.billedPatientCount(
                billingOnHeaderDao, providerNo, startDate, inclusiveEndDate);
        int encounterNoteCount = caseManagementNoteDao.getNoteCountForProviderForDateRange(
                providerNo, startDate, inclusiveEndDate);
        int problemListCount = caseManagementNoteDao.getNoteCountForProviderForDateRangeWithIssueId(
                providerNo, startDate, inclusiveEndDate, "Concerns");
        int storedDocumentsCount = documentDao.getNumberOfDocumentsAttachedToAProviderDemographics(
                providerNo, startDate, inclusiveEndDate);
        int rxNewRenewalsCount = drugDao.getNumberOfDemographicsWithRxForProvider(
                providerNo, startDate, inclusiveEndDate, true);
        int remindersAlertsCount = caseManagementNoteDao.getNoteCountForProviderForDateRangeWithIssueId(
                providerNo, startDate, inclusiveEndDate, "Reminders");

        CustomFilter customFilter = new CustomFilter();
        customFilter.setProvider(providerNo);
        customFilter.setStartDate(startDate);
        customFilter.setEndDate(inclusiveEndDate);
        List<?> ticklers = ticklerManager.getTicklers(loggedInInfo, customFilter);
        remindersAlertsCount += ticklers == null ? 0 : ticklers.size();

        long labsCount = providerInboxRoutingDao.countLabsReceivedByProvider(providerNo, startDate, exclusiveEndDate);

        return new UsageReportViewModel(
                options,
                providerNo,
                startDateText,
                endDateText,
                true,
                total,
                ageBands,
                scheduledAppointments,
                billingCount,
                encounterNoteCount,
                problemListCount,
                storedDocumentsCount,
                rxNewRenewalsCount,
                remindersAlertsCount,
                labsCount);
    }

    private static int ageBandIndex(int age) {
        if (age <= 19) {
            return 0;
        }
        if (age <= 44) {
            return 1;
        }
        if (age <= 64) {
            return 2;
        }
        if (age <= 84) {
            return 3;
        }
        return 4;
    }

    private static AgeBandRow ageBandRow(String label, int total, int count, int maleCount, int femaleCount) {
        return new AgeBandRow(
                label,
                UsageReportSupport.percentage(total, count),
                UsageReportSupport.percentage(count, maleCount),
                UsageReportSupport.percentage(count, femaleCount));
    }
}
