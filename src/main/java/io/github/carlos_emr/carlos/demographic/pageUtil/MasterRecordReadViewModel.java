/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/edit-view.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;
import java.util.Map;

/**
 * Immutable display model for the Master Record read-only panel
 * ({@code WEB-INF/jsp/demographic/edit-view.jsp}).
 *
 * @param demographicNo            String canonical demographic number
 * @param sourceOfIncome           String legacy source-of-income note, empty when blank
 * @param extensionIds             List of hidden {@code *_id} extension entries
 * @param title                    String patient title
 * @param lastName                 String patient last name
 * @param firstName                String patient first name
 * @param middleNames              String patient middle names
 * @param alias                    String name used / alias
 * @param pronoun                  String patient pronouns
 * @param sexDisplay               String localized sex display text
 * @param gender                   String patient gender identity
 * @param ageDisplay               String localized age text
 * @param birthYear                String birth year
 * @param birthMonth               String birth month
 * @param birthDate                String birth day
 * @param officialLanguage         String official language
 * @param selectedCountryName      String country of origin name
 * @param spokenLanguage           String spell-corrected spoken language
 * @param sin                      String social insurance number
 * @param firstNationsEnabled      boolean {@code true} when {@code FIRST_NATIONS_MODULE} is active
 * @param firstNationsAboriginal   String aboriginal indicator value
 * @param firstNationsStatusNum    String INAC status number
 * @param firstNationsCommunity    String resolved First Nation community label
 * @param newContactsUi            boolean {@code true} when {@code NEW_CONTACTS_UI} is active
 * @param legacyRelationships      List of legacy relationship rows when {@code newContactsUi} is {@code false}
 * @param contacts                 List of contact rows when {@code newContactsUi} is {@code true}
 * @param enrollmentHistoryUrl     String application-relative enrollment history popup URL
 * @param rosterStatusDisplay      String localized roster status display text
 * @param showRosterDate           boolean {@code true} for {@code RO} or {@code TE}
 * @param rosterDate               String formatted roster date joined
 * @param showEnrolledTo           boolean {@code true} for {@code RO}
 * @param enrolledToName           String formatted enrolled-to provider name
 * @param showTerminationDate      boolean {@code true} for {@code TE}
 * @param rosterTerminationDate    String formatted roster termination date
 * @param showTerminationReason    boolean {@code true} when termination date is present on {@code TE}
 * @param rosterTerminationReason  String human-readable termination reason
 * @param patientStatus            String patient status code
 * @param patientStatusColor       String CSS hex color for {@code DE}/{@code IN}, or empty
 * @param patientStatusDate        String ISO-formatted patient status date
 * @param chartNo                  String chart number
 * @param showMeditechId           boolean {@code true} when {@code meditech_id} property is active
 * @param meditechId               String resolved Meditech identifier
 * @param cytolNum                 String cytology number
 * @param dateJoined               String formatted date joined
 * @param endDate                  String formatted end date
 * @param showPhu                  boolean {@code true} when {@code phu.hide} is not {@code true}
 * @param phuName                  String resolved PHU display label
 * @param rxWarningLevelLabel      String human-readable Rx interaction warning level
 * @param paperChartArchivedLabel  String {@code Yes}, {@code No}, or empty
 * @param paperChartArchivedDate   String archived date
 * @param paperChartArchivedProgram String archived program
 * @param privateConsentEnabled    boolean {@code true} when {@code privateConsentEnabled} is active
 * @param privacyConsent           String privacy consent value
 * @param informedConsent          String informed consent value
 * @param usSigned                 String US consent signed value
 * @param useNewConsentModule      boolean {@code true} when {@code USE_NEW_PATIENT_CONSENT_MODULE} is active
 * @param showCustomSection        boolean {@code true} when any custom extension field is configured
 * @param customFields             List of configured custom extension entries
 * @param showHasPrimary           boolean {@code true} when primary care physician check is shown
 * @param hasPrimaryCarePhysician  String stored primary care physician answer
 * @param showEmpStatus            boolean {@code true} when employment status is shown
 * @param employmentStatus         String stored employment status answer
 * @param phone                    String home phone
 * @param hPhoneExt                String home phone extension
 * @param homePreferred            boolean {@code true} when home phone is preferred
 * @param phone2                   String work phone
 * @param wPhoneExt                String work phone extension
 * @param workPreferred            boolean {@code true} when work phone is preferred
 * @param cellPhone                String cell phone
 * @param cellPreferred            boolean {@code true} when cell phone is preferred
 * @param phoneComment             String phone comment
 * @param address                  String mailing street address
 * @param city                     String mailing city
 * @param provinceLabelCustom      String custom province label override, or empty
 * @param provinceDisplay          String human-readable mailing province
 * @param postalLabelCustom        String custom postal label override, or empty
 * @param postal                   String mailing postal code
 * @param residentialAddress       String residential street address
 * @param residentialCity          String residential city
 * @param residentialProvinceDisplay String human-readable residential province
 * @param residentialPostal        String residential postal code
 * @param email                    String email address
 * @param newsletter               String newsletter preference, defaulting to {@code Unknown}
 * @param hin                      String health insurance number
 * @param ver                      String health card version code
 * @param hcType                   String health card province/type
 * @param effDate                  String formatted effective date
 * @param hcRenewDate              String formatted renewal date
 * @param workflowEnhanceEnabled   boolean {@code true} when {@code workflow_enhance} is active
 * @param doctorLabelCustom        String custom doctor label override, or empty
 * @param quickBookingProviders    List of internal providers with quick-booking slots
 * @param healthCareTeamEnabled    boolean {@code true} when {@code DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM} is active
 * @param clinicStatusModuleEnabled boolean {@code true} when {@code DEMOGRAPHIC_PATIENT_CLINIC_STATUS} is active
 * @param mrpName                  String formatted MRP name with inactive marker
 * @param nurseName                String formatted nurse name with inactive marker
 * @param midwifeName              String formatted midwife name with inactive marker
 * @param residentName             String formatted resident name with inactive marker
 * @param refDoc                   String referring doctor name
 * @param refDocNo                 String referring doctor number
 * @param notes                    String custom patient notes text
 * @param programAdmissionsEnabled boolean {@code true} when {@code DEMOGRAPHIC_PROGRAM_ADMISSIONS} is active
 * @param serviceProgramNames      List of active service admission program names
 * @param canReadPrograms          boolean {@code true} when current user holds {@code _program:r}
 * @param canWritePrograms         boolean {@code true} when current user holds {@code _program:w}
 * @param programReferralUrl       String application-relative program referral link
 * @param clinicalPrograms         List of clinical program referral summaries
 * @since 2027-01-01
 */
