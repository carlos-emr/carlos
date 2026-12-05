/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.webserv;

import com.google.common.base.Ascii;
import io.github.carlos_emr.CarlosProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

/**
 * Applies the operator's endpoint switch before SOAP authentication and WSDL handling.
 *
 * @since 2026-12-04
 */
public final class SoapEndpointSwitchInInterceptor extends AbstractPhaseInterceptor<Message> {
    static final String DISABLED_ENDPOINTS = "soap.endpoints.disabled";

    public SoapEndpointSwitchInInterceptor() {
        super(Phase.RECEIVE);
    }

    @Override
    public void handleMessage(Message message) throws Fault {
        HttpServletRequest request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        if (request == null) {
            return;
        }
        String configured = CarlosProperties.getInstance().getProperty(DISABLED_ENDPOINTS);
        String path = request.getPathInfo();
        if (path == null) {
            path = request.getRequestURI();
        }
        if (isDisabled(configured, path)) {
            Fault fault = new Fault(new SecurityException("SOAP endpoint unavailable"));
            fault.setStatusCode(HttpServletResponse.SC_NOT_FOUND);
            throw fault;
        }
    }

    static boolean isDisabled(String configured, String path) {
        if (configured == null || configured.isBlank()) {
            return false;
        }
        String service = path == null ? "" : path;
        int serviceEnd = service.length();
        while (serviceEnd > 0 && service.charAt(serviceEnd - 1) == '/') {
            serviceEnd--;
        }
        service = service.substring(service.lastIndexOf('/', serviceEnd - 1) + 1, serviceEnd);
        for (String entry : configured.split(",")) {
            String disabled = entry.strip();
            if ("*".equals(disabled) || (!disabled.isEmpty() && Ascii.equalsIgnoreCase(disabled, service))) {
                return true;
            }
        }
        return false;
    }
}
