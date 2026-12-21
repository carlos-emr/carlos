package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import java.util.ArrayList;
import java.util.List;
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
 *         <element ref="{cds}Demographics"/>
 *         <element ref="{cds}ReportsReceived" maxOccurs="unbounded" minOccurs="0"/>
 *         <element ref="{cds}TransactionInformation" maxOccurs="unbounded" minOccurs="0"/>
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
    "demographics",
    "reportsReceived",
    "transactionInformation"
})
@XmlRootElement(name = "PatientRecord", namespace = "cds")
public class PatientRecord {

    @XmlElement(name = "Demographics", namespace = "cds", required = true)
    protected Demographics demographics;
    @XmlElement(name = "ReportsReceived", namespace = "cds")
    protected List<ReportsReceived> reportsReceived;
    @XmlElement(name = "TransactionInformation", namespace = "cds")
    protected List<TransactionInformation> transactionInformation;

    /**
     * Gets the value of the demographics property.
     * 
     * @return
     *     possible object is
     *     {@link Demographics }
     *     
     */
    public Demographics getDemographics() {
        return demographics;
    }

    /**
     * Sets the value of the demographics property.
     * 
     * @param value
     *     allowed object is
     *     {@link Demographics }
     *     
     */
    public void setDemographics(Demographics value) {
        this.demographics = value;
    }

    /**
     * Gets the value of the reportsReceived property.
     * 
     * <p>This accessor method returns a reference to the live list,
     * not a snapshot. Therefore, any modification you make to the
     * returned list will be present inside the Jakarta XML Binding object.
     * This is why there is not a {@code set} method for the reportsReceived property.</p>
     * 
     * <p>
     * For example, to add a new item, do as follows:
     * </p>
     * <pre>
     * getReportsReceived().add(newItem);
     * </pre>
     * 
     * 
     * <p>
     * Objects of the following type(s) are allowed in the list
     * {@link ReportsReceived }
     * </p>
     * 
     * 
     * @return
     *     The value of the reportsReceived property.
     */
    public List<ReportsReceived> getReportsReceived() {
        if (reportsReceived == null) {
            reportsReceived = new ArrayList<>();
        }
        return this.reportsReceived;
    }

    /**
     * Gets the value of the transactionInformation property.
     * 
     * <p>This accessor method returns a reference to the live list,
     * not a snapshot. Therefore, any modification you make to the
     * returned list will be present inside the Jakarta XML Binding object.
     * This is why there is not a {@code set} method for the transactionInformation property.</p>
     * 
     * <p>
     * For example, to add a new item, do as follows:
     * </p>
     * <pre>
     * getTransactionInformation().add(newItem);
     * </pre>
     * 
     * 
     * <p>
     * Objects of the following type(s) are allowed in the list
     * {@link TransactionInformation }
     * </p>
     * 
     * 
     * @return
     *     The value of the transactionInformation property.
     */
    public List<TransactionInformation> getTransactionInformation() {
        if (transactionInformation == null) {
            transactionInformation = new ArrayList<>();
        }
        return this.transactionInformation;
    }

}
