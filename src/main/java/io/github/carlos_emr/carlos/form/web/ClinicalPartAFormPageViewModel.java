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

import org.apache.commons.lang3.StringUtils;

/**
 * Immutable view model for single-table clinical forms ({@code formadfv2}, {@code formalpha},
 * and {@code formimmunallergy}).
 *
 * @param link          JSP filename posted back as {@code form_link}
 * @param demographicNo canonical patient demographic identifier
 * @param formId        saved form revision identifier, or {@code 0} for a new form
 * @param providerNo    provider identifier from the request (used by {@code formalpha})
 * @param viewOnly      whether the page renders in read-only view mode ({@code view=1})
 * @param values        immutable map of stored form field names to string values
 * @since 2027-01-01
 */
public record ClinicalPartAFormPageViewModel(
        String link,
        int demographicNo,
        int formId,
        String providerNo,
        boolean viewOnly,
        Map<String, String> values) {

    public ClinicalPartAFormPageViewModel {
        link = StringUtils.defaultString(link);
        providerNo = StringUtils.defaultString(providerNo);
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox/radio column is marked checked, otherwise {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Returns the stored value for {@code key}, or {@code fallback} when the key is absent.
     *
     * @param key      String field key
     * @param fallback String fallback value when absent
     * @return String resolved field value
     */
    public String valueOrDefault(String key, String fallback) {
        return values.getOrDefault(key, StringUtils.defaultString(fallback));
    }
}
