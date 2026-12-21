package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Continuing Care eHealth Standards Code Tables: Name Part Type
 * 
 * <p>Java class for personNamePartTypeCode</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="personNamePartTypeCode">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="4"/>
 *     <enumeration value="FAMC"/>
 *     <enumeration value="GIV"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "personNamePartTypeCode")
@XmlEnum
public enum PersonNamePartTypeCode {

    FAMC,
    GIV;

    public String value() {
        return name();
    }

    public static PersonNamePartTypeCode fromValue(String v) {
        return valueOf(v);
    }

}
