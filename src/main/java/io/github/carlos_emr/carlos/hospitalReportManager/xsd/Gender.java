package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Continuing Care eHealth Standards Code Tables: Administrative Gender
 * 
 * <p>Java class for gender</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="gender">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <minLength value="1"/>
 *     <maxLength value="2"/>
 *     <whiteSpace value="collapse"/>
 *     <enumeration value="M"/>
 *     <enumeration value="F"/>
 *     <enumeration value="O"/>
 *     <enumeration value="U"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "gender")
@XmlEnum
public enum Gender {

    M,
    F,
    O,
    U;

    public String value() {
        return name();
    }

    public static Gender fromValue(String v) {
        return valueOf(v);
    }

}
