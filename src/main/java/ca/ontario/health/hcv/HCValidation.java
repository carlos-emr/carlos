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

import jakarta.xml.ws.ResponseWrapper;
import jakarta.jws.WebMethod;
import jakarta.xml.ws.RequestWrapper;
import jakarta.jws.WebResult;
import jakarta.jws.WebParam;
import ca.ontario.health.ebs.idp.ObjectFactory;
import jakarta.xml.bind.annotation.XmlSeeAlso;
import jakarta.jws.WebService;

@WebService(targetNamespace = "http://hcv.health.ontario.ca/", name = "HCValidation")
@XmlSeeAlso({ ObjectFactory.class, ca.ontario.health.ebs.ObjectFactory.class, ca.ontario.health.ebs.msa.ObjectFactory.class, ca.ontario.health.hcv.ObjectFactory.class })
public interface HCValidation
{
    @WebResult(name = "results", targetNamespace = "")
    @RequestWrapper(localName = "validate", targetNamespace = "http://hcv.health.ontario.ca/", className = "ca.ontario.health.hcv.Validate")
    @WebMethod
    @ResponseWrapper(localName = "validateResponse", targetNamespace = "http://hcv.health.ontario.ca/", className = "ca.ontario.health.hcv.ValidateResponse")
    HcvResults validate(@WebParam(name = "requests", targetNamespace = "") final Requests p0, @WebParam(name = "locale", targetNamespace = "") final String p1) throws Faultexception;
}
