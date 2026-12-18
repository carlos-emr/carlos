/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model.enumerator;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Canonical extension keys stored in the {@code demographicExt} table.
 *
 * @since 2026-12-18
 */
public enum DemographicExtKey {
    ABORIGINAL("aboriginal", false),
    ALERT_ALLERGY("alertForAllergy", false),
    ALERT_BOOKING("bookingAlert", false),
    AREA("AREA", false),
    CONSENT_GIVEN("given_consent", false),
    CONSULT_INCLUDE_EMAIL("includeEmailOnConsults", false),
    CONSENT_INFORMED("informedConsent", false),
    CONSENT_PRIVACY("privacyConsent", false),
    CONSENT_PATIENT_EMAIL("patientEmailConsent", false),
    CONSENT_PATIENT_MERGE("patientMergeConsent", false),
    CYTOLOGY_NUMBER("cytolNum", false),
    DEMOGRAPHIC_MISC_ID("demographicMiscId", false),
    DOCTOR_ROSTER("familyDoctorId", false),
    DOCTOR_FAMILY("familyPhysicianId", false),
    EMPLOYMENT_STATUS("EmploymentStatus", false),
    ENABLE_MAILING("enableMailing", false),
    ENROLLMENT_PROVIDER("enrollmentProvider", false),
    ETHNICITY("ethnicity", false),
    FIRST_NATION_COMMUNITY("fNationCom", false),
    FIRST_NATION_FAMILY_NUMBER("fNationFamilyNumber", false),
    FIRST_NATION_FAMILY_POSITION("fNationFamilyPosition", false),
    FORMER_NAME("former_name", false),
    INSURANCE_COMPANY("insurance_company", false),
    INSURANCE_NUMBER("insurance_number", false),
    MAILING_ADDRESS("address_mailing", false),
    MAILING_CITY("city_mailing", false),
    MAILING_POSTAL("postal_mailing", false),
    MAILING_PROVINCE("province_mailing", false),
    MIDWIFE("midwife", false),
    NOT_MRP("notMrp", false),
    NOTES("notes", true),
    NURSE("nurse", false),
    PAPER_CHART_ARCHIVED("paper_chart_archived", false),
    PAPER_CHART_ARCHIVED_DATE("paper_chart_archived_date", false),
    PAPER_CHART_ARCHIVED_PROGRAM("paper_chart_archived_program", false),
    PATIENT_PORTAL_LAST_REQUEST_DATE_TIME("patient_portal_last_request_date_time", false),
    PATIENT_PORTAL_REGISTERED_DATE_TIME("patient_portal_registered_date_time", false),
    PATIENT_PORTAL_REGISTRATION_REQUEST_ID("patient_portal_registration_id", false),
    PATIENT_PORTAL_REQUESTER_NAME("patient_portal_requester_name", false),
    PATIENT_PORTAL_TERMINATION_DATE_TIME("patient_portal_termination_date_time", false),
    PATIENT_PORTAL_TERMINATOR_NAME("patient_portal_terminator_name", false),
    PATIENT_PORTAL_TERMINATION_REASON("patient_portal_termination_reason", false),
    PATIENT_TYPE("patientType", false),
    PHONE_CELL("demo_cell", false),
    PHONE_COMMENT("phoneComment", false),
    PHONE_EXT_HOME("hPhoneExt", false),
    PHONE_EXT_WORK("wPhoneExt", false),
    PHONE_PREFERENCE("phone_preference", false),
    PHU("PHU", false),
    PRESCRIBE_IT_OPT_OUT("opt_out_prescribeit", false),
    PRIMARY_EMR("primaryEMR", false),
    PRIMARY_CARE_PHYSICIAN_EXISTS("HasPrimaryCarePhysician", false),
    REFERRAL_DATE("referralDate", false),
    REFERRAL_SOURCE("referral_source", false),
    REFERRAL_SOURCE_CUSTOM("referral_source", false),
    REMINDER_ALLOW_REMINDERS("allow_appointment_reminders", false),
    REMINDER_CELL("reminder_cell", false),
    REMINDER_EMAIL("reminder_email", false),
    REMINDER_PHONE("reminder_phone", false),
    REMINDER_PREFERENCE_ID("reminder_preference", false),
    RESIDENT("resident", false),
    RX_INTERACTION_WARNING_LEVEL("rxInteractionWarningLevel", false),
    STATUS_NUMBER("statusNum", false),
    US_SIGNED("usSigned", false);

    private static final Map<String, DemographicExtKey> KEY_LOOKUP = buildKeyLookup();

    private final String key;
    private final boolean xml;

    DemographicExtKey(String key, boolean xml) {
        this.key = key;
        this.xml = xml;
    }

    /**
     * Returns the database {@code key_val} stored in {@code demographicExt}.
     *
     * @return String database extension key
     */
    public String getKey() {
        return key;
    }

    /**
     * Returns whether this extension value uses an XML wrapper in storage.
     *
     * @return boolean {@code true} only for {@link #NOTES}
     */
    public boolean hasXml() {
        return xml;
    }

    /**
     * Returns an unmodifiable map from database {@code key_val} to {@link DemographicExtKey}.
     * When multiple constants share a database key, the later declaration wins deterministically.
     *
     * @return Map of database keys to enum constants
     */
    public static Map<String, DemographicExtKey> demographicExtKeyMap() {
        return KEY_LOOKUP;
    }

    private static Map<String, DemographicExtKey> buildKeyLookup() {
        Map<String, DemographicExtKey> lookup = new LinkedHashMap<>();
        for (DemographicExtKey entry : values()) {
            lookup.put(entry.key, entry);
        }
        return Collections.unmodifiableMap(lookup);
    }
}
