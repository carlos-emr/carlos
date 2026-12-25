/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalHttpExchange.BinaryResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A binary portal response holds its body as bytes: it compares and hashes the body by content, keeps its own
 * copy, and prints no bytes (Sonar S6218, issue #282).
 */
@Tag("unit")
@Tag("patient-portal")
class PatientPortalBinaryResponseUnitTest {
    private static byte[] body(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("should compare and hash a binary response by its status, type and body bytes")
    void shouldCompareAndHashByTheBodyBytes_forEqualArraysInOtherInstances() {
        BinaryResponse response = new BinaryResponse(200, "application/octet-stream", body("FAKE sealed part"));

        assertThat(response)
                .isEqualTo(new BinaryResponse(200, "application/octet-stream", body("FAKE sealed part")))
                .hasSameHashCodeAs(new BinaryResponse(200, "application/octet-stream", body("FAKE sealed part")));
        assertThat(response)
                .isNotEqualTo(new BinaryResponse(200, "application/octet-stream", body("FAKE other part")));
        assertThat(response).isNotEqualTo(new BinaryResponse(206, "application/octet-stream", body("FAKE sealed part")));
        assertThat(response).isNotEqualTo(new BinaryResponse(200, null, body("FAKE sealed part")));
        // No body is an empty one.
        assertThat(new BinaryResponse(204, null, null)).isEqualTo(new BinaryResponse(204, null, new byte[0]));
    }

    @Test
    @DisplayName("should keep its own copy of the body and print no bytes")
    void shouldKeepItsOwnCopyAndPrintNoBytes_whenTheCallersArrayChanges() {
        byte[] given = body("FAKE sealed part");
        BinaryResponse response = new BinaryResponse(200, "application/octet-stream", given);

        given[0] = 'X';
        response.body()[1] = 'X';

        assertThat(response.body()).isEqualTo(body("FAKE sealed part"));
        assertThat(response).hasToString("BinaryResponse[200, REDACTED]");
    }
}
