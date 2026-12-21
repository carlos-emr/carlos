/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://msa.ebs.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.ebs.msa;

import jakarta.xml.bind.annotation.XmlElementDecl;
import jakarta.xml.bind.JAXBElement;
import javax.xml.namespace.QName;
import jakarta.xml.bind.annotation.XmlRegistry;

@XmlRegistry
public class ObjectFactory
{
    private static final QName _MSA_QNAME;
    
    public MsaHeader createMsaHeader() {
        return new MsaHeader();
    }
    
    @XmlElementDecl(namespace = "http://msa.ebs.health.ontario.ca/", name = "MSA")
    public JAXBElement<MsaHeader> createMSA(final MsaHeader value) {
        return (JAXBElement<MsaHeader>)new JAXBElement(ObjectFactory._MSA_QNAME, (Class)MsaHeader.class, (Class)null, (Object)value);
    }
    
    static {
        _MSA_QNAME = new QName("http://msa.ebs.health.ontario.ca/", "MSA");
    }
}
