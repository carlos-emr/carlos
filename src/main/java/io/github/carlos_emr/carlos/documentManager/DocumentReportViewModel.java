/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026: derived from documentReport.jsp and addDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

/**
 * Immutable page model for {@code documentManager/documentReport.jsp} and its included
 * {@code documentManager/addDocument.jsp} panel.
 *
 * @param module              normalized module ({@code demographic}, {@code provider}, or {@code providers})
 * @param moduleId            owner identifier within {@code module}
 * @param view                active document type filter ({@code all} or doctype)
 * @param viewStatus          active document status filter ({@code active}, {@code deleted}, or {@code all})
 * @param curUser             logged-in provider number
 * @param parentAjaxId        optional encounter module refresh target
 * @param updateParent        {@code "true"} when opener refresh should run on load
 * @param showScheduleNav     {@code true} when rendering inside the schedule navigation shell
 * @param patientNameAge      formatted patient name/age label for demographic mode
 * @param documentBrowserLink {@code true} when the user has the document browser preference enabled
 * @param canWriteEdoc        {@code true} when the user has {@code _edoc} write privilege
 * @param docTypes            selectable document type filter options
 * @param categories          document categories (private and/or public)
 * @param addDocument         prepared panel model when {@code canWriteEdoc} is {@code true}, else {@code null}
 * @param settings            JSON configuration for {@code documentReport.js}
 * @since 2027-01-01
 */
