/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://hcv.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 3 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.hcv;

import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "hcvResults", propOrder = { "auditUID", "results" })
public class HcvResults
{
    @XmlElement(required = true)
    protected String auditUID;
    @XmlElement(required = true, nillable = true)
    protected List<Person> results;
    
    public String getAuditUID() {
        return this.auditUID;
    }
    
    public void setAuditUID(final String value) {
        this.auditUID = value;
    }
    
    public List<Person> getResults() {
        if (this.results == null) {
            this.results = new ArrayList<Person>();
        }
        return this.results;
    }
}
