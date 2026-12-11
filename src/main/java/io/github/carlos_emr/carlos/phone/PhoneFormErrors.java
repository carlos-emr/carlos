/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.phone;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** The error-page response to an interactive save. Back returns to the submitted form. */
public final class PhoneFormErrors {
    private PhoneFormErrors() {
    }

    /** A server-selected continuation for a refused write; request keys are explicitly allowlisted. */
    public static void retry(HttpServletRequest request, String action, Map<String, String> editableLabels,
                             java.util.Collection<String> preserved, Map<String, String> fixed) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String field : editableLabels.keySet()) {
            String value = request.getParameter(field);
            values.put(field, value == null ? "" : value);
        }
        Map<String, java.util.List<String>> hidden = new LinkedHashMap<>();
        for (String field : preserved) {
            String[] submitted = request.getParameterValues(field);
            if (submitted != null) hidden.put(field, java.util.List.of(submitted));
        }
        fixed.forEach((field, value) -> hidden.put(field, java.util.List.of(value)));
        request.setAttribute("phoneRetryAction", action);
        request.setAttribute("phoneRetryValues", values);
        request.setAttribute("phoneRetryLabels", editableLabels);
        request.setAttribute("phoneRetryHidden", hidden);
    }

    public static String refuse(HttpServletRequest request, HttpServletResponse response, PhoneFormResult result,
                                Map<String, String> labelKeys) {
        var locale = LocaleUtils.resolveBundleLocale(request);
        var messages = new java.util.LinkedHashMap<String, String>();
        result.errors().forEach((name, key) -> {
            String label = LocaleUtils.getMessage(locale, labelKeys.get(name));
            String message = LocaleUtils.getMessage(locale, key);
            messages.put(name, label + ": " + new MessageFormat(message, locale)
                    .format(result.errorArguments().getOrDefault(name, new Object[0])));
        });
        request.setAttribute("phoneFormErrors", result.errors());
        request.setAttribute("phoneFormMessages", new ArrayList<>(messages.values()));
        request.setAttribute("phoneMessagesByInput", messages);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return "phoneError";
    }
}
