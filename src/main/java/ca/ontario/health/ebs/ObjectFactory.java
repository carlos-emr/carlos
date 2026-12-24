/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://ebs.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.ebs;

import jakarta.xml.bind.annotation.XmlElementDecl;
import jakarta.xml.bind.JAXBElement;
import javax.xml.namespace.QName;
import jakarta.xml.bind.annotation.XmlRegistry;

@XmlRegistry
public class ObjectFactory
{
    private static final QName _EBSFault_QNAME;
    private static final QName _EBS_QNAME;
    
    public EbsFault createEbsFault() {
        return new EbsFault();
    }
    
    public EbsHeader createEbsHeader() {
        return new EbsHeader();
    }
    
    @XmlElementDecl(namespace = "http://ebs.health.ontario.ca/", name = "EBSFault")
    public JAXBElement<EbsFault> createEBSFault(final EbsFault value) {
        return (JAXBElement<EbsFault>)new JAXBElement(ObjectFactory._EBSFault_QNAME, (Class)EbsFault.class, (Class)null, (Object)value);
    }
    
    @XmlElementDecl(namespace = "http://ebs.health.ontario.ca/", name = "EBS")
    public JAXBElement<EbsHeader> createEBS(final EbsHeader value) {
        return (JAXBElement<EbsHeader>)new JAXBElement(ObjectFactory._EBS_QNAME, (Class)EbsHeader.class, (Class)null, (Object)value);
    }
    
    static {
        _EBSFault_QNAME = new QName("http://ebs.health.ontario.ca/", "EBSFault");
        _EBS_QNAME = new QName("http://ebs.health.ontario.ca/", "EBS");
    }
}
