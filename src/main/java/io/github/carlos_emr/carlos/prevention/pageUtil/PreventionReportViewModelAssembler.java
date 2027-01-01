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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.pageUtil;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportViewModel.QueryOption;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportViewModel.ReportRow;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Builds the {@link PreventionReportViewModel} for the prevention reporting page.
 */
@Service
public class PreventionReportViewModelAssembler {

    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final DemographicReportFavouriteService patientSets;
    private final AppointmentManager appointments;

    /**
     * Creates the assembler with its required collaborators.
     *
     * @param patientSets  DemographicReportFavouriteService saved patient queries
     * @param appointments AppointmentManager next-appointment lookup service
     */
    public PreventionReportViewModelAssembler(DemographicReportFavouriteService patientSets,
            AppointmentManager appointments) {
        this.patientSets = patientSets;
        this.appointments = appointments;
    }

    /**
     * Builds the view model for the initial form or a date-review refusal without report rows.
     *
     * @param patientSet           selected patient-set value (or null)
     * @param prevention           selected prevention report type (or null)
     * @param asofDate             typed or normalized as-of date (or null)
     * @param preventionDateReview whether a date-precision review warning should be shown
     * @return PreventionReportViewModel without report rows
     */
    public PreventionReportViewModel assembleForm(String patientSet, String prevention, String asofDate,
            boolean preventionDateReview) {
        String dateText = StringUtils.isNotBlank(asofDate)
                ? asofDate.strip() : LocalDate.now(ZoneId.systemDefault()).format(ISO_DATE);
        return new PreventionReportViewModel(
                loadQueryOptions(),
                StringUtils.defaultIfBlank(patientSet, "-1"),
                StringUtils.defaultIfBlank(prevention, "-1"),
                dateText,
                dateText,
                CarlosProperties.getInstance().getProperty("clinic_view", ""),
                preventionDateReview,
                false,
                false,
                false,
                0,
                0,
                "0",
                "0",
                "0",
                List.of());
    }

