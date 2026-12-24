/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
 * CARLOS under the GNU General Public License, version 2 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.hcv;

import jakarta.xml.bind.annotation.XmlElementDecl;
import jakarta.xml.bind.JAXBElement;
import javax.xml.namespace.QName;
import jakarta.xml.bind.annotation.XmlRegistry;

@XmlRegistry
public class ObjectFactory
{
    private static final QName _Validate_QNAME;
    private static final QName _ValidateResponse_QNAME;
    
    public HcvResults createHcvResults() {
        return new HcvResults();
    }
    
    public ValidateResponse createValidateResponse() {
        return new ValidateResponse();
    }
    
    public FeeServiceDetails createFeeServiceDetails() {
        return new FeeServiceDetails();
    }
    
    public Validate createValidate() {
        return new Validate();
    }
    
    public HcvRequest createHcvRequest() {
        return new HcvRequest();
    }
    
    public Person createPerson() {
        return new Person();
    }
    
    public Requests createRequests() {
        return new Requests();
    }
    
    @XmlElementDecl(namespace = "http://hcv.health.ontario.ca/", name = "validate")
    public JAXBElement<Validate> createValidate(final Validate value) {
        return (JAXBElement<Validate>)new JAXBElement(ObjectFactory._Validate_QNAME, (Class)Validate.class, (Class)null, (Object)value);
    }
    
    @XmlElementDecl(namespace = "http://hcv.health.ontario.ca/", name = "validateResponse")
    public JAXBElement<ValidateResponse> createValidateResponse(final ValidateResponse value) {
        return (JAXBElement<ValidateResponse>)new JAXBElement(ObjectFactory._ValidateResponse_QNAME, (Class)ValidateResponse.class, (Class)null, (Object)value);
    }
    
    static {
        _Validate_QNAME = new QName("http://hcv.health.ontario.ca/", "validate");
        _ValidateResponse_QNAME = new QName("http://hcv.health.ontario.ca/", "validateResponse");
    }
}
