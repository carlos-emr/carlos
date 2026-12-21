package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for medicalSurgicalFlag</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="medicalSurgicalFlag">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="1"/>
 *     <enumeration value="M"/>
 *     <enumeration value="S"/>
 *     <enumeration value="O"/>
 *     <enumeration value="P"/>
 *     <enumeration value="T"/>
 *     <enumeration value="U"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "medicalSurgicalFlag")
@XmlEnum
public enum MedicalSurgicalFlag {

    M,
    S,
    O,
    P,
    T,
    U;

    public String value() {
        return name();
    }

    public static MedicalSurgicalFlag fromValue(String v) {
        return valueOf(v);
    }

}
