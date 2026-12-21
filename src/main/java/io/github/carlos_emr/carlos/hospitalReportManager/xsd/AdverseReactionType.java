package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for adverseReactionType</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="adverseReactionType">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="2"/>
 *     <enumeration value="AL"/>
 *     <enumeration value="AR"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "adverseReactionType")
@XmlEnum
public enum AdverseReactionType {

    AL,
    AR;

    public String value() {
        return name();
    }

    public static AdverseReactionType fromValue(String v) {
        return valueOf(v);
    }

}
