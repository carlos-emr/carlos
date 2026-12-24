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

import java.util.ArrayList;
import java.math.BigInteger;
import java.util.List;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "detail", propOrder = { "auditID", "data", "resultSize" })
public class Detail
{
    @XmlElement(required = true)
    protected String auditID;
    protected List<DetailData> data;
    @XmlElement(required = true)
    protected BigInteger resultSize;
    
    public String getAuditID() {
        return this.auditID;
    }
    
    public void setAuditID(final String value) {
        this.auditID = value;
    }
    
    public List<DetailData> getData() {
        if (this.data == null) {
            this.data = new ArrayList<DetailData>();
        }
        return this.data;
    }
    
    public BigInteger getResultSize() {
        return this.resultSize;
    }
    
    public void setResultSize(final BigInteger value) {
        this.resultSize = value;
    }
}
