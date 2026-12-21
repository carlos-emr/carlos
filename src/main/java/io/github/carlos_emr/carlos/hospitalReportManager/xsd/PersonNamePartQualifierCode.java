package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Continuing Care eHealth Standards Code Tables: Name Part Qualifier
 * 
 * <p>Java class for personNamePartQualifierCode</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="personNamePartQualifierCode">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="2"/>
 *     <enumeration value="BR"/>
 *     <enumeration value="SP"/>
 *     <enumeration value="CL"/>
 *     <enumeration value="IN"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "personNamePartQualifierCode")
@XmlEnum
public enum PersonNamePartQualifierCode {

    BR,
    SP,
    CL,
    IN;

    public String value() {
        return name();
    }

    public static PersonNamePartQualifierCode fromValue(String v) {
        return valueOf(v);
    }

}
