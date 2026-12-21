package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Continuing Care eHealth Standards Code Tables: Name Purpose
 * 
 * <p>Java class for personNamePurposeCode</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="personNamePurposeCode">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="2"/>
 *     <enumeration value="HC"/>
 *     <enumeration value="L"/>
 *     <enumeration value="AL"/>
 *     <enumeration value="C"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "personNamePurposeCode")
@XmlEnum
public enum PersonNamePurposeCode {

    HC,
    L,
    AL,
    C;

    public String value() {
        return name();
    }

    public static PersonNamePurposeCode fromValue(String v) {
        return valueOf(v);
    }

}
