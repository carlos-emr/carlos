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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles {@link PathNetDemoSelectViewModel} for {@code lab/CA/BC/demo_select.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class PathNetDemoSelectViewModelAssembler {

    private static final int PAGE_SIZE = 10;
    private static final List<String> VALID_COLUMNS = List.of(
            "DemographicNo", "LastName", "FirstName", "ChartNo", "Sex", "YearOfBirth", "PatientStatus");

    private final DemographicDao demographicDao;

    /**
     * Creates the assembler.
     *
     * @param demographicDao DemographicDao patient search repository
     */
    public PathNetDemoSelectViewModelAssembler(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    /**
     * Searches patients for linking a PathNet report.
     *
     * @param pid String validated positive numeric PathNet PID
     * @param rawKeyword String optional search keyword
     * @param rawColumn String optional column to search
     * @param rawOrderBy String optional sort column
     * @param rawStartLimit String optional pagination offset
     * @param contextPath String servlet context path
     * @return PathNetDemoSelectViewModel immutable page model
     */
    public PathNetDemoSelectViewModel assemble(String pid, String rawKeyword, String rawColumn, String rawOrderBy,
            String rawStartLimit, String contextPath) {
        String startLimit = Misc.check(rawStartLimit, "0");
        int start = ConversionUtils.fromIntString(startLimit).intValue();
        String orderBy = Misc.check(rawOrderBy, "LastName");
        if (!VALID_COLUMNS.contains(orderBy)) {
            orderBy = "LastName";
        }
        String column = Misc.check(rawColumn, null, orderBy);
        if (column != null && !column.isEmpty() && !VALID_COLUMNS.contains(column)) {
            column = orderBy;
        }
        String keywordText = Misc.check(rawKeyword, "");
        Object keywordValue = "DemographicNo".equals(column) ? ConversionUtils.fromIntString(keywordText) : keywordText;
        Object keywordForSearch = (keywordValue == null || "".equals(keywordValue)) ? ""
                : ("DemographicNo".equals(column) ? keywordValue : keywordValue + "%");

        List<Demographic> demographics = demographicDao.findByField(column, keywordForSearch, orderBy, start);
        List<PathNetDemoSelectViewModel.Row> rows = new ArrayList<>();
        boolean odd = true;
        for (Demographic demo : demographics) {
            rows.add(new PathNetDemoSelectViewModel.Row(
                    String.valueOf(demo.getDemographicNo()),
                    Misc.toUpperLowerCase(demo.getLastName()),
                    Misc.toUpperLowerCase(demo.getFirstName()),
                    Misc.check(demo.getChartNo(), ""),
                    Misc.check(demo.getSex(), ""),
                    demo.getBirthDayAsString(),
                    Misc.check(demo.getPatientStatus(), ""),
                    odd));
            odd = !odd;
        }

        String base = (contextPath == null ? "" : contextPath) + "/lab/CA/BC/ViewDemoSelect";
        String previousUrl = start > 0
                ? pagedUrl(base, String.valueOf(keywordValue), pid, column, orderBy, start - PAGE_SIZE)
                : "";
        String nextUrl = rows.size() == PAGE_SIZE
                ? pagedUrl(base, String.valueOf(keywordValue), pid, column, orderBy, start + PAGE_SIZE)
                : "";

        return new PathNetDemoSelectViewModel(
                pid,
                String.valueOf(keywordValue),
                column == null ? "" : column,
                sortUrl(base, String.valueOf(keywordValue), pid, column, "DemographicNo"),
                sortUrl(base, String.valueOf(keywordValue), pid, column, null),
                sortUrl(base, String.valueOf(keywordValue), pid, column, "FirstName"),
                sortUrl(base, String.valueOf(keywordValue), pid, column, "ChartNo"),
                sortUrl(base, String.valueOf(keywordValue), pid, column, "Sex"),
                sortUrl(base, String.valueOf(keywordValue), pid, column, "YearOfBirth"),
                sortUrl(base, String.valueOf(keywordValue), pid, column, "PatientStatus"),
                previousUrl,
                nextUrl,
                rows);
    }

    private static String sortUrl(String base, String keyword, String pid, String column, String orderBy) {
        LocalAddress address = LocalAddress.of(base)
                .with("keyword", keyword)
                .with("pid", pid)
                .withOptional("column", column);
        if (orderBy != null) {
            address.with("orderby", orderBy);
        }
        return address.toString();
    }

    private static String pagedUrl(String base, String keyword, String pid, String column, String orderBy, int offset) {
        return LocalAddress.of(base)
                .with("keyword", keyword)
                .with("pid", pid)
                .withOptional("column", column)
                .with("orderby", orderBy)
                .with("startLimit", offset)
                .toString();
    }
}
