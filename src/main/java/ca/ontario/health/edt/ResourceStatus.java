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

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;

@XmlType(name = "resourceStatus")
@XmlEnum
public enum ResourceStatus
{
    UPLOADED, 
    SUBMITTED, 
    WIP, 
    DOWNLOADABLE, 
    DELETED, 
    APPROVED, 
    DENIED;
    
    public String value() {
        return this.name();
    }
    
    public static ResourceStatus fromValue(final String v) {
        return valueOf(v);
    }
}
