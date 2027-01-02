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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.DateInMonthTable;

/**
 * Assembles {@link ReportCalendarPopupViewModel} for {@code oscarReport/oscarReportCalendarPopup.jsp},
 * validating calendar date parameters so unreadable values yield HTTP 400 instead of HTTP 500 (DEF-054).
 *
 * @since 2027-01-01
 */
@Service
public class ReportCalendarPopupViewModelAssembler {

    private static final int MIN_YEAR = 1;
    private static final int MAX_YEAR = 9999;
    private static final int MIN_MONTH = 1;
    private static final int MAX_MONTH = 12;
    private static final int MAX_DELTA_MONTHS = 1200;

    /**
     * Parses calendar parameters and constructs the month grid view model.
     *
     * @param yearParam  String requested year parameter
     * @param monthParam String requested 1-based month parameter (1–12)
     * @param deltaParam String optional month offset parameter
     * @param fieldType  String opener field name
     * @param formName   String opener form name
     * @return ReportCalendarPopupViewModel resolved calendar grid and navigation metadata
     * @throws ResponseStatusException with {@link HttpStatus#BAD_REQUEST} when year, month, or delta cannot be parsed or is out of range
     */
    public ReportCalendarPopupViewModel assemble(String yearParam, String monthParam, String deltaParam,
                                                 String fieldType, String formName) {
        int year = parseBoundedInt(yearParam, MIN_YEAR, MAX_YEAR, "year");
        int month = parseBoundedInt(monthParam, MIN_MONTH, MAX_MONTH, "month");
        int delta = deltaParam == null || deltaParam.isBlank()
                ? 0
                : parseBoundedInt(deltaParam, -MAX_DELTA_MONTHS, MAX_DELTA_MONTHS, "delta");

        GregorianCalendar calendar = new GregorianCalendar(year, month - 1, 1);
        calendar.add(Calendar.MONTH, delta);
        int resolvedYear = calendar.get(Calendar.YEAR);
        int resolvedMonth = calendar.get(Calendar.MONTH) + 1;
        if (resolvedYear < MIN_YEAR || resolvedYear > MAX_YEAR) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Calendar year out of range");
        }

        int[][] grid = new DateInMonthTable(resolvedYear, resolvedMonth - 1, 1).getMonthDateGrid();
        List<List<Integer>> weeks = new ArrayList<>();
        if (grid != null) {
            for (int[] row : grid) {
                List<Integer> cells = new ArrayList<>(7);
                if (row != null) {
                    for (int day : row) {
                        cells.add(day);
                    }
                }
                weeks.add(cells);
            }
        }
        return new ReportCalendarPopupViewModel(resolvedYear, resolvedMonth, fieldType, formName, weeks);
    }

    private static int parseBoundedInt(String raw, int min, int max, String name) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing calendar parameter: " + name);
        }
        int parsed;
        try {
            parsed = Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid calendar parameter: " + name, ex);
        }
        if (parsed < min || parsed > max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Out-of-range calendar parameter: " + name);
        }
        return parsed;
    }
}
