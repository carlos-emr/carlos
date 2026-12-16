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
package io.github.carlos_emr.carlos.integration.patientportal;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;
import org.apache.hc.core5.http.ClassicHttpRequest;

/**
 * The single point where a portal request leaves the JVM.
 *
 * <p>Isolating the socket behind one interface keeps every security property of {@link
 * PatientPortalService} — header envelope, URL pinning, status mapping, secret redaction — provable
 * in a unit test rather than only in an environment with a portal running.
 *
 * @since 2026-08-19
 */
@FunctionalInterface
interface PatientPortalHttpExchange {

    /**
     * Sends one request and returns the status and body.
     *
     * @param request an authenticated request built by {@link PatientPortalService#buildRequest}
     * @return the portal's status code and response body
     * @throws IOException if the call never produced a response, or, as {@link
     *     PortalResponseTooLargeException} or {@link PortalResponseDecodingException}, if a response
     *     arrived but its body could not be read; those two carry the response's status
     */
    PatientPortalHttpResponse send(ClassicHttpRequest request) throws IOException;

    /**
     * A response read as raw bytes, for the few routes that answer with sealed binary parts (#282). The
     * content type is the response's header as sent, or {@code null} when there is none.
     */
    record BinaryResponse(int statusCode, String contentType, byte[] body) {
        public BinaryResponse {
            body = body == null ? new byte[0] : body.clone();
        }

        @Override
        public byte[] body() {
            return body.clone();
        }

        /** Compares the body by its bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof BinaryResponse that && statusCode == that.statusCode
                    && Objects.equals(contentType, that.contentType) && Arrays.equals(body, that.body);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(statusCode, contentType) + Arrays.hashCode(body);
        }

        @Override
        public String toString() {
            return "BinaryResponse[" + statusCode + ", REDACTED]";
        }
    }

    /**
     * Sends one request and returns its body as bytes, refusing a body over {@code maxBytes}.
     * An exchange that only reads text refuses before sending, so a binary route can never fall back to
     * the text reader.
     *
     * @throws IOException if the call never produced a response, or, as {@link
     *     PortalResponseTooLargeException}, if the body was over {@code maxBytes}
     */
    default BinaryResponse sendBytes(ClassicHttpRequest request, int maxBytes) throws IOException {
        throw new PortalRequestNotSentException("this portal exchange does not read binary bodies");
    }
}
