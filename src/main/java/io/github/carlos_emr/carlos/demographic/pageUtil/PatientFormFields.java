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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;

import jakarta.servlet.http.HttpServletRequest;

/**
 * What was entered in the form for a new patient or in the master record, by the name of the control.
 *
 * <p>These two forms have no class with a property for each control: a clinic adds controls of its own ({@code
 * demographicExt}), switches sections off and locks single controls. A control that is missing leaves what is stored; an
 * empty one clears it.</p>
 *
 * @since 2026-12-31
 */
final class PatientFormFields {

    private final Map<String, String[]> entered;

    private PatientFormFields(Map<String, String[]> entered) {
        this.entered = Collections.unmodifiableMap(entered);
    }

    static PatientFormFields of(HttpServletRequest request) {
        return new PatientFormFields(new LinkedHashMap<>(request.getParameterMap()));
    }

    /** The first value of a control, or {@code null} if the form did not have it. */
    String text(String name) {
        String[] values = entered.get(name);
        return values == null || values.length == 0 ? null : values[0];
    }

    boolean has(String name) {
        return text(name) != null;
    }

    String[] all(String name) {
        return entered.get(name);
    }

    /** All names in the order in which the browser sent them. */
    Set<String> names() {
        return entered.keySet();
    }

    /** The number of the chosen waiting list, 0 for none, and -1 for a text that is no number. */
    int waitingList() {
        String chosen = StringUtils.trimToNull(text("list_id"));
        return chosen == null ? 0 : NumberUtils.toInt(chosen, -1);
    }

    /** A month or a day of birth: the lists send one digit or two, two are stored. */
    String twoDigits(String name) {
        String value = text(name);
        return value != null && value.length() == 1 ? "0" + value : value;
    }

    /** Hands the value of a control on, if the form had it. */
    void ifPresent(String name, Consumer<String> field) {
        if (has(name)) {
            field.accept(text(name));
        }
    }
}
