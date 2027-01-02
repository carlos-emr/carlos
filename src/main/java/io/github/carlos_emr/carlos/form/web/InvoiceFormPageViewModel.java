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
 * Immutable view model for the Personal Invoice form ({@code formInvoice.jsp}).
 *
 * @param link          JSP filename posted back as {@code form_link}
 * @param demographicNo canonical patient demographic identifier
 * @param formId        saved form revision identifier, or {@code 0} for a new form
 * @param providerNo    provider identifier from the request parameter {@code provNo}
 * @param providerName  signed-in provider display name used as default signature on new invoices
 * @param accessDenied  {@code true} when a saved invoice belongs to a different provider (no form data exposed)
 * @param values        immutable map of stored invoice field names to string values
 * @since 2027-01-01
 */
public record InvoiceFormPageViewModel(
        String link,
        int demographicNo,
        int formId,
        String providerNo,
        String providerName,
        boolean accessDenied,
        Map<String, String> values) {

    public InvoiceFormPageViewModel {
        link = StringUtils.defaultString(link);
        providerNo = StringUtils.defaultString(providerNo);
        providerName = StringUtils.defaultString(providerName);
        values = values == null ? Map.of() : Map.copyOf(values);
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
