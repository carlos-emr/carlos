/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://idp.ebs.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in this file.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 3 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.ebs.idp;

import jakarta.xml.bind.annotation.XmlElementDecl;
import jakarta.xml.bind.JAXBElement;
import javax.xml.namespace.QName;
import jakarta.xml.bind.annotation.XmlRegistry;

@XmlRegistry
public class ObjectFactory
{
    private static final QName _IDP_QNAME;
    
    public IdpHeader createIdpHeader() {
        return new IdpHeader();
    }
    
    @XmlElementDecl(namespace = "http://idp.ebs.health.ontario.ca/", name = "IDP")
    public JAXBElement<IdpHeader> createIDP(final IdpHeader value) {
        return (JAXBElement<IdpHeader>)new JAXBElement(ObjectFactory._IDP_QNAME, (Class)IdpHeader.class, (Class)null, (Object)value);
    }
    
    static {
        _IDP_QNAME = new QName("http://idp.ebs.health.ontario.ca/", "IDP");
    }
}
