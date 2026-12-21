package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlSchemaType;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * <p>Java class for ynIndicatorAndBlank complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="ynIndicatorAndBlank">
 *   <complexContent>
 *     <restriction base="{http://www.w3.org/2001/XMLSchema}anyType">
 *       <choice>
 *         <element name="ynIndicatorsimple" type="{cds_dt}ynIndicatorsimple"/>
 *         <element name="boolean" type="{http://www.w3.org/2001/XMLSchema}boolean"/>
 *         <element name="blank" type="{cds_dt}blank"/>
 *       </choice>
 *     </restriction>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "ynIndicatorAndBlank", propOrder = {
    "ynIndicatorsimple",
    "_boolean",
    "blank"
})
public class YnIndicatorAndBlank {

    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String ynIndicatorsimple;
    @XmlElement(name = "boolean")
    protected Boolean _boolean;
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    @XmlSchemaType(name = "token")
    protected String blank;

    /**
     * Gets the value of the ynIndicatorsimple property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getYnIndicatorsimple() {
        return ynIndicatorsimple;
    }

    /**
     * Sets the value of the ynIndicatorsimple property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setYnIndicatorsimple(String value) {
        this.ynIndicatorsimple = value;
    }

    /**
     * Gets the value of the boolean property.
     * 
     * @return
     *     possible object is
     *     {@link Boolean }
     *     
     */
    public Boolean isBoolean() {
        return _boolean;
    }

    /**
     * Sets the value of the boolean property.
     * 
     * @param value
     *     allowed object is
     *     {@link Boolean }
     *     
     */
    public void setBoolean(Boolean value) {
        this._boolean = value;
    }

    /**
     * Gets the value of the blank property.
     * 
     * @return
     *     possible object is
     *     {@link String }
     *     
     */
    public String getBlank() {
        return blank;
    }

    /**
     * Sets the value of the blank property.
     * 
     * @param value
     *     allowed object is
     *     {@link String }
     *     
     */
    public void setBlank(String value) {
        this.blank = value;
    }

}
