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
 * Derived from WEB-INF/jsp/demographic/zdemographicfulltitlesearch.jsp and search.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

/**
 * Display state for the patient search bar fragment and standalone search page.
 *
 * @param searchMode String selected search mode option value
 * @param keyword String current search keyword text
 * @param fromMessenger boolean whether the search was opened from Messenger
 * @param firstNationsModuleEnabled boolean whether the band number search option is offered
 * @param canSearchOutOfDomain boolean whether the user may search outside their program domain
 * @param showFileImport boolean whether the standalone search page offers demographic file import
 * @since 2027-01-01
 */
public record DemographicSearchBarViewModel(
        String searchMode,
        String keyword,
        boolean fromMessenger,
        boolean firstNationsModuleEnabled,
        boolean canSearchOutOfDomain,
        boolean showFileImport) {
}
