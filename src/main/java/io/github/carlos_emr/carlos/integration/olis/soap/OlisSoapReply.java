/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

/**
 * The outer layer of an answer of OLIS: a SOAP fault, or the signed message with the transaction ID beside it. Nothing
 * in it is trusted before {@link OlisSignedMessage} has opened the signed data.
 *
 * @param faultCode           String local name of the SOAP fault code, or {@code null} when it is no fault
 * @param clientTransactionId String transaction ID that OLIS repeats, or {@code null}
 * @param signedData          String Base64 text of the PKCS#7 signature with the message, or {@code null}
 * @since 2026-12-25
 */
public record OlisSoapReply(String faultCode, String clientTransactionId, String signedData) {

    @Override
    public String toString() {
        return "OlisSoapReply{faultCode='" + faultCode + "', signedData=<REDACTED>}";
    }
}
