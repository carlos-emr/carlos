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
package io.github.carlos_emr.carlos.share.gate;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;

/**
 * What the calendar popup ({@code share/CalendarPopup.jsp}) accepts as the page or the field that gets the chosen date.
 *
 * @since 2026-12-29
 */
public final class CalendarPopupParameters {

    /** Prefix identifying a form-field write-back target in {@code param}. */
    public static final String FORM_DATE_BOX_PREFIX = "&formdatebox=";

    /** Strictly allows {@code document.forms[N].<identifier>.value}. */
    private static final Pattern FORM_DATE_BOX_PATTERN =
            Pattern.compile("^document\\.forms\\[([0-9]{1,3})\\]\\.([A-Za-z_][A-Za-z0-9_]{0,63})\\.value$");

    /** Reserved JS prototype and HTMLFormControlsCollection property names rejected as target fields. */
    private static final Set<String> FORBIDDEN_FIELD_NAMES = Set.of(
            "__proto__", "constructor", "prototype", "item", "namedItem", "length", "toString", "valueOf");

    /** Allowed query parameter key characters for non-formdatebox tails (non-nested, linear time). */
    private static final Pattern SAFE_QUERY_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]+$");

    /** Allowed query parameter value characters for non-formdatebox tails (non-nested, linear time). */
    private static final Pattern SAFE_QUERY_VALUE_PATTERN = Pattern.compile("^[A-Za-z0-9_.,:+/%-]*$");

    /**
     * Parsed, validated form-field target inside {@code opener.document.forms}.
     *
     * @param formIndex int non-negative index into {@code opener.document.forms}
     * @param fieldName String validated element name inside {@code form.elements}
     */
    public record FormDateBoxTarget(int formIndex, String fieldName) {
    }

    private CalendarPopupParameters() {
    }

    /**
     * Parses a {@code &formdatebox=...} parameter value into a validated
     * {@link FormDateBoxTarget}.
     *
     * @param param String raw {@code param} query string (may be {@code null})
     * @return Optional validated target when {@code param} matches the strict form-field grammar
     */
    public static Optional<FormDateBoxTarget> parseFormDateBoxTarget(String param) {
        if (param == null || !param.startsWith(FORM_DATE_BOX_PREFIX)) {
            return Optional.empty();
        }
        String expression = param.substring(FORM_DATE_BOX_PREFIX.length());
        Matcher matcher = FORM_DATE_BOX_PATTERN.matcher(expression);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String fieldName = matcher.group(2);
        if (FORBIDDEN_FIELD_NAMES.contains(fieldName)) {
            return Optional.empty();
        }
        return Optional.of(new FormDateBoxTarget(Integer.parseInt(matcher.group(1)), fieldName));
    }

    /**
     * Validates that {@code urlfrom} is either blank (when {@code &formdatebox=} is used)
     * or a safe same-origin relative redirect target accepted by
     * {@link RedirectValidationUtils#isValidRelativeRedirect(String)}.
     *
     * @param urlfrom String candidate opener URL (may be {@code null})
     * @return boolean {@code true} when safe for same-origin navigation
     */
    public static boolean isValidUrlFrom(String urlfrom) {
        if (urlfrom == null || urlfrom.isEmpty()) {
            return true;
        }
        return RedirectValidationUtils.isValidRelativeRedirect(urlfrom);
    }

    /**
     * Validates that a non-{@code formdatebox} {@code param} tail contains only
     * safe {@code &key=value} query pairs (or is empty), scanning linearly without
     * nested regex quantifiers.
     *
     * @param param String candidate query tail (may be {@code null})
     * @return boolean {@code true} when safe to append to a same-origin URL
     */
    public static boolean isValidQueryTail(String param) {
        if (param == null || param.isEmpty()) {
            return true;
        }
        if (param.charAt(0) != '&') {
            return false;
        }
        int start = 1;
        int len = param.length();
        while (true) {
            int amp = param.indexOf('&', start);
            int end = amp < 0 ? len : amp;
            int eq = param.indexOf('=', start);
            if (eq <= start || eq >= end) {
                return false;
            }
            String key = param.substring(start, eq);
            String value = param.substring(eq + 1, end);
            if (!SAFE_QUERY_KEY_PATTERN.matcher(key).matches()
                    || !SAFE_QUERY_VALUE_PATTERN.matcher(value).matches()) {
                return false;
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return true;
    }
}
