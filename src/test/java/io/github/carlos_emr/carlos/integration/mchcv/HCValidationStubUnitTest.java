/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mchcv;

import ca.ontario.health.hcv.HCValidationImpl;
import ca.ontario.health.hcv.Requests;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("integration-ebs")
@Isolated("Captures standard output while invoking the Ontario HCV server stub")
class HCValidationStubUnitTest {
    @Test
    void shouldKeepRequestAndLocaleOffStandardOutput_whenCallingTheStub() throws Exception {
        Requests requests = new Requests() {
            @Override
            public String toString() {
                return "SYNTHETIC_HCV_REQUEST";
            }
        };
        var bytes = new ByteArrayOutputStream();
        PrintStream original = System.out;
        try (var capture = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            assertThat(new HCValidationImpl().validate(requests, "SYNTHETIC_LOCALE")).isNull();
        } finally {
            System.setOut(original);
        }
        assertThat(bytes.toString(StandardCharsets.UTF_8)).doesNotContain("SYNTHETIC_HCV_REQUEST", "SYNTHETIC_LOCALE");
    }
}
