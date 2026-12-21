package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import javax.xml.datatype.XMLGregorianCalendar;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * <p>Java class for diabetesMotivationalCounselling complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="diabetesMotivationalCounselling">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <sequence>
 *         <element name="CounsellingPerformed">
 *           <simpleType>
 *             <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *               <enumeration value="Nutrition"/>
 *               <enumeration value="Exercise"/>
 *               <enumeration value="Smoking Cessation"/>
 *               <enumeration value="Other"/>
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
@XmlType(name = "diabetesMotivationalCounselling", propOrder = {
    "counsellingPerformed",
    "date"
})
public class DiabetesMotivationalCounselling {

    @XmlElement(name = "CounsellingPerformed", required = true)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    protected String counsellingPerformed;
    @XmlElement(name = "Date", required = true)
    @XmlSchemaType(name = "date")
    protected XMLGregorianCalendar date;

    /**
     * Gets the value of the counsellingPerformed property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getCounsellingPerformed() {
        return counsellingPerformed;
    }

    /**
     * Sets the value of the counsellingPerformed property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setCounsellingPerformed(String value) {
        this.counsellingPerformed = value;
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
