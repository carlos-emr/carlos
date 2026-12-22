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

import ca.ontario.health.ebs.EbsFault;
import jakarta.xml.ws.WebFault;

@WebFault(name = "EBSFault", targetNamespace = "http://ebs.health.ontario.ca/")
public class Faultexception extends Exception
{
    private EbsFault ebsFault;
    
    public Faultexception() {
    }
    
    public Faultexception(final String message) {
        super(message);
    }
    
    public Faultexception(final String message, final Throwable cause) {
        super(message, cause);
    }
    
    public Faultexception(final String message, final EbsFault ebsFault) {
        super(message);
        this.ebsFault = ebsFault;
    }
    
    public Faultexception(final String message, final EbsFault ebsFault, final Throwable cause) {
        super(message, cause);
        this.ebsFault = ebsFault;
    }
    
    public EbsFault getFaultInfo() {
        return this.ebsFault;
    }
}
