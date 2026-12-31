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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.demographic.DemographicCustomFieldSelect;
import io.github.carlos_emr.carlos.demographic.FamilyDoctorColumn;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneRoute;

/**
 * What a user has entered in the master record of a patient, and how it changes the stored rows.
 *
 * <p>The form is applied twice: to a copy, to check it, and to the row that is locked for the write. A column that the form
 * does not write keeps what the locked row holds.</p>
 *
 * @param patient     the number of the patient
 * @param provider    who saves
 * @param fields      what was entered
 * @param notesLabel  the name of the notes field in the language of the user, for a phone number with a remark beside it
 * @param waitingList the chosen list, 0 for none
 * @since 2026-12-31
 */
record MasterRecordCommand(int patient, String provider, PatientFormFields fields, String notesLabel, int waitingList) {

    // Omitted controls belong to another clinic configuration. Only an explicit blank clears a value.
    private static final Set<String> OPTIONAL_IDENTITY_FIELDS = Set.of(
            "aboriginal", "ethnicity", "statusNum", "fNationCom", "labelfNationCom",
            "fNationFamilyNumber", "fNationFamilyPosition");

    /** Lists whose current choice can be switched off; a browser then sends nothing for them. */
    private static final Set<String> CONSENT_SECTION = Set.of("usSigned", "privacyConsent", "informedConsent");

    /**
     * Fields that keep the stored value when the form does not send them.
     *
     * <p>Two lists the form shows only when a property turns them on ({@code showPrimaryCarePhysicianCheck}, {@code
     * showEmploymentStatus}); a shown list always sends a choice, N/A included (#6919). Four values a patient can have
     * without a control on the form: the public health unit when {@code phu.hide} is on, and three that only an import or
     * older data fills.</p>
     */
    private static final Set<String> KEPT_WHEN_MISSING = Set.of("HasPrimaryCarePhysician", "EmploymentStatus",
            "PHU", "area", "given_consent", "primaryEMR");

    /**
     * Controls of the two form sections a clinic can switch off: clinic status
     * ({@code DEMOGRAPHIC_PATIENT_CLINIC_STATUS}) and rostering ({@code DEMOGRAPHIC_PATIENT_ROSTERING}).
     * A shown section posts all of them, blank ones too, so a missing one was not there to be edited.
     */
    private static final Set<String> SWITCHABLE_SECTION_FIELDS = Set.of(
            "provider_no", "nurse", "midwife", "resident", "r_doctor", "r_doctor_ohip",
            "roster_status", "roster_enrolled_to", "roster_date_year", "roster_date_month", "roster_date_day",
            "roster_termination_date_year", "roster_termination_date_month", "roster_termination_date_day",
            "roster_termination_reason");

    /**
     * The rows with a name and a value that the form writes.
     *
     * @param entered the new values, without the numbers of the rows
     * @param kept    names whose stored row stays because the form did not have the control
     */
    record ExtensionRows(List<DemographicExt> entered, Set<String> kept) {
    }

    /**
     * Writes what was entered into the row of a patient, except for the phone numbers.
     *
     * @return a message for each date that does not exist
     */
    List<String> applyTo(Demographic row) {
        List<String> problems = new ArrayList<>();
        applyPerson(row);
        applyAddresses(row);
        applyHealthCard(row, problems);
        applyCare(row, problems);
        row.setLastUpdateUser(provider);
        row.setLastUpdateDate(new Date());
        return problems;
    }

    private void applyPerson(Demographic row) {
        apply("last_name", value -> row.setLastName(StringUtils.trimToEmpty(value)));
        apply("first_name", value -> row.setFirstName(StringUtils.trimToEmpty(value)));
        apply("middleNames", value -> row.setMiddleNames(DemographicFormInput.middleNames(value)));
        apply("nameUsed", value -> {
            row.setAlias(value);
            // Name Used is kept whole in the alias; pref_name holds only what fits its column (#5128).
            row.setPrefName(Demographic.prefNameForNameUsed(value));
        });
        apply("title", row::setTitle);
        row.setSex(fields.text("sex"));
        row.setGender(fields.text("gender"));
        row.setPronoun(fields.text("pronouns"));
        row.setYearOfBirth(fields.text("year_of_birth"));
        row.setMonthOfBirth(fields.twoDigits("month_of_birth"));
        row.setDateOfBirth(fields.twoDigits("date_of_birth"));
        apply("countryOfOrigin", row::setCountryOfOrigin);
        apply("official_lang", value -> row.setOfficialLanguage(orNeverRecorded(row.getOfficialLanguage(), value)));
        apply("spoken_lang", row::setSpokenLanguage);
        apply("sin", row::setSin);
        apply("newsletter", row::setNewsletter);
    }

