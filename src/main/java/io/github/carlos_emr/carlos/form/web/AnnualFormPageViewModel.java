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

import java.util.Map;

import org.apache.commons.lang3.StringUtils;

/**
 * Immutable view model for the Annual Health Review form pages ({@code formannualfemale},
 * {@code formannualmale}, {@code formannualfemaleV2}, {@code formannualmaleV2}, and
 * {@code formannualfemaleprint}).
 *
 * @param formClass         form class name ({@code Annual} or {@code AnnualV2})
 * @param link              target JSP filename returned to after saving
 * @param demoNo            patient demographic identifier string
 * @param formId            saved form revision ID, or {@code 0} for a new form
 * @param provNo            provider number from request parameter {@code provNo}
 * @param sessionProviderNo authenticated provider number used for popup planner/print links
 * @param viewOnly          whether the page renders in read-only mode
 * @param values            immutable map of stored/prefilled form values keyed by column name
 * @since 2027-01-01
 */
public record AnnualFormPageViewModel(
        String formClass,
        String link,
        String demoNo,
        int formId,
        String provNo,
        String sessionProviderNo,
        boolean viewOnly,
        Map<String, String> values) {

    public AnnualFormPageViewModel {
        formClass = StringUtils.defaultString(formClass);
        link = StringUtils.defaultString(link);
        demoNo = StringUtils.defaultString(demoNo, "0");
        provNo = StringUtils.defaultString(provNo);
        sessionProviderNo = StringUtils.defaultString(sessionProviderNo);
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox column is checked, otherwise {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Returns a ballot box character ({@code ☑} when checked, {@code ☐} otherwise) for the print view.
     *
     * @param column String column key
     * @return String Unicode ballot box character
     */
    public String checkMark(String column) {
        return FormPageAssemblerSupport.isCheckedValue(values.get(column)) ? "\u2611" : "\u2610";
    }
}
