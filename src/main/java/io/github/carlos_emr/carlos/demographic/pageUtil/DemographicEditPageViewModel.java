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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/edit.jsp, edit-form-personal.jsp, and edit-form-clinical.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Display state for {@code edit.jsp}, {@code edit-form-personal.jsp}, and {@code edit-form-clinical.jsp}.
 *
 * @since 2027-01-01
 */
public record DemographicEditPageViewModel(
        String baseHref,
        String demographicNo,
        String providerNo,
        String curProviderNo,
        String userFullName,
        String noteReason,
        String dateString,
        String appointment,
        String apptProvider,
        String defaultBillForm,
        String hospitalBillForm,
        String rxEntryPath,
        String billingRegion,
        boolean ontario,
        boolean mobileOptimized,
        boolean workflowEnhanced,
        boolean clinic1022,
        boolean healthCareTeamEnabled,
        boolean clinicStatusEnabled,
        boolean rosteringEnabled,
        boolean privateConsentEnabled,
        boolean newPatientConsentEnabled,
        boolean firstNationsModuleEnabled,
        boolean waitingListEnabled,
        boolean showSexualHealthLabel,
        boolean inboxManagerEnabled,
        boolean onlineHcv,
        boolean isoEnabled,
        boolean phuHidden,
        boolean meditechIdEnabled,
        boolean useReferralDoctorList,
        boolean showPrimaryCarePhysicianCheck,
        boolean showEmploymentStatus,
        boolean canReadBilling,
        boolean canReadEChart,
        boolean canSearch,
        boolean canWriteDemographic,
        boolean canReadReport,
        boolean canReadAdminDemographic,
        String customProvinceLabel,
        String customPostalLabel,
        String customDoctorLabel,
        String printEnvelopeUrl,
        String printLabelUrl,
        String printAddressLabelUrl,
        String printChartLabelUrl,
        String printSexHealthLabelUrl,
        String printHtmlLabelUrl,
        String printLabLabelUrl,
        String billingHistoryUrl,
        String invoiceListUrl,
        int aliasMaxLength,
        String dobDisplay,
        String ageAsOfToday,
        String birthYear,
        String birthMonth,
        String birthDate,
        String lastName,
        String firstName,
        String middleNames,
        String alias,
        String pronoun,
        String title,
        String unlistedTitle,
        String officialLanguage,
        String unlistedOfficialLanguage,
        String spokenLanguage,
        String unlistedSpokenLanguage,
        List<String> spokenLanguages,
        String address,
        String city,
        String province,
        boolean provinceOtherSelected,
        List<DemographicFormSupport.SelectOption> provinceOptions,
        String postal,
        String residentialAddress,
        String residentialCity,
        String residentialProvince,
        boolean residentialProvinceOtherSelected,
        List<DemographicFormSupport.SelectOption> residentialProvinceOptions,
        String residentialPostal,
        String phone,
        String homePhoneExt,
        boolean homePreferred,
        String phone2,
        String workPhoneExt,
        boolean workPreferred,
        String cellPhone,
        boolean cellPreferred,
        String phoneComment,
        String newsletter,
        String unlistedNewsletter,
        String aboriginal,
        String email,
        String gender,
        List<DemographicFormSupport.SelectOption> genderOptions,
        String hin,
        String ver,
        DemographicFormSupport.DateParts effDate,
        String hcType,
        String unlistedHealthCardType,
        List<DemographicFormSupport.SelectOption> hcTypeOptions,
        DemographicFormSupport.DateParts hcRenewDate,
        String countryOfOrigin,
        String sin,
        String cytolNum,
        String rd,
        String rdohip,
        List<DemographicFormSupport.ReferralDoctorOption> referralDoctorOptions,
        String rosterStatus,
        List<String> rosterStatuses,
        DemographicFormSupport.DateParts rosterDate,
        DemographicFormSupport.DateParts rosterTerminationDate,
        String rosterTerminationReason,
        String unlistedTerminationReason,
        List<DemographicFormSupport.SelectOption> terminationReasonOptions,
        String patientStatus,
        List<String> patientStatuses,
        DemographicFormSupport.DateParts patientStatusDate,
        String healthUnit,
        String unlistedHealthUnit,
        String inactiveHealthUnitName,
        List<DemographicFormSupport.SelectOption> phuOptions,
        String chartNo,
        String paperChartArchived,
        String paperChartArchivedDate,
        String paperChartArchivedProgram,
        DemographicFormSupport.DateParts dateJoined,
        DemographicFormSupport.DateParts endDate,
        String hasPrimaryCarePhysician,
        String employmentStatus,
        List<DemographicFormSupport.CustomFieldRow> customFieldRows,
        String usSigned,
        String usSignedOrig,
        String privacyConsent,
        String informedConsent,
        String meditechId,
        String waitingListId,
        String waitingListSelectedId,
        String waitingListNote,
        String waitingListReferralDate,
        boolean waitingListEditable,
        String warningLevel,
        String warningLevelOrig,
        String alert,
        String notes,
        boolean lastNameDisabled,
        boolean firstNameDisabled,
        boolean middleNamesDisabled,
        boolean titleDisabled,
        boolean nameUsedDisabled,
        boolean officialLangDisabled,
        boolean spokenLangDisabled,
        boolean addressDisabled,
        boolean cityDisabled,
        boolean provinceDisabled,
        boolean postalDisabled,
        boolean residentialAddressDisabled,
        boolean residentialCityDisabled,
        boolean residentialProvinceDisabled,
        boolean residentialPostalDisabled,
        boolean phoneDisabled,
        boolean homePhoneExtDisabled,
        boolean phone2Disabled,
        boolean workPhoneExtDisabled,
        boolean cellPhoneDisabled,
        boolean newsletterDisabled,
        boolean aboriginalDisabled,
        boolean emailDisabled,
        boolean dobDisabled,
        boolean hinDisabled,
        boolean verDisabled,
        boolean effDateYearDisabled,
        boolean effDateMonthDisabled,
        boolean effDateDayDisabled,
        boolean hcTypeDisabled,
        boolean hcRenewYearDisabled,
        boolean hcRenewMonthDisabled,
        boolean hcRenewDayDisabled,
        boolean countryOfOriginDisabled,
        boolean sinDisabled,
        boolean cytolNumDisabled,
        boolean providerNoDisabled,
        boolean nurseDisabled,
        boolean midwifeDisabled,
        boolean residentDisabled,
        boolean rDoctorDisabled,
        boolean rDoctorOhipDisabled,
        boolean rosterStatusDisabled,
        boolean rosterEnrolledToDisabled,
        boolean patientStatusDisabled,
        boolean chartNoDisabled,
        boolean paperChartArchivedDisabled) {

    /** Copies all lists for immutability. */
    public DemographicEditPageViewModel {
        spokenLanguages = List.copyOf(spokenLanguages);
        provinceOptions = List.copyOf(provinceOptions);
        residentialProvinceOptions = List.copyOf(residentialProvinceOptions);
        genderOptions = List.copyOf(genderOptions);
        hcTypeOptions = List.copyOf(hcTypeOptions);
        referralDoctorOptions = List.copyOf(referralDoctorOptions);
        rosterStatuses = List.copyOf(rosterStatuses);
        terminationReasonOptions = List.copyOf(terminationReasonOptions);
        patientStatuses = List.copyOf(patientStatuses);
        phuOptions = List.copyOf(phuOptions);
        customFieldRows = List.copyOf(customFieldRows);
    }
}
