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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.scratch;

import java.util.List;

/**
 * Prepared view model for {@code scratch/index.jsp}.
 *
 * @param currentId        id of the current scratchpad version, or {@code 0} when none exists yet
 * @param text             current scratchpad text
 * @param versions         initial version summaries shown in the history selector
 * @param versionsCount    number of initial version summaries (starting pagination offset)
 * @param hasMoreVersions  whether additional older versions can be loaded
 * @param historyDay       server-computed history day boundary token
 * @param maxTextUtf8Bytes database UTF-8 byte ceiling for scratchpad text
 * @param versionsPageSize default history page size
 * @param windowId         unique identifier for the editor window
 * @param userFirstName    signed-in provider first name
 * @param userLastName     signed-in provider last name
 * @since 2027-01-01
 */
public record ScratchIndexViewModel(
        int currentId,
        String text,
        List<Version> versions,
        int versionsCount,
        boolean hasMoreVersions,
        String historyDay,
        int maxTextUtf8Bytes,
        int versionsPageSize,
        String windowId,
        String userFirstName,
        String userLastName) {

    public ScratchIndexViewModel {
        versions = List.copyOf(versions);
    }

    /** A version in the list, as the page and its script show it. */
    public record Version(String id, String label) {
    }
}
