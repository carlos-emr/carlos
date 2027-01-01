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
 * Immutable page model for the eForm HTML source editor ({@code efmformmanageredit.jsp}).
 *
 * @param ajaxFragment       whether rendered as an AJAX fragment inside the Administration panel
 * @param scheduleNavActive  whether the schedule navigation shell flag is active
 * @param scheduleNavSuffix  {@code "?scheduleNav=1"} when active, otherwise {@code ""}
 * @param editingExisting    whether the page was opened for an existing {@code fid}
 * @param saved              whether a save completed without validation errors
 * @param fid                eForm template id, or {@code ""} for a new form
 * @param formName           template name
 * @param formSubject        template additional information / subject
 * @param formFileName       template file name
 * @param formHtml           raw template HTML placed in the textarea (encoded by the JSP)
 * @param roleType           selected role restriction
 * @param formDate           last modified date string ({@code "--"} when unsaved)
 * @param formTime           last modified time string ({@code "--"} when unsaved)
 * @param showLatestFormOnly whether "Show Latest Form Only" is checked
 * @param patientIndependent whether "Patient Independent" is checked
 * @param formNameErrorKey   resource bundle key for a name validation error, or {@code ""}
 * @param roleList           available security roles for the role dropdown
 * @param settings           values passed to the external page script as JSON
 * @since 2027-01-01
 */
public record EFormEditViewModel(
        boolean ajaxFragment,
        boolean scheduleNavActive,
        String scheduleNavSuffix,
        boolean editingExisting,
        boolean saved,
        String fid,
        String formName,
        String formSubject,
        String formFileName,
        String formHtml,
        String roleType,
        String formDate,
        String formTime,
        boolean showLatestFormOnly,
        boolean patientIndependent,
        String formNameErrorKey,
        List<String> roleList,
        Settings settings) {

    public EFormEditViewModel {
        scheduleNavSuffix = scheduleNavSuffix == null ? "" : scheduleNavSuffix;
        fid = fid == null ? "" : fid;
        formName = formName == null ? "" : formName;
        formSubject = formSubject == null ? "" : formSubject;
        formFileName = formFileName == null ? "" : formFileName;
        formHtml = formHtml == null ? "" : formHtml;
        roleType = roleType == null ? "" : roleType;
        formDate = formDate == null ? "--" : formDate;
        formTime = formTime == null ? "--" : formTime;
        formNameErrorKey = formNameErrorKey == null ? "" : formNameErrorKey;
        roleList = roleList == null ? List.of() : List.copyOf(roleList);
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

    public boolean isEditingExisting() {
        return editingExisting;
    }

    public boolean isSaved() {
        return saved;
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

    public String getFormHtml() {
        return formHtml;
    }

    public String getRoleType() {
        return roleType;
    }

    public String getFormDate() {
        return formDate;
    }

    public String getFormTime() {
        return formTime;
    }

    public boolean isShowLatestFormOnly() {
        return showLatestFormOnly;
    }

    public boolean isPatientIndependent() {
        return patientIndependent;
    }

    public String getFormNameErrorKey() {
        return formNameErrorKey;
    }

    public boolean isHasFormNameError() {
        return !formNameErrorKey.isEmpty();
    }

    public boolean isHasFid() {
        return !fid.isEmpty();
    }

    public List<String> getRoleList() {
        return roleList;
    }

    public Settings getSettings() {
        return settings;
    }

    /**
     * Client-side settings serialized as JSON onto the page root element.
     *
     * @param contextPath                 servlet context path
     * @param bootstrapCssUrl             Bootstrap stylesheet URL for standalone mode
     * @param libraryUrl                  URL to redirect to after standalone save success
     * @param previewUrl                  URL opened by "Preview Last Saved"
     * @param redirectOnStandaloneSuccess whether to navigate to {@code libraryUrl} when standalone
     */
    public record Settings(
            String contextPath,
            String bootstrapCssUrl,
            String libraryUrl,
            String previewUrl,
            boolean redirectOnStandaloneSuccess) {
    }
}
