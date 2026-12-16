/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The upload-sync job's transport in {@link PatientPortalService} (#282 slice 1e), through a FAKE exchange:
 * who it signs as, where the lease header goes, which routes it sends at all, and how much of an answer
 * it reads.
 *
 * @since 2026-12-16
 */
@Tag("unit")
@Tag("patient-portal")
class PatientPortalUploadSyncCallsUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TOKEN = "A".repeat(42) + "w";
    private static final String ROOT = "/internal/carlos/mycarlos/sends/";
    private static final String CLOSED = "/internal/carlos/mycarlos/upload-requests/closed";

    /** A FAKE exchange that reads answers as bytes, recording each request and the limit it was given. */
    private static final class Exchange implements PatientPortalHttpExchange {
        final List<ClassicHttpRequest> requests = new ArrayList<>();
        final List<Integer> limits = new ArrayList<>();
        final IOException failure;
        final PatientPortalHttpExchange.BinaryResponse answer;

        Exchange(int status, String contentType, byte[] body) {
            this.answer = new BinaryResponse(status, contentType, body);
            this.failure = null;
        }

        Exchange(IOException failure) {
            this.answer = null;
            this.failure = failure;
        }

        @Override
        public PatientPortalHttpResponse send(ClassicHttpRequest request) {
            throw new AssertionError("upload-sync never reads an answer as text");
        }

        @Override
        public BinaryResponse sendBytes(ClassicHttpRequest request, int maxBytes) throws IOException {
            requests.add(request);
            limits.add(maxBytes);
            if (failure != null) throw failure;
            return answer;
        }
    }

    private static PortalJobAssertionSigner signer(PortalJob job) {
        return PortalJobAssertionSigner.from(new PortalJobKey(job,
                PortalSecret.of(PortalTestKeys.JOB_PRIVATE_KEY), "FAKE-" + job.jobName()));
    }

    private static PatientPortalService service(PatientPortalHttpExchange exchange) {
        var settings = PatientPortalSettings.fromProperties(Map.of(
                PatientPortalSettings.BASE_URL_KEY, "https://portal.example.test",
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a",
                PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY,
                PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff-key",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        return new PatientPortalService(settings, exchange,
                PortalStaffAssertionSigner.from(settings.staffAssertionPrivateKey()), () -> true);
    }

    private static JsonNode claims(ClassicHttpRequest sent) throws IOException, java.security.GeneralSecurityException {
        String compact = sent.getFirstHeader(PortalJobAssertionSigner.HEADER).getValue();
        assertThat(PortalTestKeys.verifies(compact, PortalTestKeys.JOB_PUBLIC_KEY)).isTrue();
        return JSON.readTree(Base64.getUrlDecoder().decode(compact.split("\\.")[0]));
    }

    @Test
    @DisplayName("should sign a claim as the upload-sync job, with its exact body and no lease header")
    void shouldSignAClaim_asTheUploadSyncJob() throws Exception {
        var exchange = new Exchange(200, "application/json", "{\"sends\":[]}".getBytes(StandardCharsets.UTF_8));
        var client = new PortalMyCarlosSendJobClient(service(exchange).uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC)));
        assertThat(client.claim(5, 300)).isEmpty();
        ClassicHttpRequest sent = exchange.requests.getFirst();
        byte[] entity = sent.getEntity().getContent().readAllBytes();
        assertThat(new String(entity, StandardCharsets.UTF_8)).isEqualTo("{\"limit\":5,\"lease_seconds\":300}");
        assertThat(sent.getMethod()).isEqualTo("POST");
        assertThat(sent.getRequestUri()).isEqualTo(ROOT + "claim");
        assertThat(sent.getFirstHeader(PortalMyCarlosSendJobClient.LEASE_HEADER)).isNull();
        assertThat(sent.getFirstHeader(PortalStaffAssertionSigner.HEADER)).isNull();
        JsonNode claims = claims(sent);
        assertThat(claims.get("job").textValue()).isEqualTo("upload-sync");
        assertThat(claims.get("permission").textValue()).isEqualTo("portal.upload_request.collect");
        assertThat(claims.get("request_hash").textValue())
                .isEqualTo(PortalStaffAssertionSigner.requestHash("POST", sent.getUri(), entity));
        assertThat(exchange.limits).containsExactly(PatientPortalHttpClientExchange.MAX_RESPONSE_CHARS);
    }

    @Test
    @DisplayName("should sign the closed-requests call as the upload-sync job, with its exact body and the JSON bound")
    void shouldSignTheClosedRequestsCall_asTheUploadSyncJob() throws Exception {
        var exchange = new Exchange(200, "application/json", "{\"requests\":[],\"after\":9}".getBytes(StandardCharsets.UTF_8));
        var client = new PortalMyCarlosSendJobClient(service(exchange).uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC)));
        assertThat(client.closed(9, 100).after()).isEqualTo(9);
        ClassicHttpRequest sent = exchange.requests.getFirst();
        byte[] entity = sent.getEntity().getContent().readAllBytes();
        assertThat(new String(entity, StandardCharsets.UTF_8)).isEqualTo("{\"after\":9,\"limit\":100}");
        assertThat(sent.getMethod()).isEqualTo("POST");
        assertThat(sent.getRequestUri()).isEqualTo("/internal/carlos/mycarlos/upload-requests/closed");
        assertThat(sent.getFirstHeader(PortalMyCarlosSendJobClient.LEASE_HEADER)).isNull();
        JsonNode claims = claims(sent);
        assertThat(claims.get("job").textValue()).isEqualTo("upload-sync");
        assertThat(claims.get("permission").textValue()).isEqualTo("portal.upload_request.collect");
        assertThat(claims.get("request_hash").textValue())
                .isEqualTo(PortalStaffAssertionSigner.requestHash("POST", sent.getUri(), entity));
        assertThat(exchange.limits).containsExactly(PatientPortalHttpClientExchange.MAX_RESPONSE_CHARS);
    }

    @Test
    @DisplayName("should fetch sealed parts with the lease header, no body and each part's own bound")
    void shouldFetchSealedParts_withTheLeaseHeader() throws Exception {
        var exchange = new Exchange(200, "application/octet-stream", new byte[] {0, (byte) 0xff, 13});
        var client = new PortalMyCarlosSendJobClient(service(exchange).uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC)));
        assertThat(client.envelope(7, TOKEN)).hasValueSatisfying(b -> assertThat(b).containsExactly(0, (byte) 0xff, 13));
        assertThat(client.chunk(7, 9, 127, TOKEN)).isPresent();
        assertThat(exchange.limits).containsExactly(PortalMyCarlosSendOuter.ENVELOPE_SEALED_MAX,
                Math.toIntExact(PortalMyCarlosSendJobClient.CHUNK_SEALED_MAX));
        for (ClassicHttpRequest sent : exchange.requests) {
            assertThat(sent.getMethod()).isEqualTo("GET");
            assertThat(sent.getEntity()).isNull();
            assertThat(sent.getFirstHeader(PortalMyCarlosSendJobClient.LEASE_HEADER).getValue()).isEqualTo(TOKEN);
            assertThat(claims(sent).get("request_hash").textValue())
                    .isEqualTo(PortalStaffAssertionSigner.requestHash("GET", sent.getUri(), new byte[0]));
        }
        assertThat(exchange.requests.get(1).getRequestUri()).isEqualTo(ROOT + "7/attachments/9/chunks/127");
    }

    @Test
    @DisplayName("should refuse another job, another route or a misplaced token before anything is sent")
    void shouldRefuseOtherCalls_beforeSending() {
        var exchange = new Exchange(200, "application/json", "{}".getBytes(StandardCharsets.UTF_8));
        var service = service(exchange);
        for (PortalJob other : List.of(PortalJob.DELIVERY_SYNC, PortalJob.DEVICE_APPROVAL_SYNC, PortalJob.KEY_PUBLISH)) {
            assertThatThrownBy(() -> service.uploadSyncExchange(signer(other)))
                    .isInstanceOf(PortalRequestPreparationException.class);
        }
        assertThatThrownBy(() -> service.uploadSyncExchange(null)).isInstanceOf(PortalRequestPreparationException.class);
        var send = service.uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC));
        byte[] json = "{}".getBytes(StandardCharsets.UTF_8);
        List<Object[]> refused = List.of(
                new Object[] {"POST", ROOT + "claim", TOKEN, json},
                new Object[] {"POST", ROOT + "claim", null, new byte[0]},
                new Object[] {"POST", ROOT + "claim", null, new byte[65537]},
                new Object[] {"POST", ROOT + "claim?x=1", null, json},
                new Object[] {"POST", ROOT + "0/result", null, json},
                new Object[] {"POST", ROOT + "7/envelope", null, json},
                new Object[] {"GET", ROOT + "7/envelope", null, new byte[0]},
                new Object[] {"GET", ROOT + "7/envelope", "short", new byte[0]},
                new Object[] {"GET", ROOT + "7/envelope", TOKEN, json},
                new Object[] {"GET", ROOT + "7/attachments/10/chunks/0", TOKEN, new byte[0]},
                new Object[] {"GET", ROOT + "7/attachments/0/chunks/128", TOKEN, new byte[0]},
                new Object[] {"GET", ROOT + "7/attachments/0/chunks/01", TOKEN, new byte[0]},
                new Object[] {"GET", ROOT + "7/result", TOKEN, new byte[0]},
                new Object[] {"GET", "//evil.test" + ROOT + "7/envelope", TOKEN, new byte[0]},
                new Object[] {"GET", ROOT + "7/envelope/../../claim", TOKEN, new byte[0]},
                new Object[] {"PUT", ROOT + "claim", null, json},
                new Object[] {"POST", null, null, json},
                new Object[] {"POST", ROOT + "claim", null, null},
                new Object[] {"POST", CLOSED, TOKEN, json},
                new Object[] {"POST", CLOSED, null, new byte[0]},
                new Object[] {"POST", CLOSED, null, new byte[65537]},
                new Object[] {"POST", CLOSED + "?after=0", null, json},
                new Object[] {"POST", CLOSED + "/", null, json},
                new Object[] {"POST", "/internal/carlos/mycarlos/upload-requests/open", null, json},
                new Object[] {"GET", CLOSED, TOKEN, new byte[0]},
                new Object[] {"GET", CLOSED, null, new byte[0]});
        for (Object[] call : refused) {
            assertThatThrownBy(() -> send.call((String) call[0], (String) call[1], (String) call[2], (byte[]) call[3]))
                    .as(call[0] + " " + call[1]).isInstanceOf(PortalRequestPreparationException.class);
        }
        assertThat(exchange.requests).isEmpty();
    }

    @Test
    @DisplayName("should hand back every status, and say nothing identifying when the transport fails")
    void shouldHandBackEveryStatus_andRedactTransportFailures() throws Exception {
        var conflict = new Exchange(409, "application/json", "{\"detail\":\"lease_expired\"}".getBytes(StandardCharsets.UTF_8));
        var answer = service(conflict).uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC))
                .call("POST", ROOT + "7/result", null, "{}".getBytes(StandardCharsets.UTF_8));
        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.contentType()).isEqualTo("application/json");
        var tooLarge = new Exchange(new PortalResponseTooLargeException(200));
        assertThatThrownBy(() -> service(tooLarge).uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC))
                .call("GET", ROOT + "7/envelope", TOKEN, new byte[0]))
                .isInstanceOfSatisfying(PatientPortalException.class,
                        f -> assertThat(f.kind()).isEqualTo(PatientPortalException.Kind.MALFORMED_RESPONSE));
        var down = new Exchange(new SocketTimeoutException("FAKE " + TOKEN + " /sends/7"));
        assertThatThrownBy(() -> service(down).uploadSyncExchange(signer(PortalJob.UPLOAD_SYNC))
                .call("GET", ROOT + "7/envelope", TOKEN, new byte[0]))
                .isInstanceOfSatisfying(PatientPortalException.class, f -> {
                    assertThat(f.kind()).isEqualTo(PatientPortalException.Kind.TRANSPORT_FAILURE);
                    assertThat(f.getMessage()).doesNotContain(TOKEN).doesNotContain("/7/");
                });
    }

    @Test
    @DisplayName("should refuse binary reads on an exchange that only reads text")
    void shouldRefuseBinaryReads_onATextOnlyExchange() {
        PatientPortalHttpExchange textOnly = request -> new PatientPortalHttpResponse(200, "{}");
        assertThatThrownBy(() -> textOnly.sendBytes(null, 1)).isInstanceOf(PortalRequestNotSentException.class);
    }
}
