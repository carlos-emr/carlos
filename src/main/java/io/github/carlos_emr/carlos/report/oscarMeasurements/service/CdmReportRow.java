/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.util.List;

/**
 * A row that the user ticked on the form of a chronic disease report: one kind of measurement in a time window.
 *
 * @param type         the code of the measurement type, one of those that the form showed
 * @param instructions the measuring instructions that are ticked
 * @param startDate    first day, as it was typed
 * @param endDate      last day, as it was typed
 * @param asked        what the report asks for each patient
 */
public record CdmReportRow<T>(String type, List<String> instructions, String startDate, String endDate, T asked) {

    /** A value that the reading has to be above or below; for an answer such as {@code Yes} the answer itself. */
    public record Guideline(String comparator, String value) {
        public static final String ABOVE = ">";
        public static final String BELOW = "<";
    }

    public record Range(String lower, String upper) {
    }

    /** How often a test was done. */
    public record Frequency(int exactly, int moreThan, int lessThan) {
    }
}
