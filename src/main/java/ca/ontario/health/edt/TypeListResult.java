/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * CARLOS under the GNU General Public License, version 3 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.edt;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "typeListResult", propOrder = { "auditID", "data" })
public class TypeListResult implements Serializable
{
    @Serial
    private static final long serialVersionUID = 1L;

    @XmlElement(required = true)
    protected String auditID;
    @XmlElement(required = true)
    protected List<TypeListData> data;
    
    public String getAuditID() {
        return this.auditID;
    }
    
    public void setAuditID(final String value) {
        this.auditID = value;
    }
    
    public List<TypeListData> getData() {
        if (this.data == null) {
            this.data = new ArrayList<TypeListData>();
        }
        return this.data;
    }
}
