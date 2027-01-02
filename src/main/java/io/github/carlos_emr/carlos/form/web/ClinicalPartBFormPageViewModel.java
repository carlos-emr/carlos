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

/**
 * Immutable view model rendered by the Part B clinical form JSPs:
 * {@code formcounsellorassessment.jsp}, {@code formmmse.jsp}, {@code formpalliativecare.jsp},
 * {@code formperimenopausal.jsp}, {@code formPositionHazard.jsp},
 * {@code formreceptionassessment.jsp}, and {@code formSelfAssessment.jsp}.
 *
 * @param link        JSP form link posted back on save (e.g., {@code formmmse.jsp})
 * @param formId      saved revision identifier, or {@code 0} for a new form
 * @param viewOnly    whether the form omits save controls (read-only mode)
 * @param provNo      request {@code provNo} parameter echoed into hidden provider fields
 * @param resourceUrl clinic resource base URL for Palliative Care reference popups, or {@code ""}
 * @param values      immutable column-name-to-text map of the form values
 * @since 2027-01-02
 */
public record ClinicalPartBFormPageViewModel(
        String link,
        int formId,
        boolean viewOnly,
        String provNo,
        String resourceUrl,
        Map<String, String> values) {

    /** Marker emitted by clinical form readers for checked boolean checkboxes. */
    private static final String CHECKED = "checked='checked'";

    public ClinicalPartBFormPageViewModel {
        link = StringUtils.defaultString(link);
        provNo = StringUtils.defaultString(provNo);
        resourceUrl = StringUtils.defaultString(resourceUrl);
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * Returns {@code "checked"} when {@code column} holds the legacy checked marker, or {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or empty string
     */
    public String checked(String column) {
        return CHECKED.equals(values.get(column)) ? "checked" : "";
    }

    /**
     * Returns {@code true} when the stored value for {@code column} matches {@code expected}
     * ignoring case (ASCII/root locale).
     *
     * @param column   String column key
     * @param expected String expected stored value
     * @return boolean whether the stored value matches
     */
    public boolean checkedMatch(String column, String expected) {
        if (column == null || expected == null) {
            return false;
        }
        String stored = values.get(column);
        return stored != null && stored.toLowerCase(Locale.ROOT).equals(expected.toLowerCase(Locale.ROOT));
    }

    /**
     * Returns {@code true} when the stored value for {@code column} (defaulting absent keys to
     * {@code ""}) equals {@code expected}.
     *
     * @param column   String column key
     * @param expected String expected option value
     * @return boolean whether the option should be selected
     */
    public boolean selectedMatch(String column, String expected) {
        if (column == null || expected == null) {
            return false;
        }
        return expected.equals(values.getOrDefault(column, ""));
    }
}
