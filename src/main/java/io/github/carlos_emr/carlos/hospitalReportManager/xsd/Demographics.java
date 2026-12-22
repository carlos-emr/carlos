/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * The patient section of an HRM file: names, date of birth, health card, gender, addresses, phone
 * numbers, contacts and the other details the sending facility includes. CARLOS uses these details
 * to match a report to a patient record.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {
    "names",
    "dateOfBirth",
    "healthCard",
    "chartNumber",
    "gender",
    "uniqueVendorIdSequence",
    "address",
    "phoneNumber",
    "preferredPhone",
    "preferredOfficialLanguage",
    "preferredSpokenLanguage",
    "contact",
    "noteAboutPatient",
    "patientWarningFlags",
    "enrollmentStatus",
    "enrollmentDate",
    "enrollmentTerminationDate",
    "terminationReason",
    "primaryPhysician",
    "email",
    "familyMemberLink",
    "personStatusCode",
    "personStatusDate",
    "sin"
})
@XmlRootElement(name = "Demographics", namespace = "cds")
public class Demographics {

    @XmlElement(name = "Names", namespace = "cds", required = true)
    protected PersonNameStandard names;
    @XmlElement(name = "DateOfBirth", namespace = "cds", required = true)
    protected DateFullOrPartial dateOfBirth;
    @XmlElement(name = "HealthCard", namespace = "cds")
    protected HealthCard healthCard;
    @XmlElement(name = "ChartNumber", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    protected String chartNumber;
    @XmlElement(name = "Gender", namespace = "cds", required = true)
    @XmlSchemaType(name = "token")
    protected Gender gender;
    @XmlElement(name = "UniqueVendorIdSequence", namespace = "cds", required = true)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String uniqueVendorIdSequence;
    @XmlElement(name = "Address", namespace = "cds")
    protected List<Address> address;
    @XmlElement(name = "PhoneNumber", namespace = "cds")
    protected List<PhoneNumber> phoneNumber;
    @XmlElement(name = "PreferredPhone", namespace = "cds")
    @XmlSchemaType(name = "token")
    protected PhoneNumberType preferredPhone;
    @XmlElement(name = "PreferredOfficialLanguage", namespace = "cds")
    @XmlSchemaType(name = "token")
    protected OfficialSpokenLanguageCode preferredOfficialLanguage;
    @XmlElement(name = "PreferredSpokenLanguage", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String preferredSpokenLanguage;
    @XmlElement(name = "Contact", namespace = "cds")
    protected List<Demographics.Contact> contact;
    @XmlElement(name = "NoteAboutPatient", namespace = "cds")
    protected String noteAboutPatient;
    @XmlElement(name = "PatientWarningFlags", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    protected String patientWarningFlags;
    @XmlElement(name = "EnrollmentStatus", namespace = "cds")
    protected String enrollmentStatus;
    @XmlElement(name = "EnrollmentDate", namespace = "cds")
    protected DateFullOrPartial enrollmentDate;
    @XmlElement(name = "EnrollmentTerminationDate", namespace = "cds")
    protected DateFullOrPartial enrollmentTerminationDate;
    @XmlElement(name = "TerminationReason", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String terminationReason;
    @XmlElement(name = "PrimaryPhysician", namespace = "cds")
    protected Demographics.PrimaryPhysician primaryPhysician;
    @XmlElement(name = "Email", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String email;
    @XmlElement(name = "FamilyMemberLink", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String familyMemberLink;
    @XmlElement(name = "PersonStatusCode", namespace = "cds", required = true)
    @XmlSchemaType(name = "string")
    protected PersonStatus personStatusCode;
    @XmlElement(name = "PersonStatusDate", namespace = "cds")
    protected DateFullOrPartial personStatusDate;
    @XmlElement(name = "SIN", namespace = "cds")
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String sin;

    public PersonNameStandard getNames() {
        return names;
    }

    public void setNames(PersonNameStandard value) {
        this.names = value;
    }

    public DateFullOrPartial getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(DateFullOrPartial value) {
        this.dateOfBirth = value;
    }

    public HealthCard getHealthCard() {
        return healthCard;
    }

    public void setHealthCard(HealthCard value) {
        this.healthCard = value;
    }

    public String getChartNumber() {
        return chartNumber;
    }

    public void setChartNumber(String value) {
        this.chartNumber = value;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender value) {
        this.gender = value;
    }

    public String getUniqueVendorIdSequence() {
        return uniqueVendorIdSequence;
    }

    public void setUniqueVendorIdSequence(String value) {
        this.uniqueVendorIdSequence = value;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<Address> getAddress() {
        if (address == null) {
            address = new ArrayList<>();
        }
        return this.address;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<PhoneNumber> getPhoneNumber() {
        if (phoneNumber == null) {
            phoneNumber = new ArrayList<>();
        }
        return this.phoneNumber;
    }

    public PhoneNumberType getPreferredPhone() {
        return preferredPhone;
    }

    public void setPreferredPhone(PhoneNumberType value) {
        this.preferredPhone = value;
    }

    public OfficialSpokenLanguageCode getPreferredOfficialLanguage() {
        return preferredOfficialLanguage;
    }

    public void setPreferredOfficialLanguage(OfficialSpokenLanguageCode value) {
        this.preferredOfficialLanguage = value;
    }

    public String getPreferredSpokenLanguage() {
        return preferredSpokenLanguage;
    }

    public void setPreferredSpokenLanguage(String value) {
        this.preferredSpokenLanguage = value;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<Demographics.Contact> getContact() {
        if (contact == null) {
            contact = new ArrayList<>();
        }
        return this.contact;
    }

    public String getNoteAboutPatient() {
        return noteAboutPatient;
    }

    public void setNoteAboutPatient(String value) {
        this.noteAboutPatient = value;
    }

    public String getPatientWarningFlags() {
        return patientWarningFlags;
    }

    public void setPatientWarningFlags(String value) {
        this.patientWarningFlags = value;
    }

    public String getEnrollmentStatus() {
        return enrollmentStatus;
    }

    public void setEnrollmentStatus(String value) {
        this.enrollmentStatus = value;
    }

    public DateFullOrPartial getEnrollmentDate() {
        return enrollmentDate;
    }

    public void setEnrollmentDate(DateFullOrPartial value) {
        this.enrollmentDate = value;
    }

    public DateFullOrPartial getEnrollmentTerminationDate() {
        return enrollmentTerminationDate;
    }

    public void setEnrollmentTerminationDate(DateFullOrPartial value) {
        this.enrollmentTerminationDate = value;
    }

    public String getTerminationReason() {
        return terminationReason;
    }

    public void setTerminationReason(String value) {
        this.terminationReason = value;
    }

    public Demographics.PrimaryPhysician getPrimaryPhysician() {
        return primaryPhysician;
    }

    public void setPrimaryPhysician(Demographics.PrimaryPhysician value) {
        this.primaryPhysician = value;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String value) {
        this.email = value;
    }

    public String getFamilyMemberLink() {
        return familyMemberLink;
    }

    public void setFamilyMemberLink(String value) {
        this.familyMemberLink = value;
    }

    public PersonStatus getPersonStatusCode() {
        return personStatusCode;
    }

    public void setPersonStatusCode(PersonStatus value) {
        this.personStatusCode = value;
    }

    public DateFullOrPartial getPersonStatusDate() {
        return personStatusDate;
    }

    public void setPersonStatusDate(DateFullOrPartial value) {
        this.personStatusDate = value;
    }

    public String getSIN() {
        return sin;
    }

    public void setSIN(String value) {
        this.sin = value;
    }


    /**
     * A person to contact about the patient, with the reason in the {@code ContactPurpose}
     * attribute.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {
        "name",
        "phoneNumber",
        "emailAddress",
        "note"
    })
    public static class Contact {

        @XmlElement(name = "Name", namespace = "cds", required = true)
        protected PersonNameSimpleWithMiddleName name;
        @XmlElement(name = "PhoneNumber", namespace = "cds")
        protected List<PhoneNumber> phoneNumber;
        @XmlElement(name = "EmailAddress", namespace = "cds")
        @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
        @XmlSchemaType(name = "token")
        protected String emailAddress;
        @XmlElement(name = "Note", namespace = "cds")
        protected String note;
        @XmlAttribute(name = "ContactPurpose", namespace = "cds", required = true)
        protected ContactPersonPurpose contactPurpose;

        public PersonNameSimpleWithMiddleName getName() {
            return name;
        }

        public void setName(PersonNameSimpleWithMiddleName value) {
            this.name = value;
        }

        /**
         * Returns the live list of these elements, created on first use. There is no setter: change
         * the list itself.
         */
        public List<PhoneNumber> getPhoneNumber() {
            if (phoneNumber == null) {
                phoneNumber = new ArrayList<>();
            }
            return this.phoneNumber;
        }

        public String getEmailAddress() {
            return emailAddress;
        }

        public void setEmailAddress(String value) {
            this.emailAddress = value;
        }

        public String getNote() {
            return note;
        }

        public void setNote(String value) {
            this.note = value;
        }

        public ContactPersonPurpose getContactPurpose() {
            return contactPurpose;
        }

        public void setContactPurpose(ContactPersonPurpose value) {
            this.contactPurpose = value;
        }

    }


    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {

    /**
     * The patient's primary physician: a name and an OHIP billing number, both optional.
     */
    })
    public static class PrimaryPhysician {

        @XmlElement(name = "Name", namespace = "cds")
        protected PersonNameSimple name;
        @XmlElement(name = "OHIPPhysicianId", namespace = "cds")
        @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
        protected String ohipPhysicianId;

        public PersonNameSimple getName() {
            return name;
        }

        public void setName(PersonNameSimple value) {
            this.name = value;
        }

        public String getOHIPPhysicianId() {
            return ohipPhysicianId;
        }

        public void setOHIPPhysicianId(String value) {
            this.ohipPhysicianId = value;
        }

    }

}
