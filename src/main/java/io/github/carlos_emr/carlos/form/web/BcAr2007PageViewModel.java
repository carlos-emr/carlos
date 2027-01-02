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
 * Immutable view model for the BC Antenatal Record 2007 pages ({@code formbcar2007pg1}, {@code formbcar2007pg2},
 * {@code formbcar2007pg3}) and dispatcher ({@code formbcar2007}).
 *
 * @param formClass          form class name ({@code BCAR2007})
 * @param link               JSP link stored in {@code form_link} (e.g., {@code formbcar2007pg1.jsp})
 * @param pageKey            logical page key ({@code pg1}, {@code pg2}, or {@code pg3})
 * @param demoNo             canonical patient demographic ID
 * @param formId             saved form revision ID ({@code 0} for a new form)
 * @param provNo             provider number of the signed-in user
 * @param paramProvNo        {@code provNo} request parameter value (empty string when absent)
 * @param historyet          optional {@code historyet} query parameter value
 * @param viewOnly           whether the page renders in read-only view mode ({@code view=1})
 * @param syncRequired       whether current demographic values differ from saved form snapshot values
 * @param stylesheetName     stylesheet filename under {@code /form/} for view or edit mode
 * @param defaultHospital    configured {@code BCAR_hospital} default (empty string when unset)
 * @param resource           resolved resource base URL from {@code property.resource}
 * @param projectHome        servlet context path without leading slash
 * @param hasPg3Date1        whether {@code pg3_date1} is non-empty (controls multi-page print templates)
 * @param gestationStartDate ISO date ({@code yyyy-MM-dd}) derived from {@code c_EDD} for gestational week math
 * @param bloodGroupOptions  dropdown options for {@code ar2_labBlood}
 * @param screenOptions      dropdown options for {@code ar2_labScreen}
 * @param values             immutable snapshot of form record values by column name
 * @param syncValues         immutable snapshot of current {@code *_cur} demographic values for synchronization
 * @param epdsScores         immutable map of saved {@code ar2_EPDS1..ar2_EPDS10} values
 * @since 2027-01-01
 */
public record BcAr2007PageViewModel(
        String formClass,
        String link,
        String pageKey,
        int demoNo,
        int formId,
        String provNo,
        String paramProvNo,
        String historyet,
        boolean viewOnly,
        boolean syncRequired,
        String stylesheetName,
        String defaultHospital,
        String resource,
        String projectHome,
        boolean hasPg3Date1,
        String gestationStartDate,
        List<String> bloodGroupOptions,
        List<String> screenOptions,
        Map<String, String> values,
        Map<String, String> syncValues,
        Map<String, String> epdsScores) {

    public BcAr2007PageViewModel {
        bloodGroupOptions = bloodGroupOptions == null ? List.of() : List.copyOf(bloodGroupOptions);
        screenOptions = screenOptions == null ? List.of() : List.copyOf(screenOptions);
        values = values == null ? Map.of() : Map.copyOf(values);
        syncValues = syncValues == null ? Map.of() : Map.copyOf(syncValues);
        epdsScores = epdsScores == null ? Map.of() : Map.copyOf(epdsScores);
    }

    /**
     * Returns the stored value for {@code column}, or an empty string when absent.
     *
     * @param column String column key
     * @return String stored value or {@code ""}
     */
    public String val(String column) {
        return values.getOrDefault(column, "");
    }

    /**
     * Returns the stored value for {@code column}, or {@code fallback} when the key is absent.
     *
     * @param column   String column key
     * @param fallback String value returned when the key is absent
     * @return String stored value or {@code fallback}
     */
    public String valOrDefault(String column, String fallback) {
        return values.getOrDefault(column, fallback);
    }

    /**
     * Returns {@code "checked"} when {@code column} holds the legacy {@code FrmRecord} checked marker, or {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Returns {@code "selected"} when {@code column} equals {@code expected} (case-sensitive), or {@code ""}.
     *
     * @param column   String column key
     * @param expected String option value to match
     * @return String {@code "selected"} or {@code ""}
     */
    public String selected(String column, String expected) {
        return expected != null && expected.equals(values.getOrDefault(column, "")) ? "selected" : "";
    }

    /**
     * Returns {@code "selected"} when {@code column} equals {@code expected} ignoring case, or {@code ""}.
     *
     * @param column   String column key
     * @param expected String option value to match
     * @return String {@code "selected"} or {@code ""}
     */
    public String selectedIgnoreCase(String column, String expected) {
        return expected != null && expected.equalsIgnoreCase(values.getOrDefault(column, "")) ? "selected" : "";
    }

    /**
     * Returns the stored {@code pg1_moName}, falling back to {@code "c_surname, c_givenName"} when the key is absent.
     *
     * @return String mother's name display value
     */
    public String motherName() {
        return values.getOrDefault("pg1_moName", val("c_surname") + ", " + val("c_givenName"));
    }
}