    private void applyAddresses(Demographic row) {
        apply("address", row::setAddress);
        apply("city", row::setCity);
        apply("province", row::setProvince);
        apply("postal", row::setPostal);
        apply("residentialAddress", row::setResidentialAddress);
        apply("residentialCity", row::setResidentialCity);
        apply("residentialProvince", row::setResidentialProvince);
        apply("residentialPostal", row::setResidentialPostal);
        apply("email", row::setEmail);
        String emailConsent = fields.text("consentToUseEmailForCare");
        if ("yes".equals(emailConsent) || "no".equals(emailConsent)) {
            row.setConsentToUseEmailForCare("yes".equals(emailConsent));
        } else if ("unset".equals(emailConsent)) {
            row.setConsentToUseEmailForCare(null);
        }
    }

    private void applyHealthCard(Demographic row, List<String> problems) {
        apply("hin", row::setHin);
        apply("ver", row::setVer);
        apply("hc_type", value -> row.setHcType(orNeverRecorded(row.getHcType(), value)));
        // The form has no control for the PCN indicator: a save that does not post one keeps what is stored.
        fields.ifPresent("pcn_indicator", row::setPcnIndicator);
        applyDate("eff_date", "_date", "Effective Date", row::setEffDate, problems);
        applyDate("hc_renew_date", "_date", "HC Renew Date", row::setHcRenewDate, problems);
    }

    private void applyCare(Demographic row, List<String> problems) {
        apply("chart_no", row::setChartNo);
        apply("provider_no", row::setProviderNo);
        applyReferralDoctor(row);
        apply("roster_status", row::setRosterStatus);
        apply("roster_enrolled_to", row::setRosterEnrolledTo);
        apply("roster_termination_reason", row::setRosterTerminationReason);
        applyDate("roster_date", "_day", "Roster Date", row::setRosterDate, problems);
        applyDate("roster_termination_date", "_day", "Roster Termination Date", row::setRosterTerminationDate, problems);
        apply("patient_status", row::setPatientStatus);
        row.setPatientStatusDate(date("patientstatus_date", "_day", "Patient Status Date", problems));
        row.setDateJoined(date("date_joined", "_date", "Date Joined", problems));
        row.setEndDate(date("end_date", "_date", "End Date", problems));
    }

    /** Each part of these dates can be locked on its own; a date with a locked part is kept whole. */
    private void applyDate(String name, String day, String label, Consumer<Date> column, List<String> problems) {
        if (!isLeftOut(name + "_year") && !isLeftOut(name + "_month") && !isLeftOut(name + day)) {
            column.accept(date(name, day, label, problems));
        }
    }

    private Date date(String name, String day, String label, List<String> problems) {
        return DemographicFormInput.date(fields.text(name + "_year"), fields.text(name + "_month"),
                fields.text(name + day), label, problems);
    }

    /**
     * Whether the clinic locked control {@code name} on the Master Record with
     * {@code demographic.edit.<name>=disabled} ({@link DemographicEditHelper#getDisabled}).
     */
    private static boolean isLocked(String name) {
        return !DemographicEditHelper.getDisabled(name).isEmpty();
    }

    /**
     * Whether control {@code name} was left out of the form the user filled in: it is locked (a
     * browser never submits a disabled control), or the clinic switched off the section it is in
     * ({@link #SWITCHABLE_SECTION_FIELDS}). Its field then keeps the stored value (#6919). A value that is
     * posted is applied, so a control that is shown and emptied clears its field.
     */
    private boolean isLeftOut(String name) {
        return !fields.has(name) && (SWITCHABLE_SECTION_FIELDS.contains(name) || isLocked(name));
    }

    /** Hands control {@code name}'s posted value to {@code column}, unless the form left the control out. */
    private void apply(String name, Consumer<String> column) {
        if (!isLeftOut(name)) {
            column.accept(fields.text(name));
        }
    }

    /**
     * The value to store for a list whose empty entry says that nothing is recorded. The form posts that
     * entry back for a patient who never had a value, so a column that was never filled stays as it is.
     */
    private static String orNeverRecorded(String stored, String posted) {
        return stored == null && "".equals(posted) ? null : posted;
    }

    /**
     * Writes the referral doctor, which the family doctor column holds as {@code <rdohip>} (number)
     * and {@code <rd>} (name). A part whose control the form left out keeps its stored text; with
     * both parts kept and no family doctor posted, the column is left as it is. The column's
     * {@code <family_doc>} element is kept unless the request posts a new one (see
     * {@link #familyDoctorElement}), which is written whether or not the referral doctor's controls
     * are on the form.
     */
    private void applyReferralDoctor(Demographic row) {
        boolean keepNumber = isLeftOut("r_doctor_ohip");
        boolean keepName = isLeftOut("r_doctor");
        if (keepNumber && keepName && !fields.has("family_doc")) {
            return;
        }
        String stored = row.getFamilyDoctor();
        String number = keepNumber ? StringUtils.defaultString(SxmlMisc.getXmlContent(stored, "rdohip"))
                : fields.text("r_doctor_ohip");
        String name = keepName ? StringUtils.defaultString(SxmlMisc.getXmlContent(stored, "rd")) : fields.text("r_doctor");
        String referralDoctor = "<rdohip>" + number + "</rdohip>" + "<rd>" + name + "</rd>";
        row.setFamilyDoctor(referralDoctor + familyDoctorElement(stored, referralDoctor));
    }

