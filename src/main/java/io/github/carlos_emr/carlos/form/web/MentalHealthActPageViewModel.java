/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Map;

/**
 * Immutable view model for the Ontario Mental Health Act statutory forms (Form 1, Form 14, and Form 42).
 *
 * @param link              JSP filename posted in {@code form_link}
 * @param formId            saved form revision identifier, or {@code 0} for a new form
 * @param providerNoParam   {@code provNo} request parameter posted in {@code provider_no} and {@code provNo}
 * @param readOnly          whether Save and Save and Exit buttons are hidden
 * @param patientLastName   last name extracted from {@code clientName}
 * @param patientFirstName  first name extracted from {@code clientName}
 * @param patientBirthYear  birth year extracted from {@code clientDOB}
 * @param patientBirthMonth birth month extracted from {@code clientDOB}
 * @param patientBirthDay   birth day extracted from {@code clientDOB}
 * @param values            form field values keyed by column name
 * @param settings          localized client script configuration serialized into {@code data-settings}
 * @since 2027-01-01
 */
public record MentalHealthActPageViewModel(
        String link,
        int formId,
        String providerNoParam,
        boolean readOnly,
        String patientLastName,
        String patientFirstName,
        String patientBirthYear,
        String patientBirthMonth,
        String patientBirthDay,
        Map<String, String> values,
        Settings settings) {

    public MentalHealthActPageViewModel {
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox value equals {@code checked='checked'}, otherwise empty.
     *
     * @param column String form column name
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Client-side configuration and localized messages serialized to {@code data-settings}.
     *
     * @param formNumber         statutory form number ({@code 1}, {@code 14}, or {@code 42})
     * @param dateOrder          accepted input order ({@code ymd} for Form 1, {@code dmyOrYmd} for Forms 14 and 42)
     * @param dateFields         form control names validated on Save and Save and Exit
     * @param invalidDateMessage localized validation error alert
     * @param saveExitConfirm    localized confirmation message for Save and Exit
     * @param exitConfirm        localized confirmation message for Exit
     */
    public record Settings(
            String formNumber,
            String dateOrder,
            List<String> dateFields,
            String invalidDateMessage,
            String saveExitConfirm,
            String exitConfirm) {

        public Settings {
            dateFields = dateFields == null ? List.of() : List.copyOf(dateFields);
        }
    }
}
