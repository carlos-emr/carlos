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

/**
 * What {@code form.jsp} prints.
 *
 * @param patientNameAge formatted patient name, sex and age banner text
 * @param isPatientPrinted the line with the patient's name also stands on paper
 * @param noScript text for a browser that does not run scripts
 * @param json page data; every character that could end the script element or start markup is escaped in it
 * @param confidentiality statement of the clinic for the end of the paper, empty when it has set none
 */
public record FormPage(String title, String language, int patient, String patientNameAge, boolean isPatientPrinted, String noScript, String json, String confidentiality) {
    public FormPage {
        patientNameAge = patientNameAge == null ? "" : patientNameAge;
    }

    public FormPage(String title, String language, int patient, boolean isPatientPrinted, String noScript, String json, String confidentiality) {
        this(title, language, patient, "", isPatientPrinted, noScript, json, confidentiality);
    }

    FormPage withPatientNameAge(String nameAge) {
        return new FormPage(title, language, patient, nameAge, isPatientPrinted, noScript, json, confidentiality);
    }

    @Override
    public String toString() {
        return "FormPage[" + title + "]";
    }
}
