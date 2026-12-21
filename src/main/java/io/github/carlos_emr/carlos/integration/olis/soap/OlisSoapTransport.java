/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;

/**
 * Transport boundary for dispatching signed OLIS HIAL SOAP 1.1 requests over mTLS.
 * Production implementation is {@link CxfOlisSoapClient} backed by Apache CXF 4.1.9 + WSS4J.
 *
 * @since 2026-12-20
 */
public interface OlisSoapTransport {

    /**
     * Dispatches a SOAP 1.1 {@code HIALRequest} carrying an HL7 v2.5.1 ER7 query payload.
     *
     * @param request     OlisSoapRequest outbound HIAL request metadata and ER7 query
     * @param credentials OlisDecryptedSoapCredentials in-memory mTLS + WS-Security credentials
     * @return OlisSoapResponse parsed response or SOAP fault classification
     */
    OlisSoapResponse send(OlisSoapRequest request, OlisDecryptedSoapCredentials credentials);
}
