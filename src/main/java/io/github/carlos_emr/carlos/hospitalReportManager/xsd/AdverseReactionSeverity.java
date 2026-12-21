package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for adverseReactionSeverity</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="adverseReactionSeverity">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <length value="2"/>
 *     <enumeration value="NO"/>
 *     <enumeration value="MI"/>
 *     <enumeration value="MO"/>
 *     <enumeration value="LT"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "adverseReactionSeverity")
@XmlEnum
public enum AdverseReactionSeverity {

    NO,
    MI,
    MO,
    LT;

    public String value() {
        return name();
    }

    public static AdverseReactionSeverity fromValue(String v) {
        return valueOf(v);
    }

}
