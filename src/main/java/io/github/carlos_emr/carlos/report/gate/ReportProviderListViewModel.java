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
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Prepared view model for {@code oscarReport/manageProvider.jsp}.
 *
 * @param action        report action parameter preserved for form submission
 * @param headingAction upper-case report action shown in the page heading
 * @param rows          group/provider rows with selection state
 * @since 2027-01-01
 */
public record ReportProviderListViewModel(String action, String headingAction, List<Row> rows) {

    public ReportProviderListViewModel {
        action = action == null ? "" : action;
        headingAction = headingAction == null ? "" : headingAction;
        rows = List.copyOf(rows);
    }

    /**
     * One team/provider membership row in the report-provider checklist.
     *
     * @param team          team or group number
     * @param providerName  provider name formatted as {@code lastName, firstName}
     * @param checkboxValue submitted checkbox value ({@code providerNo|groupNo})
     * @param checked       whether the provider is currently active for the report action
     */
    public record Row(String team, String providerName, String checkboxValue, boolean checked) {
    }
}
