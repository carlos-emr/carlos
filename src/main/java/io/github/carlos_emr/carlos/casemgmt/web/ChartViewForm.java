/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.List;

/**
 * What the pages of the chart send with each change of the view.
 *
 * @param tab                the tab of the tabbed chart; another text than the name of a tab opens the first one
 * @param ajaxview           {@code ajaxView} if the page asks only for its notes
 * @param newCaseManagement  whether the chart opens in the new layout, if the session has not decided it yet
 * @param hideActiveIssue    whether the resolved issues are hidden; they are if the page says nothing
 * @param prescipt_view      {@code all} for the expired prescriptions as well (the pages spell it so)
 * @param check_issue        the issues to show notes for, each as its number, a dot and its code
 * @param filter_providers   the names of the providers to show notes of
 * @param filter_roles       the names of the roles to show notes of
 * @param note_sort          the order of the notes
 * @param resetFilter        {@code true} to forget the providers, the roles and the order
 */
public record ChartViewForm(String tab, String ajaxview, String newCaseManagement, String hideActiveIssue, String prescipt_view,
        String[] check_issue, String[] filter_providers, String[] filter_roles, String note_sort, String resetFilter) {

    /** The tabs of the tabbed chart, in their order. */
    public static final List<String> TABS =
            List.of("Current Issues", "Client History", "Allergies", "Prescriptions", "Reminders", "Ticklers", "Search");

    String knownTab() {
        return tab != null && TABS.contains(tab) ? tab : TABS.getFirst();
    }

    boolean hidesResolvedIssues() {
        return hideActiveIssue == null || Boolean.parseBoolean(hideActiveIssue);
    }

    boolean showsExpiredPrescriptions() {
        return "all".equals(prescipt_view);
    }

    boolean forgetsFilters() {
        return "true".equals(resetFilter);
    }
}
