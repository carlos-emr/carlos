package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElementRef;
import jakarta.xml.bind.annotation.XmlElementRefs;
import jakarta.xml.bind.annotation.XmlType;


/**
 * <p>Java class for phoneNumber complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="phoneNumber">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <choice>
 *         <sequence>
 *           <element name="phoneNumber">
 *             <simpleType>
 *               <restriction base="{http://www.w3.org/2001/XMLSchema}string">
 *                 <maxLength value="25"/>
 *               </restriction>
 *             </simpleType>
 *           </element>
 *           <element name="extension" type="{cds_dt}phoneExtension" minOccurs="0"/>
 *         </sequence>
 *         <sequence>
 *           <element name="areaCode" type="{http://www.w3.org/2001/XMLSchema}token"/>
 *           <element name="number" type="{http://www.w3.org/2001/XMLSchema}token"/>
 *           <element name="extension" type="{cds_dt}phoneExtension" minOccurs="0"/>
 *           <element name="exchange" type="{http://www.w3.org/2001/XMLSchema}token" minOccurs="0"/>
 *         </sequence>
 *       </choice>
 *       <attribute name="phoneNumberType" use="required" type="{cds_dt}phoneNumberType" />
 *     </restriction>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "phoneNumber", propOrder = {
    "content"
})
public class PhoneNumber {

    /**
     * Gets the rest of the content model. 
     * 
     * &lt;p&gt;
     * You are getting this "catch-all" property because of the following reason: 
     * The field name "Extension" is used by two different parts of a schema. See: 
     * line 546 of src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm_dt.xsd
     * line 541 of src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm_dt.xsd
     * &lt;p&gt;
     * To get rid of this property, apply a property customization to one 
     * of both of the following declarations to change their names:
     * 
     */
    @XmlElementRefs({
        @XmlElementRef(name = "phoneNumber", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "extension", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "areaCode", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "number", namespace = "cds_dt", type = JAXBElement.class, required = false),
        @XmlElementRef(name = "exchange", namespace = "cds_dt", type = JAXBElement.class, required = false)
    })
    protected List<JAXBElement<String>> content;
    @XmlAttribute(name = "phoneNumberType", required = true)
    protected PhoneNumberType phoneNumberType;

    /**
     * Gets the rest of the content model. 
     * 
     * &lt;p&gt;
     * You are getting this "catch-all" property because of the following reason: 
     * The field name "Extension" is used by two different parts of a schema. See: 
     * line 546 of src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm_dt.xsd
     * line 541 of src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm_dt.xsd
     * &lt;p&gt;
     * To get rid of this property, apply a property customization to one 
     * of both of the following declarations to change their names:
     * 
     * Gets the value of the content property.
     * 
     * <p>This accessor method returns a reference to the live list,
     * not a snapshot. Therefore, any modification you make to the
     * returned list will be present inside the Jakarta XML Binding object.
     * This is why there is not a {@code set} method for the content property.</p>
     * 
     * <p>
     * For example, to add a new item, do as follows:
     * </p>
     * <pre>
     * getContent().add(newItem);
     * </pre>
     * 
     * 
     * <p>
     * Objects of the following type(s) are allowed in the list
     * {@link JAXBElement }{@code <}{@link String }{@code >}
     * {@link JAXBElement }{@code <}{@link String }{@code >}
     * {@link JAXBElement }{@code <}{@link String }{@code >}
     * {@link JAXBElement }{@code <}{@link String }{@code >}
     * {@link JAXBElement }{@code <}{@link String }{@code >}
     * </p>
     * 
     * 
     * @return
     *     The value of the content property.
     */
    public List<JAXBElement<String>> getContent() {
        if (content == null) {
            content = new ArrayList<>();
        }
        return this.content;
    }

    /**
     * Gets the value of the phoneNumberType property.
     * 
     * @return
     *     possible object is
     *     {@link PhoneNumberType }
     *     
     */
    public PhoneNumberType getPhoneNumberType() {
        return phoneNumberType;
    }

    /**
     * Sets the value of the phoneNumberType property.
     * 
     * @param value
     *     allowed object is
     *     {@link PhoneNumberType }
     *     
     */
    public void setPhoneNumberType(PhoneNumberType value) {
        this.phoneNumberType = value;
    }

}
