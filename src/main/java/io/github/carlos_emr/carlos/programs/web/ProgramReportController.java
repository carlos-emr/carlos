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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.programs.dto.ProgramReportRowDto;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;

/**
 * The activity and waiting times of the clinical programs in a period, as a page and as a CSV file.
 *
 * @since 2026-12-13
 */
@Controller
public class ProgramReportController {

    private static final int DEFAULT_RANGE_DAYS = 90;

    private final ProgramReferralManager referralManager;

    public ProgramReportController(ProgramReferralManager referralManager) {
        this.referralManager = referralManager;
    }

    @GetMapping(path = "/programs/ProgramReport", params = "!method")
    @RequiresPrivilege({"_program", "_admin", "_admin.programs", "_admin.reporting"})
    public String show(LoggedInInfo user, @ModelAttribute ProgramReportForm form, Model model) {
        Period period = Period.of(form);
        model.addAttribute("startDate", period.start().toString());
        model.addAttribute("endDate", period.end().toString());
        model.addAttribute("selectedProgramId", form.programId());
        model.addAttribute("accessiblePrograms", referralManager.getAccessibleProgramsForReport(user));
        model.addAttribute("reportRows", rows(user, period, form.programId()));
        return "programs/programReport";
    }

    @GetMapping("/programs/ProgramReportExportCsv")
    @RequiresPrivilege({"_program", "_admin", "_admin.programs", "_admin.reporting"})
    public void exportCsv(LoggedInInfo user, @ModelAttribute ProgramReportForm form, HttpServletResponse response)
            throws IOException {
        String csv = referralManager.formatReportCsv(rows(user, Period.of(form), form.programId()));
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"clinical-program-report.csv\"");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(csv);
    }

    private List<ProgramReportRowDto> rows(LoggedInInfo user, Period period, Integer programId) {
        ZoneId zone = ZoneId.systemDefault();
        return referralManager.buildReport(user, Date.from(period.start().atStartOfDay(zone).toInstant()),
                Date.from(period.end().atTime(LocalTime.MAX).atZone(zone).toInstant()), programId);
    }

    /** The days of the report, the earlier one first. A date that is missing or cannot be read has a default. */
    private record Period(LocalDate start, LocalDate end) {

        static Period of(ProgramReportForm form) {
            LocalDate today = LocalDate.now(ZoneId.systemDefault());
            LocalDate start = day(form.startDate(), today.minusDays(DEFAULT_RANGE_DAYS));
            LocalDate end = day(form.endDate(), today);
            return end.isBefore(start) ? new Period(end, start) : new Period(start, end);
        }

        private static LocalDate day(String text, LocalDate missing) {
            try {
                return StringUtils.isBlank(text) ? missing : LocalDate.parse(text.trim());
            } catch (DateTimeParseException unreadable) {
                return missing;
            }
        }
    }
}
