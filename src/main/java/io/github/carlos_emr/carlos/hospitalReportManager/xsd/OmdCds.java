package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;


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
 *         <element ref="{cds}PatientRecord"/>
 *       </sequence>
 *     </restriction>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {
    "patientRecord"
})
@XmlRootElement(name = "OmdCds", namespace = "cds")
public class OmdCds {

    @XmlElement(name = "PatientRecord", namespace = "cds", required = true)
    protected PatientRecord patientRecord;

    /**
     * Gets the value of the patientRecord property.
     * 
     * @return
     *     possible object is
     *     {@link PatientRecord }
     *     
     */
    public PatientRecord getPatientRecord() {
        return patientRecord;
    }

    /**
     * Sets the value of the patientRecord property.
     * 
     * @param value
     *     allowed object is
     *     {@link PatientRecord }
     *     
     */
    public void setPatientRecord(PatientRecord value) {
        this.patientRecord = value;
    }

}
