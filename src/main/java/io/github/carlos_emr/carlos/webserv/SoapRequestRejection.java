/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

/** An HTTP status and safe SOAP 1.1 fault for a request rejected before Metro dispatch. */
final class SoapRequestRejection extends RuntimeException {
    private final int statusCode;
    private final String faultCode;

    SoapRequestRejection(int statusCode, String faultCode, String reason) {
        super(reason);
        this.statusCode = statusCode;
        this.faultCode = faultCode;
    }

    int getStatusCode() { return statusCode; }
    String getFaultCode() { return faultCode; }
}
