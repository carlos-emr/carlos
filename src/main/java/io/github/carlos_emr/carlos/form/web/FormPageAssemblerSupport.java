/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;

/**
 * Stateless helper methods shared by form page view-model assemblers.
 *
 * @since 2027-01-01
 */
public final class FormPageAssemblerSupport {

    /** Marker emitted by {@code FrmRecord} readers for checked checkboxes. */
    private static final String CHECKED_MARKER = "checked='checked'";

    private FormPageAssemblerSupport() {
    }

    /**
     * Converts a {@link Properties} instance into an unmodifiable {@code Map<String, String>}, skipping {@code null}
     * keys and normalizing {@code null} values to empty strings.
     *
     * @param props Properties source properties, may be {@code null}
     * @return Map&lt;String, String&gt; immutable copy of entries
     */
    public static Map<String, String> propertiesToMap(Properties props) {
        if (props == null || props.isEmpty()) {
            return Map.of();
        }
        Map<String, String> map = new LinkedHashMap<>(props.size());
        for (Map.Entry<Object, Object> entry : props.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            String key = String.valueOf(entry.getKey());
            String value = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
            map.put(key, value);
        }
        return Collections.unmodifiableMap(map);
    }

    /**
     * Returns {@code "checked"} when the stored value equals the legacy {@code FrmRecord} checked marker, otherwise
     * returns an empty string.
     *
     * @param values Map&lt;String, String&gt; form values map
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public static String checkedAttr(Map<String, String> values, String column) {
        return values != null && CHECKED_MARKER.equals(values.get(column)) ? "checked" : "";
    }

    /**
     * Returns {@code "checked"} when the stored value equals {@code expected} (or any non-blank trimmed match),
     * otherwise returns an empty string.
     *
     * @param values   Map&lt;String, String&gt; form values map
     * @param column   String column key
     * @param expected String stored value representing checked state
     * @return String {@code "checked"} or {@code ""}
     */
    public static String checkedAttrMatching(Map<String, String> values, String column, String expected) {
        if (values == null || expected == null) {
            return "";
        }
        return expected.equals(values.get(column)) ? "checked" : "";
    }

    /**
     * Returns {@code true} when the stored value represents a checked checkbox marker.
     *
     * @param value String raw stored value, may be {@code null}
     * @return boolean {@code true} for {@code checked='checked'}, {@code checked="checked"}, or {@code checked}
     */
    public static boolean isCheckedValue(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return CHECKED_MARKER.equals(trimmed)
                || "checked=\"checked\"".equals(trimmed)
                || "checked".equalsIgnoreCase(trimmed);
    }

    /**
     * Parses a form revision ID string, returning {@code 0} when blank.
     *
     * @param raw String request parameter value
     * @return int parsed revision ID
     * @throws NumberFormatException when {@code raw} is non-blank and not a valid integer
     */
    public static int parseFormId(String raw) {
        return StringUtils.isBlank(raw) ? 0 : Integer.parseInt(raw.trim());
    }

    /**
     * Extracts an immutable snapshot of single-value request parameters from {@code request}.
     *
     * @param request HttpServletRequest active HTTP request, may be {@code null}
     * @return Map&lt;String, String&gt; immutable map of parameter name to first value
     */
    public static Map<String, String> extractRequestParameters(HttpServletRequest request) {
        if (request == null || request.getParameterMap().isEmpty()) {
            return Map.of();
        }
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && entry.getValue().length > 0) {
                copy.put(entry.getKey(), entry.getValue()[0]);
            }
        }
        return Collections.unmodifiableMap(copy);
    }
}
