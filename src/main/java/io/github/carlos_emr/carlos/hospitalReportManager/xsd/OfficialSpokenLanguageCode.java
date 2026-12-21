package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for officialSpokenLanguageCode</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="officialSpokenLanguageCode">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="3"/>
 *     <enumeration value="ENG"/>
 *     <enumeration value="FRE"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "officialSpokenLanguageCode")
@XmlEnum
public enum OfficialSpokenLanguageCode {

    ENG,
    FRE;

    public String value() {
        return name();
    }

    public static OfficialSpokenLanguageCode fromValue(String v) {
        return valueOf(v);
    }

}
