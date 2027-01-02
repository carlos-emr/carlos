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

import java.util.List;
import java.util.Map;

/**
 * Immutable view model for {@code formRhImmuneGlobulin.jsp}.
 *
 * @param link                JSP form link returned after save ({@code formRhImmuneGlobulin.jsp})
 * @param formId              saved form revision identifier, or {@code 0} for a new form
 * @param viewOnly            whether the form was opened in read-only mode
 * @param demographicNo       patient demographic number as text
 * @param values              form field values keyed by column name
 * @param hasWorkflow         whether an active RH workflow matched the request
 * @param activeWorkflowId    matched active workflow identifier, or empty text when none is active
 * @param requestedWorkflowId trimmed workflow identifier requested by query string, or {@code null} when absent
 * @param completionDate      expected delivery date from the matched active workflow
 * @param currentState        current workflow state key
 * @param currentStateName    current workflow state display label
 * @param gestAge             completed gestational weeks text, or {@code "Unknown"}
 * @param states              selectable RH workflow states
 * @param injectionWorkflowId workflow identifier used to load the injection panel
 * @param settings            script configuration and localized strings for {@code carlosRhForm.js}
 * @since 2027-01-02
 */
public record RhImmuneGlobulinPageViewModel(
        String link,
        int formId,
        boolean viewOnly,
        String demographicNo,
        Map<String, String> values,
        boolean hasWorkflow,
        String activeWorkflowId,
        String requestedWorkflowId,
        String completionDate,
        String currentState,
        String currentStateName,
        String gestAge,
        List<StateOption> states,
        String injectionWorkflowId,
        Settings settings) {

    public RhImmuneGlobulinPageViewModel {
        link = link == null ? "" : link;
        demographicNo = demographicNo == null ? "" : demographicNo;
        values = values == null ? Map.of() : Map.copyOf(values);
        activeWorkflowId = activeWorkflowId == null ? "" : activeWorkflowId;
        completionDate = completionDate == null ? "" : completionDate;
        currentState = currentState == null ? "" : currentState;
        currentStateName = currentStateName == null ? "" : currentStateName;
        gestAge = gestAge == null ? "" : gestAge;
        states = states == null ? List.of() : List.copyOf(states);
        injectionWorkflowId = injectionWorkflowId == null ? "" : injectionWorkflowId;
    }

    /**
     * Returns {@code "checked"} when the stored checkbox value carries the legacy checked marker.
     *
     * @param column String form column name
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Compares a stored select value case-insensitively against an option value.
     *
     * @param column   String form column name
     * @param expected String option value to match
     * @return boolean {@code true} when equal ignoring case
     */
    public boolean matchesOption(String column, String expected) {
        return expected != null && expected.equalsIgnoreCase(values.getOrDefault(column, ""));
    }

    /**
     * Selectable RH workflow state option.
     *
     * @param key  stored state key
     * @param name display label
     */
    public record StateOption(String key, String name) {
    }

    /**
     * Script configuration passed via {@code data-settings} to {@code carlosRhForm.js}.
     *
     * @param displayAddress      context-relative path for {@code /form/RhInjectionDisplay}
     * @param deleteAddress       context-relative path for {@code /prevention/DeletePrevention}
     * @param addInjectionAddress relative path for the add-injection popup ({@code form/addRhInjection})
     * @param notDeletedMessage   localized alert shown when deleting an injection fails
     * @param demographicNo       patient demographic number
     * @param injectionWorkflowId workflow ID passed to the injection panel endpoint
     * @param injectionDate       EDD date string passed to the injection panel endpoint
     * @param formId              saved form revision identifier
     * @param loadInjections      whether the page should fetch the injection panel on load
     */
    public record Settings(
            String displayAddress,
            String deleteAddress,
            String addInjectionAddress,
            String notDeletedMessage,
            String demographicNo,
            String injectionWorkflowId,
            String injectionDate,
            int formId,
            boolean loadInjections) {
    }
}
