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
 * View model for the prevention notification settings page.
 *
 * @param revision          optimistic-concurrency token for the current settings
 * @param masterDisabled    whether all appointment-screen prevention notifications are turned off
 * @param rows              per-prevention notification rows
 * @param confirmDisableAll confirmation message when disabling the global switch
 */
public record PreventionManagerViewModel(
        String revision,
        boolean masterDisabled,
        List<PreventionRow> rows,
        String confirmDisableAll) {

    /** Creates an immutable copy of the prevention rows list. */
    public PreventionManagerViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One prevention notification row.
     *
     * @param index    zero-based form field suffix used with {@code onOff<index>}
     * @param name     prevention type name
     * @param desc     prevention description displayed as hover text
     * @param disabled whether this row renders as disabled (either individually or by the master switch)
     */
    public record PreventionRow(int index, String name, String desc, boolean disabled) {
    }
}
