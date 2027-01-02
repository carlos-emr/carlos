/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.List;
import java.util.Map;

/**
 * Immutable view model for {@code ConsultationFormRequest.jsp}.
 *
 * <p>Holds every precomputed display value, privilege flag, dropdown list, attachment row,
 * signature state, and serialized client-side settings payload required to render the consultation
 * request form without scriptlets, inline scripts, or server lookups in the JSP.</p>
 *
 * @since 2026-12-31
 */
public record CarlosConsultationFormRequestViewModel(
        String requestId,
        String demographicNo,
        String appNo,
        String source,
        String editVersion,
        String submissionParamName,
        String submissionToken,
        boolean existingRequest,
        boolean canWriteConsult,
        boolean canFaxConsult,
        boolean showProviderSelect,
        boolean postSignedInProvider,
        String signedInProviderNo,
        boolean eReferral,
        String eReferralId,
        String eReferralService,
        boolean hasEReferralService,
        boolean showActionButtons,
        boolean showEditControls,
        boolean consultationEditConflict,
        String reopenUrl,
        boolean consultationCppUnavailable,
        boolean multisitesEnabled,
        boolean lockReferralDate,
        boolean patientWillBookEnabled,
        boolean appointmentInstructionsEnabled,
        boolean healthCareTeamEnabled,
        boolean signatureEnabled,
        boolean showSignaturePad,
        boolean hasStampSignature,
        boolean showReadOnlySignature,
        boolean oceanEnabled,
        String oceanHost,
        String concurrentProblemsTitle,
        String currentMedicationsTitle,
        String patientName,
        String patientSex,
        String patientAge,
        String patientAddress,
        String patientPhone,
        String patientWPhone,
        String patientCellPhone,
        String patientEmail,
        String patientDOB,
        String formattedHealthCard,
        String demographicEditUrl,
        String contactEditUrl,
        String manageAttachmentsUrl,
        String createdByProviderName,
        Integer fdid,
        String status,
        String referralDate,
        String urgency,
        String specialistId,
        String specialistName,
        String specialistPhone,
        String specialistAddress,
        String specialistFaxStatus,
        String specialistFaxSent,
        boolean patientWillBookChecked,
        String appointmentDate,
        String appointmentHour,
        String appointmentMinute,
        String appointmentPm,
        String appointmentNotes,
        String followUpDate,
        String sendTo,
        String reasonForConsultation,
        String clinicalInformation,
        String concurrentProblems,
        String currentMedications,
        String allergies,
        String letterheadAddress,
        String letterheadPhone,
        String letterheadFax,
        boolean letterheadTitleChecked,
        List<ProviderOption> providerOptions,
        List<LetterheadOption> letterheadOptions,
        List<AppointmentInstructionOption> appointmentInstructionOptions,
        List<SiteOption> siteOptions,
        List<TeamOption> teamOptions,
        List<FaxAccountOption> faxAccountOptions,
        List<CopyToFaxLogRow> copyToFaxLogs,
        List<HealthCareTeamOption> healthCareTeamOptions,
        int hctWithoutConsentCount,
        boolean hctHasWithoutReferralNumber,
        List<AttachmentRow> attachedEForms,
        Map<Integer, String> unavailableEForms,
        List<AttachmentRow> attachedDocuments,
        Map<Integer, String> unavailableDocuments,
        List<AttachmentRow> attachedLabs,
        List<UnavailableHrmRow> unavailableHrms,
        String unavailableHrmSelection,
        List<AttachmentRow> attachedHrms,
        List<AttachmentRow> attachedForms,
        boolean newSignature,
        String signatureProviderNo,
        String signatureImg,
        String signatureRequestId,
        String signaturePreviewImgUrl,
        String signaturePadUrl,
        String storedSignatureImgUrl,
        Settings settings) {

    public CarlosConsultationFormRequestViewModel {
        providerOptions = copyList(providerOptions);
        letterheadOptions = copyList(letterheadOptions);
        appointmentInstructionOptions = copyList(appointmentInstructionOptions);
        siteOptions = copyList(siteOptions);
        teamOptions = copyList(teamOptions);
        faxAccountOptions = copyList(faxAccountOptions);
        copyToFaxLogs = copyList(copyToFaxLogs);
        healthCareTeamOptions = copyList(healthCareTeamOptions);
        attachedEForms = copyList(attachedEForms);
        unavailableEForms = copyMap(unavailableEForms);
        attachedDocuments = copyList(attachedDocuments);
        unavailableDocuments = copyMap(unavailableDocuments);
        attachedLabs = copyList(attachedLabs);
        unavailableHrms = copyList(unavailableHrms);
        attachedHrms = copyList(attachedHrms);
        attachedForms = copyList(attachedForms);
    }

    private static <T> List<T> copyList(List<T> items) {
        return items == null ? List.of() : List.copyOf(items);
    }

    private static <K, V> Map<K, V> copyMap(Map<K, V> items) {
        return items == null ? Map.of() : Map.copyOf(items);
    }

    /** Option in the referring practitioner select element. */
    public record ProviderOption(String providerNo, String displayName, boolean selected) { }

    /** Option in the letterhead select element. */
    public record LetterheadOption(String optionValue, String displayLabel, boolean selected) { }

    /** Option in the appointment instructions lookup select element. */
    public record AppointmentInstructionOption(String itemValue, String itemLabel, boolean selected) { }

    /** Option in the multisite select element. */
    public record SiteOption(String siteName, String bgColor, boolean selected) { }

    /** Option in the Send To team select element. */
    public record TeamOption(String teamName, boolean selected) { }

    /** Option in the fax sender account select element. */
    public record FaxAccountOption(String faxNumber, String accountName, boolean selected) { }

    /** Row displaying a previously sent copy-to fax log entry. */
    public record CopyToFaxLogRow(String name, String fax, String status, String sent) { }

    /** Option in the health-care-team consultant select element. */
    public record HealthCareTeamOption(String contactId, String displayName, String role,
                                       boolean selected, boolean missingReferralNumber) { }

    /** Row displaying an attached document, eForm, lab, HRM report, or encounter form. */
    public record AttachmentRow(String rowId, String delegateId, String fieldName, String fieldValue,
                                String label, boolean unavailable, String dataFormName, String dataFormDate) { }

    /** Row displaying a stored HRM attachment unavailable to the current reader. */
    public record UnavailableHrmRow(String associationId) { }

    /** Letterhead contact details stored in {@code providerData} for client-side switching. */
    public record LetterheadContact(String address, String phone, String fax, String faxAccount) { }

    /** Consultation service entry exposed to the health-care-team script. */
    public record ConsultationServiceItem(String id, String description) { }

    /** Health-care-team contact entry exposed to the health-care-team script. */
    public record HealthCareTeamContact(String contactId, String specNbr, String phoneNum, String specName,
                                        String service, String specFax, String specAddress, String specAddress2,
                                        String city, String province, String postal, String note) { }

    /** Auto-import CPP section descriptor for new consultations. */
    public record AutoImportSection(String issueType, String label) { }

    /** Preselected referral parameters supplied on an initial GET launch link. */
    public record LaunchReferral(String serviceId, String serviceName, String specialistId) { }

    /** Letterhead values restored verbatim after a rejected form submission. */
    public record RetryLetterhead(String letterheadName, String letterheadAddress, String letterheadPhone,
                                  String letterheadFax, String faxAccount) { }

    /** Attachment group values restored after a rejected form submission. */
    public record RetryAttachmentGroup(String field, String tableId, String label, List<String> values) {
        public RetryAttachmentGroup {
            values = copyList(values);
        }
    }

    /** Attachment and checkbox state restored after a rejected form submission. */
    public record RetryAttachments(List<RetryAttachmentGroup> groups, boolean extLetterheadTitleChecked,
                                   boolean patientWillBookChecked) {
        public RetryAttachments {
            groups = copyList(groups);
        }
    }

    /** Client-side state for restoring the saved or draft service and consultant selection. */
    public record SpecialistRestoreState(boolean editConflict, String savedService, String savedServiceName,
                                         String savedSpecialist, String savedSpecName, String savedPhone,
                                         String savedFax, String savedAddress) { }

    /** Client-side state for initializing the default or saved letterhead selection. */
    public record LetterheadInitState(String savedLetterheadName, String lhndType, String providerDefault,
                                      String clinicName, RetryLetterhead retryLetterhead) { }

    /** All localized labels and messages read by the consultation form scripts. */
    public record ClientMessages(String refDateLabel, String apptDateLabel, String followUpDateLabel,
                                 String invalidDateMessage, String noServiceSelected, String hrmDetachFailed,
                                 String removeHrmConfirm, String removeHrmDone, String removeHrmFailed,
                                 String saveAndClose, String draftConsultantUnavailable,
                                 String importSocHistory, String importFamHistory, String importMedHistory,
                                 String importConcerns, String importOtherMeds, String importReminders,
                                 String importRiskFactors, String importActiveMedications,
                                 String importLongTermMedications, String selectSpecialistPrompt,
                                 String hctSelectConsultant, String hctInvalidSpecialty,
                                 String activeConsultantRequired, String appointmentTimeRequired,
                                 String validFaxRequired, String unableToRemoveRecipient,
                                 String previewFailedPrefix, String notLatestVersionPrefix,
                                 String previewButtonLabel, String removeButtonLabel) { }

    /** Typed JSON settings payload consumed via {@code data-settings} on the consultation form wrapper. */
    public record Settings(String contextPath,
                           String requestId,
                           String demographicNo,
                           String appointmentNo,
                           boolean existingRequest,
                           boolean canWriteConsult,
                           boolean canFaxConsult,
                           boolean readOnlyConsult,
                           boolean disableFields,
                           boolean patientWillBookEnabled,
                           boolean healthCareTeamEnabled,
                           boolean retryManualSignature,
                           String signatureRequestId,
                           String signaturePreviewUrl,
                           String storedSignatureBaseUrl,
                           String providerSignatureBaseUrl,
                           String eFormAddBaseUrl,
                           String lookupServicesUrl,
                           String lookupSpecialistsUrl,
                           String allSpecialistsUrl,
                           String specialistDetailsUrl,
                           String contactSearchUrl,
                           String detachHrmUrl,
                           String removeUnavailableHrmUrl,
                           Map<String, String> clinicalDataUrls,
                           String clinicName,
                           LetterheadContact clinicFallback,
                           Map<String, LetterheadContact> providerData,
                           List<ConsultationServiceItem> consultationServices,
                           Map<String, HealthCareTeamContact> healthCareTeam,
                           SpecialistRestoreState specialistRestore,
                           LetterheadInitState letterheadInit,
                           String hctSpecialistValue,
                           String hctServiceValue,
                           List<AutoImportSection> autoImportSections,
                           LaunchReferral launchReferral,
                           RetryAttachments retryAttachments,
                           String errorAlert,
                           List<String> sessionErrorAlerts,
                           ClientMessages messages) {

        public Settings {
            clinicalDataUrls = copyMap(clinicalDataUrls);
            providerData = copyMap(providerData);
            consultationServices = copyList(consultationServices);
            healthCareTeam = copyMap(healthCareTeam);
            autoImportSections = copyList(autoImportSections);
            sessionErrorAlerts = copyList(sessionErrorAlerts);
        }
    }
}
