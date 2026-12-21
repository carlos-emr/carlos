package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for phoneNumberType</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="phoneNumberType">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="1"/>
 *     <enumeration value="R"/>
 *     <enumeration value="C"/>
 *     <enumeration value="W"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "phoneNumberType")
@XmlEnum
public enum PhoneNumberType {

    R,
    C,
    W;

    public String value() {
        return name();
    }

    public static PhoneNumberType fromValue(String v) {
        return valueOf(v);
    }

}