public record MasterRecordReadViewModel(
        String demographicNo,
        String sourceOfIncome,
        List<KeyValue> extensionIds,
        String title,
        String lastName,
        String firstName,
        String middleNames,
        String alias,
        String pronoun,
        String sexDisplay,
        String gender,
        String ageDisplay,
        String birthYear,
        String birthMonth,
        String birthDate,
        String officialLanguage,
        String selectedCountryName,
        String spokenLanguage,
        String sin,
        boolean firstNationsEnabled,
        String firstNationsAboriginal,
        String firstNationsStatusNum,
        String firstNationsCommunity,
        boolean newContactsUi,
        List<LegacyRelationshipRow> legacyRelationships,
        List<ContactRow> contacts,
        String enrollmentHistoryUrl,
        String rosterStatusDisplay,
        boolean showRosterDate,
        String rosterDate,
        boolean showEnrolledTo,
        String enrolledToName,
        boolean showTerminationDate,
        String rosterTerminationDate,
        boolean showTerminationReason,
        String rosterTerminationReason,
        String patientStatus,
        String patientStatusColor,
        String patientStatusDate,
        String chartNo,
        boolean showMeditechId,
        String meditechId,
        String cytolNum,
        String dateJoined,
        String endDate,
        boolean showPhu,
        String phuName,
        String rxWarningLevelLabel,
        String paperChartArchivedLabel,
        String paperChartArchivedDate,
        String paperChartArchivedProgram,
        boolean privateConsentEnabled,
        String privacyConsent,
        String informedConsent,
        String usSigned,
        boolean useNewConsentModule,
        boolean showCustomSection,
        List<KeyValue> customFields,
        boolean showHasPrimary,
        String hasPrimaryCarePhysician,
        boolean showEmpStatus,
        String employmentStatus,
        String phone,
        String hPhoneExt,
        boolean homePreferred,
        String phone2,
        String wPhoneExt,
        boolean workPreferred,
        String cellPhone,
        boolean cellPreferred,
        String phoneComment,
        String address,
        String city,
        String provinceLabelCustom,
        String provinceDisplay,
        String postalLabelCustom,
        String postal,
        String residentialAddress,
        String residentialCity,
        String residentialProvinceDisplay,
        String residentialPostal,
        String email,
        String newsletter,
        String hin,
        String ver,
        String hcType,
        String effDate,
        String hcRenewDate,
        boolean workflowEnhanceEnabled,
        String doctorLabelCustom,
        List<QuickBookingProvider> quickBookingProviders,
        boolean healthCareTeamEnabled,
        boolean clinicStatusModuleEnabled,
        String mrpName,
        String nurseName,
        String midwifeName,
        String residentName,
        String refDoc,
        String refDocNo,
        String notes,
        boolean programAdmissionsEnabled,
        List<String> serviceProgramNames,
        boolean canReadPrograms,
        boolean canWritePrograms,
        String programReferralUrl,
        List<ProgramSummaryRow> clinicalPrograms) {

    /** Copies all list fields defensively. */
    public MasterRecordReadViewModel {
        extensionIds = extensionIds == null ? List.of() : List.copyOf(extensionIds);
        legacyRelationships = legacyRelationships == null ? List.of() : List.copyOf(legacyRelationships);
        contacts = contacts == null ? List.of() : List.copyOf(contacts);
        customFields = customFields == null ? List.of() : List.copyOf(customFields);
        quickBookingProviders = quickBookingProviders == null ? List.of() : List.copyOf(quickBookingProviders);
        serviceProgramNames = serviceProgramNames == null ? List.of() : List.copyOf(serviceProgramNames);
        clinicalPrograms = clinicalPrograms == null ? List.of() : List.copyOf(clinicalPrograms);
    }

    /**
     * Generic name/value entry for hidden extension identifiers and custom fields.
     *
     * @param name  String key or label
     * @param value String value
     */
    public record KeyValue(String name, String value) {
    }

    /**
     * One legacy demographic relationship entry.
     *
     * @param relation           String relationship label
     * @param sdm                boolean {@code true} when substitute decision maker
     * @param ec                 boolean {@code true} when emergency contact
     * @param lastName           String related patient last name
     * @param firstName          String related patient first name
     * @param homePhone          String home phone
     * @param formattedWorkPhone String formatted work phone suffix
     * @param formattedCellPhone String formatted cell phone suffix
     * @param demographicNo      String related demographic number
     * @param encounterUrl       String application-relative incoming encounter URL
     */
    public record LegacyRelationshipRow(
            String relation,
            boolean sdm,
            boolean ec,
            String lastName,
            String firstName,
            String homePhone,
            String formattedWorkPhone,
            String formattedCellPhone,
            String demographicNo,
            String encounterUrl) {
    }

    /**
     * One contact entry shown when {@code NEW_CONTACTS_UI} is enabled.
     *
     * @param role        String contact role label
     * @param contactName String contact display name
     * @param sdm         boolean {@code true} when substitute decision maker
     * @param ec          boolean {@code true} when emergency contact
     * @param linkKind    String {@code "master"}, {@code "details"}, or empty
     * @param contactId   String target demographic or contact identifier
     */
    public record ContactRow(
            String role,
            String contactName,
            boolean sdm,
            boolean ec,
            String linkKind,
            String contactId) {
    }

    /**
     * Quick-booking schedule entries for one assigned internal provider.
     *
     * @param role       String tag role identifier ({@code doctor}, {@code prov1}, {@code prov2}, {@code prov3})
     * @param altLabel   String alternate provider label when not the MRP
     * @param displayName String formatted provider name with inactive marker
     * @param days       Map of appointment-day labels to slot URLs consumed by {@code appointmentDays.tag}
     */
    public record QuickBookingProvider(
            String role,
            String altLabel,
            String displayName,
            Map<String, Map<String, String>> days) {
    }

    /**
     * One clinical program referral summary row.
     *
     * @param status      String referral status
     * @param displayName String program display name
     */
    public record ProgramSummaryRow(String status, String displayName) {
    }
}
