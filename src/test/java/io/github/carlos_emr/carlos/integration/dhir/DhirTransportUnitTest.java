/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.integration.dhir;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.hl7.fhir.dstu3.model.Bundle;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class DhirTransportUnitTest extends CarlosUnitTestBase {
    private static final String HOST = "https://example.invalid/registry";
    private final DhirTransport.Endpoints endpoints = DhirTransport.Endpoints.configured(HOST, HOST, "12");

    @ParameterizedTest
    @ValueSource(strings = {"http://example.invalid", "https://example.invalid/#ref", "", "https://x@example.invalid"})
    void shouldRejectInvalidUrls_beforePreparingTheMessage(String invalid) {
        assertThatIllegalArgumentException().isThrownBy(() -> DhirTransport.Endpoints.configured(invalid, HOST, "60"));
        assertThatIllegalArgumentException().isThrownBy(() -> DhirTransport.Endpoints.configured(HOST, invalid, "60"));
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 302, 503, 408, 413, 422})
    void shouldDisconnectWithNoRedirects_onSuccessOrFailure(int code) throws Exception {
        var connection = mock(HttpsURLConnection.class);
        var transport = spy(new DhirTransport());
        doReturn(connection).when(transport).connect(endpoints.backend());
        var output = spy(new ByteArrayOutputStream());
        when(connection.getOutputStream()).thenReturn(output);
        if (code == 408) when(connection.getResponseCode()).thenThrow(new SocketTimeoutException());
        else when(connection.getResponseCode()).thenReturn(code == 422 || code == 413 ? 200 : code);
        String reply = "{\"code\":" + code + ",\"headers\":{\"hialTxId\":\"unit\"}}";
        var stream = spy(new ByteArrayInputStream(code == 413 ? new byte[1048577] : reply.getBytes(StandardCharsets.UTF_8)));
        if (code == 200 || code == 413 || code == 422) when(connection.getInputStream()).thenReturn(stream);
        var bundle = new Bundle().setType(Bundle.BundleType.MESSAGE);
        if (code == 408 || code == 413) {
            assertThatIOException().isThrownBy(() -> transport.submit(endpoints, bundle, "id", "actor@example.invalid", "unit"));
        } else {
            var result = transport.submit(endpoints, bundle, "id", "actor@example.invalid", "unit");
            if (code == 200) assertThat(result.transaction()).isEqualTo("unit");
            else assertThat(result).isNull();
        }
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("client-request-id", "DHIR", HOST);
        verify(output).close();
        verify(connection).setInstanceFollowRedirects(false);
        verify(connection).setConnectTimeout(12000);
        verify(connection).setReadTimeout(12000);
        verify(connection).disconnect();
        if (code == 200 || code == 413 || code == 422) verify(stream).close();
    }

    @Test
    void shouldRejectInvalidHeader_beforeConnecting() {
        var transport = spy(new DhirTransport());
        var bundle = new Bundle();
        assertThatIllegalArgumentException().isThrownBy(() -> transport.submit(endpoints, bundle, "id", "a", "bad\r"));
    }
}
