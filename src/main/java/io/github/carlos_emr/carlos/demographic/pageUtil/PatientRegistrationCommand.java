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
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;

/**
 * A new patient as entered in the form, checked and ready to be stored.
 *
 * @param fields      what was entered; the rows with a name and a value are made from it
 * @param patient     without a number yet
 * @param custom      alert, notes and care team, without a number yet
 * @param phones      the checked phone numbers
 * @param consents    the choices of the consent module
 * @param waitingList the chosen list, 0 for none
 * @since 2026-12-31
 */
record PatientRegistrationCommand(PatientFormFields fields, Demographic patient, DemographicCust custom,
        PhoneFormResult phones, List<DemographicConsentInput> consents, int waitingList) {

    /** The patient that was entered, without the phone numbers. */
    static Demographic patient(PatientFormFields fields, String provider, List<String> problems) {
        Demographic patient = new Demographic();
        patient.setLastName(StringUtils.trimToEmpty(fields.text("last_name")));
        patient.setFirstName(StringUtils.trimToEmpty(fields.text("first_name")));
        patient.setMiddleNames(DemographicFormInput.middleNames(fields.text("middleNames")));
        patient.setAlias(fields.text("nameUsed"));
        // Name Used is kept whole in the alias; pref_name holds only what fits its column (#5128).
        patient.setPrefName(Demographic.prefNameForNameUsed(fields.text("nameUsed")));
        patient.setTitle(fields.text("title"));
        patient.setSex(fields.text("sex"));
        patient.setPronoun(fields.text("pronouns"));
        patient.setGender(fields.text("gender"));
        patient.setYearOfBirth(fields.text("year_of_birth"));
        patient.setMonthOfBirth(fields.twoDigits("month_of_birth"));
        patient.setDateOfBirth(fields.twoDigits("date_of_birth"));
        patient.setCountryOfOrigin(fields.text("countryOfOrigin"));
        patient.setOfficialLanguage(fields.text("official_lang"));
        patient.setSpokenLanguage(fields.text("spoken_lang"));
        patient.setSin(fields.text("sin"));
        patient.setNewsletter(fields.text("newsletter"));
        setAddresses(patient, fields);
        setHealthCard(patient, fields, problems);
        setCare(patient, fields, problems);
        patient.setLastUpdateUser(provider);
        patient.setLastUpdateDate(new Date());
        return patient;
    }

    private static void setAddresses(Demographic patient, PatientFormFields fields) {
        patient.setAddress(fields.text("address"));
        patient.setCity(fields.text("city"));
        patient.setProvince(StringUtils.defaultString(fields.text("province")));
        patient.setPostal(fields.text("postal"));
        patient.setResidentialAddress(fields.text("residentialAddress"));
        patient.setResidentialCity(fields.text("residentialCity"));
        patient.setResidentialProvince(StringUtils.defaultString(fields.text("residentialProvince")));
        patient.setResidentialPostal(fields.text("residentialPostal"));
        patient.setEmail(fields.text("email"));
    }

    private static void setHealthCard(Demographic patient, PatientFormFields fields, List<String> problems) {
        patient.setHin(fields.text("hin"));
        patient.setVer(fields.text("ver"));
        patient.setHcType(fields.text("hc_type"));
        patient.setPcnIndicator(fields.text("pcn_indicator"));
        patient.setEffDate(date(fields, "eff_date", "Effective Date", problems));
        patient.setHcRenewDate(date(fields, "hc_renew_date", "HC Renew Date", problems));
    }

    private static void setCare(Demographic patient, PatientFormFields fields, List<String> problems) {
        patient.setChartNo(fields.text("chart_no"));
        patient.setProviderNo(fields.text("staff"));
        patient.setRosterStatus(fields.text("roster_status"));
        patient.setRosterEnrolledTo(fields.text("roster_enrolled_to"));
        patient.setRosterDate(date(fields, "roster_date", "Roster Date", problems));
        patient.setDateJoined(date(fields, "date_joined", "Date Joined", problems));
        patient.setEndDate(date(fields, "end_date", "End Date", problems));
        patient.setPatientStatus(fields.text("patient_status"));
        String since = fields.text("patient_status_date");
        patient.setPatientStatusDate(StringUtils.isBlank(since) ? new Date()
                : DemographicFormInput.date(since, "Patient Status Date", problems));
        String familyDoctor = fields.text("family_doc");
        patient.setFamilyDoctor("<rdohip>" + fields.text("r_doctor_ohip") + "</rdohip>" + "<rd>" + fields.text("r_doctor")
                + "</rd>" + (familyDoctor == null ? "" : "<family_doc>" + familyDoctor + "</family_doc>"));
    }

    private static Date date(PatientFormFields fields, String name, String label, List<String> problems) {
        return DemographicFormInput.date(fields.text(name + "_year"), fields.text(name + "_month"),
                fields.text(name + "_date"), label, problems);
    }

    /** Alert, notes and care team that were entered. */
    static DemographicCust custom(PatientFormFields fields) {
        DemographicCust custom = new DemographicCust();
        custom.setNurse(fields.text("cust1"));
        custom.setResident(fields.text("cust2"));
        custom.setAlert(fields.text("cust3"));
        custom.setMidwife(fields.text("cust4"));
        custom.setNotes("<unotes>" + fields.text("content") + "</unotes>");
        return custom;
    }

    /** What does not fit its column, one message for each; none has the value in it. */
    static List<String> tooLong(PatientFormFields fields, Demographic patient, DemographicCust custom, int waitingList) {
        List<String> problems = new ArrayList<>(patient.validateFieldLengths());
        problems.addAll(custom.validateFieldLengths());
        if (waitingList > 0) {
            problems.addAll(WaitingList.validateNoteLength(fields.text("waiting_list_note")));
        }
        return problems;
    }
}
