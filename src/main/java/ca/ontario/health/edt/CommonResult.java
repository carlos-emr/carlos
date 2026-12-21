/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://edt.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.edt;

import java.io.Serial;
import java.io.Serializable;

import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "commonResult", propOrder = { "code", "msg" })
public class CommonResult implements Serializable
{
    @Serial
    private static final long serialVersionUID = 1L;

    @XmlElement(required = true)
    protected String code;
    @XmlElement(required = true)
    protected String msg;
    
    public String getCode() {
        return this.code;
    }
    
    public void setCode(final String value) {
        this.code = value;
    }
    
    public String getMsg() {
        return this.msg;
    }
    
    public void setMsg(final String value) {
        this.msg = value;
    }
}
