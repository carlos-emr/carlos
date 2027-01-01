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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC billing account reports selection page
 * ({@code billing/CA/BC/billingAccountReports.jsp}).
 *
 * @param today     String current date formatted as {@code yyyy-M-d}
 * @param providers List of billing report provider options
 * @since 2027-01-01
 */
public record BillingAccountReportsViewModel(String today, List<ProviderOption> providers) {

    /**
     * Copies provider list so the view model remains immutable.
     */
    public BillingAccountReportsViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
    }

    /**
     * Single provider option shown in the Payee, Provider, and Account dropdowns.
     *
     * @param providerNo String provider number
     * @param lastName   String provider last name
     * @param firstName  String provider first name
     */
    public record ProviderOption(String providerNo, String lastName, String firstName) {
    }
}