public record DocumentReportViewModel(
        String module,
        String moduleId,
        String view,
        String viewStatus,
        String curUser,
        String parentAjaxId,
        String updateParent,
        boolean showScheduleNav,
        String patientNameAge,
        boolean documentBrowserLink,
        boolean canWriteEdoc,
        List<String> docTypes,
        List<DocumentCategory> categories,
        AddDocumentPanel addDocument,
        Settings settings) {

    /** Compact constructor enforcing immutable copies and non-null defaults. */
    public DocumentReportViewModel {
        module = nonNull(module);
        moduleId = nonNull(moduleId);
        view = nonNull(view);
        viewStatus = nonNull(viewStatus);
        curUser = nonNull(curUser);
        parentAjaxId = nonNull(parentAjaxId);
        updateParent = nonNull(updateParent);
        patientNameAge = nonNull(patientNameAge);
        docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    /** Whether this page shows a patient demographic's documents. */
    public boolean demographicModule() {
        return "demographic".equals(module);
    }

    /** Whether this page shows a provider's documents. */
    public boolean providerModule() {
        return EDocUtil.isProviderModule(module);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * One document list card (private or public).
     *
     * @param scope       stable scope token ({@code private} or {@code public})
     * @param title       display heading (with patient/provider name for private docs)
     * @param browserHref ready-to-encode URL for the document browser link
     * @param docs        document rows inside this category
     */
    public record DocumentCategory(String scope, String title, String browserHref, List<DocumentRow> docs) {
        public DocumentCategory {
            scope = nonNull(scope);
            title = nonNull(title);
            browserHref = nonNull(browserHref);
            docs = docs == null ? List.of() : List.copyOf(docs);
        }
    }

    /**
     * One table row in the document report.
     *
     * @param docId           document identifier
     * @param type            document type label (or {@code "N/A"} when null)
     * @param description     document description
     * @param creatorName     resolved creator name
     * @param responsibleName resolved responsible provider name
     * @param observationDate observation date string
     * @param contentDate     formatted content date/time display
     * @param pdf             {@code true} when eligible for Combine PDF
     * @param deleted         {@code true} when status is {@code 'D'}
     * @param html            {@code true} when status is {@code 'H'}
     * @param canToggleDelete {@code true} when the user is creator or holds delete-others right
     * @param viewUrl         URL for opening the stored document viewer popup
     * @param editUrl         URL for opening the edit popup
     * @param ticklerUrl      URL for opening the patient tickler popup (empty outside demographic mode)
     */
    public record DocumentRow(
            String docId,
            String type,
            String description,
            String creatorName,
            String responsibleName,
            String observationDate,
            String contentDate,
            boolean pdf,
            boolean deleted,
            boolean html,
            boolean canToggleDelete,
            String viewUrl,
            String editUrl,
            String ticklerUrl) {
        public DocumentRow {
            docId = nonNull(docId);
            type = nonNull(type);
            description = nonNull(description);
            creatorName = nonNull(creatorName);
            responsibleName = nonNull(responsibleName);
            observationDate = nonNull(observationDate);
            contentDate = nonNull(contentDate);
            viewUrl = nonNull(viewUrl);
            editUrl = nonNull(editUrl);
            ticklerUrl = nonNull(ticklerUrl);
        }
    }

    /**
     * JSON settings passed to {@code documentReport.js}.
     *
     * @param subClasses      subclass autocomplete options
     * @param updateParent    whether to notify the opener window
     * @param parentAjaxId    opener module target id
     * @param showScheduleNav whether to preserve {@code scheduleNav=1}
     * @param module          current module
     * @param moduleId        current owner identifier
     * @param view            current doctype filter
     */
    public record Settings(
            List<String> subClasses,
            String updateParent,
            String parentAjaxId,
            boolean showScheduleNav,
            String module,
            String moduleId,
            String view) {
        public Settings {
            subClasses = subClasses == null ? List.of() : List.copyOf(subClasses);
            updateParent = nonNull(updateParent);
            parentAjaxId = nonNull(parentAjaxId);
            module = nonNull(module);
            moduleId = nonNull(moduleId);
            view = nonNull(view);
        }
    }

    /**
     * Model for the embedded {@code addDocument.jsp} accordion panel.
     *
     * @param module                 request module
     * @param moduleId               request owner id
     * @param function               form module value
     * @param functionId             form owner id value
     * @param parentAjaxId           encounter refresh target id
     * @param curUser                signed-in provider number
     * @param appointmentNo          appointment number value
     * @param docType                selected docType value
     * @param docDesc                description value
     * @param docCreator             creator provider number
     * @param observationDate        observation date value
     * @param docClass               selected report class
     * @param docSubClass            subclass text value
     * @param docPublic              {@code "checked"} when public checkbox is ticked
     * @param restrictToProgram      {@code true} when program restriction checkbox is ticked
     * @param html                   link URL field value
     * @param providerModule         {@code true} when module is a provider module
     * @param showScheduleNav        {@code true} when schedule navigation shell is active
     * @param addHtmlUrl             popup URL for Add HTML
     * @param cancelUrl              URL for Cancel buttons
     * @param docErrorKeys           message keys for document upload errors
     * @param docDescInvalid         {@code true} when {@code descmissing} or {@code desctoolong}
     * @param docUploadError         {@code true} when {@code uploaderror}
     * @param linkErrorKeys          message keys for link form errors
     * @param linkDescInvalid        {@code true} when {@code descmissing} or {@code desctoolong}
     * @param linkUrlInvalid         {@code true} when {@code urlinvalid} or {@code urlmissing}
     * @param docTypes               selectable document types (including preserved custom retry value)
     * @param reportClasses          collapsed report class options
     * @param linkDescriptionMaxLen  max code-point length for link descriptions
     * @param settings               JSON configuration for {@code addDocument.js}
     */
    public record AddDocumentPanel(
            String module,
            String moduleId,
            String function,
            String functionId,
            String parentAjaxId,
            String curUser,
            String appointmentNo,
            String docType,
            String docDesc,
            String docCreator,
            String observationDate,
            String docClass,
            String docSubClass,
            String docPublic,
            boolean restrictToProgram,
            String html,
            boolean providerModule,
            boolean showScheduleNav,
            String addHtmlUrl,
            String cancelUrl,
            List<String> docErrorKeys,
            boolean docDescInvalid,
            boolean docUploadError,
            List<String> linkErrorKeys,
            boolean linkDescInvalid,
            boolean linkUrlInvalid,
            List<String> docTypes,
            List<String> reportClasses,
            int linkDescriptionMaxLen,
            AddDocumentSettings settings) {

        /** Compact constructor enforcing immutable copies and non-null defaults. */
        public AddDocumentPanel {
            module = nonNull(module);
            moduleId = nonNull(moduleId);
            function = nonNull(function);
            functionId = nonNull(functionId);
            parentAjaxId = nonNull(parentAjaxId);
            curUser = nonNull(curUser);
            appointmentNo = nonNull(appointmentNo);
            docType = nonNull(docType);
            docDesc = nonNull(docDesc);
            docCreator = nonNull(docCreator);
            observationDate = nonNull(observationDate);
            docClass = nonNull(docClass);
            docSubClass = nonNull(docSubClass);
            docPublic = nonNull(docPublic);
            html = nonNull(html);
            addHtmlUrl = nonNull(addHtmlUrl);
            cancelUrl = nonNull(cancelUrl);
            docErrorKeys = docErrorKeys == null ? List.of() : List.copyOf(docErrorKeys);
            linkErrorKeys = linkErrorKeys == null ? List.of() : List.copyOf(linkErrorKeys);
            docTypes = docTypes == null ? List.of() : List.copyOf(docTypes);
            reportClasses = reportClasses == null ? List.of() : List.copyOf(reportClasses);
        }

        /** Convenience flag for the public checkboxes. */
        public boolean publicChecked() {
            return "checked".equals(docPublic);
        }
    }

    /**
     * JSON settings passed to {@code addDocument.js}.
     *
     * @param defaultDesc              default title placeholder
     * @param defaultType              configured default docType
     * @param defaultHtml              default link placeholder
     * @param todayDate                today's date in {@code yyyy-MM-dd}
     * @param descriptionMaxLength     max code points for document descriptions
     * @param linkDescriptionMaxLength max code points for link descriptions
     * @param openDocPanel             {@code true} to expand the Add Document panel on load
     * @param openLinkPanel            {@code true} to expand the Add Link panel on load
     */
    public record AddDocumentSettings(
            String defaultDesc,
            String defaultType,
            String defaultHtml,
            String todayDate,
            int descriptionMaxLength,
            int linkDescriptionMaxLength,
            boolean openDocPanel,
            boolean openLinkPanel) {
        public AddDocumentSettings {
            defaultDesc = nonNull(defaultDesc);
            defaultType = nonNull(defaultType);
            defaultHtml = nonNull(defaultHtml);
            todayDate = nonNull(todayDate);
        }
    }
}
