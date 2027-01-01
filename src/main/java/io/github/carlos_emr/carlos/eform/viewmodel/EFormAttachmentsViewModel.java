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
 * Immutable page models for the eForm attachment picker ({@code attachEform.jsp}) and attached
 * files summary panel ({@code displayAttachedFiles.jsp}).
 *
 * @since 2027-01-01
 */
public final class EFormAttachmentsViewModel {

    private EFormAttachmentsViewModel() {
    }

    /**
     * Model for {@code attachEform.jsp}.
     *
     * @param state                 {@code "OK"}, {@code "NEEDS_SAVE"}, {@code "BAD_DEMOGRAPHIC"}, or {@code "FORBIDDEN"}
     * @param langTag               BCP 47 language tag for the page locale
     * @param demoNo                validated demographic number string
     * @param fdid                  validated stored eForm instance id
     * @param formsUnavailableWarning clinical warning when encounter forms cannot be loaded
     * @param documents             document rows
     * @param labs                  lab rows with nested earlier versions
     * @param shownLabIds           all currently attached lab ids (echoed as hidden {@code shownLabNo})
     * @param unavailableLabs       attached lab ids no longer present in the lab list
     * @param hrms                  HRM rows with nested version histories
     * @param eforms                other patient eForms eligible for attachment
     * @param forms                 current encounter forms
     * @param olderForms            already-attached superseded encounter form versions
     */
    public record Picker(
            String state,
            String langTag,
            String demoNo,
            Integer fdid,
            String formsUnavailableWarning,
            List<DocItem> documents,
            List<LabItem> labs,
            List<String> shownLabIds,
            List<UnavailableLabItem> unavailableLabs,
            List<HrmItem> hrms,
            List<EFormItem> eforms,
            List<PatientFormItem> forms,
            List<PatientFormItem> olderForms) {

        public Picker {
            state = state == null ? "FORBIDDEN" : state;
            langTag = langTag == null ? "en" : langTag;
            demoNo = demoNo == null ? "" : demoNo;
            formsUnavailableWarning = formsUnavailableWarning == null ? "" : formsUnavailableWarning;
            documents = documents == null ? List.of() : List.copyOf(documents);
            labs = labs == null ? List.of() : List.copyOf(labs);
            shownLabIds = shownLabIds == null ? List.of() : List.copyOf(shownLabIds);
            unavailableLabs = unavailableLabs == null ? List.of() : List.copyOf(unavailableLabs);
            hrms = hrms == null ? List.of() : List.copyOf(hrms);
            eforms = eforms == null ? List.of() : List.copyOf(eforms);
            forms = forms == null ? List.of() : List.copyOf(forms);
            olderForms = olderForms == null ? List.of() : List.copyOf(olderForms);
        }

        public String getState() {
            return state;
        }

        public boolean isOk() {
            return "OK".equals(state);
        }

        public boolean isNeedsSave() {
            return "NEEDS_SAVE".equals(state);
        }

        public String getLangTag() {
            return langTag;
        }

        public String getDemoNo() {
            return demoNo;
        }

        public Integer getFdid() {
            return fdid;
        }

        public String getFormsUnavailableWarning() {
            return formsUnavailableWarning;
        }

        public boolean isHasFormsUnavailableWarning() {
            return !formsUnavailableWarning.isBlank();
        }

        public List<DocItem> getDocuments() {
            return documents;
        }

        public List<LabItem> getLabs() {
            return labs;
        }

        public List<String> getShownLabIds() {
            return shownLabIds;
        }

        public List<UnavailableLabItem> getUnavailableLabs() {
            return unavailableLabs;
        }

        public List<HrmItem> getHrms() {
            return hrms;
        }

        public List<EFormItem> getEforms() {
            return eforms;
        }

        public List<PatientFormItem> getForms() {
            return forms;
        }

        public List<PatientFormItem> getOlderForms() {
            return olderForms;
        }
    }

