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
 *         <element name="MessageUniqueID">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="250"/>
 *             </restriction>
 *           </simpleType>
 *         </element>
 *         <element name="DeliverToUserID">
 *           <simpleType>
 *             <restriction base="{cds_dt}text">
 *               <maxLength value="9"/>
 *             </restriction>
 *           </simpleType>
 *         </element>
 *         <element name="Provider" type="{cds_dt}personNameSimple"/>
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
    "messageUniqueID",
    "deliverToUserID",
    "provider"
})
@XmlRootElement(name = "TransactionInformation", namespace = "cds")
public class TransactionInformation {

    @XmlElement(name = "MessageUniqueID", namespace = "cds", required = true)
    protected String messageUniqueID;
    @XmlElement(name = "DeliverToUserID", namespace = "cds", required = true)
    protected String deliverToUserID;
    @XmlElement(name = "Provider", namespace = "cds", required = true)
    protected PersonNameSimple provider;

    /**
     * Gets the value of the messageUniqueID property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getMessageUniqueID() {
        return messageUniqueID;
    }

    /**
     * Sets the value of the messageUniqueID property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setMessageUniqueID(String value) {
        this.messageUniqueID = value;
    }

    /**
     * Gets the value of the deliverToUserID property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getDeliverToUserID() {
        return deliverToUserID;
    }

    /**
     * Sets the value of the deliverToUserID property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setDeliverToUserID(String value) {
        this.deliverToUserID = value;
    }

    /**
     * Gets the value of the provider property.
     * 
     * @return
     *     possible object is
     *     {@link PersonNameSimple }
     *     
     */
    public PersonNameSimple getProvider() {
        return provider;
    }

    /**
     * Sets the value of the provider property.
     * 
     * @param value
     *     allowed object is
     *     {@link PersonNameSimple }
     *     
     */
    public void setProvider(PersonNameSimple value) {
        this.provider = value;
    }

}
