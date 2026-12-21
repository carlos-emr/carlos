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
 * <p>Java class for personNameStandard complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="personNameStandard">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <sequence>
 *         <element name="NamePrefix" type="{cds_dt}personNamePrefixCode" minOccurs="0"/>
 *         <element name="LegalName">
 *           <complexType>
 *             <complexContent>
 *               <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *                 <sequence>
 *                   <element name="FirstName">
 *                     <complexType>
 *                       <complexContent>
 *                         <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *                           <all>
 *                             <element name="Part">
 *                               <simpleType>
 *                                 <restriction base="{cds_dt}personNamePart">
 *                                 </restriction>
 *                               </simpleType>
 *                             </element>
 *                             <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
 *                             <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
 *                           </all>
 *                         </restriction>
 *                       </complexContent>
 *                     </complexType>
 *                   </element>
 *                   <element name="LastName">
 *                     <complexType>
 *                       <complexContent>
 *                         <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *                           <all>
 *                             <element name="Part">
 *                               <simpleType>
 *                                 <restriction base="{cds_dt}personNamePart">
 *                                 </restriction>
 *                               </simpleType>
 *                             </element>
 *                             <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
 *                             <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
 *                           </all>
 *                         </restriction>
 *                       </complexContent>
 *                     </complexType>
 *                   </element>
 *                   <element name="OtherName" maxOccurs="unbounded" minOccurs="0">
 *                     <complexType>
 *                       <complexContent>
 *                         <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *                           <all>
 *                             <element name="Part">
 *                               <simpleType>
 *                                 <restriction base="{cds_dt}personNamePart">
 *                                 </restriction>
 *                               </simpleType>
 *                             </element>
 *                             <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
 *                             <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
 *                           </all>
 *                         </restriction>
 *                       </complexContent>
 *                     </complexType>
 *                   </element>
 *                 </sequence>
 *                 <attribute name="namePurpose" use="required" type="{cds_dt}personNamePurposeCode" fixed="L" />
 *               </restriction>
 *             </complexContent>
 *           </complexType>
 *         </element>
 *         <element name="OtherNames" maxOccurs="unbounded" minOccurs="0">
 *           <complexType>
 *             <complexContent>
 *               <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *                 <sequence>
 *                   <element name="OtherName" maxOccurs="unbounded" minOccurs="0">
 *                     <complexType>
 *                       <complexContent>
 *                         <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *                           <all>
 *                             <element name="Part">
 *                               <simpleType>
 *                                 <restriction base="{cds_dt}personNamePart">
 *                                 </restriction>
 *                               </simpleType>
 *                             </element>
 *                             <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
 *                             <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
 *                           </all>
 *                         </restriction>
 *                       </complexContent>
 *                     </complexType>
 *                   </element>
 *                 </sequence>
 *                 <attribute name="namePurpose" use="required" type="{cds_dt}personNamePurposeCode" />
 *               </restriction>
 *             </complexContent>
 *           </complexType>
 *         </element>
 *         <element name="LastNameSuffix" type="{cds_dt}personNameSuffixCode" minOccurs="0"/>
 *       </sequence>
 *     </restriction>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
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

    /**
     * Gets the value of the namePrefix property.
     * 
     * @return
     *     possible object is
     *     {@link PersonNamePrefixCode }
     *     
     */
    public PersonNamePrefixCode getNamePrefix() {
        return namePrefix;
    }

    /**
     * Sets the value of the namePrefix property.
     * 
     * @param value
     *     allowed object is
     *     {@link PersonNamePrefixCode }
     *     
     */
    public void setNamePrefix(PersonNamePrefixCode value) {
        this.namePrefix = value;
    }

    /**
     * Gets the value of the legalName property.
     * 
     * @return
     *     possible object is
     *     {@link PersonNameStandard.LegalName }
     *     
     */
    public PersonNameStandard.LegalName getLegalName() {
        return legalName;
    }

    /**
     * Sets the value of the legalName property.
     * 
     * @param value
     *     allowed object is
     *     {@link PersonNameStandard.LegalName }
     *     
     */
    public void setLegalName(PersonNameStandard.LegalName value) {
        this.legalName = value;
    }

    /**
     * Gets the value of the otherNames property.
     * 
     * <p>This accessor method returns a reference to the live list,
     * not a snapshot. Therefore, any modification you make to the
     * returned list will be present inside the Jakarta XML Binding object.
     * This is why there is not a {@code set} method for the otherNames property.</p>
     * 
     * <p>
     * For example, to add a new item, do as follows:
     * </p>
     * <pre>
     * getOtherNames().add(newItem);
     * </pre>
     * 
     * 
     * <p>
     * Objects of the following type(s) are allowed in the list
     * {@link PersonNameStandard.OtherNames }
     * </p>
     * 
     * 
     * @return
     *     The value of the otherNames property.
     */
    public List<PersonNameStandard.OtherNames> getOtherNames() {
        if (otherNames == null) {
            otherNames = new ArrayList<>();
        }
        return this.otherNames;
    }

    /**
     * Gets the value of the lastNameSuffix property.
     * 
     * @return
     *     possible object is
     *     {@link PersonNameSuffixCode }
     *     
     */
    public PersonNameSuffixCode getLastNameSuffix() {
        return lastNameSuffix;
    }

    /**
     * Sets the value of the lastNameSuffix property.
     * 
     * @param value
     *     allowed object is
     *     {@link PersonNameSuffixCode }
     *     
     */
    public void setLastNameSuffix(PersonNameSuffixCode value) {
        this.lastNameSuffix = value;
    }


    /**
     * <p>Java class for anonymous complex type</p>.
     * 
     * <p>The following schema fragment specifies the expected content contained within this class.</p>
     * 
     * <pre>{@code
     * <complexType>
     *   <complexContent>
     *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
     *       <sequence>
     *         <element name="FirstName">
     *           <complexType>
     *             <complexContent>
     *               <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
     *                 <all>
     *                   <element name="Part">
     *                     <simpleType>
     *                       <restriction base="{cds_dt}personNamePart">
     *                       </restriction>
     *                     </simpleType>
     *                   </element>
     *                   <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
     *                   <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
     *                 </all>
     *               </restriction>
     *             </complexContent>
     *           </complexType>
     *         </element>
     *         <element name="LastName">
     *           <complexType>
     *             <complexContent>
     *               <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
     *                 <all>
     *                   <element name="Part">
     *                     <simpleType>
     *                       <restriction base="{cds_dt}personNamePart">
     *                       </restriction>
     *                     </simpleType>
     *                   </element>
     *                   <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
     *                   <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
     *                 </all>
     *               </restriction>
     *             </complexContent>
     *           </complexType>
     *         </element>
     *         <element name="OtherName" maxOccurs="unbounded" minOccurs="0">
     *           <complexType>
     *             <complexContent>
     *               <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
     *                 <all>
     *                   <element name="Part">
     *                     <simpleType>
     *                       <restriction base="{cds_dt}personNamePart">
     *                       </restriction>
     *                     </simpleType>
     *                   </element>
     *                   <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
     *                   <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
     *                 </all>
     *               </restriction>
     *             </complexContent>
     *           </complexType>
     *         </element>
     *       </sequence>
     *       <attribute name="namePurpose" use="required" type="{cds_dt}personNamePurposeCode" fixed="L" />
     *     </restriction>
     *   </complexContent>
     * </complexType>
     * }</pre>
     * 
     * 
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

        /**
         * Gets the value of the firstName property.
         * 
         * @return
         *     possible object is
         *     {@link PersonNameStandard.LegalName.FirstName }
         *     
         */
        public PersonNameStandard.LegalName.FirstName getFirstName() {
            return firstName;
        }

        /**
         * Sets the value of the firstName property.
         * 
         * @param value
         *     allowed object is
         *     {@link PersonNameStandard.LegalName.FirstName }
         *     
         */
        public void setFirstName(PersonNameStandard.LegalName.FirstName value) {
            this.firstName = value;
        }

        /**
         * Gets the value of the lastName property.
         * 
         * @return
         *     possible object is
         *     {@link PersonNameStandard.LegalName.LastName }
         *     
         */
        public PersonNameStandard.LegalName.LastName getLastName() {
            return lastName;
        }

        /**
         * Sets the value of the lastName property.
         * 
         * @param value
         *     allowed object is
         *     {@link PersonNameStandard.LegalName.LastName }
         *     
         */
        public void setLastName(PersonNameStandard.LegalName.LastName value) {
            this.lastName = value;
        }

        /**
         * Gets the value of the otherName property.
         * 
         * <p>This accessor method returns a reference to the live list,
         * not a snapshot. Therefore, any modification you make to the
         * returned list will be present inside the Jakarta XML Binding object.
         * This is why there is not a {@code set} method for the otherName property.</p>
         * 
         * <p>
         * For example, to add a new item, do as follows:
         * </p>
         * <pre>
         * getOtherName().add(newItem);
         * </pre>
         * 
         * 
         * <p>
         * Objects of the following type(s) are allowed in the list
         * {@link PersonNameStandard.LegalName.OtherName }
         * </p>
         * 
         * 
         * @return
         *     The value of the otherName property.
         */
        public List<PersonNameStandard.LegalName.OtherName> getOtherName() {
            if (otherName == null) {
                otherName = new ArrayList<>();
            }
            return this.otherName;
        }

        /**
         * Gets the value of the namePurpose property.
         * 
         * @return
         *     possible object is
         *     {@link PersonNamePurposeCode }
         *     
         */
        public PersonNamePurposeCode getNamePurpose() {
            if (namePurpose == null) {
                return PersonNamePurposeCode.L;
            } else {
                return namePurpose;
            }
        }

        /**
         * Sets the value of the namePurpose property.
         * 
         * @param value
         *     allowed object is
         *     {@link PersonNamePurposeCode }
         *     
         */
        public void setNamePurpose(PersonNamePurposeCode value) {
            this.namePurpose = value;
        }


        /**
         * <p>Java class for anonymous complex type</p>.
         * 
         * <p>The following schema fragment specifies the expected content contained within this class.</p>
         * 
         * <pre>{@code
         * <complexType>
         *   <complexContent>
         *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
         *       <all>
         *         <element name="Part">
         *           <simpleType>
         *             <restriction base="{cds_dt}personNamePart">
         *             </restriction>
         *           </simpleType>
         *         </element>
         *         <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
         *         <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
         *       </all>
         *     </restriction>
         *   </complexContent>
         * </complexType>
         * }</pre>
         * 
         * 
         */
        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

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

            /**
             * Gets the value of the part property.
             * 
             * @return
             *     possible object is
             *     {@link String }
             *     
             */
            public String getPart() {
                return part;
            }

            /**
             * Sets the value of the part property.
             * 
             * @param value
             *     allowed object is
             *     {@link String }
             *     
             */
            public void setPart(String value) {
                this.part = value;
            }

            /**
             * Gets the value of the partType property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            /**
             * Sets the value of the partType property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            /**
             * Gets the value of the partQualifier property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            /**
             * Sets the value of the partQualifier property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }


        /**
         * <p>Java class for anonymous complex type</p>.
         * 
         * <p>The following schema fragment specifies the expected content contained within this class.</p>
         * 
         * <pre>{@code
         * <complexType>
         *   <complexContent>
         *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
         *       <all>
         *         <element name="Part">
         *           <simpleType>
         *             <restriction base="{cds_dt}personNamePart">
         *             </restriction>
         *           </simpleType>
         *         </element>
         *         <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
         *         <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
         *       </all>
         *     </restriction>
         *   </complexContent>
         * </complexType>
         * }</pre>
         * 
         * 
         */
        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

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

            /**
             * Gets the value of the part property.
             * 
             * @return
             *     possible object is
             *     {@link String }
             *     
             */
            public String getPart() {
                return part;
            }

            /**
             * Sets the value of the part property.
             * 
             * @param value
             *     allowed object is
             *     {@link String }
             *     
             */
            public void setPart(String value) {
                this.part = value;
            }

            /**
             * Gets the value of the partType property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            /**
             * Sets the value of the partType property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            /**
             * Gets the value of the partQualifier property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            /**
             * Sets the value of the partQualifier property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }


        /**
         * <p>Java class for anonymous complex type</p>.
         * 
         * <p>The following schema fragment specifies the expected content contained within this class.</p>
         * 
         * <pre>{@code
         * <complexType>
         *   <complexContent>
         *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
         *       <all>
         *         <element name="Part">
         *           <simpleType>
         *             <restriction base="{cds_dt}personNamePart">
         *             </restriction>
         *           </simpleType>
         *         </element>
         *         <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
         *         <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
         *       </all>
         *     </restriction>
         *   </complexContent>
         * </complexType>
         * }</pre>
         * 
         * 
         */
        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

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

            /**
             * Gets the value of the part property.
             * 
             * @return
             *     possible object is
             *     {@link String }
             *     
             */
            public String getPart() {
                return part;
            }

            /**
             * Sets the value of the part property.
             * 
             * @param value
             *     allowed object is
             *     {@link String }
             *     
             */
            public void setPart(String value) {
                this.part = value;
            }

            /**
             * Gets the value of the partType property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            /**
             * Sets the value of the partType property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            /**
             * Gets the value of the partQualifier property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            /**
             * Sets the value of the partQualifier property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }

    }


    /**
     * <p>Java class for anonymous complex type</p>.
     * 
     * <p>The following schema fragment specifies the expected content contained within this class.</p>
     * 
     * <pre>{@code
     * <complexType>
     *   <complexContent>
     *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
     *       <sequence>
     *         <element name="OtherName" maxOccurs="unbounded" minOccurs="0">
     *           <complexType>
     *             <complexContent>
     *               <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
     *                 <all>
     *                   <element name="Part">
     *                     <simpleType>
     *                       <restriction base="{cds_dt}personNamePart">
     *                       </restriction>
     *                     </simpleType>
     *                   </element>
     *                   <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
     *                   <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
     *                 </all>
     *               </restriction>
     *             </complexContent>
     *           </complexType>
     *         </element>
     *       </sequence>
     *       <attribute name="namePurpose" use="required" type="{cds_dt}personNamePurposeCode" />
     *     </restriction>
     *   </complexContent>
     * </complexType>
     * }</pre>
     * 
     * 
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
         * Gets the value of the otherName property.
         * 
         * <p>This accessor method returns a reference to the live list,
         * not a snapshot. Therefore, any modification you make to the
         * returned list will be present inside the Jakarta XML Binding object.
         * This is why there is not a {@code set} method for the otherName property.</p>
         * 
         * <p>
         * For example, to add a new item, do as follows:
         * </p>
         * <pre>
         * getOtherName().add(newItem);
         * </pre>
         * 
         * 
         * <p>
         * Objects of the following type(s) are allowed in the list
         * {@link PersonNameStandard.OtherNames.OtherName }
         * </p>
         * 
         * 
         * @return
         *     The value of the otherName property.
         */
        public List<PersonNameStandard.OtherNames.OtherName> getOtherName() {
            if (otherName == null) {
                otherName = new ArrayList<>();
            }
            return this.otherName;
        }

        /**
         * Gets the value of the namePurpose property.
         * 
         * @return
         *     possible object is
         *     {@link PersonNamePurposeCode }
         *     
         */
        public PersonNamePurposeCode getNamePurpose() {
            return namePurpose;
        }

        /**
         * Sets the value of the namePurpose property.
         * 
         * @param value
         *     allowed object is
         *     {@link PersonNamePurposeCode }
         *     
         */
        public void setNamePurpose(PersonNamePurposeCode value) {
            this.namePurpose = value;
        }


        /**
         * <p>Java class for anonymous complex type</p>.
         * 
         * <p>The following schema fragment specifies the expected content contained within this class.</p>
         * 
         * <pre>{@code
         * <complexType>
         *   <complexContent>
         *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
         *       <all>
         *         <element name="Part">
         *           <simpleType>
         *             <restriction base="{cds_dt}personNamePart">
         *             </restriction>
         *           </simpleType>
         *         </element>
         *         <element name="PartType" type="{cds_dt}personNamePartTypeCode"/>
         *         <element name="PartQualifier" type="{cds_dt}personNamePartQualifierCode" minOccurs="0"/>
         *       </all>
         *     </restriction>
         *   </complexContent>
         * </complexType>
         * }</pre>
         * 
         * 
         */
        @XmlAccessorType(XmlAccessType.FIELD)
        @XmlType(name = "", propOrder = {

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

            /**
             * Gets the value of the part property.
             * 
             * @return
             *     possible object is
             *     {@link String }
             *     
             */
            public String getPart() {
                return part;
            }

            /**
             * Sets the value of the part property.
             * 
             * @param value
             *     allowed object is
             *     {@link String }
             *     
             */
            public void setPart(String value) {
                this.part = value;
            }

            /**
             * Gets the value of the partType property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public PersonNamePartTypeCode getPartType() {
                return partType;
            }

            /**
             * Sets the value of the partType property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartTypeCode }
             *     
             */
            public void setPartType(PersonNamePartTypeCode value) {
                this.partType = value;
            }

            /**
             * Gets the value of the partQualifier property.
             * 
             * @return
             *     possible object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public PersonNamePartQualifierCode getPartQualifier() {
                return partQualifier;
            }

            /**
             * Sets the value of the partQualifier property.
             * 
             * @param value
             *     allowed object is
             *     {@link PersonNamePartQualifierCode }
             *     
             */
            public void setPartQualifier(PersonNamePartQualifierCode value) {
                this.partQualifier = value;
            }

        }

    }

}
