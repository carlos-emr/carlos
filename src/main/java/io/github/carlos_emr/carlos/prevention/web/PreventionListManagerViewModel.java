/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.List;

/**
 * View model for the prevention list manager page.
 *
 * @param preventions         configured prevention items to toggle
 * @param hiddenPreventions   comma-separated names currently hidden from the master list
 * @param settings            localized texts consumed by the page script
 */
public record PreventionListManagerViewModel(
        List<PreventionItem> preventions,
        String hiddenPreventions,
        Settings settings) {

    /** Creates an immutable copy of the prevention items list. */
    public PreventionListManagerViewModel {
        preventions = List.copyOf(preventions);
    }

    /**
     * One configurable prevention row.
     *
     * @param id   DOM element ID derived from the prevention name
     * @param name prevention type name stored in the clinic property
     * @param desc prevention description displayed in the table
     */
    public record PreventionItem(String id, String name, String desc) {
    }

    /**
     * Localized strings passed to the prevention list manager script.
     *
     * @param available        tooltip text for available items
     * @param removed          tooltip text for removed items
     * @param hideHeading      heading shown in the confirmation modal when items are hidden
     * @param makeAllAvailable text shown in the confirmation modal when all items are restored
     */
    public record Settings(
            String available,
            String removed,
            String hideHeading,
            String makeAllAvailable) {
    }
}
