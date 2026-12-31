/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
