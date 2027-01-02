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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Map;

/**
 * Immutable view model backing the classic BC Antenatal Record (2003) pages ({@code formbcarpg1},
 * {@code formbcarpg2}, and {@code formbcarpg3}).
 *
 * @param pageKey           page identifier ({@code pg1}, {@code pg2}, or {@code pg3})
 * @param formLink          legacy JSP form link stored in {@code form_link}
 * @param demoNo            patient demographic identifier
 * @param formId            saved form revision identifier, or {@code 0} for a new record
 * @param provNo            signed-in provider identifier used for inter-page navigation links
 * @param provNoParam       raw {@code provNo} request parameter echoed in hidden inputs
 * @param viewOnly          whether the page renders in read-only view mode ({@code view=1})
 * @param syncNeeded        whether demographic snapshot fields differ from current patient values
 * @param projectHome       servlet context path without its leading slash
 * @param resourceUrl       resolved resource base URL (plus {@code ob/riskinfo/} on page 1)
 * @param hospitalDefault   configured {@code BCAR_hospital} default value, or {@code null} when unset
 * @param eddStartDate      ISO-8601 start date ({@code c_EDD - 280 days}) for visit week calculation, or {@code ""}
 * @param historyet         optional {@code historyet} request parameter value, or {@code ""}
 * @param motherNameDefault page 1 display value for {@code pg1_moName} preserving the legacy surname/given-name fallback
 * @param values            immutable map of form field values keyed by column name
 * @param syncValues        immutable map of current demographic values keyed by target field name
 * @since 2027-01-02
 */
public record BcArClassicPageViewModel(
        String pageKey,
        String formLink,
        int demoNo,
        int formId,
        String provNo,
        String provNoParam,
        boolean viewOnly,
        boolean syncNeeded,
        String projectHome,
        String resourceUrl,
        String hospitalDefault,
        String eddStartDate,
        String historyet,
        String motherNameDefault,
        Map<String, String> values,
        Map<String, String> syncValues) {

    public BcArClassicPageViewModel {
        pageKey = pageKey == null ? "pg1" : pageKey;
        formLink = formLink == null ? "formbcar" + pageKey + ".jsp" : formLink;
        provNo = provNo == null ? "" : provNo;
        provNoParam = provNoParam == null ? "" : provNoParam;
        projectHome = projectHome == null ? "" : projectHome;
        resourceUrl = resourceUrl == null ? "" : resourceUrl;
        eddStartDate = eddStartDate == null ? "" : eddStartDate;
        historyet = historyet == null ? "" : historyet;
        motherNameDefault = motherNameDefault == null ? "" : motherNameDefault;
        values = values == null ? Map.of() : Map.copyOf(values);
        syncValues = syncValues == null ? Map.of() : Map.copyOf(syncValues);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox value carries the legacy {@code FrmRecord} checked marker.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }
}