    /**
     * The {@code <family_doc>} element to write back: the posted one, or else the stored one. No
     * Master Record form has a control for it (nor had OSCAR 19's), but the REST API, a CDS import and older data
     * record one, and the chart and the labels show it.
     *
     * <p>A stored element that no longer fits beside the referral doctor being saved is left out
     * ({@link FamilyDoctorColumn#storedFamilyDoctorElement}). A posted element is written as
     * posted, and the length check refuses a column it overfills.
     */
    private String familyDoctorElement(String stored, String referralDoctor) {
        String posted = fields.text("family_doc");
        return posted == null ? FamilyDoctorColumn.storedFamilyDoctorElement(stored, referralDoctor)
                : "<family_doc>" + posted + "</family_doc>";
    }

    /**
     * The values of the custom row that were entered, applied to {@code row}. A care-team select (resident,
     * nurse, midwife) the form left out leaves its value as it is (#6919).
     */
    void applyTo(DemographicCust row) {
        apply("resident", row::setResident);
        apply("nurse", row::setNurse);
        row.setAlert(fields.text("alert"));
        apply("midwife", row::setMidwife);
        row.setNotes("<unotes>" + fields.text("notes") + "</unotes>");
    }

    /**
     * A new custom row that holds the values that were entered.
     *
     * @param stored the stored custom row, whose care-team values a left-out control keeps,
     *               or {@code null} for a row that holds only what was entered
     */
    DemographicCust customRow(DemographicCust stored) {
        DemographicCust row = new DemographicCust();
        if (stored != null) {
            row.setResident(stored.getResident());
            row.setNurse(stored.getNurse());
            row.setMidwife(stored.getMidwife());
        }
        applyTo(row);
        row.setId(patient);
        return row;
    }

    /** The phone numbers of the form, checked against the stored ones. */
    PhoneFormResult phones(Demographic stored, Map<String, DemographicExt> phoneRows) {
        return PhoneFormValidator.check(DemographicPhoneForm.values(fields, stored.phoneAsNumber().stored(),
                stored.phone2AsNumber().stored(), phoneRows), PhoneRoute.FORM, notesLabel);
    }

    ExtensionRows extensionRows() {
        CarlosProperties properties = CarlosProperties.getInstance();
        Set<String> clinicLists = DemographicCustomFieldSelect.configuredKeys(
                properties.getProperty("demographicExt"), properties.getProperty("demographicExtForm"));
        List<DemographicExt> entered = new ArrayList<>();
        Set<String> kept = new HashSet<>();
        clinicLists.stream().filter(key -> !fields.has(key)).forEach(kept::add);
        for (String key : DemographicEditVersion.editedExtensionKeys()) {
            if (DemographicPhoneForm.EXTRA_KEYS.contains(key)) {
                continue;
            }
            if (fields.has(key)) {
                entered.add(new DemographicExt(provider, patient, key, fields.text(key)));
            } else if (!OPTIONAL_IDENTITY_FIELDS.contains(key)) {
                if (KEPT_WHEN_MISSING.contains(key) || isLocked(key)) {
                    kept.add(key);
                } else if (isCleared(key, clinicLists)) {
                    entered.add(new DemographicExt(provider, patient, key, null));
                }
            }
        }
        return new ExtensionRows(entered, kept);
    }

    /** Whether a missing control means an empty value: not for the lists of the clinic and a section that was not shown. */
    private boolean isCleared(String key, Set<String> clinicLists) {
        boolean notShown = CONSENT_SECTION.contains(key) && !fields.has("usSignedOrig");
        return !notShown && !clinicLists.contains(key);
    }

    /** The values of the rows with a name that were entered, phone numbers included, to compare them with the stored ones. */
    Map<String, String> enteredExtensions(PhoneFormResult phones, String storedPreference) {
        Map<String, String> values = new LinkedHashMap<>();
        extensionRows().entered().forEach(row -> values.putIfAbsent(row.getKey(), row.getValue()));
        for (String key : DemographicPhoneForm.EXTRA_KEYS) {
            if (!DemographicPhoneForm.PREFERENCE.equals(key) && fields.has(key)) {
                values.put(key, fields.text(key));
            }
        }
        String preferred = DemographicPhoneForm.submittedPreference(fields, phones, storedPreference);
        if (preferred != null) {
            values.put(DemographicPhoneForm.PREFERENCE, preferred);
        }
        return values;
    }
}
