/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View model for Report by Template library and template-list views ({@code homePage.jsp}
 * and {@code listTemplates.jsp}).
 *
 * @param groupOptions List&lt;GroupOption&gt; filter dropdown entries when group viewing is permitted
 * @param templates List&lt;TemplateRow&gt; template rows to display
 * @since 2027-01-01
 */
public record ReportTemplateLibraryViewModel(
        List<GroupOption> groupOptions,
        List<TemplateRow> templates) {

    /**
     * One option in the group filter dropdown.
     *
     * @param groupName String display name of the template group
     * @param templateIdsCsv String comma-separated positive template identifiers in the group
     */
    public record GroupOption(String groupName, String templateIdsCsv) { }

    /**
     * One template row in the library table or fragment list.
     *
     * @param rowIndex int zero-based row index
     * @param rowNumber int one-based display index
     * @param templateId String template identifier
     * @param title String template title
     * @param description String template description
     * @param chosen boolean whether this row matches the currently selected template id
     */
    public record TemplateRow(
            int rowIndex,
            int rowNumber,
            String templateId,
            String title,
            String description,
            boolean chosen) { }

    /**
     * Assembles the library view model for {@code homePage.jsp}.
     *
     * @param rawTemplates List&lt;ReportObjectGeneric&gt; active templates, may be {@code null}
     * @param groups RBTGroupManager group manager, may be {@code null}
     * @param canViewGroups boolean whether to load group filter entries
     * @param user LoggedInInfo signed-in user context
     * @return ReportTemplateLibraryViewModel populated view model
     */
    public static ReportTemplateLibraryViewModel forLibrary(
            List<ReportObjectGeneric> rawTemplates,
            RBTGroupManager groups,
            boolean canViewGroups,
            LoggedInInfo user) {
        List<GroupOption> groupOptions = buildGroupOptions(groups, canViewGroups, user);
        List<TemplateRow> rows = buildRows(rawTemplates, null, false);
        return new ReportTemplateLibraryViewModel(groupOptions, rows);
    }

    /**
     * Assembles the sorted template list view model for {@code listTemplates.jsp}.
     *
     * @param rawTemplates List&lt;ReportObjectGeneric&gt; active templates, may be {@code null}
     * @param templateViewId String currently viewed template identifier, may be {@code null}
     * @return ReportTemplateLibraryViewModel populated sorted list model
     */
    public static ReportTemplateLibraryViewModel forList(
            List<ReportObjectGeneric> rawTemplates,
            String templateViewId) {
        return new ReportTemplateLibraryViewModel(List.of(), buildRows(rawTemplates, templateViewId, true));
    }

    private static List<GroupOption> buildGroupOptions(
            RBTGroupManager groups,
            boolean canViewGroups,
            LoggedInInfo user) {
        if (!canViewGroups || groups == null || user == null) {
            return List.of();
        }
        List<String> groupNames = groups.getTemplateGroups(user);
        if (groupNames == null || groupNames.isEmpty()) {
            return List.of();
        }
        List<GroupOption> options = new ArrayList<>(groupNames.size());
        for (String groupName : groupNames) {
            List<RBTGroup> members = groups.getGroup(user, groupName);
            List<String> ids = new ArrayList<>();
            if (members != null) {
                for (RBTGroup member : members) {
                    if (member != null && member.getTemplateId() > 0) {
                        ids.add(String.valueOf(member.getTemplateId()));
                    }
                }
            }
            options.add(new GroupOption(groupName, String.join(",", ids)));
        }
        return List.copyOf(options);
    }

    private static List<TemplateRow> buildRows(
            List<ReportObjectGeneric> rawTemplates,
            String selectedTemplateId,
            boolean sortByTitle) {
        if (rawTemplates == null || rawTemplates.isEmpty()) {
            return List.of();
        }
        List<ReportObjectGeneric> items = new ArrayList<>(rawTemplates);
        if (sortByTitle) {
            items.sort(Comparator.comparing(
                    ReportObjectGeneric::getTitle,
                    Comparator.nullsFirst(String::compareTo)));
        }
        List<TemplateRow> rows = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            ReportObjectGeneric item = items.get(i);
            String templateId = Objects.toString(item.getTemplateId(), "");
            boolean chosen = selectedTemplateId != null && !selectedTemplateId.isEmpty()
                    && templateId.equals(selectedTemplateId);
            rows.add(new TemplateRow(
                    i,
                    i + 1,
                    templateId,
                    Objects.toString(item.getTitle(), ""),
                    Objects.toString(item.getDescription(), ""),
                    chosen));
        }
        return List.copyOf(rows);
    }
}
