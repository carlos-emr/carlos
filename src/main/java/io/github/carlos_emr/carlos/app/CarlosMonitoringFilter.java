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
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import net.bull.javamelody.MonitoringFilter;

/**
 * Hardened JavaMelody {@link MonitoringFilter} for CARLOS EMR.
 *
 * <p>JavaMelody's default {@link MonitoringFilter#createRequestWrapper} wraps incoming requests in
 * {@code PayloadNameRequestWrapper}, which inspects {@code application/soap+xml}, {@code text/xml}
 * (with {@code SOAPAction}), and {@code text/x-gwt-rpc} POST bodies by calling
 * {@code bufferedInputStream.mark(Integer.MAX_VALUE)} and parsing the stream to derive a counter
 * display name. Because monitoring runs ahead of application authentication, that permits
 * pre-authentication heap buffering and XML/GWT stream parsing on any URI (issues #6588 / #6854).</p>
 *
 * <p>This subclass disables {@code PayloadNameRequestWrapper} creation by returning the original
 * {@link HttpServletRequest} directly, guaranteeing that JavaMelody never reads, marks, or buffers
 * HTTP request bodies while keeping HTTP counter, SQL, response, and {@code /monitoring}
 * loopback-only IP restriction behavior intact.</p>
 *
 * @since 2026-12-06
 */
public class CarlosMonitoringFilter extends MonitoringFilter {

    /**
     * Returns the incoming request untouched instead of wrapping it in JavaMelody's
     * {@code PayloadNameRequestWrapper}, preventing any pre-authentication request body reading,
     * stream marking, or heap buffering.
     *
     * @param request  HttpServletRequest the incoming servlet request
     * @param response HttpServletResponse the outgoing servlet response
     * @return HttpServletRequest the original unwrapped request
     */
    @Override
    protected HttpServletRequest createRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
        return request;
    }
}
