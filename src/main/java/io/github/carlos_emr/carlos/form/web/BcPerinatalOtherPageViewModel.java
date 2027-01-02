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
 * Immutable view model shared by the BC Labour and Birth Summary (2003 and 2008),
 * BC Health Passport (pages 1 and 2), BC-INR, and BC Client Chart Checklist form pages.
 *
 * @param formClass             legacy form class identifier posted back in {@code form_class}
 * @param link                  JSP filename posted back in {@code form_link}
 * @param demographicNo         canonical patient demographic ID
 * @param formId                saved form revision ID, or {@code 0} for a new form
 * @param providerNo            logged-in provider identifier for navigation links
 * @param provNoParam           raw {@code provNo} request parameter for legacy hidden fields
 * @param viewOnly              whether the page renders in read-only view mode ({@code view=1})
 * @param syncAvailable         whether current chart demographics differ from the saved snapshot
 * @param preventionsUnreadable whether prevention prefill failed and must warn the clinician
 * @param styleSheet            stylesheet filename under {@code /form/}
 * @param projectHome           servlet context path without its leading slash
 * @param resourceUrl           base OB risk-info resource URL for Birth Summary forms
 * @param historyet             optional {@code historyet} parameter preserved across dispatch
 * @param lastLabDate           cutoff lab date resolved for BC-INR
 * @param dateMode              client-side validation and calculation mode
 * @param printMode             client-side print action mode ({@code birthsummo}, {@code birthsummo2008},
 *                              {@code bchp}, or {@code window})
 * @param focusOnLoad           whether the page requests window focus on load
 * @param values                form column values normalized to non-null strings
 * @param inrRows               the 20 BC-INR lab/monitoring rows
 * @param statusOptions         select options keyed by checklist status field name
 * @param syncValues            target field name to current demographic value for {@code syncDemo}
 * @param calendars             calendar widget definitions for external script initialization
 * @since 2027-01-01
 */
public record BcPerinatalOtherPageViewModel(
        String formClass,
        String link,
        int demographicNo,
        int formId,
        String providerNo,
        String provNoParam,
        boolean viewOnly,
        boolean syncAvailable,
        boolean preventionsUnreadable,
        String styleSheet,
        String projectHome,
        String resourceUrl,
        String historyet,
        String lastLabDate,
        String dateMode,
        String printMode,
        boolean focusOnLoad,
        Map<String, String> values,
        List<InrRow> inrRows,
        Map<String, List<SelectOption>> statusOptions,
        Map<String, String> syncValues,
        List<CalendarField> calendars) {

    public BcPerinatalOtherPageViewModel {
        values = values == null ? Map.of() : Map.copyOf(values);
        inrRows = inrRows == null ? List.of() : List.copyOf(inrRows);
        statusOptions = statusOptions == null ? Map.of() : Map.copyOf(statusOptions);
        syncValues = syncValues == null ? Map.of() : Map.copyOf(syncValues);
        calendars = calendars == null ? List.of() : List.copyOf(calendars);
    }

    /**
     * Returns {@code "checked"} when the stored value equals the legacy checked marker, otherwise {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * One row in the BC-INR monitoring table.
     *
     * @param rowNumber       1-based row index (1..20)
     * @param highlighted     whether the row was newly populated from HL7 INR lab results
     * @param labDate         formatted lab date ({@code dd/MM/yyyy})
     * @param inr             INR result value
     * @param wasOn           prior dosage text
     * @param changeTo        adjusted dosage text
     * @param repeatDate      follow-up repeat date ({@code dd/MM/yyyy})
     * @param notifiedChecked whether the patient-notified checkbox is checked
     * @param bill            billing note
     */
    public record InrRow(
            int rowNumber,
            boolean highlighted,
            String labDate,
            String inr,
            String wasOn,
            String changeTo,
            String repeatDate,
            boolean notifiedChecked,
            String bill) {
    }

    /**
     * One {@code <option>} entry in a Client Chart Checklist status dropdown.
     *
     * @param label    option value and display label
     * @param selected whether the option matches the saved status value (case-insensitive)
     */
    public record SelectOption(String label, boolean selected) {
    }

    /**
     * Metadata for one popup calendar binding initialized by {@code js/form/carlosBcPerinatalOther.js}.
     *
     * @param inputField input element ID
     * @param button     trigger image element ID
     * @param ifFormat   calendar date/time format string
     * @param showsTime  whether the calendar picker includes a time selector
     */
    public record CalendarField(String inputField, String button, String ifFormat, boolean showsTime) {
    }
}
