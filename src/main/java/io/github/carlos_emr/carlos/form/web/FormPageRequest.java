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

import java.util.Locale;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Immutable context passed to form page view-model assemblers for a single request.
 *
 * @param user             signed-in user context
 * @param view             logical form view name without extension (e.g., {@code formbcarpg1})
 * @param demographicNo    canonical patient demographic ID, or {@code 0} for patient-less help popups
 * @param formId           saved form revision ID, or {@code 0} for a new form
 * @param viewOnly         whether the page renders in read-only view mode ({@code view=1})
 * @param contextPath      servlet context path (e.g., {@code /carlos})
 * @param locale           resolved bundle locale for localized messages
 * @param parameters       immutable snapshot of single-value request parameters
 * @param currentProgramId active CAISI program ID from session, or {@code null}
 * @param userRole         session role string used by legacy role-object checks, or {@code null}
 * @since 2027-01-01
 */
public record FormPageRequest(
        LoggedInInfo user,
        String view,
        int demographicNo,
        int formId,
        boolean viewOnly,
        String contextPath,
        Locale locale,
        Map<String, String> parameters,
        String currentProgramId,
        String userRole) {

    public FormPageRequest {
        parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
        contextPath = StringUtils.defaultString(contextPath);
        locale = locale == null ? Locale.ENGLISH : locale;
    }

    /**
     * Returns the named request parameter, or {@code null} if absent.
     *
     * @param name String parameter name
     * @return String parameter value, or {@code null}
     */
    public String param(String name) {
        return name == null ? null : parameters.get(name);
    }

    /**
     * Returns the named request parameter, or {@code fallback} when absent or blank.
     *
     * @param name     String parameter name
     * @param fallback String value returned when the parameter is missing or blank
     * @return String resolved value
     */
    public String paramOrDefault(String name, String fallback) {
        String value = param(name);
        return StringUtils.isBlank(value) ? fallback : value;
    }

    /**
     * Parses the named request parameter as an integer, returning {@code fallback} when absent, blank, or non-numeric.
     *
     * @param name     String parameter name
     * @param fallback int value returned when parsing fails
     * @return int parsed value or {@code fallback}
     */
    public int parseIntParam(String name, int fallback) {
        String value = param(name);
        if (StringUtils.isBlank(value)) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
