package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;


/**
 * <p>Java class for bloodPressure complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="bloodPressure">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <sequence>
 *         <element name="SystolicBP">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="1024"/>
 *             </restriction>
 *           </simpleType>
 *         </element>
 *         <element name="DiastolicBP">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="1024"/>
 *             </restriction>
 *           </simpleType>
 *         </element>
 *         <element name="BPUnit">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="10"/>
 *               <enumeration value="mmHg"/>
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
@XmlType(name = "bloodPressure", propOrder = {
    "systolicBP",
    "diastolicBP",
    "bpUnit",
    "date"
})
public class BloodPressure {

    @XmlElement(name = "SystolicBP", required = true)
    protected String systolicBP;
    @XmlElement(name = "DiastolicBP", required = true)
    protected String diastolicBP;
    @XmlElement(name = "BPUnit", required = true)
    protected String bpUnit;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    /**
     * Gets the value of the systolicBP property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getSystolicBP() {
        return systolicBP;
    }

    /**
     * Sets the value of the systolicBP property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setSystolicBP(String value) {
        this.systolicBP = value;
    }

    /**
     * Gets the value of the diastolicBP property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getDiastolicBP() {
        return diastolicBP;
    }

    /**
     * Sets the value of the diastolicBP property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setDiastolicBP(String value) {
        this.diastolicBP = value;
    }

    /**
     * Gets the value of the bpUnit property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getBPUnit() {
        return bpUnit;
    }

    /**
     * Sets the value of the bpUnit property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setBPUnit(String value) {
        this.bpUnit = value;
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