    /**
     * Builds the view model including report rows and summary statistics.
     *
     * @param user               LoggedInInfo current authenticated user
     * @param patientSet         normalized patient-set identifier
     * @param prevention         selected prevention report type
     * @param asofDate           normalized as-of date ({@code yyyy-MM-dd})
     * @param asDate             midnight cutoff {@link Date}
     * @param childImmunizations whether the child immunizations layout is used
     * @param eligibilityReview  whether eligibility review suppresses summary totals
     * @param ineligible         ineligible patient count string
     * @param up2date            up-to-date patient count string
     * @param percent            percentage string
     * @param unreadablePatients total unreadable patient count
     * @param reportEntries      raw report entries returned by the report engine
     * @param reportDemographics demographic records keyed by patient ID
     * @param providerNames      provider number-to-name lookup map from the session
     * @return PreventionReportViewModel ready for rendering
     */
    public PreventionReportViewModel assembleReport(LoggedInInfo user, String patientSet, String prevention,
            String asofDate, Date asDate, boolean childImmunizations, boolean eligibilityReview,
            String ineligible, String up2date, String percent, int unreadablePatients,
            List<?> reportEntries, Map<Integer, Demographic> reportDemographics, Properties providerNames) {
        Date effectiveDate = asDate == null ? new Date() : asDate;
        List<ReportRow> rows = new ArrayList<>();

        for (Object entry : reportEntries) {
            if (!(entry instanceof PreventionReportDisplay dis) || dis.demographicNo == null) {
                continue;
            }
            Demographic demo = reportDemographics == null ? null : reportDemographics.get(dis.demographicNo);
            String demoNoStr = dis.demographicNo.toString();
            if (demo == null) {
                // No patient record for this row. Keep it in the report, marked, rather than skipping it.
                rows.add(new ReportRow(
                        demoNoStr, true, "", "", "", "", "", "",
                        "", "", "", "", "", "", "",
                        "", "", "", "", "",
                        "bg-dark", true, false, "", false,
                        "------", "------", "------", ""));
                continue;
            }

            String hExt = StringUtils.defaultString(demo.getExtraValue(DemographicExt.DemographicProperty.hPhoneExt));
            String wExt = StringUtils.defaultString(demo.getExtraValue(DemographicExt.DemographicProperty.wPhoneExt));
            String sdmName = "";
            String sdmPhone = "";
            String sdmEmail = "";
            String sdmAddress = "";
            if (childImmunizations) {
                Demographic sdm = new DemographicData().getSubstituteDecisionMaker(user, demoNoStr);
                if (sdm != null) {
                    sdmName = StringUtils.defaultString(sdm.getLastName()) + ", "
                            + StringUtils.defaultString(sdm.getFirstName());
                    sdmPhone = StringUtils.defaultString(sdm.getPhone());
                    sdmEmail = StringUtils.defaultString(sdm.getEmail());
                    sdmAddress = joinAddress(sdm);
                }
            }
            String providerName = providerNames == null ? ""
                    : StringUtils.trimToEmpty(providerNames.getProperty(
                            StringUtils.defaultString(demo.getProviderNo()), ""));
            String demographicUrl = LocalAddress.of("/demographic/DemographicEdit")
                    .with("demographic_no", demoNoStr)
                    .toString();

            rows.add(new ReportRow(
                    demoNoStr,
                    false,
                    demographicUrl,
                    StringUtils.defaultString(DemographicData.getDob(demo, "-")),
                    StringUtils.defaultString(demo.getAgeAsOf(effectiveDate)),
                    StringUtils.defaultString(demo.getSex()),
                    StringUtils.defaultString(demo.getLastName()),
                    StringUtils.defaultString(demo.getFirstName()),
                    StringUtils.defaultString(demo.getPhone()),
                    hExt,
                    StringUtils.defaultString(demo.getPhone2()),
                    wExt,
                    StringUtils.defaultString(demo.getCellPhone()),
                    StringUtils.defaultString(demo.getEmail()),
                    joinAddress(demo),
                    sdmName,
                    sdmPhone,
                    sdmEmail,
                    sdmAddress,
                    nextAppointment(dis.demographicNo),
                    badgeClass(dis),
                    dis.isUnreadable(),
                    PreventionReportDisplay.STATE_ELIGIBILITY_REVIEW.equals(dis.state),
                    StringUtils.defaultString(dis.state),
                    dis.papResultPending,
                    String.valueOf(dis.numShots),
                    String.valueOf(dis.numMonths),
                    StringUtils.defaultString(dis.lastDate),
                    providerName));
        }

        return new PreventionReportViewModel(
                loadQueryOptions(),
                StringUtils.defaultIfBlank(patientSet, "-1"),
                StringUtils.defaultIfBlank(prevention, "-1"),
                StringUtils.defaultIfBlank(asofDate, UtilDateUtilities.DateToString(effectiveDate)),
                UtilDateUtilities.DateToString(effectiveDate),
                CarlosProperties.getInstance().getProperty("clinic_view", ""),
                false,
                true,
                childImmunizations,
                eligibilityReview,
                unreadablePatients,
                rows.size(),
                StringUtils.defaultString(ineligible, "0"),
                StringUtils.defaultString(up2date, "0"),
                StringUtils.defaultString(percent, "0"),
                rows);
    }

    private List<QueryOption> loadQueryOptions() {
        List<QueryOption> options = new ArrayList<>();
        List<DemographicReportFavouriteService.Favourite> favourites = patientSets.all();
        if (favourites != null) {
            for (DemographicReportFavouriteService.Favourite saved : favourites) {
                options.add(new QueryOption(String.valueOf(saved.id()), saved.name()));
            }
        }
        return options;
    }

    private String nextAppointment(Integer demographicNo) {
        try {
            return StringUtils.defaultString(appointments.getNextAppointmentDate(demographicNo));
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Could not fetch next appointment for prevention report row{}", LogSafe.exceptionTrace(e));
            return "";
        }
    }

    private static String joinAddress(Demographic demo) {
        return StringUtils.defaultString(demo.getAddress()) + " "
                + StringUtils.defaultString(demo.getCity()) + " "
                + StringUtils.defaultString(demo.getProvince()) + " "
                + StringUtils.defaultString(demo.getPostal());
    }

    private static String badgeClass(PreventionReportDisplay dis) {
        if ("green".equals(dis.color)) {
            return "bg-success";
        }
        if ("red".equals(dis.color)) {
            return "bg-danger";
        }
        if ("yellow".equals(dis.color) || "orange".equals(dis.color)) {
            return "bg-warning text-dark";
        }
        if ("pink".equals(dis.color) || "Magenta".equals(dis.color)) {
            return "bg-info";
        }
        if (dis.isUnreadable()) {
            return "bg-dark";
        }
        return "bg-secondary";
    }
}
