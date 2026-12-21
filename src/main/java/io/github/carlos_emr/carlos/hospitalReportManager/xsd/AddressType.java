package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * HL7 Address types
 * 
 * <p>Java class for addressType</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="addressType">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}string">
 *     <maxLength value="1"/>
 *     <enumeration value="M"/>
 *     <enumeration value="R"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "addressType")
@XmlEnum
public enum AddressType {

    M,
    R;

    public String value() {
        return name();
    }

    public static AddressType fromValue(String v) {
        return valueOf(v);
    }

}
