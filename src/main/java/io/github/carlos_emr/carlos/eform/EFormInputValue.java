/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.nodes.Element;

import com.google.common.base.Ascii;

/**
 * Whether an eForm input shows a value as it was given.
 *
 * <p>HTML gives number, slider, date and time inputs a format of their own. A browser shows such an
 * input empty, or a slider at another position, when its {@code value} does not fit, and then
 * submits that instead. A value from outside the browser is therefore checked here before it is
 * stored: a stored answer that the form does not show would be lost at the next save, unseen.</p>
 *
 * <p>Whether an e-mail or web address is well formed is not checked. A browser shows it either way.</p>
 *
 * @since 2026-12-24
 */
final class EFormInputValue {

    /** HTML's valid floating-point number: no leading "+", no trailing point, no spaces, no comma. */
    private static final Pattern NUMBER = Pattern.compile("-?(?:\\d+(?:\\.\\d+)?|\\.\\d+)(?:[eE][+-]?\\d+)?");
    private static final Pattern MONTH = Pattern.compile("(\\d{4})-(?:0[1-9]|1[0-2])");
    private static final Pattern WEEK = Pattern.compile("(\\d{4})-W(\\d{2})");
    private static final String MINUTES = "(?:[01]\\d|2[0-3]):[0-5]\\d";
    private static final Pattern TIME = Pattern.compile(MINUTES + "(?::[0-5]\\d(?:\\.\\d{1,3})?)?");
    /** A browser rewrites a date and time to its shortest form: no zero seconds, no trailing zeros. */
    private static final Pattern SHORTEST_TIME =
            Pattern.compile(MINUTES + "(?::(?:0[1-9]|[1-5]\\d|[0-5]\\d\\.\\d{0,2}[1-9]))?");

    private static final int DATE_LENGTH = 10;
    private static final double DEFAULT_RANGE_MIN = 0;
    private static final double DEFAULT_RANGE_MAX = 100;
    private static final double STEP_TOLERANCE = 1e-9;

    private EFormInputValue() {
    }

    /**
     * Whether a browser shows {@code value} in {@code input}, and submits it again unchanged.
     *
     * @param input the control as the template has it; its limits matter only for a slider
     * @param type the control's type as {@code EForm.submittedFieldType} reads it
     * @param value the value to show; an empty one clears the control
     * @return false for a value the browser would drop, move or trim; true for every type without a
     *         format of its own, whose line breaks the caller checks
     */
    static boolean isShown(Element input, String type, String value) {
        // A slider always stands somewhere: it is the one control here that cannot be cleared.
        if (value.isEmpty()) return !"range".equals(type);
        return switch (type) {
            case "number" -> isNumber(value);
            case "range" -> isOnSlider(input, value);
            case "date" -> isDate(value);
            case "time" -> TIME.matcher(value).matches();
            case "datetime-local" -> value.length() > DATE_LENGTH && value.charAt(DATE_LENGTH) == 'T'
                    && isDate(value.substring(0, DATE_LENGTH))
                    && SHORTEST_TIME.matcher(value.substring(DATE_LENGTH + 1)).matches();
            case "month" -> {
                Matcher month = MONTH.matcher(value);
                yield month.matches() && Integer.parseInt(month.group(1)) > 0;
            }
            case "week" -> isWeek(value);
            case "email", "url" -> !isHtmlSpace(value.charAt(0)) && !isHtmlSpace(value.charAt(value.length() - 1));
            default -> true;
        };
    }

    private static boolean isNumber(String value) {
        return NUMBER.matcher(value).matches() && Double.isFinite(Double.parseDouble(value));
    }

    private static boolean isDate(String value) {
        if (value.length() != DATE_LENGTH) return false;
        try {
            return LocalDate.parse(value).getYear() > 0;
        } catch (DateTimeException invalid) {
            return false;
        }
    }

    private static boolean isWeek(String value) {
        Matcher matcher = WEEK.matcher(value);
        if (!matcher.matches()) return false;
        int year = Integer.parseInt(matcher.group(1));
        int week = Integer.parseInt(matcher.group(2));
        // 28 December always lies in the last week of its ISO year.
        return year > 0 && week > 0
                && week <= LocalDate.of(year, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    /**
     * Whether the slider can stand at {@code value}. Without a {@code min} its steps are counted from
     * the value itself, so any number within the limits is a position.
     */
    private static boolean isOnSlider(Element slider, String value) {
        if (!isNumber(value)) return false;
        double position = Double.parseDouble(value);
        double min = numberOr(slider.attr("min"), DEFAULT_RANGE_MIN);
        double max = Math.max(min, numberOr(slider.attr("max"), DEFAULT_RANGE_MAX));
        if (position < min || position > max) return false;
        if (!isNumber(slider.attr("min")) || "any".equals(Ascii.toLowerCase(slider.attr("step")))) return true;
        double step = numberOr(slider.attr("step"), 1);
        double steps = (position - min) / (step > 0 ? step : 1);
        return Math.abs(steps - Math.rint(steps)) <= STEP_TOLERANCE * Math.max(1, Math.abs(steps));
    }

    private static double numberOr(String attribute, double fallback) {
        return isNumber(attribute) ? Double.parseDouble(attribute) : fallback;
    }

    private static boolean isHtmlSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }
}
