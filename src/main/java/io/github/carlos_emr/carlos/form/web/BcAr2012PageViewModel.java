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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable view model rendered by the British Columbia Antenatal Record 2012 pages
 * ({@code formbcar2012pg1.jsp}, {@code formbcar2012pg2.jsp}, {@code formbcar2012pg3.jsp}).
 *
 * @param formClass         form class identifier ({@code BCAR2012})
 * @param link              page JSP filename returned after saving
 * @param pageKey           page identifier ({@code pg1}, {@code pg2}, or {@code pg3})
 * @param demographicNo     canonical patient demographic ID
 * @param formId            saved form revision ID, or {@code 0} for a new record
 * @param providerNo        logged-in provider identifier used in cross-page links
 * @param requestProvNo     {@code provNo} request parameter forwarded in hidden inputs
 * @param viewOnly          whether the page is rendered read-only ({@code view=1})
 * @param syncAvailable     whether current demographic fields differ from the saved snapshot
 * @param warningHistory    whether the history overwrite warning should prompt on load
 * @param hasPg3Date1       whether {@code pg3_date1} is populated (selects multi-page print templates)
 * @param projectHome       context path without its leading slash
 * @param resource          configured form resource URL (with {@code ob/riskinfo/} suffix on page 1)
 * @param historyet         optional {@code historyet} request parameter
 * @param bcarHospital      configured {@code BCAR_hospital} default value, or empty string
 * @param moName            mother's name value, defaulting to {@code c_surname, c_givenName} when absent
 * @param eddStartDate      computed pregnancy start date ({@code yyyy-MM-dd}) derived from {@code c_EDD}, or empty
 * @param bloodGroupOptions ABO blood group select options
 * @param afpScreenOptions  prenatal genetic screening select options
 * @param values            immutable map of saved and derived form column values
 * @param syncValues        immutable map of current demographic values keyed by target field name
 * @param epdsScores        immutable map of saved EPDS item scores ({@code ar2_EPDS1}..{@code ar2_EPDS10})
 * @since 2027-01-02
 */
public record BcAr2012PageViewModel(
        String formClass,
        String link,
        String pageKey,
        int demographicNo,
        int formId,
        String providerNo,
        String requestProvNo,
        boolean viewOnly,
        boolean syncAvailable,
        boolean warningHistory,
        boolean hasPg3Date1,
        String projectHome,
        String resource,
        String historyet,
        String bcarHospital,
        String moName,
        String eddStartDate,
        List<String> bloodGroupOptions,
        List<String> afpScreenOptions,
        Map<String, String> values,
        Map<String, String> syncValues,
        Map<String, String> epdsScores) {

    public BcAr2012PageViewModel {
        formClass = formClass == null ? "BCAR2012" : formClass;
        link = link == null ? "" : link;
        pageKey = pageKey == null ? "pg1" : pageKey;
        providerNo = providerNo == null ? "" : providerNo;
        requestProvNo = requestProvNo == null ? "" : requestProvNo;
        projectHome = projectHome == null ? "" : projectHome;
        resource = resource == null ? "" : resource;
        historyet = historyet == null ? "" : historyet;
        bcarHospital = bcarHospital == null ? "" : bcarHospital;
        moName = moName == null ? "" : moName;
        eddStartDate = eddStartDate == null ? "" : eddStartDate;
        bloodGroupOptions = bloodGroupOptions == null ? List.of() : List.copyOf(bloodGroupOptions);
        afpScreenOptions = afpScreenOptions == null ? List.of() : List.copyOf(afpScreenOptions);
        values = values == null ? Map.of() : Map.copyOf(values);
        syncValues = syncValues == null ? Map.of() : Map.copyOf(syncValues);
        epdsScores = epdsScores == null ? Map.of() : Map.copyOf(epdsScores);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox marker is checked, otherwise empty string.
     *
     * @param column String form column name
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Returns {@code true} when the stored column value equals {@code expected} (case-sensitive).
     *
     * @param column   String form column name
     * @param expected String option value
     * @return boolean {@code true} if selected
     */
    public boolean selected(String column, String expected) {
        return expected != null && expected.equals(values.getOrDefault(column, ""));
    }

    /**
     * Returns {@code true} when the stored column value equals {@code expected} ignoring case.
     *
     * @param column   String form column name
     * @param expected String option value
     * @return boolean {@code true} if selected
     */
    public boolean selectedIgnoreCase(String column, String expected) {
        return expected != null && expected.equalsIgnoreCase(values.getOrDefault(column, ""));
    }

    /**
     * Returns the stored value for {@code column}, or {@code fallback} when the key is absent.
     *
     * @param column   String form column name
     * @param fallback String value returned when {@code column} is absent from {@code values}
     * @return String stored or fallback value
     */
    public String valueOrDefault(String column, String fallback) {
        return values.containsKey(column) ? values.get(column) : (fallback == null ? "" : fallback);
    }

    /**
     * Returns the immutable configuration map serialized into {@code data-config} for {@code carlosBcar2012.js}.
     *
     * @return Map&lt;String, Object&gt; client script configuration without entity references
     */
    public Map<String, Object> clientConfig() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("page", pageKey);
        config.put("hasPg3Date1", hasPg3Date1);
        config.put("cEdd", values.getOrDefault("c_EDD", ""));
        config.put("eddStartDate", eddStartDate);
        config.put("warningHistory", warningHistory);
        config.put("syncValues", syncValues);
        config.put("epdsScores", epdsScores);
        return Collections.unmodifiableMap(config);
    }
}
