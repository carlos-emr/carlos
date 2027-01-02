/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.model.LabTest;

/**
 * One test of a laboratory report as staff typed it. Its fields are named {@code test_<row>.<field>}; a test that the
 * user has removed leaves a gap in the numbers.
 *
 * @param id repeats the row
 */
record ManualLabTestInput(int row, String id, String date, String name, String description, String codeType,
                          String code, String value, String unit, String rangeLow, String rangeHigh, String rangeText,
                          String flag, String status, String blocked, String notes) {

    static final String INVALID = "oscarMDS.createLab.validation.invalidTest";

    private static final Pattern ROW = Pattern.compile("test_([1-9][0-9]{0,8})\\.id");
    private static final Pattern NAME = Pattern.compile(LabTest.TEST_NAME_PATTERN);

    /** @return the tests of the form in the order of the page, in which they may not arrive */
    static List<ManualLabTestInput> read(HttpServletRequest request) {
        return request.getParameterMap().keySet().stream().map(ROW::matcher).filter(Matcher::matches)
                .map(matcher -> Integer.valueOf(matcher.group(1))).sorted().map(row -> read(request, row)).toList();
    }

    private static ManualLabTestInput read(HttpServletRequest request, int row) {
        String prefix = "test_" + row + ".";
        return new ManualLabTestInput(row, request.getParameter(prefix + "id"),
                request.getParameter(prefix + "valDate"), request.getParameter(prefix + "lab_test_name"),
                request.getParameter(prefix + "test_descr"), request.getParameter(prefix + "codeType"),
                request.getParameter(prefix + "code"), request.getParameter(prefix + "codeVal"),
                request.getParameter(prefix + "codeUnit"), request.getParameter(prefix + "refRangeLow"),
                request.getParameter(prefix + "refRangeHigh"), request.getParameter(prefix + "refRangeText"),
                request.getParameter(prefix + "flag"), request.getParameter(prefix + "stat"),
                request.getParameter(prefix + "blocked"), request.getParameter(prefix + "labnotes"));
    }

    /** @return the key of the text that tells the user what to repair, or {@code null} */
    String problem() {
        if (!Integer.toString(row).equals(id) || name == null || !NAME.matcher(name).matches()
                || date == null || date.isBlank()) {
            return INVALID;
        }
        return ManualLabForm.readDateAndTime(date) == null ? "oscarMDS.createLab.validation.testDate" : null;
    }

    LabTest toLabTest() {
        LabTest test = new LabTest();
        test.setDate(ManualLabForm.readDateAndTime(date));
        test.setName(name);
        test.setDescription(description);
        test.setCodeType(codeType);
        test.setCode(code);
        test.setCodeValue(value);
        test.setCodeUnit(unit);
        test.setRefRangeLow(rangeLow);
        test.setRefRangeHigh(rangeHigh);
        test.setRefRangeText(rangeText);
        test.setFlag(flag);
        test.setStat(status);
        test.setBlocked(blocked);
        test.setNotes(notes);
        return test;
    }
}
