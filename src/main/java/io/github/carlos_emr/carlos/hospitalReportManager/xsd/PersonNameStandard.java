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
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;


/**
 * The patient's names: an optional prefix, the legal name, any other names and an optional suffix.
 * Each name is built from parts, and each part has a type and an optional qualifier.
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "personNameStandard", propOrder = {
    "namePrefix",
    "legalName",
    "otherNames",
    "lastNameSuffix"
})
public class PersonNameStandard {

    @XmlElement(name = "NamePrefix")
    @XmlSchemaType(name = "token")
    protected PersonNamePrefixCode namePrefix;
    @XmlElement(name = "LegalName", required = true)
    protected PersonNameStandard.LegalName legalName;
    @XmlElement(name = "OtherNames")
    protected List<PersonNameStandard.OtherNames> otherNames;
    @XmlElement(name = "LastNameSuffix")
    @XmlSchemaType(name = "string")
    protected PersonNameSuffixCode lastNameSuffix;

    public PersonNamePrefixCode getNamePrefix() {
        return namePrefix;
    }

    public void setNamePrefix(PersonNamePrefixCode value) {
        this.namePrefix = value;
    }

    public PersonNameStandard.LegalName getLegalName() {
        return legalName;
    }

    public void setLegalName(PersonNameStandard.LegalName value) {
        this.legalName = value;
    }

    /**
     * Returns the live list of these elements, created on first use. There is no setter: change the
     * list itself.
     */
    public List<PersonNameStandard.OtherNames> getOtherNames() {
        if (otherNames == null) {
            otherNames = new ArrayList<>();
        }
        return this.otherNames;
    }

    public PersonNameSuffixCode getLastNameSuffix() {
        return lastNameSuffix;
    }

    public void setLastNameSuffix(PersonNameSuffixCode value) {
        this.lastNameSuffix = value;
    }


    /**
     * The patient's legal name: its first and last name parts, any other parts, and the purpose
     * code in {@code namePurpose}.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {
        "firstName",
        "lastName",
        "otherName"
    })
    public static class LegalName {

        @XmlElement(name = "FirstName", required = true)
        protected PersonNameStandard.LegalName.FirstName firstName;
        @XmlElement(name = "LastName", required = true)
        protected PersonNameStandard.LegalName.LastName lastName;
        @XmlElement(name = "OtherName")
        protected List<PersonNameStandard.LegalName.OtherName> otherName;
        @XmlAttribute(name = "namePurpose", required = true)
        protected PersonNamePurposeCode namePurpose;

        public PersonNameStandard.LegalName.FirstName getFirstName() {
            return firstName;
        }

        public void setFirstName(PersonNameStandard.LegalName.FirstName value) {
            this.firstName = value;
        }

        public PersonNameStandard.LegalName.LastName getLastName() {
            return lastName;
        }

        public void setLastName(PersonNameStandard.LegalName.LastName value) {
            this.lastName = value;
        }

        /**
         * Returns the live list of these elements, created on first use. There is no setter: change
         * the list itself.
         */
        public List<PersonNameStandard.LegalName.OtherName> getOtherName() {
            if (otherName == null) {
                otherName = new ArrayList<>();
            }
            return this.otherName;
        }

        public PersonNamePurposeCode getNamePurpose() {
            if (namePurpose == null) {
                return PersonNamePurposeCode.L;
            } else {
                return namePurpose;
            }
        }

        public void setNamePurpose(PersonNamePurposeCode value) {
            this.namePurpose = value;
        }


        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

        /**
         * The first-name part of the legal name, with its part type and optional qualifier.
         */
        })
        public static class FirstName {

            @XmlElement(name = "Part", required = true)
            protected String part;
            @XmlElement(name = "PartType", required = true)
            @XmlSchemaType(name = "token")
            protected PersonNamePartTypeCode partType;
            @XmlElement(name = "PartQualifier")
            @XmlSchemaType(name = "token")
            protected PersonNamePartQualifierCode partQualifier;

            public String getPart() {
                return part;
            }

            public void setPart(String value) {
                this.part = value;
            }

            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }


        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

        /**
         * The last-name part of the legal name, with its part type and optional qualifier.
         */
        })
        public static class LastName {

            @XmlElement(name = "Part", required = true)
            protected String part;
            @XmlElement(name = "PartType", required = true)
            @XmlSchemaType(name = "token")
            protected PersonNamePartTypeCode partType;
            @XmlElement(name = "PartQualifier")
            @XmlSchemaType(name = "token")
            protected PersonNamePartQualifierCode partQualifier;

            public String getPart() {
                return part;
            }

            public void setPart(String value) {
                this.part = value;
            }

            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }


        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

        /**
         * Another part of the legal name, such as a middle name, with its part type and optional
         * qualifier.
         */
        })
        public static class OtherName {

            @XmlElement(name = "Part", required = true)
            protected String part;
            @XmlElement(name = "PartType", required = true)
            @XmlSchemaType(name = "token")
            protected PersonNamePartTypeCode partType;
            @XmlElement(name = "PartQualifier")
            @XmlSchemaType(name = "token")
            protected PersonNamePartQualifierCode partQualifier;

            public String getPart() {
                return part;
            }

            public void setPart(String value) {
                this.part = value;
            }

            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }

    }


    /**
     * Another name the patient goes by, made of name parts, with its purpose code in
     * {@code namePurpose}.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {
        "otherName"
    })
    public static class OtherNames {

        @XmlElement(name = "OtherName")
        protected List<PersonNameStandard.OtherNames.OtherName> otherName;
        @XmlAttribute(name = "namePurpose", required = true)
        protected PersonNamePurposeCode namePurpose;

        /**
         * Returns the live list of these elements, created on first use. There is no setter: change
         * the list itself.
         */
        public List<PersonNameStandard.OtherNames.OtherName> getOtherName() {
            if (otherName == null) {
                otherName = new ArrayList<>();
            }
            return this.otherName;
        }

        public PersonNamePurposeCode getNamePurpose() {
            return namePurpose;
        }

        public void setNamePurpose(PersonNamePurposeCode value) {
            this.namePurpose = value;
        }


        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

        /**
         * One part of another name, with its part type and optional qualifier.
         */
        })
        public static class OtherName {

            @XmlElement(name = "Part", required = true)
            protected String part;
            @XmlElement(name = "PartType", required = true)
            @XmlSchemaType(name = "token")
            protected PersonNamePartTypeCode partType;
            @XmlElement(name = "PartQualifier")
            @XmlSchemaType(name = "token")
            protected PersonNamePartQualifierCode partQualifier;

            public String getPart() {
                return part;
            }

            public void setPart(String value) {
                this.part = value;
            }

            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }

    }

}
