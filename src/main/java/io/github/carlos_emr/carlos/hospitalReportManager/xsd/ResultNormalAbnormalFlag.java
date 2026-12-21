package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * 
 * 
 * <p>Java class for resultNormalAbnormalFlag</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * <pre>{@code
 * <simpleType name="resultNormalAbnormalFlag">
 *   <restriction base="{http://www.w3.org/2001/XMLSchema}token">
 *     <maxLength value="1"/>
 *     <enumeration value="Y"/>
 *     <enumeration value="N"/>
 *     <enumeration value="U"/>
 *   </restriction>
 * </simpleType>
 * }</pre>
 * 
 */
@XmlType(name = "resultNormalAbnormalFlag")
@XmlEnum
public enum ResultNormalAbnormalFlag {

    Y,
    N,
    U;

    public String value() {
        return name();
    }

    public static ResultNormalAbnormalFlag fromValue(String v) {
        return valueOf(v);
    }

}
