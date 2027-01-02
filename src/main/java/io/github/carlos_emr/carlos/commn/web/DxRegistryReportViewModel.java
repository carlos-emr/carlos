/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.List;

/**
 * Immutable view model holding precomputed selector state for {@code oscarReport/oscarReportDxReg.jsp}.
 *
 * @param searchableCodingSystems List&lt;String&gt; coding systems backed by JSON autocomplete endpoints (DEF-052)
 * @param allProvidersSelected    boolean whether the all-providers ({@code *}) option is selected
 * @param providerOptions         List&lt;ProviderChoice&gt; group and provider options permitted for the caller
 * @since 2027-01-01
 */
public record DxRegistryReportViewModel(
        List<String> searchableCodingSystems,
        boolean allProvidersSelected,
        List<ProviderChoice> providerOptions) {

    public DxRegistryReportViewModel {
        searchableCodingSystems = searchableCodingSystems == null ? List.of() : List.copyOf(searchableCodingSystems);
        providerOptions = providerOptions == null ? List.of() : List.copyOf(providerOptions);
    }

    /**
     * One group or provider choice in the Disease Registry search form.
     *
     * @param optionValue String submitted {@code provider_no} value
     * @param label       String visible option text
     * @param selected    boolean whether selected by default
     */
    public record ProviderChoice(String optionValue, String label, boolean selected) {
    }
}
