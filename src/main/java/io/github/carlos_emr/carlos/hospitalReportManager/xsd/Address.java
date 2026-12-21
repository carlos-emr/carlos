package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;


/**
 * <p>Java class for address complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="address">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <choice>
 *         <element name="Formatted" type="{cds_dt}address.formatted"/>
 *         <element name="Structured" type="{cds_dt}address.structured"/>
 *       </choice>
 *       <attribute name="addressType" use="required" type="{cds_dt}addressType" />
 *     </restriction>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "address", propOrder = {
    "formatted",
    "structured"
})
public class Address {

    @XmlElement(name = "Formatted")
    protected String formatted;
    @XmlElement(name = "Structured")
    protected AddressStructured structured;
    /**
     * HL7 Address Type
     * 
     */
    @XmlAttribute(name = "addressType", required = true)
    protected AddressType addressType;

    /**
     * Gets the value of the formatted property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getFormatted() {
        return formatted;
    }

    /**
     * Sets the value of the formatted property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setFormatted(String value) {
        this.formatted = value;
    }

    /**
     * Gets the value of the structured property.
     * 
     * @return
     *     possible object is
     *     {@link AddressStructured }
     *     
     */
    public AddressStructured getStructured() {
        return structured;
    }

    /**
     * Sets the value of the structured property.
     * 
     * @param value
     *     allowed object is
     *     {@link AddressStructured }
     *     
     */
    public void setStructured(AddressStructured value) {
        this.structured = value;
    }

    /**
     * HL7 Address Type
     * 
     * @return
     *     possible object is
     *     {@link AddressType }
     *     
     */
    public AddressType getAddressType() {
        return addressType;
    }

    /**
     * Sets the value of the addressType property.
     * 
     * @param value
     *     allowed object is
     *     {@link AddressType }
     *     
     * @see #getAddressType()
     */
    public void setAddressType(AddressType value) {
        this.addressType = value;
    }

}
