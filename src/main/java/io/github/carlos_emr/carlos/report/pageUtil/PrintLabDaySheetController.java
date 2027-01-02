/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.FixedDaySheetReportService;
import io.github.carlos_emr.carlos.report.FixedDaySheetReportService.Style;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Prints the day sheets that come with CARLOS. */
@Controller
public class PrintLabDaySheetController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final FixedDaySheetReportService reports;

    public PrintLabDaySheetController(FixedDaySheetReportService reports) {
        this.reports = reports;
    }

    /**
     * @param xmlStyle the name of the template; the day sheet of the laboratory if it is missing or unknown
     * @param day      the day as yyyy-MM-dd
     */
    @GetMapping("/report/printLabDaySheetAction")
    @RequiresPrivilege("_report")
    public void print(@RequestParam(required = false) String xmlStyle,
            @RequestParam(name = "input_date", required = false) String day,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            reports.writePdf(user, response, day, style(xmlStyle));
        } catch (FixedDaySheetReportService.InvalidDateException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        } catch (Exception failure) {
            if (!ReportBusyNotice.send(request, response, failure)) {
                refuse(response, failure);
            }
        }
    }

    private static Style style(String name) {
        Style style = Style.find(name);
        if (style == null && StringUtils.isNotEmpty(name)) {
            LOGGER.warn("Unknown day sheet asked for, the one of the laboratory is printed");
        }
        return style == null ? Style.LAB : style;
    }

    /** Leaves a file alone of which a part was already sent. */
    private static void refuse(HttpServletResponse response, Exception failure) {
        LOGGER.error("Day sheet generation failed: {}", LogSafe.exceptionTrace(failure));
        if (!response.isCommitted()) {
            response.reset();
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }
}
