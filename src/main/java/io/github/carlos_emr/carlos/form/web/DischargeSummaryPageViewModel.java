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

import java.util.Map;

/**
 * Immutable view model for {@code formDischargeSummary.jsp} and {@code formDischargeSummaryPrint.jsp}.
 *
 * @param link        form return link ({@code formDischargeSummaryPrint.jsp} for saved forms, else {@code formDischargeSummary.jsp})
 * @param formId      saved form revision identifier, or {@code 0} for a new form
 * @param viewOnly    whether the form is opened read-only
 * @param clinicName  clinic heading name, or empty string when no clinic record exists
 * @param clinicPhone clinic telephone number, or empty string when blank/absent
 * @param clinicFax   clinic fax number, or empty string when blank/absent
 * @param values      form field values keyed by column name
 * @param settings    script configuration and localized strings for {@code carlosDischargeSummaryForm.js}
 * @since 2027-01-02
 */
public record DischargeSummaryPageViewModel(
        String link,
        int formId,
        boolean viewOnly,
        String clinicName,
        String clinicPhone,
        String clinicFax,
        Map<String, String> values,
        Settings settings) {

    public DischargeSummaryPageViewModel {
        link = link == null ? "" : link;
        clinicName = clinicName == null ? "" : clinicName;
        clinicPhone = clinicPhone == null ? "" : clinicPhone;
        clinicFax = clinicFax == null ? "" : clinicFax;
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * Checks whether a stored value matches the supplied literal option value.
     *
     * @param column   String form column name
     * @param expected String expected option value
     * @return boolean {@code true} when equal
     */
    public boolean matchesValue(String column, String expected) {
        return expected != null && expected.equals(values.getOrDefault(column, ""));
    }

    /**
     * Script configuration passed via {@code data-settings} to {@code carlosDischargeSummaryForm.js}.
     *
     * @param msgSavePreview       localized confirmation for Print Preview save
     * @param msgWannaSave         localized confirmation for Save
     * @param msgSaveExit          localized confirmation for Save and Exit
     * @param msgTypeANumber       localized alert for invalid numeric entry
     * @param msgInvalidDatePrefix localized alert prefix for invalid date entry
     */
    public record Settings(
            String msgSavePreview,
            String msgWannaSave,
            String msgSaveExit,
            String msgTypeANumber,
            String msgInvalidDatePrefix) {
    }
}
