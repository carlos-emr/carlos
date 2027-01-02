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
 * Derived from WEB-INF/jsp/demographic/add.jsp, add-form-personal.jsp, and add-form-clinical.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Display state for {@code add.jsp}, {@code add-form-personal.jsp}, and {@code add-form-clinical.jsp}.
 *
 * @param canSearch boolean whether the user holds {@code _search} read privilege
 * @param homePhoneBinding String hidden binding value for phone refusal retries
 * @param submissionTokenParam String parameter name for {@code FormSubmissionGuard}
 * @param submissionToken String issued token for duplicate-submit protection
 * @param shownHomePhone String initial home phone input value
 * @param workflowEnhanced boolean whether {@code workflow_enhance} top toolbar renders
 * @param isoEnabled boolean whether {@code iso3166.2.enabled} script-populated province selects render
 * @param skipPostalCodeValidation boolean whether postal code validation is skipped
 * @param customProvinceLabel String configured {@code demographicLabelProvince} or empty
 * @param customPostalLabel String configured {@code demographicLabelPostal} or empty
 * @param customDoctorLabel String configured {@code demographicLabelDoctor} or empty
 * @param ontario boolean whether {@code billregion} is {@code ON}
 * @param today String ISO date string for default status date
 * @param lastNameVal String prefilled last name
 * @param firstNameVal String prefilled first name
 * @param chartNoVal String prefilled chart number
 * @param prefillAddress String prefilled street address
 * @param cityVal String prefilled or default city
 * @param prefillProvince String prefilled lab province
 * @param prefillPostal String prefilled postal code
 * @param prefillDob String prefilled formatted DOB ({@code yyyy-mm-dd})
 * @param prefillYearOfBirth String prefilled birth year
 * @param prefillMonthOfBirth String prefilled birth month
 * @param prefillDateOfBirth String prefilled birth day
 * @param prefillHin String prefilled health card number
 * @param prefillVer String prefilled health card version
 * @param englishDefault boolean whether English is preselected in official language
 * @param frenchDefault boolean whether French is preselected in official language
 * @param provinceOtherSelected boolean whether {@code OT} is preselected in mailing province
 * @param residentialProvinceOtherSelected boolean whether {@code OT} is preselected in residential province
 * @param hcTypeOtherSelected boolean whether {@code OT} is preselected in health card type
 * @param spokenLanguages List of sorted spoken language names
 * @param provinceOptions List of mailing province options
 * @param residentialProvinceOptions List of residential province options
 * @param hcTypeOptions List of health card type options
 * @param genderOptions List of localized sex options
 * @param privateConsentEnabled boolean whether privacy consent module is enabled
 * @param showProgramConsents boolean whether program-scoped privacy consents render
 * @param useNewPatientConsentModule boolean whether dynamic consent types render
 * @param firstNationsModuleEnabled boolean whether the First Nations fragment renders
 * @param doctorOptions List of active doctors
 * @param nurseOptions List of active nurses
 * @param midwifeOptions List of active midwives
 * @param useReferralDoctorList boolean whether referral doctor renders as a select list
 * @param referralDoctorOptions List of referral doctor options
 * @param rosterStatuses List of custom roster statuses
 * @param patientStatuses List of custom patient statuses
 * @param phuOptions List of active PHU lookup items
 * @param phuListAvailable boolean whether the {@code phu} lookup list exists
 * @param showPrimaryCarePhysicianCheck boolean whether the PCP field renders
 * @param showEmploymentStatus boolean whether the employment status field renders
 * @param customFieldRows List of configured custom-field rows
 * @param waitingListAvailable boolean whether waiting list fields are editable
 * @param waitingLists List of waiting list options for the current provider group
 * @param registrationIntakeEformId Integer single intake eForm ID or {@code null}
 * @param appointmentHiddenFields List of forwarded appointment booking hidden fields
 * @since 2027-01-01
 */
public record DemographicAddViewModel(
        boolean canSearch,
        String homePhoneBinding,
        String submissionTokenParam,
        String submissionToken,
        String shownHomePhone,
        boolean workflowEnhanced,
        boolean isoEnabled,
        boolean skipPostalCodeValidation,
        String customProvinceLabel,
        String customPostalLabel,
        String customDoctorLabel,
        boolean ontario,
        String today,
        String lastNameVal,
        String firstNameVal,
        String chartNoVal,
        String prefillAddress,
        String cityVal,
        String prefillProvince,
        String prefillPostal,
        String prefillDob,
        String prefillYearOfBirth,
        String prefillMonthOfBirth,
        String prefillDateOfBirth,
        String prefillHin,
        String prefillVer,
        boolean englishDefault,
        boolean frenchDefault,
        boolean provinceOtherSelected,
        boolean residentialProvinceOtherSelected,
        boolean hcTypeOtherSelected,
        List<String> spokenLanguages,
        List<DemographicFormSupport.SelectOption> provinceOptions,
        List<DemographicFormSupport.SelectOption> residentialProvinceOptions,
        List<DemographicFormSupport.SelectOption> hcTypeOptions,
        List<DemographicFormSupport.SelectOption> genderOptions,
        boolean privateConsentEnabled,
        boolean showProgramConsents,
        boolean useNewPatientConsentModule,
        boolean firstNationsModuleEnabled,
        List<DemographicFormSupport.SelectOption> doctorOptions,
        List<DemographicFormSupport.SelectOption> nurseOptions,
        List<DemographicFormSupport.SelectOption> midwifeOptions,
        boolean useReferralDoctorList,
        List<DemographicFormSupport.ReferralDoctorOption> referralDoctorOptions,
        List<String> rosterStatuses,
        List<String> patientStatuses,
        List<DemographicFormSupport.SelectOption> phuOptions,
        boolean phuListAvailable,
        boolean showPrimaryCarePhysicianCheck,
        boolean showEmploymentStatus,
        List<DemographicFormSupport.CustomFieldRow> customFieldRows,
        boolean waitingListAvailable,
        List<DemographicFormSupport.SelectOption> waitingLists,
        Integer registrationIntakeEformId,
        List<HiddenField> appointmentHiddenFields) {

    /** Copies all lists for immutability. */
    public DemographicAddViewModel {
        spokenLanguages = List.copyOf(spokenLanguages);
        provinceOptions = List.copyOf(provinceOptions);
        residentialProvinceOptions = List.copyOf(residentialProvinceOptions);
        hcTypeOptions = List.copyOf(hcTypeOptions);
        genderOptions = List.copyOf(genderOptions);
        doctorOptions = List.copyOf(doctorOptions);
        nurseOptions = List.copyOf(nurseOptions);
        midwifeOptions = List.copyOf(midwifeOptions);
        referralDoctorOptions = List.copyOf(referralDoctorOptions);
        rosterStatuses = List.copyOf(rosterStatuses);
        patientStatuses = List.copyOf(patientStatuses);
        phuOptions = List.copyOf(phuOptions);
        customFieldRows = List.copyOf(customFieldRows);
        waitingLists = List.copyOf(waitingLists);
        appointmentHiddenFields = List.copyOf(appointmentHiddenFields);
    }

    /** One forwarded hidden field. */
    public record HiddenField(String name, String value) {
    }
}
