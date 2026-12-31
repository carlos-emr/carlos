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

package io.github.carlos_emr.carlos.report.gate;

import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.EChart;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The saved versions of a patient's old chart. */
@Controller
public class ChartHistoryController {

    private static final Pattern PATIENT = Pattern.compile("[1-9]\\d{0,9}");
    private static final Pattern ROW = Pattern.compile("\\d{1,10}");
    private static final int MOST_ROWS = 100;

    private final SecurityInfoManager security;
    private final EChartDao charts;

    public ChartHistoryController(SecurityInfoManager security, EChartDao charts) {
        this.security = security;
        this.charts = charts;
    }

    /**
     * @param first the version on top of the page, 0 for the newest
     * @param size  how many versions the page shows, from 1 to {@value #MOST_ROWS}
     */
    @GetMapping("/report/ViewReportecharthistory")
    @RequiresPrivilege("_report")
    public String show(@RequestParam("demographic_no") String demographicNo,
            @RequestParam(name = "limit1", defaultValue = "0") String first,
            @RequestParam(name = "limit2", defaultValue = "10") String size,
            LoggedInInfo user, HttpServletResponse response, Model model) {
        int patient = number(PATIENT, demographicNo);
        if (!security.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("access to patient record denied");
        }
        if (!security.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        int offset = number(ROW, first);
        int rows = number(ROW, size);
        if (rows < 1 || rows > MOST_ROWS || offset > Integer.MAX_VALUE - rows - 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // One more than the page shows: it says whether there is a next page.
        List<EChart> found = charts.getChartsForDemographic(patient, offset, rows + 1);
        model.addAttribute("historyRows", found.stream().limit(rows).toList());
        model.addAttribute("historyHasNext", found.size() > rows);
        model.addAttribute("historyOffset", offset);
        model.addAttribute("historyPageSize", rows);
        response.setHeader("Cache-Control", "no-store");
        return "report/reportecharthistory";
    }

    private static int number(Pattern form, String value) {
        if (!form.matcher(value).matches() || Long.parseLong(value) > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return Integer.parseInt(value);
    }
}
