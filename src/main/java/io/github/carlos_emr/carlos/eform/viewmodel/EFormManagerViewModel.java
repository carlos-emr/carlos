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
 * Immutable page model for the eForm library manager screens
 * ({@code efmformmanager.jsp} and {@code efmformmanagerdeleted.jsp}).
 *
 * @param ajaxFragment       whether rendered as an AJAX fragment inside the Administration panel
 * @param scheduleNavActive  whether the schedule navigation shell flag ({@code scheduleNav=1}) is active
 * @param scheduleNavSuffix  {@code "?scheduleNav=1"} when active, otherwise {@code ""}
 * @param canWriteLibrary    whether the caller holds library write rights
 * @param canReadTemplates   whether the caller holds {@code _eform} read rights
 * @param openImport         whether the import panel should open on load
 * @param forms              ordered rows to render in the table
 * @param settings           values passed to the external page script as JSON
 * @since 2027-01-01
 */
public record EFormManagerViewModel(
        boolean ajaxFragment,
        boolean scheduleNavActive,
        String scheduleNavSuffix,
        boolean canWriteLibrary,
        boolean canReadTemplates,
        boolean openImport,
        List<FormRow> forms,
        Settings settings) {

    /**
     * Compact constructor enforcing non-null defaults and defensive copying.
     */
    public EFormManagerViewModel {
        scheduleNavSuffix = scheduleNavSuffix == null ? "" : scheduleNavSuffix;
        forms = forms == null ? List.of() : List.copyOf(forms);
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

    public boolean isCanWriteLibrary() {
        return canWriteLibrary;
    }

    public boolean isCanReadTemplates() {
        return canReadTemplates;
    }

    public boolean isOpenImport() {
        return openImport;
    }

    public List<FormRow> getForms() {
        return forms;
    }

    public Settings getSettings() {
        return settings;
    }

    /**
     * One row in the current or deleted eForm library table.
     *
     * @param fid          eForm template id
     * @param formName     display name
     * @param formSubject  additional information / subject
     * @param formFileName original HTML filename
     * @param formDate     last modified date string
     * @param formTime     last modified time string
     * @param roleType     role restriction string
     * @param editorKind   {@code "VISUAL"}, {@code "CONVERTIBLE"}, or {@code "HTML"}
     * @param canDelete    whether the caller may delete this form
     * @param canRead      whether the caller may open or export this form
     */
    public record FormRow(
            String fid,
            String formName,
            String formSubject,
            String formFileName,
            String formDate,
            String formTime,
            String roleType,
            String editorKind,
            boolean canDelete,
            boolean canRead) {

        public FormRow {
            fid = fid == null ? "" : fid;
            formName = formName == null ? "" : formName;
            formSubject = formSubject == null ? "" : formSubject;
            formFileName = formFileName == null ? "" : formFileName;
            formDate = formDate == null ? "" : formDate;
            formTime = formTime == null ? "" : formTime;
            roleType = roleType == null ? "" : roleType;
            editorKind = editorKind == null ? "HTML" : editorKind;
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

        public String getFormTime() {
            return formTime;
        }

        public String getRoleType() {
            return roleType;
        }

        public String getEditorKind() {
            return editorKind;
        }

        public boolean isCanDelete() {
            return canDelete;
        }

        public boolean isCanRead() {
            return canRead;
        }

        public boolean isVisual() {
            return "VISUAL".equals(editorKind);
        }

        public boolean isConvertible() {
            return "CONVERTIBLE".equals(editorKind);
        }

        public boolean isHasFileName() {
            return !formFileName.isEmpty();
        }
    }

    /**
     * Client-side settings serialized as JSON onto the page root element.
     *
     * @param contextPath                   servlet context path
     * @param deleteUrl                     POST endpoint for deleting an eForm template
     * @param restoreUrl                    POST endpoint for restoring a deleted eForm template
     * @param confirmDeleteMessage          localized delete confirmation prompt
     * @param deleteTokenUnavailableMessage localized alert when delete CSRF token is missing
     * @param restoreTokenUnavailableMessage localized alert when restore CSRF token is missing
     * @param fileMissingMessage            localized alert when upload file is missing
     * @param processingMessage             localized button label while submitting
     * @param openImport                    whether the import pane should be activated on load
     */
    public record Settings(
            String contextPath,
            String deleteUrl,
            String restoreUrl,
            String confirmDeleteMessage,
            String deleteTokenUnavailableMessage,
            String restoreTokenUnavailableMessage,
            String fileMissingMessage,
            String processingMessage,
            boolean openImport) {
    }
}
