/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The part of an address that names a form, a patient and a record. All of it is only a claim of the browser: the
 * lifecycle decides what it may open.
 *
 * @param form form id, null when the address does not name one
 * @param source source key of {@code record}, null when it is the form's own numbering
 * @param patient 0 when the address does not name one
 * @param record null for "by capture mode", otherwise {@code new}, {@code latest}, {@code latestOrNew} or a number
 */
record FormAddress(String form, String source, int patient, String record) {
    static final FormAddress NONE = new FormAddress(null, null, 0, null);
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}");
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,9}");
    private static final Set<String> WORDS = Set.of("new", "latest", "latestOrNew");

    /** Reads the address of a page or file. A parameter that is there twice is refused, whatever it is. */
    static FormAddress of(HttpServletRequest request) throws RequestRefused {
        for (var parameter : request.getParameterMap().entrySet()) {
            if (parameter.getValue().length != 1) throw new RequestRefused("The address has a parameter more than once.");
        }
        String record = request.getParameter("formId");
        if (record != null && (record.isBlank() || record.equals("0"))) record = null;
        if (record != null && !WORDS.contains(record)) {
            if (!NUMBER.matcher(record).matches() || Long.parseLong(record) > Integer.MAX_VALUE) throw new RequestRefused("The record number is not valid.");
        }
        return new FormAddress(id(request, "form"), id(request, "source"), patient(request), record);
    }

    private static String id(HttpServletRequest request, String name) throws RequestRefused {
        String value = request.getParameter(name);
        if (value == null || value.isEmpty()) return null;
        if (!ID.matcher(value).matches()) throw new RequestRefused("The form is not valid.");
        return value;
    }

    private static int patient(HttpServletRequest request) throws RequestRefused {
        String value = request.getParameter("demographic_no");
        if (value == null) return 0;
        String canonical = PatientRecordAccess.canonicalizePositiveDemographicNo(value);
        if (canonical == null) throw new RequestRefused("The patient number is not valid.");
        return Integer.parseInt(canonical);
    }

    static Integer positive(HttpServletRequest request, String name) throws RequestRefused {
        String value = request.getParameter(name);
        if (value == null || value.isEmpty() || value.equals("0")) return null;
        if (!NUMBER.matcher(value).matches() || Long.parseLong(value) > Integer.MAX_VALUE) throw new RequestRefused("The address is not valid.");
        return Integer.valueOf(value);
    }

    FormAddress requirePatientAndForm() throws RequestRefused {
        if (form == null) throw new RequestRefused("The address does not name a form.");
        if (patient == 0) throw new RequestRefused("The address does not name a patient.");
        return this;
    }

    /** Security object that opens this form. {@code form} can also be a source key, and without an installed form it is the usual one. */
    String right(FormCatalog catalog) {
        String name = form == null ? source : form;
        Optional<FormPlan> plan = name == null ? Optional.empty() : catalog.current(name).or(() -> catalog.reader(name));
        return plan.map(FormPlan::right).orElse(Registration.FORM);
    }

    boolean namesRecord() {
        return record != null && !WORDS.contains(record);
    }
}
