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

import java.util.List;

/**
 * Immutable view model backing the BC antenatal provider name lookup popup ({@code formbcarpg1namepopup}).
 *
 * @param fieldName      target form field name in the opener window (defaults to {@code pg1_priCare})
 * @param orderBy        optional sort column ({@code first_name}, {@code last_name}, or {@code ""})
 * @param nativeProvider whether the popup was opened in native-form callback mode ({@code nativeProvider=1})
 * @param providers      billable BC providers available for selection
 * @since 2027-01-02
 */
public record BcArNamePopupViewModel(
        String fieldName,
        String orderBy,
        boolean nativeProvider,
        List<ProviderEntry> providers) {

    public BcArNamePopupViewModel {
        fieldName = fieldName == null || fieldName.isBlank() ? "pg1_priCare" : fieldName;
        orderBy = orderBy == null ? "" : orderBy;
        providers = providers == null ? List.of() : List.copyOf(providers);
    }

    /**
     * Single provider row displayed in the lookup popup.
     *
     * @param providerNo    provider identifier
     * @param firstName     provider first name
     * @param lastName      provider last name
     * @param fullName      selection value written back to the opener ({@code firstName + " " + lastName})
     * @param formattedName formatted provider name
     */
    public record ProviderEntry(
            String providerNo,
            String firstName,
            String lastName,
            String fullName,
            String formattedName) {

        public ProviderEntry {
            providerNo = providerNo == null ? "" : providerNo;
            firstName = firstName == null ? "" : firstName;
            lastName = lastName == null ? "" : lastName;
            fullName = fullName == null ? firstName + " " + lastName : fullName;
            formattedName = formattedName == null ? "" : formattedName;
        }
    }
}
