/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/web/dashboard/display/sharedOutcomesDashboard.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dashboard.display.gate;

/**
 * Settings passed to the shared outcomes dashboard launcher page and script.
 *
 * @param launchUrl    String encrypted launch URL for the external shared outcomes dashboard window, or {@code null}
 * @param outcomesHost String configured origin/host property for the external dashboard window, or {@code null}
 * @param refreshUrl   String application-relative POST endpoint for refreshing shared outcomes metrics
 * @param drilldownUrl String application-relative GET endpoint for shared metric set drilldowns
 * @since 2026-12-31
 */
public record SharedOutcomesDashboardViewModel(
        String launchUrl,
        String outcomesHost,
        String refreshUrl,
        String drilldownUrl) {
}
