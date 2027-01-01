/**
 * Copyright 2015. Trimara Corporation. All Rights Reserved.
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
 * Derived from WEB-INF/jsp/demographic/displayFirstNationsModule.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

/**
 * Immutable read-only display model for {@code WEB-INF/jsp/demographic/displayFirstNationsModule.jsp}.
 *
 * @param statusNum          String INAC status number
 * @param showBandNumberOnly boolean {@code true} when community and family details are hidden
 * @param community          String First Nation community display name
 * @param familyNumber       String family unit number
 * @param familyPosition     String family position value
 * @param ethnicityLabel     String human-readable First Nation status label
 * @since 2027-01-01
 */
public record FirstNationsDisplayViewModel(
        String statusNum,
        boolean showBandNumberOnly,
        String community,
        String familyNumber,
        String familyPosition,
        String ethnicityLabel) {
}
