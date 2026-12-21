package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for preferredMethodOfContact</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="preferredMethodOfContact">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <length value="1"/>
 *     <enumeration value="B"/>
 *     <enumeration value="C"/>
 *     <enumeration value="E"/>
 *     <enumeration value="F"/>
 *     <enumeration value="H"/>
 *     <enumeration value="O"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "preferredMethodOfContact")
@XmlEnum
public enum PreferredMethodOfContact {

    B,
    C,
    E,
    F,
    H,
    O;

    public String value() {
        return name();
    }

    public static PreferredMethodOfContact fromValue(String v) {
        return valueOf(v);
    }

}
