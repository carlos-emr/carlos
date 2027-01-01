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
 * Immutable page model shared by the patient and independent eForm list pages
 * ({@code efmformslistadd.jsp}, {@code efmpatientformlist.jsp}, {@code efmpatientformlistdeleted.jsp},
 * {@code efmpatientformlistsingle.jsp}, {@code efmmanageindependent.jsp},
 * {@code efmmanageindependentdeleted.jsp}) and the {@code efmviewgroups.jspf} fragment.
 *
 * @param ajaxFragment       whether rendered as an AJAX fragment inside the Administration panel
 * @param demographicNo      patient demographic number, or {@code ""} for independent lists
 * @param patientDisplayName patient display name, or {@code ""} for independent lists
 * @param appointment        appointment number parameter
 * @param parentAjaxId       eChart reload div id
 * @param orderByRequest     original sort parameter echoed for post-delete/restore redirects
 * @param groupView          active group filter
 * @param groupActionUrl     form action URL for {@code efmviewgroups.jspf}
 * @param fdid               stored form id for single-form history view
 * @param canWriteLibrary    whether the caller holds eForm library write rights
 * @param forms              ordered form rows to display
 * @param groups             group menu entries rendered by {@code efmviewgroups.jspf}
 * @param settings           values passed to the external page script as JSON
 * @since 2027-01-01
 */
public record EFormListViewModel(
        boolean ajaxFragment,
        String demographicNo,
        String patientDisplayName,
        String appointment,
        String parentAjaxId,
        String orderByRequest,
        String groupView,
        String groupActionUrl,
        String fdid,
        boolean canWriteLibrary,
        List<FormItem> forms,
        List<GroupItem> groups,
        Settings settings) {

    public EFormListViewModel {
        demographicNo = demographicNo == null ? "" : demographicNo;
        patientDisplayName = patientDisplayName == null ? "" : patientDisplayName;
        appointment = appointment == null ? "" : appointment;
        parentAjaxId = parentAjaxId == null ? "" : parentAjaxId;
        orderByRequest = orderByRequest == null ? "" : orderByRequest;
        groupView = groupView == null ? "" : groupView;
        groupActionUrl = groupActionUrl == null ? "" : groupActionUrl;
        fdid = fdid == null ? "" : fdid;
        forms = forms == null ? List.of() : List.copyOf(forms);
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public boolean isAjaxFragment() {
        return ajaxFragment;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public String getPatientDisplayName() {
        return patientDisplayName;
    }

    public String getAppointment() {
        return appointment;
    }

    public String getParentAjaxId() {
        return parentAjaxId;
    }

    public String getOrderByRequest() {
        return orderByRequest;
    }

    public String getGroupView() {
        return groupView;
    }

    public String getGroupActionUrl() {
        return groupActionUrl;
    }

    public String getFdid() {
        return fdid;
    }

    public boolean isCanWriteLibrary() {
        return canWriteLibrary;
    }

    public List<FormItem> getForms() {
        return forms;
    }

    public List<GroupItem> getGroups() {
        return groups;
    }

    public Settings getSettings() {
        return settings;
    }

    /**
     * One row in a patient, library-add, single-form, or independent eForm list.
     *
     * @param fid          template id
     * @param fdid         stored instance id
     * @param formName     display name
     * @param formSubject  additional information / subject
     * @param formDate     date string
     * @param providerName provider display name (last, first) for independent lists
     * @param replaced     whether this deleted instance was replaced by a newer revision
     */
    public record FormItem(
            String fid,
            String fdid,
            String formName,
            String formSubject,
            String formDate,
            String providerName,
            boolean replaced) {

        public FormItem {
            fid = fid == null ? "" : fid;
            fdid = fdid == null ? "" : fdid;
            formName = formName == null ? "" : formName;
            formSubject = formSubject == null ? "" : formSubject;
            formDate = formDate == null ? "" : formDate;
            providerName = providerName == null ? "" : providerName;
        }

        public String getFid() {
            return fid;
        }

        public String getFdid() {
            return fdid;
        }

        public String getFormName() {
            return formName;
        }

        public String getFormSubject() {
            return formSubject;
        }

        public String getFormDate() {
            return formDate;
        }

        public String getProviderName() {
            return providerName;
        }

        public boolean isReplaced() {
            return replaced;
        }
    }

    /**
     * One group entry in the sidebar group selector.
     *
     * @param groupName group name
     * @param count     number of matching forms in the group
     * @param selected  whether this group is currently active
     */
    public record GroupItem(String groupName, String count, boolean selected) {

        public GroupItem {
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
     * Client-side settings serialized as JSON onto the list page root element.
     *
     * @param contextPath          servlet context path
     * @param parentAjaxId         opener reload div id
     * @param dataTablesLangUrl    localized DataTables i18n JSON URL
     * @param allLabel             localized "All" label for DataTables page length menu
     * @param appointment          appointment number echoed on restore
     * @param orderByRequest       sort order echoed on restore
     * @param confirmDeleteMessage confirmation prompt before deleting an instance
     * @param confirmRestoreMessage confirmation prompt before restoring an instance
     * @param reloadWarningMessage fallback alert if {@code carlosSubmitForm} is missing
     * @param unRemoveUrl          POST endpoint for restoring a deleted instance
     * @param html2PdfUrl          POST endpoint for saving single-form view as PDF
     */
    public record Settings(
            String contextPath,
            String parentAjaxId,
            String dataTablesLangUrl,
            String allLabel,
            String appointment,
            String orderByRequest,
            String confirmDeleteMessage,
            String confirmRestoreMessage,
            String reloadWarningMessage,
            String unRemoveUrl,
            String html2PdfUrl) {
    }
}
