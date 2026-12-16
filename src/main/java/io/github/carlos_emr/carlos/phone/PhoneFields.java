/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.phone.PhoneField.Category;
import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The one list of every phone-like place in the schema: each column of the physical schema
 * contracts whose name looks like a phone ({@code phone}, {@code fax}, {@code tel},
 * {@code cell}, {@code pager}, {@code mobile}, {@code number}, {@code area}), and, listed by
 * hand, the places a name cannot reveal: key/value rows, the XML inside
 * {@code provider.comments}, the notes fields that receive text moved out of a number field,
 * and record copies held under another name.
 *
 * <p>The contact fields ({@link #contact()}) are the spec's scope table: 46 fields in 14
 * tables. The conversion, the entity mapping test, the review page and the import manifest
 * read this list; {@code PhoneFieldsContractUnitTest} fails the build when a phone-like column
 * of either contract is missing from it.
 *
 * <p>The list is Java rather than a resource so that every entry is checked by the compiler
 * and by {@link PhoneField}'s constructor when the class loads, and so a reviewer reads one
 * file. Entries are grouped by category; within the contact fields they follow the spec's
 * table row by row.
 */
public final class PhoneFields {

    private static final String MODEL = "io.github.carlos_emr.carlos.commn.model.";
    private static final String DEMOGRAPHIC = MODEL + "Demographic";
    private static final String DEMOGRAPHIC_EXT = MODEL + "DemographicExt";
    private static final List<String> PROVIDER = List.of(MODEL + "Provider", MODEL + "ProviderData",
            "io.github.carlos_emr.carlos.model.security.SecProvider");
    private static final List<String> PROPERTY = List.of(MODEL + "Property", MODEL + "UserProperty");
    private static final String CLINIC = MODEL + "Clinic";
    private static final String SITE = MODEL + "Site";
    private static final List<String> CONTACT = List.of(MODEL + "Contact", MODEL + "ProfessionalContact");
    private static final String SPECIALIST = MODEL + "ProfessionalSpecialist";
    private static final String PHARMACY = MODEL + "PharmacyInfo";
    private static final String REFERRAL = MODEL + "Billingreferral";
    private static final String THIRD_PARTY = "io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress";
    private static final String INSTITUTION = MODEL + "Institution";

    /** Where moved text goes for a record that has a notes field. */
    private record Notes(String table, String column, String key) {
    }

    private static final Notes PATIENT_NOTES = new Notes("demographicExt", "value", "phoneComment");
    private static final Notes CONTACT_NOTES = new Notes("Contact", "note", null);
    private static final Notes SPECIALIST_NOTES = new Notes("professionalSpecialists", "annotation", null);
    private static final Notes PHARMACY_NOTES = new Notes("pharmacyInfo", "notes", null);
    private static final Notes INSTITUTION_NOTES = new Notes("Institution", "annotation", null);

    private static final PhoneFieldKind PATIENT = PhoneFieldKind.PATIENT_PHONE;
    private static final PhoneFieldKind PHONE = PhoneFieldKind.PHONE;
    private static final PhoneFieldKind FAX = PhoneFieldKind.FAX;
    private static final PhoneFieldKind EXT = PhoneFieldKind.EXTENSION;

    private static final List<PhoneField> ALL = build();

    private PhoneFields() {
    }

    /** Every phone-like place, contact fields first. */
    public static List<PhoneField> all() {
        return ALL;
    }

    /** The contact fields: the active fields of the spec's scope table, in its order. */
    public static List<PhoneField> contact() {
        return ALL.stream().filter(f -> f.category() == Category.CONTACT).toList();
    }

    /**
     * The entry for a column, a key of a key/value table, or an XML tag. A key/value or XML
     * entry is found by its key or tag, not by the column that holds it
     * ({@code find("demographicExt", "demo_cell")}, {@code find("provider", "xml_p_fax")}).
     */
    public static Optional<PhoneField> find(String table, String columnOrKey) {
        for (PhoneField field : ALL) {
            if (!field.table().equals(table)) {
                continue;
            }
            String name = switch (field.store()) {
                case KEY_VALUE -> field.key();
                case XML_TAG -> field.xmlTag();
                case COLUMN, DELIMITED_LIST -> field.column();
            };
            if (name.equals(columnOrKey)) {
                return Optional.of(field);
            }
        }
        return Optional.empty();
    }

    /**
     * Whether {@code key} names a contact field of a key/value table ({@code demographicExt},
     * {@code property}). {@code phone_preference} and {@code phoneComment} are not contact keys.
     */
    public static boolean isContactKey(String table, String key) {
        return contactKeyKind(table, key) != null;
    }

    /** The kind stored under this key, or null for free text, settings and unknown keys. */
    static PhoneFieldKind contactKeyKind(String table, String key) {
        if (key == null) {
            return null;
        }
        return find(table, key)
                .filter(f -> f.store() == Store.KEY_VALUE && f.category() == Category.CONTACT)
                .map(PhoneField::kind).orElse(null);
    }

    private static List<PhoneField> build() {
        List<PhoneField> list = new ArrayList<>();

        // ---- Contact fields: the spec's scope table, row by row. ----
        list.add(contact("demographic", "phone", PATIENT, "Home phone", PATIENT_NOTES, DEMOGRAPHIC,
                "WEB-INF/jsp/demographic/add-form-personal.jsp#phone",
                "WEB-INF/jsp/demographic/edit-form-personal.jsp#phone"));
        list.add(contact("demographic", "phone2", PATIENT, "Work phone", PATIENT_NOTES, DEMOGRAPHIC,
                "WEB-INF/jsp/demographic/add-form-personal.jsp#phone2",
                "WEB-INF/jsp/demographic/edit-form-personal.jsp#phone2"));
        list.add(contactKey("demographicExt", "demo_cell", PATIENT, "Cell phone", PATIENT_NOTES, DEMOGRAPHIC_EXT,
                "WEB-INF/jsp/demographic/add-form-personal.jsp#demo_cell",
                "WEB-INF/jsp/demographic/edit-form-personal.jsp#demo_cell"));
        list.add(contactKey("demographicExt", "hPhoneExt", EXT, "Home phone extension", PATIENT_NOTES, DEMOGRAPHIC_EXT,
                "WEB-INF/jsp/demographic/add-form-personal.jsp#hPhoneExt",
                "WEB-INF/jsp/demographic/edit-form-personal.jsp#hPhoneExt"));
        list.add(contactKey("demographicExt", "wPhoneExt", EXT, "Work phone extension", PATIENT_NOTES, DEMOGRAPHIC_EXT,
                "WEB-INF/jsp/demographic/add-form-personal.jsp#wPhoneExt",
                "WEB-INF/jsp/demographic/edit-form-personal.jsp#wPhoneExt"));
        list.add(contact("provider", "phone", PHONE, "Phone", null, PROVIDER,
                "WEB-INF/jsp/admin/provideraddarecordhtm.jsp#phone",
                "WEB-INF/jsp/admin/providerupdateprovider.jsp#phone"));
        list.add(contact("provider", "work_phone", PHONE, "Work phone", null, PROVIDER,
                "WEB-INF/jsp/admin/provideraddarecordhtm.jsp#workphone",
                "WEB-INF/jsp/admin/providerupdateprovider.jsp#workphone"));
        list.add(contactTag("provider", "xml_p_pager", PHONE, "Pager", PROVIDER,
                "WEB-INF/jsp/admin/provideraddarecordhtm.jsp#xml_p_pager",
                "WEB-INF/jsp/admin/providerupdateprovider.jsp#xml_p_pager"));
        list.add(contactTag("provider", "xml_p_cell", PHONE, "Cell phone", PROVIDER,
                "WEB-INF/jsp/admin/provideraddarecordhtm.jsp#xml_p_cell",
                "WEB-INF/jsp/admin/providerupdateprovider.jsp#xml_p_cell"));
        list.add(contactTag("provider", "xml_p_phone2", PHONE, "Other phone", PROVIDER,
                "WEB-INF/jsp/admin/provideraddarecordhtm.jsp#xml_p_phone2",
                "WEB-INF/jsp/admin/providerupdateprovider.jsp#xml_p_phone2"));
        list.add(contactTag("provider", "xml_p_fax", FAX, "Fax", PROVIDER,
                "WEB-INF/jsp/admin/provideraddarecordhtm.jsp#xml_p_fax",
                "WEB-INF/jsp/admin/providerupdateprovider.jsp#xml_p_fax"));
        list.add(contactKey("property", "rxPhone", PHONE, "Prescription phone", null, PROPERTY,
                "WEB-INF/jsp/provider/providerPhone.jsp#faxNumber",
                "WEB-INF/jsp/provider/providerpreference.jsp#rxPhone"));
        list.add(contactKey("property", "faxnumber", FAX, "Prescription fax", null, PROPERTY,
                "WEB-INF/jsp/provider/providerFax.jsp#faxNumber",
                "WEB-INF/jsp/provider/providerpreference.jsp#faxnumber"));
        list.add(contactKey("property", "appointmentCardPhone", PHONE, "Appointment card phone", null, PROPERTY,
                "WEB-INF/jsp/provider/providerpreference.jsp#appointmentCardPhone",
                "WEB-INF/jsp/provider/setAppointmentCardPrefs.jsp#appointmentCardPhone.value"));
        list.add(contactKey("property", "appointmentCardFax", FAX, "Appointment card fax", null, PROPERTY,
                "WEB-INF/jsp/provider/providerpreference.jsp#appointmentCardFax",
                "WEB-INF/jsp/provider/setAppointmentCardPrefs.jsp#appointmentCardFax.value"));
        list.add(contactKey("property", "pref.fax", FAX, "Fax", null, PROPERTY,
                "WEB-INF/jsp/provider/UserPreferences.jsp#pref.fax"));
        // Older keys, still read as a fallback by AppointmentCardContact and never written.
        list.add(contactKey("property", "APPT_CARD_PHONE", PHONE, "Appointment card phone", null, PROPERTY));
        list.add(contactKey("property", "APPT_CARD_FAX", FAX, "Appointment card fax", null, PROPERTY));
        list.add(contact("clinic", "clinic_phone", PHONE, "Phone", null, CLINIC,
                "WEB-INF/jsp/admin/clinicAdmin.jsp#clinic.clinicPhone"));
        list.add(contact("clinic", "clinic_fax", FAX, "Fax", null, CLINIC,
                "WEB-INF/jsp/admin/clinicAdmin.jsp#clinic.clinicFax"));
        list.add(contactList("clinic", "clinic_delim_phone", PHONE, "Other phones", CLINIC,
                "WEB-INF/jsp/admin/clinicAdmin.jsp#clinic.clinicDelimPhone"));
        list.add(contactList("clinic", "clinic_delim_fax", FAX, "Other faxes", CLINIC,
                "WEB-INF/jsp/admin/clinicAdmin.jsp#clinic.clinicDelimFax"));
        list.add(contact("site", "phone", PHONE, "Phone", null, SITE,
                "WEB-INF/jsp/admin/sitesAdminDetail.jsp#site.phone"));
        list.add(contact("site", "fax", FAX, "Fax", null, SITE,
                "WEB-INF/jsp/admin/sitesAdminDetail.jsp#site.fax"));
        list.add(contact("Contact", "residencePhone", PHONE, "Residence phone", CONTACT_NOTES, CONTACT,
                "WEB-INF/jsp/demographic/addEditContact.jsp#contact.residencePhone",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.residencePhone"));
        list.add(contact("Contact", "cellPhone", PHONE, "Cell phone", CONTACT_NOTES, CONTACT,
                "WEB-INF/jsp/demographic/addEditContact.jsp#contact.cellPhone",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.cellPhone"));
        list.add(contact("Contact", "workPhone", PHONE, "Work phone", CONTACT_NOTES, CONTACT,
                "WEB-INF/jsp/demographic/addEditContact.jsp#contact.workPhone",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.workPhone"));
        list.add(contact("Contact", "fax", FAX, "Fax", CONTACT_NOTES, CONTACT,
                "WEB-INF/jsp/demographic/addEditContact.jsp#contact.fax",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.fax"));
        list.add(contact("Contact", "workPhoneExtension", EXT, "Work phone extension", CONTACT_NOTES, CONTACT,
                "WEB-INF/jsp/demographic/addEditContact.jsp#contact.workPhoneExtension",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.workPhoneExtension"));
        list.add(contact("professionalSpecialists", "phone", PHONE, "Phone", SPECIALIST_NOTES, SPECIALIST,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp#phone",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.workPhone"));
        list.add(contact("professionalSpecialists", "fax", FAX, "Fax", SPECIALIST_NOTES, SPECIALIST,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp#fax",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.fax"));
        list.add(contact("professionalSpecialists", "privatePhoneNumber", PHONE, "Private phone", SPECIALIST_NOTES,
                SPECIALIST,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp#privatePhoneNumber",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.residencePhone"));
        list.add(contact("professionalSpecialists", "cellPhoneNumber", PHONE, "Cell phone", SPECIALIST_NOTES,
                SPECIALIST,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp#cellPhoneNumber",
                "WEB-INF/jsp/demographic/addEditProfessionalContact.jsp#pcontact.cellPhone"));
        list.add(contact("professionalSpecialists", "pagerNumber", PHONE, "Pager", SPECIALIST_NOTES, SPECIALIST,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp#pagerNumber"));
        list.add(contact("pharmacyInfo", "phone1", PHONE, "Phone 1", PHARMACY_NOTES, PHARMACY,
                "WEB-INF/jsp/rx/ManagePharmacy2.jsp#pharmacyPhone1"));
        list.add(contact("pharmacyInfo", "phone2", PHONE, "Phone 2", PHARMACY_NOTES, PHARMACY,
                "WEB-INF/jsp/rx/ManagePharmacy2.jsp#pharmacyPhone2"));
        list.add(contact("pharmacyInfo", "fax", FAX, "Fax", PHARMACY_NOTES, PHARMACY,
                "WEB-INF/jsp/rx/ManagePharmacy2.jsp#pharmacyFax"));
        list.add(contact("billingreferral", "phone", PHONE, "Phone", null, REFERRAL,
                "WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp#phone"));
        list.add(contact("billingreferral", "fax", FAX, "Fax", null, REFERRAL,
                "WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp#fax"));
        list.add(contact("billing_on_3rdPartyAddress", "telephone", PHONE, "Phone", null, THIRD_PARTY,
                "WEB-INF/jsp/billing/CA/ON/onAddEdit3rdAddr.jsp#telephone",
                "WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp#telephone"));
        list.add(contact("billing_on_3rdPartyAddress", "fax", FAX, "Fax", null, THIRD_PARTY,
                "WEB-INF/jsp/billing/CA/ON/onAddEdit3rdAddr.jsp#fax",
                "WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp#fax"));
        list.add(contact("Institution", "phone", PHONE, "Phone", INSTITUTION_NOTES, INSTITUTION,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp#phone"));
        list.add(contact("Institution", "fax", FAX, "Fax", INSTITUTION_NOTES, INSTITUTION,
                "WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp#fax"));

        // ---- Setting: which of the patient's numbers is preferred; not a number. ----
        list.add(new PhoneField("demographicExt", "value", "phone_preference", null, Category.SETTING, null,
                Store.KEY_VALUE, null, null, null, "Preferred phone", false, List.of(DEMOGRAPHIC_EXT), List.of()));

        // ---- Protocol value: ten digits, the SRFax caller ID and the key matched to faxes.faxline. ----
        list.add(new PhoneField("fax_config", "faxNumber", null, null, Category.PROTOCOL, FAX, Store.COLUMN,
                null, null, null, "Sending fax number", false, List.of(MODEL + "FaxConfig"), List.of()));

        list.add(new PhoneField("sms_config", "sender_number", null, null, Category.PROTOCOL, PHONE, Store.COLUMN,
                null, null, null, "Sending SMS number", false, List.of("io.github.carlos_emr.carlos.sms.model.SmsConfig"), List.of()));

        // ---- Free text. The first five receive the text moved out of a number field. ----
        list.add(freeTextKey("demographicExt", "phoneComment"));
        list.add(freeText("Contact", "note"));
        list.add(freeText("professionalSpecialists", "annotation"));
        list.add(freeText("pharmacyInfo", "notes"));
        list.add(freeText("Institution", "annotation"));
        // Retired CAISI/PMmodule Facility and Program tables (schema columns retained; editors retired).
        list.add(freeText("Facility", "contactPhone"));
        list.add(freeText("program", "phone"));
        list.add(freeText("program", "fax"));
        // Holds values such as 911 or an instruction.
        list.add(freeText("program", "emergencyNumber"));
        list.add(freeTextKey("property", "invoice_payee_info"));
        list.add(new PhoneField("SystemPreferences", "value", "invoice_custom_clinic_info", null,
                Category.FREE_TEXT, null, Store.KEY_VALUE, null, null, null, null, false, List.of(), List.of()));

        addRecords(list);
        addNotAPhone(list);
        return List.copyOf(list);
    }

    /**
     * Records: copies of a number as it was, never rewritten. {@code filled} is true where
     * CARLOS writes the readable form of a contact field into the record (a prefill or an
     * archive copy), so the column must hold 40 characters.
     */
    private static void addRecords(List<PhoneField> list) {
        // History copies of the contact tables.
        list.add(record("demographicArchive", "phone", PATIENT, true));
        list.add(record("demographicArchive", "phone2", PATIENT, true));
        list.add(recordKey("demographicExtArchive", "demo_cell", PATIENT, true));
        list.add(recordKey("demographicExtArchive", "hPhoneExt", EXT, true));
        list.add(recordKey("demographicExtArchive", "wPhoneExt", EXT, true));
        list.add(record("providerArchive", "phone", PHONE, true));
        list.add(record("providerArchive", "work_phone", PHONE, true));
        list.add(recordTag("providerArchive", "xml_p_pager", PHONE));
        list.add(recordTag("providerArchive", "xml_p_cell", PHONE));
        list.add(recordTag("providerArchive", "xml_p_phone2", PHONE));
        list.add(recordTag("providerArchive", "xml_p_fax", FAX));

        // Letterhead of consultation requests and responses: the clinic's, site's or provider's number.
        list.add(record("consultationRequests", "letterheadPhone", PHONE, true));
        list.add(record("consultationRequests", "letterheadFax", FAX, true));
        list.add(record("consultationRequestsArchive", "letterheadPhone", PHONE, true));
        list.add(record("consultationRequestsArchive", "letterheadFax", FAX, true));
        list.add(record("consultationResponse", "letterheadPhone", PHONE, true));
        list.add(record("consultationResponse", "letterheadFax", FAX, true));

        // Faxes: the queue holds the dialable digits (FaxDestination.forQueue) and the sending
        // account's line, never the readable form.
        list.add(record("sms_transaction", "from_phone_number", PHONE, false));
        list.add(record("sms_transaction", "to_phone_number", PHONE, false));
        list.add(record("faxes", "destination", FAX, false));
        list.add(record("faxes", "faxline", FAX, false));

        // Typed on the Rourke export page.
        list.add(record("dataExport", "contactPhone", PHONE, false));

        // Form tables. Filled: prefilled by the form's record class or page with a patient's,
        // clinic's, specialist's or contact's number.
        list.add(record("formBCAR", "c_phone", PATIENT, true));
        list.add(record("formBCAR2007", "c_phone", PATIENT, true));
        list.add(record("formBCAR2007", "c_phoneAlt1", PATIENT, true));
        list.add(record("formBCAR2007", "c_phoneAlt2", PATIENT, true));
        list.add(record("formBCAR2012", "c_phone", PATIENT, true));
        list.add(record("formBCAR2012", "c_phoneAlt1", PATIENT, true));
        list.add(record("formBCAR2012", "c_phoneAlt2", PATIENT, true));
        list.add(recordKey("formBCAR2020Data", "val", "t_patientPhone", PATIENT, true));
        list.add(recordKey("formBCAR2020Data", "val", "t_patientPhoneWork", PATIENT, true));
        list.add(recordKey("formBCAR2020Data", "val", "t_patientPhoneCell", PATIENT, true));
        list.add(record("formBCBirthSumMo", "c_phone", PATIENT, true));
        list.add(record("formBCBirthSumMo2008", "c_phone", PATIENT, true));
        list.add(record("formBCNewBorn", "c_phone", PATIENT, true));
        list.add(record("formBCNewBorn2008", "c_phone", PATIENT, true));
        // pg1_phone joins the home and work numbers; the other two are typed.
        list.add(record("formBCHP", "pg1_phone", PATIENT, true));
        list.add(record("formBCHP", "pg1_mdPhone", PHONE, false));
        list.add(record("formBCHP", "pg1_emergContactPhone", PHONE, false));
        list.add(record("formBCINR", "c_phone1", PATIENT, true));
        list.add(record("formBCINR", "c_phone2", PATIENT, true));
        list.add(record("formBCINR", "c_phone3", PATIENT, false));
        // The family doctor's numbers come from the specialist or professional contact record.
        list.add(record("formBPMH", "familyDrPhone", PHONE, true));
        list.add(record("formBPMH", "familyDrFax", FAX, true));
        list.add(record("formConsult", "p_phone", PATIENT, true));
        list.add(record("formConsult", "cl_phone", PHONE, true));
        list.add(record("formConsult", "cl_fax", FAX, true));
        list.add(record("formConsult", "t_phone", PHONE, true));
        list.add(record("formConsult", "t_fax", FAX, true));
        // The clinic's numbers go into hidden inputs and the page fills the patient's box with
        // Demographic.getPhone(); the therapist's are typed.
        list.add(record("formCounseling", "cl_phone", PHONE, true));
        list.add(record("formCounseling", "cl_fax", FAX, true));
        list.add(record("formCounseling", "p_phone", PATIENT, true));
        list.add(record("formCounseling", "t_phone", PHONE, false));
        list.add(record("formCounseling", "t_fax", FAX, false));
        list.add(record("formDischargeSummary", "phoneNumber1", PHONE, false));
        list.add(record("formDischargeSummary", "phoneNumber2", PHONE, false));
        list.add(record("formDischargeSummary", "phoneNumber3", PHONE, false));
        list.add(record("formDischargeSummary", "phoneNumber4", PHONE, false));
        // RehabStudyFormService prefills the home phone.
        list.add(record("formIntakeInfo", "phone", PATIENT, true));
        list.add(record("formLabReq", "phoneNumber", PATIENT, true));
        list.add(record("formLabReq07", "phoneNumber", PATIENT, true));
        list.add(record("formLabReq07", "b_cliniciansTelNo", PHONE, false));
        list.add(record("formLabReq07", "b_patientsTelNo", PATIENT, false));
        list.add(record("formLabReq10", "phoneNumber", PATIENT, true));
        list.add(record("formLabReq10", "b_cliniciansTelNo", PHONE, false));
        list.add(record("formLabReq10", "b_patientsTelNo", PATIENT, false));
        list.add(record("formMentalHealth", "c_homePhone", PATIENT, true));
        list.add(record("formMentalHealthForm1", "telephoneNumber", PHONE, false));
        list.add(record("formMentalHealthForm1", "faxNumber", FAX, false));
        list.add(record("formPositionHazard", "staffPhone", PHONE, false));
        list.add(record("formPositionHazard", "supervisorPhone", PHONE, false));
        list.add(record("formreceptionassessment", "contactPhone", PHONE, false));
        list.add(record("formreceptionassessment", "doctorPhone", PHONE, false));
        list.add(record("formreceptionassessment", "doctorPhoneExt", EXT, false));
        list.add(record("formRhImmuneGlobulin", "famPhyPhone", PHONE, false));
        list.add(record("formRhImmuneGlobulin", "famPhyFax", FAX, false));
        list.add(record("formRhImmuneGlobulin", "refPhyPhone", PHONE, false));
        list.add(record("formRhImmuneGlobulin", "refPhyFax", FAX, false));
        // WCB (BC): the patient's number is split into Teleplan's area code and seven digits
        // (Misc.areaCode, Misc.phoneNumber), never the readable form; the employer's is typed.
        list.add(record("formWCB", "w_area", PATIENT, false));
        list.add(record("formWCB", "w_phone", PATIENT, false));
        list.add(record("wcb", "w_area", PATIENT, false));
        list.add(record("wcb", "w_phone", PATIENT, false));
        list.add(record("wcb", "w_emparea", PHONE, false));
        list.add(record("wcb", "w_empphone", PHONE, false));

        // Received lab and HL7 messages: as the sender wrote them.
        list.add(record("hl7_obr", "order_callback_phone_number", PHONE, false));
        list.add(record("hl7_orc", "callback_phone_number", PHONE, false));
        list.add(record("hl7_pid", "home_number", PATIENT, false));
        list.add(record("hl7_pid", "work_number", PATIENT, false));
        list.add(record("labPatientPhysicianInfo", "doc_phone", PHONE, false));
        list.add(record("labPatientPhysicianInfo", "patient_phone", PATIENT, false));
        list.add(record("mdsPID", "homePhone", PATIENT, false));
    }

    /** Columns whose name matches the pattern but that hold no number. */
    private static void addNotAPhone(List<PhoneField> list) {
        notAPhone(list, "billactivity", "teleplan_html_practitioners", "teleplan_msp_practitioners");
        notAPhone(list, "billingmaster", "anatomical_area", "office_number");
        notAPhone(list, "caisi_form_data", "page_number");
        notAPhone(list, "caisi_form_data_tmpsave", "page_number");
        notAPhone(list, "casemgmt_cpp", "otherFileNumber");
        notAPhone(list, "cds_laboratory_result", "accessionNumber");
        notAPhone(list, "ClientLink", "remoteLinkId");
        notAPhone(list, "criteria_type_option", "DISPLAY_ORDER_NUMBER");
        notAPhone(list, "CVCMedicationLotNumber", "lotNumber");
        notAPhone(list, "document", "number_of_pages");
        notAPhone(list, "DrugProduct", "lotNumber");
        notAPhone(list, "EFormReportTool", "dateLastPopulated");
        notAPhone(list, "Facility", "enableHealthNumberRegistry", "enablePhoneEncounter", "ocanServiceOrgNumber");
        // faxUser is the SRFax account number. faxReply is a dead store the spec leaves untouched.
        notAPhone(list, "mycarlos_device_approval_challenge", "cancellation_reason", "cancelled_at");
        notAPhone(list, "sms_transaction", "recipient_phone_type");
        notAPhone(list, "fax_config", "faxUser", "faxPasswd", "faxReply");
        notAPhone(list, "FaxClientLog", "faxId", "faxLogId");
        notAPhone(list, "formLabReq", "healthNumber");
        notAPhone(list, "formLabReq07", "healthNumber");
        notAPhone(list, "formLabReq10", "healthNumber");
        notAPhone(list, "formLateLifeFDIDisability", "D1Completely", "D2Completely", "D3Completely", "D4Completely",
                "D5Completely", "D6Completely", "D7Completely", "D8Completely", "D9Completely", "D10Completely",
                "D11Completely", "D12Completely", "D13Completely", "D14Completely", "D15Completely",
                "D16Completely");
        notAPhone(list, "formPositionHazard", "ContainmentLevel3Area");
        notAPhone(list, "formreceptionassessment", "cbox_hostel");
        notAPhone(list, "formRourke", "p2_varicella12m");
        notAPhone(list, "formRourke2009", "p4_retellsStoryNotDiscussed", "p4_retellsStoryOk",
                "p4_retellsStoryOkConcerns");
        notAPhone(list, "formRourke2020", "p5_1CommentsVaricella", "p5_1ExpDtVaricella", "p5_1GiveDtVaricella",
                "p5_1InitialVaricella", "p5_1InjeVaricella", "p5_1LotNVaricella", "p5_2CommentsVaricella",
                "p5_2ExpDtVaricella", "p5_2GiveDtVaricella", "p5_2InitialVaricella", "p5_2InjeVaricella",
                "p5_2LotNVaricella");
        notAPhone(list, "formSF36", "Q6Moderately", "Q8Moderately");
        notAPhone(list, "formSF36Caregiver", "Q6Moderately", "Q8Moderately");
        notAPhone(list, "hl7_msh", "sequence_number");
        notAPhone(list, "hl7_obr", "filler_order_number", "number_of_sample_containers", "parent_number",
                "placer_order_number");
        notAPhone(list, "hl7_orc", "filler_order_number", "placer_order_number1", "placer_order_number2");
        notAPhone(list, "hl7_pid", "patient_account_number", "ssn_number");
        notAPhone(list, "mdsPID", "healthNumber");
        notAPhone(list, "mdsPV1", "vNumber");
        notAPhone(list, "messagelisttbl", "remoteLocation");
        notAPhone(list, "security", "b_RemoteLockSet");
        notAPhone(list, "SecurityArchive", "b_RemoteLockSet");
        notAPhone(list, "site", "siteLogoId");
        notAPhone(list, "survey", "dateLaunched");
        // A dead store the spec leaves untouched; listed by hand so it is not mistaken for one to convert.
        notAPhone(list, "specialistsJavascript", "javascriptString");
    }

    private static PhoneField contact(String table, String column, PhoneFieldKind kind, String label, Notes notes,
                                      String entity, String... controls) {
        return contact(table, column, kind, label, notes, List.of(entity), controls);
    }

    private static PhoneField contact(String table, String column, PhoneFieldKind kind, String label, Notes notes,
                                      List<String> entities, String... controls) {
        return new PhoneField(table, column, null, null, Category.CONTACT, kind, Store.COLUMN,
                notes == null ? null : notes.table(), notes == null ? null : notes.column(),
                notes == null ? null : notes.key(), label, false, entities, List.of(controls));
    }

    private static PhoneField contactKey(String table, String key, PhoneFieldKind kind, String label, Notes notes,
                                         String entity, String... controls) {
        return contactKey(table, key, kind, label, notes, List.of(entity), controls);
    }

    private static PhoneField contactKey(String table, String key, PhoneFieldKind kind, String label, Notes notes,
                                         List<String> entities, String... controls) {
        return new PhoneField(table, "value", key, null, Category.CONTACT, kind, Store.KEY_VALUE,
                notes == null ? null : notes.table(), notes == null ? null : notes.column(),
                notes == null ? null : notes.key(), label, false, entities, List.of(controls));
    }

    private static PhoneField contactTag(String table, String tag, PhoneFieldKind kind, String label,
                                         List<String> entities, String... controls) {
        return new PhoneField(table, "comments", null, tag, Category.CONTACT, kind, Store.XML_TAG,
                null, null, null, label, false, entities, List.of(controls));
    }

    private static PhoneField contactList(String table, String column, PhoneFieldKind kind, String label,
                                          String entity, String... controls) {
        return new PhoneField(table, column, null, null, Category.CONTACT, kind, Store.DELIMITED_LIST,
                null, null, null, label, false, List.of(entity), List.of(controls));
    }

    private static PhoneField record(String table, String column, PhoneFieldKind kind, boolean filled) {
        return new PhoneField(table, column, null, null, Category.RECORD, kind, Store.COLUMN,
                null, null, null, null, filled, List.of(), List.of());
    }

    private static PhoneField recordKey(String table, String key, PhoneFieldKind kind, boolean filled) {
        return recordKey(table, "value", key, kind, filled);
    }

    private static PhoneField recordKey(String table, String column, String key, PhoneFieldKind kind,
                                        boolean filled) {
        return new PhoneField(table, column, key, null, Category.RECORD, kind, Store.KEY_VALUE,
                null, null, null, null, filled, List.of(), List.of());
    }

    private static PhoneField recordTag(String table, String tag, PhoneFieldKind kind) {
        return new PhoneField(table, "comments", null, tag, Category.RECORD, kind, Store.XML_TAG,
                null, null, null, null, true, List.of(), List.of());
    }

    private static PhoneField freeText(String table, String column) {
        return new PhoneField(table, column, null, null, Category.FREE_TEXT, null, Store.COLUMN,
                null, null, null, null, false, List.of(), List.of());
    }

    private static PhoneField freeTextKey(String table, String key) {
        return new PhoneField(table, "value", key, null, Category.FREE_TEXT, null, Store.KEY_VALUE,
                null, null, null, null, false, List.of(), List.of());
    }

    private static void notAPhone(List<PhoneField> list, String table, String... columns) {
        for (String column : columns) {
            list.add(new PhoneField(table, column, null, null, Category.NOT_A_PHONE, null, Store.COLUMN,
                    null, null, null, null, false, List.of(), List.of()));
        }
    }
}
