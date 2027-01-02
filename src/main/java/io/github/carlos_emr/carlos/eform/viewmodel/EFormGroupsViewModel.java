/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.List;

/**
 * Immutable page model for eForm group administration ({@code efmmanageformgroups.jsp}).
 *
 * @param ajaxFragment      whether rendered as an AJAX fragment inside the Administration panel
 * @param scheduleNavActive whether the schedule navigation shell flag is active
 * @param scheduleNavSuffix {@code "?scheduleNav=1"} when active, otherwise {@code ""}
 * @param scheduleNavQuery  {@code "&scheduleNav=1"} when active, otherwise {@code ""}
 * @param orderByKey        recognized sort key ({@code "form_subject"}, {@code "form_name"},
 *                          {@code "file_name"}), or {@code ""} for default date sorting
 * @param groupView         currently selected group name, or {@code ""} when none exist
 * @param groupNameLimit    maximum Unicode code points permitted for a group name
 * @param groups            all eForm groups and their form counts
 * @param groupForms        forms belonging to {@code groupView} visible to the caller
 * @param allForms          all current library forms offered in the "Add eForm" modal
 * @since 2027-01-01
 */
public record EFormGroupsViewModel(
        boolean ajaxFragment,
        boolean scheduleNavActive,
        String scheduleNavSuffix,
        String scheduleNavQuery,
        String orderByKey,
        String groupView,
        int groupNameLimit,
        List<GroupRow> groups,
        List<GroupFormRow> groupForms,
        List<SelectableFormRow> allForms) {

    public EFormGroupsViewModel {
        scheduleNavSuffix = scheduleNavSuffix == null ? "" : scheduleNavSuffix;
        scheduleNavQuery = scheduleNavQuery == null ? "" : scheduleNavQuery;
        orderByKey = orderByKey == null ? "" : orderByKey;
        groupView = groupView == null ? "" : groupView;
        groups = groups == null ? List.of() : List.copyOf(groups);
        groupForms = groupForms == null ? List.of() : List.copyOf(groupForms);
        allForms = allForms == null ? List.of() : List.copyOf(allForms);
    }

    public boolean isAjaxFragment() {
        return ajaxFragment;
    }

    public boolean isScheduleNavActive() {
        return scheduleNavActive;
    }

    public String getScheduleNavSuffix() {
        return scheduleNavSuffix;
    }

    public String getScheduleNavQuery() {
        return scheduleNavQuery;
    }

    public String getOrderByKey() {
        return orderByKey;
    }

    public boolean isHasOrderByKey() {
        return !orderByKey.isEmpty();
    }

    public String getGroupView() {
        return groupView;
    }

    public boolean isHasGroupView() {
        return !groupView.isEmpty();
    }

    public int getGroupNameLimit() {
        return groupNameLimit;
    }

    public List<GroupRow> getGroups() {
        return groups;
    }

    public List<GroupFormRow> getGroupForms() {
        return groupForms;
    }

    public List<SelectableFormRow> getAllForms() {
        return allForms;
    }

    /**
     * One row in the groups table.
     *
     * @param groupName group name
     * @param count     number of eForms in the group
     * @param selected  whether this group is currently selected
     */
    public record GroupRow(String groupName, String count, boolean selected) {

        public GroupRow {
            groupName = groupName == null ? "" : groupName;
            count = count == null ? "0" : count;
        }

        public String getGroupName() {
            return groupName;
        }

        public String getCount() {
            return count;
        }

        public boolean isSelected() {
            return selected;
        }
    }

    /**
     * One eForm inside the selected group.
     *
     * @param fid          eForm id
     * @param formName     display name
     * @param formSubject  additional info / subject
     * @param formFileName template file name
     * @param formDate     last modified date string
     */
    public record GroupFormRow(
            String fid,
            String formName,
            String formSubject,
            String formFileName,
            String formDate) {

        public GroupFormRow {
            fid = fid == null ? "" : fid;
            formName = formName == null ? "" : formName;
            formSubject = formSubject == null ? "" : formSubject;
            formFileName = formFileName == null ? "" : formFileName;
            formDate = formDate == null ? "" : formDate;
        }

        public String getFid() {
            return fid;
        }

        public String getFormName() {
            return formName;
        }

        public String getFormSubject() {
            return formSubject;
        }

        public String getFormFileName() {
            return formFileName;
        }

        public String getFormDate() {
            return formDate;
        }
    }

    /**
     * One option in the "Add eForm to Group" modal select.
     *
     * @param fid      eForm id
     * @param formName display name
     * @param formDate last modified date string
     */
    public record SelectableFormRow(String fid, String formName, String formDate) {

        public SelectableFormRow {
            fid = fid == null ? "" : fid;
            formName = formName == null ? "" : formName;
            formDate = formDate == null ? "" : formDate;
        }

        public String getFid() {
            return fid;
        }

        public String getFormName() {
            return formName;
        }

        public String getFormDate() {
            return formDate;
        }
    }
}
