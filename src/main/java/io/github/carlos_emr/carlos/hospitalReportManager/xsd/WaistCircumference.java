package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;


/**
 * <p>Java class for waistCircumference complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="waistCircumference">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <sequence>
 *         <element name="WaistCircumference">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="1024"/>
 *             </restriction>
 *           </simpleType>
 *         </element>
 *         <element name="WaistCircumferenceUnit">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="10"/>
 *               <enumeration value="cm"/>
 *             </restriction>
 *           </simpleType>
 *         </element>
 *         <element name="Date" type="{cds_dt}dateYYYYMMDD"/>
 *       </sequence>
 *     </restriction>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "waistCircumference", propOrder = {
    "waistCircumference",
    "waistCircumferenceUnit",
    "date"
})
public class WaistCircumference {

    @XmlElement(name = "WaistCircumference", required = true)
    protected String waistCircumference;
    @XmlElement(name = "WaistCircumferenceUnit", required = true)
    protected String waistCircumferenceUnit;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    /**
     * Gets the value of the waistCircumference property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getWaistCircumference() {
        return waistCircumference;
    }

    /**
     * Sets the value of the waistCircumference property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setWaistCircumference(String value) {
        this.waistCircumference = value;
    }

    /**
     * Gets the value of the waistCircumferenceUnit property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getWaistCircumferenceUnit() {
        return waistCircumferenceUnit;
    }

    /**
     * Sets the value of the waistCircumferenceUnit property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setWaistCircumferenceUnit(String value) {
        this.waistCircumferenceUnit = value;
    }

    /**
     * Gets the value of the date property.
     * 
     * @return
     *     possible object is
     *     {@link XMLGregorianCalendar }
     *     
     */
    public XMLGregorianCalendar getDate() {
        return date;
    }

    /**
     * Sets the value of the date property.
     * 
     * @param value
     *     allowed object is
     *     {@link XMLGregorianCalendar }
     *     
     */
    public void setDate(XMLGregorianCalendar value) {
        this.date = value;
    }

}