    /** Document attachment row. */
    public record DocItem(
            String id,
            String checkboxId,
            String description,
            String observationDate,
            boolean checked) {

        public String getId() {
            return id;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getDescription() {
            return description;
        }

        public String getObservationDate() {
            return observationDate;
        }

        public boolean isChecked() {
            return checked;
        }

        public boolean isHasObservationDate() {
            return observationDate != null && !observationDate.isEmpty();
        }
    }

    /** Lab version row nested under a lab entry. */
    public record LabVersionItem(
            String value,
            String checkboxId,
            String labelId,
            String dateId,
            String label,
            boolean checked) {

        public String getValue() {
            return value;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getLabelId() {
            return labelId;
        }

        public String getDateId() {
            return dateId;
        }

        public String getLabel() {
            return label;
        }

        public boolean isChecked() {
            return checked;
        }
    }

    /** Lab attachment row. */
    public record LabItem(
            String segmentId,
            String checkboxId,
            String labelId,
            String dateId,
            String labName,
            String formattedDate,
            boolean checked,
            List<LabVersionItem> versions) {

        public LabItem {
            versions = versions == null ? List.of() : List.copyOf(versions);
        }

        public String getSegmentId() {
            return segmentId;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getLabelId() {
            return labelId;
        }

        public String getDateId() {
            return dateId;
        }

        public String getLabName() {
            return labName;
        }

        public String getFormattedDate() {
            return formattedDate;
        }

        public boolean isChecked() {
            return checked;
        }

        public List<LabVersionItem> getVersions() {
            return versions;
        }
    }

    /** Unavailable or unresolved lab attachment row. */
    public record UnavailableLabItem(String rawId, String displayId) {

        public String getRawId() {
            return rawId;
        }

        public String getDisplayId() {
            return displayId;
        }
    }

    /** HRM earlier version row. */
    public record HrmVersionItem(String id, String checkboxId, String label, boolean checked) {

        public String getId() {
            return id;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getLabel() {
            return label;
        }

        public boolean isChecked() {
            return checked;
        }
    }

    /** HRM attachment row. */
    public record HrmItem(
            String id,
            String checkboxId,
            String labelId,
            String dateId,
            String name,
            String reportDate,
            boolean checked,
            boolean hasVersions,
            boolean versionsOpen,
            List<HrmVersionItem> versions) {

        public HrmItem {
            versions = versions == null ? List.of() : List.copyOf(versions);
        }

        public String getId() {
            return id;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getLabelId() {
            return labelId;
        }

        public String getDateId() {
            return dateId;
        }

        public String getName() {
            return name;
        }

        public String getReportDate() {
            return reportDate;
        }

        public boolean isChecked() {
            return checked;
        }

        public boolean isHasVersions() {
            return hasVersions;
        }

        public boolean isVersionsOpen() {
            return versionsOpen;
        }

        public List<HrmVersionItem> getVersions() {
            return versions;
        }
    }

    /** eForm attachment row. */
    public record EFormItem(String id, String checkboxId, String labelId, String displayName, boolean checked) {

        public String getId() {
            return id;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getLabelId() {
            return labelId;
        }

        public String getDisplayName() {
            return displayName;
        }

        public boolean isChecked() {
            return checked;
        }
    }

    /** Encounter form attachment row. */
    public record PatientFormItem(
            String formId,
            String checkboxId,
            String labelId,
            String dateId,
            String formName,
            String edited,
            boolean checked) {

        public String getFormId() {
            return formId;
        }

        public String getCheckboxId() {
            return checkboxId;
        }

        public String getLabelId() {
            return labelId;
        }

        public String getDateId() {
            return dateId;
        }

        public String getFormName() {
            return formName;
        }

        public String getEdited() {
            return edited;
        }

        public boolean isChecked() {
            return checked;
        }
    }

    /**
     * Model for {@code displayAttachedFiles.jsp}.
     *
     * @param hasError      whether an unexpected error occurred loading attachments
     * @param noAttachments whether there are no visible attachments
     * @param docIds        attached document ids
     * @param labs          attached lab ids with unresolved status flag
     * @param hrmIds        attached HRM ids
     * @param eformIds      attached eForm ids
     * @param formIds       attached encounter form ids
     */
    public record Panel(
            boolean hasError,
            boolean noAttachments,
            List<String> docIds,
            List<LabPanelItem> labs,
            List<String> hrmIds,
            List<String> eformIds,
            List<String> formIds) {

        public Panel {
            docIds = docIds == null ? List.of() : List.copyOf(docIds);
            labs = labs == null ? List.of() : List.copyOf(labs);
            hrmIds = hrmIds == null ? List.of() : List.copyOf(hrmIds);
            eformIds = eformIds == null ? List.of() : List.copyOf(eformIds);
            formIds = formIds == null ? List.of() : List.copyOf(formIds);
        }

        public boolean isHasError() {
            return hasError;
        }

        public boolean isNoAttachments() {
            return noAttachments;
        }

        public List<String> getDocIds() {
            return docIds;
        }

        public List<LabPanelItem> getLabs() {
            return labs;
        }

        public List<String> getHrmIds() {
            return hrmIds;
        }

        public List<String> getEformIds() {
            return eformIds;
        }

        public List<String> getFormIds() {
            return formIds;
        }
    }

    /** Attached lab summary entry. */
    public record LabPanelItem(String id, boolean unresolved) {

        public String getId() {
            return id;
        }

        public boolean isUnresolved() {
            return unresolved;
        }
    }
}
