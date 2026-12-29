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
package io.github.carlos_emr.carlos.form.engine.status;

import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Why a form or one of its records cannot be opened.
 *
 * @param clinical sentence for the clinician
 * @param detail file, rule or relation for the administrator; never an answer or a patient identifier
 */
public record HandlerProblem(HandlerState state, String formId, String label, String clinical, String detail) {
    /** With the usual sentence of the state. */
    public static HandlerProblem of(HandlerState state, String formId, String label, String detail) {
        return new HandlerProblem(state, formId, label, sentence(state, Locale.ENGLISH), detail);
    }

    /** The same problem under the name that the reader knows, in the reader's language. */
    public HandlerProblem in(Locale locale, String knownLabel) {
        return new HandlerProblem(state, formId, knownLabel == null ? label : knownLabel, sentence(state, locale), detail);
    }

    private static String sentence(HandlerState state, Locale locale) {
        return ResourceBundle.getBundle("oscarResources", locale == null ? Locale.ENGLISH : locale).getString("form.engine.state." + state);
    }
}
