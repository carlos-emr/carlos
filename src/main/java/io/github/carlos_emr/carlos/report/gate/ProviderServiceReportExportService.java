/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.io.IOException;
import java.io.PrintWriter;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.text.StringEscapeUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.web.ProviderServiceReportUIBean;

/**
 * Streams the provider service encounter summary CSV formerly rendered by
 * {@code oscarReport/provider_service_report_export.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ProviderServiceReportExportService {

    private static final Logger log = MiscUtils.getLogger();
    private static final String MONTH_PATTERN = "[0-9]{2}/[0-9]{4}";
    private static final String CSV_HEADER = String.join(",",
            "Agency Name",
            "Program Name",
            "Program Type",
            "Date",
            "total encounters face to face",
            "total encounters by phone",
            "total encounters with out client",
            "unique client encountered face to face",
            "unique clients encountered by phone",
            "unique clients encountered with out client",
            "total unique clients encountered");

    private final ClinicDAO clinicDao;
    private final ProgramDao programDao;
    private final SecRoleDao secRoleDao;
    private final CaseManagementNoteDAO caseManagementNoteDAO;

    /**
     * Creates the export service.
     *
     * @param clinicDao             ClinicDAO used to resolve the agency display name
     * @param programDao            ProgramDao used to load active programs
     * @param secRoleDao            SecRoleDao used to locate the doctor role
     * @param caseManagementNoteDAO CaseManagementNoteDAO used to count encounters
     */
    public ProviderServiceReportExportService(
            ClinicDAO clinicDao,
            ProgramDao programDao,
            SecRoleDao secRoleDao,
            @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO caseManagementNoteDAO) {
        this.clinicDao = clinicDao;
        this.programDao = programDao;
        this.secRoleDao = secRoleDao;
        this.caseManagementNoteDAO = caseManagementNoteDAO;
    }

    /**
     * Validates the requested {@code MM/yyyy} month bounds and writes the UTF-8 CSV attachment.
     *
     * @param startDateString String inclusive start month ({@code MM/yyyy})
     * @param endDateString   String inclusive end month ({@code MM/yyyy})
     * @param response        HttpServletResponse target download response
     * @throws IOException if writing the response body fails
     */
    public void writeCsv(String startDateString, String endDateString, HttpServletResponse response)
            throws IOException {
        SimpleDateFormat monthParser = new SimpleDateFormat("MM/yyyy", Locale.ROOT);
        monthParser.setLenient(false);
        Date startDate;
        Date endDate;
        try {
            if (startDateString == null || endDateString == null
                    || !startDateString.matches(MONTH_PATTERN)
                    || !endDateString.matches(MONTH_PATTERN)) {
                throw new ParseException("Invalid report month", 0);
            }
            startDate = monthParser.parse(startDateString);
            endDate = monthParser.parse(endDateString);
            ProviderServiceReportUIBean.validateDateRange(startDate, endDate);
        } catch (ParseException | IllegalArgumentException ex) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Select a valid start and end month within "
                            + ProviderServiceReportUIBean.MAX_MONTH_SPAN + " months");
            return;
        }

        ProviderServiceReportUIBean reportBean = new ProviderServiceReportUIBean(
                startDate, endDate, programDao, secRoleDao, caseManagementNoteDAO);
        List<ProviderServiceReportUIBean.DataRow> rows = reportBean.getDataRows();
        if (rows == null) {
            log.error("Provider service report export unavailable: doctor role is not configured");
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Provider service report cannot be generated");
            return;
        }

        Clinic clinic = clinicDao.getClinic();
        String agencyName = clinic == null || clinic.getClinicName() == null ? "" : clinic.getClinicName();
        SimpleDateFormat fileDateFormat = new SimpleDateFormat("yyyy-MM", Locale.ROOT);
        String filename = "provider_service_" + fileDateFormat.format(startDate)
                + "_" + fileDateFormat.format(endDate) + ".csv";

        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition",
                ContentDispositionHeader.attachment(filename, "provider_service.csv"));
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");

        PrintWriter out = response.getWriter(); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- UTF-8 CSV download with text/csv, attachment, and nosniff headers; not HTML
        out.write(CSV_HEADER);
        out.write('\n');
        for (ProviderServiceReportUIBean.DataRow row : rows) {
            StringBuilder sb = new StringBuilder();
            sb.append(ProviderServiceReportUIBean.csvLabel(agencyName)).append(',');
            sb.append(ProviderServiceReportUIBean.csvLabel(row.programName)).append(',');
            sb.append(ProviderServiceReportUIBean.csvLabel(row.programType)).append(',');
            sb.append(StringEscapeUtils.escapeCsv(row.date)).append(',');
            sb.append(row.encounterCounts.nonUniqueCounts.get(EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT))
                    .append(',');
            sb.append(row.encounterCounts.nonUniqueCounts.get(EncounterUtil.EncounterType.TELEPHONE_WITH_CLIENT))
                    .append(',');
            sb.append(row.encounterCounts.nonUniqueCounts.get(EncounterUtil.EncounterType.ENCOUNTER_WITH_OUT_CLIENT))
                    .append(',');
            sb.append(row.encounterCounts.uniqueCounts.get(EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT))
                    .append(',');
            sb.append(row.encounterCounts.uniqueCounts.get(EncounterUtil.EncounterType.TELEPHONE_WITH_CLIENT))
                    .append(',');
            sb.append(row.encounterCounts.uniqueCounts.get(EncounterUtil.EncounterType.ENCOUNTER_WITH_OUT_CLIENT))
                    .append(',');
            sb.append(row.encounterCounts.totalUniqueCount);
            out.write(sb.toString());
            out.write('\n');
        }
        out.flush();
    }
}
