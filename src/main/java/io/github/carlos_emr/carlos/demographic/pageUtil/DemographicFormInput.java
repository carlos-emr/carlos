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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/** Reads the fields that the registration form and the Master Record have in common. */
final class DemographicFormInput {

    private static final Pattern THREE_BOXES = Pattern.compile("(?!0000)[0-9]{4}-[0-9]{1,2}-[0-9]{1,2}");
    private static final DateTimeFormatter CALENDAR_DATE =
            DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private DemographicFormInput() {
    }

    /** The middle names as they are stored: the word "null" is no name. */
    // The comparison ignores case for a word of our own pages; it decides about no right.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares with a word of our own pages; decides about no right")
    static String middleNames(String submitted) {
        String middleNames = StringUtils.trimToEmpty(submitted);
        return "null".equalsIgnoreCase(middleNames) ? "" : middleNames;
    }

    /**
     * Reads a date that is written in three boxes.
     *
     * @param label  the name of the date on the form
     * @param errors takes a message if there is no such day
     * @return the date, or {@code null} if a box is empty or there is no such day
     */
    static Date date(String year, String month, String day, String label, List<String> errors) {
        if (StringUtils.isAnyBlank(year, month, day)) {
            return null;
        }
        return date(year.trim() + '-' + month.trim() + '-' + day.trim(), label, errors);
    }

    /**
     * Reads a date that is written as {@code yyyy-mm-dd}.
     *
     * @param label  the name of the date on the form
     * @param errors takes a message if there is no such day
     * @return the date, or {@code null} if there is no such day
     */
    static Date date(String entered, String label, List<String> errors) {
        String written = entered.trim();
        if (THREE_BOXES.matcher(written).matches()) {
            try {
                return new Date(java.sql.Date.valueOf(LocalDate.parse(written, CALENDAR_DATE)).getTime());
            } catch (DateTimeParseException _) {
                // A day such as 31 February is refused like text that is no date.
            }
        }
        errors.add(label + " is not a valid calendar date.");
        return null;
    }
}
