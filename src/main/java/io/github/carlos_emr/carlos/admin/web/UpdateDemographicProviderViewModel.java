/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/admin/updatedemographicprovider.jsp}.
 *
 * @param changed   Integer number of updated records after a reassignment, or {@code null} on initial view
 * @param providers List&lt;ProviderOption&gt; active providers available for reassignment
 * @since 2027-01-01
 */
public record UpdateDemographicProviderViewModel(Integer changed, List<ProviderOption> providers) {

    /** Defensively copies the provider list. */
    public UpdateDemographicProviderViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
    }

    /**
     * Projection of one selectable provider option.
     *
     * @param providerNo    String provider identifier
     * @param formattedName String provider display name ({@code lastName, firstName})
     */
    public record ProviderOption(String providerNo, String formattedName) {
    }
}
