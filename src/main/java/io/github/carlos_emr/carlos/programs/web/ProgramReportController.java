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
package io.github.carlos_emr.carlos.programs.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.programs.dto.ProgramReportRowDto;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Struts 7 action for Clinical Program Activity &amp; Waitlist aggregate reporting and CSV export.
 *
 * @since 2026-12-13
 */
@PageController
public class ProgramReportController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_RANGE_DAYS = 90;

    private final ProgramReferralManager referralManager;

    @FormField
    private String method;
    @FormField
    private String startDate;
    @FormField
    private String endDate;
    @FormField
    private Integer programId;

    public ProgramReportController(ProgramReferralManager referralManager) {
        this.referralManager = referralManager;
    }

    @RequestMapping(path = "/programs/ProgramReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "report", view = "/WEB-INF/jsp/programs/programReport.jsp")
    @Outcome(name = "input", status = 400)
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        LocalDate today = LocalDate.now();
        LocalDate parsedStart = parseDateOrDefault(startDate, today.minusDays(DEFAULT_RANGE_DAYS));
        LocalDate parsedEnd = parseDateOrDefault(endDate, today);
        if (parsedEnd.isBefore(parsedStart)) {
            LocalDate swap = parsedStart;
            parsedStart = parsedEnd;
            parsedEnd = swap;
        }

        ZoneId zone = ZoneId.systemDefault();
        Date startTs = Date.from(parsedStart.atStartOfDay(zone).toInstant());
        Date endTs = Date.from(parsedEnd.atTime(LocalTime.MAX).atZone(zone).toInstant());

        List<ProgramReportRowDto> reportRows =
                referralManager.buildReport(loggedInInfo, startTs, endTs, programId);

        String rawMethod = method != null ? method : request.getParameter("method");
        String action = StringUtils.trimToEmpty(rawMethod).toLowerCase(Locale.ROOT);
        if ("exportcsv".equals(action)) {
            response.setCharacterEncoding("UTF-8");
            response.setContentType("text/csv; charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=\"clinical-program-report.csv\"");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Cache-Control", "no-store");
            PrintWriter writer = response.getWriter();
            writer.write(referralManager.formatReportCsv(reportRows));
            writer.flush();
            return NONE;
        }

        request.setAttribute("startDate", parsedStart.toString());
        request.setAttribute("endDate", parsedEnd.toString());
        request.setAttribute("selectedProgramId", programId);
        request.setAttribute("accessiblePrograms", referralManager.getAccessibleProgramsForReport(loggedInInfo));
        request.setAttribute("reportRows", reportRows);
        return "report";
    }

    private static LocalDate parseDateOrDefault(String raw, LocalDate fallback) {
        String trimmed = StringUtils.trimToNull(raw);
        if (trimmed == null) {
            return fallback;
        }
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeParseException ex) {
            return fallback;
        }
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    public void setProgramId(Integer programId) {
        this.programId = programId;
    }
}
