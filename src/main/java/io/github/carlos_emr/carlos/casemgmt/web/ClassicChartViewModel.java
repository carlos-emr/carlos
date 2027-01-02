/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.List;

/**
 * Immutable page model for the classic tabbed case-management chart ({@code encounterLayout.jsp},
 * {@code CaseManagementView.jsp}, {@code navigation.jsp}, and all tab fragments).
 *
 * @since 2027-01-01
 */
public record ClassicChartViewModel(
        String contextPath,
        String demographicNo,
        String providerNo,
        String chartContext,
        String refreshSeconds,
        String selectedTab,
        List<TabItem> tabs,
        String patientName,
        String patientAge,
        String patientDob,
        String primaryPhysician,
        String primaryCounsellor,
        boolean imageExists,
        boolean canReadNotes,
        boolean canWriteNotes,
        boolean canUpdateNotes,
        boolean readOnly,
        boolean canRestore,
        boolean canReadAllergies,
        boolean canReadChart,
        boolean canReadIssues,
        boolean canReadRx,
        boolean canReadTicklers,
        boolean detailedNoteView,
        String noteView,
        String rawNoteView,
        String filterProvider,
        boolean resolvedIssuesHidden,
        boolean expiredPrescriptionsShown,
        List<OptionItem> noteProviders,
        List<ClassicNoteRow> notes,
        List<AllergyRow> allergies,
        ClientHistoryData history,
        List<String> messages,
        List<IssueRow> issues,
        List<PrescriptionRow> prescriptions,
        List<TicklerRow> ticklers,
        List<OptionItem> searchPrograms,
        List<OptionItem> searchRoles,
        List<SearchResultRow> searchResults,
        NavigationData navigation) {

    /**
     * Copies every collection defensively to guarantee immutability.
     */
    public ClassicChartViewModel {
        tabs = List.copyOf(tabs);
        noteProviders = List.copyOf(noteProviders);
        notes = List.copyOf(notes);
        allergies = List.copyOf(allergies);
        messages = List.copyOf(messages);
        issues = List.copyOf(issues);
        prescriptions = List.copyOf(prescriptions);
        ticklers = List.copyOf(ticklers);
        searchPrograms = List.copyOf(searchPrograms);
        searchRoles = List.copyOf(searchRoles);
        searchResults = List.copyOf(searchResults);
    }

    /** Tab header entry in {@code CaseManagementView.jsp}. */
    public record TabItem(String name, boolean active, boolean highlighted, boolean visible) {
    }

    /** Generic dropdown option. */
    public record OptionItem(String value, String label) {
    }

    /** Allergy tab table row. */
    public record AllergyRow(String recordedLabel, String description, String reaction) {
    }

    /** Client history / reminders fields. */
    public record ClientHistoryData(
            String reminders,
            String ongoingConcerns,
            String primaryPhysician,
            String primaryCounsellor,
            String otherFileNumber,
            String updateDate,
            String socialHistory,
            String familyHistory,
            String medicalHistory,
            String pastMedications,
            String otherSupportSystems) {
    }

    /** Current Issues tab row. */
    public record IssueRow(
            String compositeId,
            String code,
            String description,
            String location,
            String acute,
            String certain,
            String major,
            String resolved,
            String role,
            boolean allergyPriority,
            boolean checked,
            boolean majorIssue,
            boolean inDxRegistry,
            boolean evenRow) {
    }

    /** Prescriptions tab row. */
    public record PrescriptionRow(
            boolean expired,
            String dateLabel,
            String special,
            String linkUrl,
            String cssStyle) {
    }

    /** Ticklers tab row. */
    public record TicklerRow(
            String providerName,
            String serviceDateLabel,
            String priority,
            String assigneeName,
            String status,
            String message,
            boolean overdue,
            boolean evenRow) {
    }

    /** Classic progress note row in {@code CaseManagementView.jsp}. */
    public record ClassicNoteRow(
            String noteId,
            String observationDateLabel,
            String providerName,
            String status,
            String programName,
            String location,
            String roleName,
            boolean editable,
            boolean hasHistory,
            boolean locked,
            String noteText,
            boolean evenRow) {
    }

    /** Search tab result row in {@code search.jsp}. */
    public record SearchResultRow(
            String id,
            String updateDateLabel,
            String providerName,
            String providerFormattedName,
            String status,
            String programName,
            String roleName,
            boolean canEditUnsigned,
            boolean canEditSigned,
            boolean hasHistory,
            boolean locked,
            String noteText,
            boolean evenRow) {
    }

    /** Flowsheet link item in {@code navigation.jsp}. */
    public record FlowsheetLink(String url, String displayName, boolean requiresWork) {
    }

    /** Navigation sidebar model for {@code navigation.jsp}. */
    public record NavigationData(
            String baseUrl,
            String demographicNo,
            String patientFirstLastName,
            String patientLastFirstName,
            boolean canMaster,
            String masterUrl,
            boolean canBilling,
            boolean billed,
            String billingUrl,
            String unbillUrl,
            boolean canPrescribe,
            String prescribeUrl,
            String consultationsUrl,
            boolean canImmunization,
            boolean hasImmunizations,
            String immunizationUrl,
            boolean canPrevention,
            String preventionUrl,
            boolean preventionUnavailable,
            String preventionUnavailableMessage,
            boolean preventionHasWarnings,
            String preventionWarningTitle,
            boolean canDiseaseRegistry,
            String diseaseRegistryUrl,
            boolean canWriteTickler,
            String addTicklerUrl,
            boolean canMedicalForm,
            List<OptionItem> currentForms,
            List<OptionItem> newForms,
            String oldFormsUrl,
            List<OptionItem> messageOptions,
            String newMessageUrl,
            String allMessagesUrl,
            boolean canMeasurements,
            List<FlowsheetLink> universalFlowsheets,
            List<FlowsheetLink> dxFlowsheets,
            List<OptionItem> measurementGroups,
            String oldMeasurementsUrl,
            String documentsUrl,
            boolean canEform,
            String eformsUrl,
            boolean canReadTickler,
            String viewTicklersUrl,
            String calculatorsUrl,
            boolean canLab) {

        /** Copies all lists defensively. */
        public NavigationData {
            currentForms = List.copyOf(currentForms);
            newForms = List.copyOf(newForms);
            messageOptions = List.copyOf(messageOptions);
            universalFlowsheets = List.copyOf(universalFlowsheets);
            dxFlowsheets = List.copyOf(dxFlowsheets);
            measurementGroups = List.copyOf(measurementGroups);
        }
    }
}
