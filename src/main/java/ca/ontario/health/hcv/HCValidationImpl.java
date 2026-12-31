/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * JAX-WS/JAXB binding code for the Ontario Ministry of Health Electronic
 * Business Services (EBS) web services.
 * Namespace: http://hcv.health.ontario.ca/
 * Its names and structure follow the Ministry's published interface
 * (snapshot: archive/config/MCEDT-WSDL-SNAPSHOT/). No copyright is claimed
 * in the binding code; the documentation comments were added in January 2026.
 *
 * It reached CARLOS as compiled code in the OSCAR EMR distribution (the
 * org.oscarehr.integration.ebs stub jars of 2014) and is distributed with
 * CARLOS under the GNU General Public License, version 3 or (at your option)
 * any later version, WITHOUT ANY WARRANTY.
 */
package ca.ontario.health.hcv;

import java.util.logging.Logger;
import jakarta.jws.WebService;

/**
 * Server stub for the Ontario Health Card Validation SOAP contract.
 * The outbound client uses HCValidationFactory. This stub has no validation backend.
 *
 * @see HCValidation
 * @see HCValidationService
 * @see io.github.carlos_emr.carlos.integration.mchcv.HCValidationFactory
 * @since 2026-01-24
 */
@WebService(serviceName = "HCValidationService", portName = "HCValidationPort.1", targetNamespace = "http://hcv.health.ontario.ca/", wsdlLocation = "file:/home/oscara/mcedt/hcv-stubs/src/main/resources/from_ohip_web_site/HCValidationService.wsdl", endpointInterface = "ca.ontario.health.hcv.HCValidation")
public class HCValidationImpl implements HCValidation
{
    private static final Logger LOG;

    /** Keep the stub response empty and never log health card requests or locale. */
    @Override
    public HcvResults validate(final Requests requests, final String locale) throws Faultexception {
        HCValidationImpl.LOG.info("Executing operation validate");
        return null;
    }
    
    static {
        LOG = Logger.getLogger(HCValidationImpl.class.getName());
    }
}
