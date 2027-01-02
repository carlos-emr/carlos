/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerDefaultDxCode.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

/**
 * View model for the standalone default diagnostic code window ({@code provider/providerDefaultDxCode.jsp}).
 *
 * @param providerNo           String provider number of the signed-in provider
 * @param ticklerWarningWindow String preserved {@code new_tickler_warning_window} hidden field value
 * @param defaultDxCode        String stored default diagnostic code, or empty when unset
 * @param maxLength            int maximum allowed length for the diagnostic code input
 * @since 2026-12-31
 */
public record ProviderDefaultDxCodeViewModel(
        String providerNo,
        String ticklerWarningWindow,
        String defaultDxCode,
        int maxLength) {
}
