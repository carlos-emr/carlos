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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The two {@code mycarlos-send/1} calls CARLOS makes to the portal, on the wire: the upload
 * request and the inbox key statement, and the job that publishes the statement. FAKE keys only.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendCallsUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CLINIC = "FAKE-clinic";
    private static final long NOW = 1_792_364_400L;
    private static final String REF = "FAKErefFAKErefFAKEref0";
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final PortalJobAssertionSigner PUBLISH = job(PortalJob.KEY_PUBLISH);
    private static final PatientPortalStaffContext STAFF = new PatientPortalStaffContext("999001", "FAKE Nurse",
            Set.of(PatientPortalStaffContext.PERMISSION_UPLOAD_REQUEST_MANAGE));

    private static PortalJobAssertionSigner job(PortalJob job) {
        return PortalJobAssertionSigner.from(new PortalJobKey(job,
                PortalSecret.of(PortalTestKeys.JOB_PRIVATE_KEY), job.jobName() + "-FAKE-key"));
    }

    private static final class Exchange implements PatientPortalHttpExchange {
        private final List<ClassicHttpRequest> sent = new ArrayList<>();
        private final List<PatientPortalHttpResponse> replies = new ArrayList<>();

        Exchange reply(int status, String body) {
            replies.add(new PatientPortalHttpResponse(status, body));
            return this;
        }

        @Override
        public PatientPortalHttpResponse send(ClassicHttpRequest request) {
            sent.add(request);
            if (sent.size() > replies.size()) {
                throw new AssertionError("unexpected FAKE transport call");
            }
            return replies.get(sent.size() - 1);
        }

        JsonNode body(int index) throws Exception {
            return JSON.readTree(EntityUtils.toString(sent.get(index).getEntity(), StandardCharsets.UTF_8));
        }
    }

    private static PatientPortalService service(Exchange exchange) {
        var settings = PatientPortalSettings.fromProperties(Map.of(
                PatientPortalSettings.BASE_URL_KEY, "https://portal.example.test",
                PatientPortalSettings.CLINIC_ID_KEY, CLINIC,
                PatientPortalSettings.SERVICE_TOKEN_KEY, "FAKE-service-token-only-00000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY,
                PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "FAKE-staff-key",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        return new PatientPortalService(settings, exchange,
                PortalStaffAssertionSigner.from(settings.staffAssertionPrivateKey()), () -> true);
    }

    private static PortalUploadRequestComposer.Composed composed() {
        byte[] sealed = new byte[60];
        new SecureRandom().nextBytes(sealed);
        return new PortalUploadRequestComposer.Composed(REF, "rcp-FAKE0001aaaaaaaaaaaa", "FAKE-kid", "a.b", NOW,
                NOW + 7 * 86_400, 3, 1_048_576, List.of(
                        new PortalUploadRequestComposer.Copy("FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekeyid0",
                                new Bytes(sealed))));
    }

    private static String stored(boolean created, String ref, long maxBytes) {
        return "{\"request_ref\":\"" + ref + "\",\"demographic_no\":4242,\"state\":\"open\",\"created_at\":" + NOW
                + ",\"expires_at\":" + (NOW + 7 * 86_400) + ",\"max_files\":3,\"max_bytes\":" + maxBytes
                + ",\"created_by\":\"999001\",\"created\":" + created + "}";
    }

    private static PortalMyCarlosSendCompactComposer signer() {
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR), (bytes, kid) -> {
            try {
                Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
                signature.initSign(CLINIC_PAIR.getPrivate());
                signature.update(bytes);
                return signature.sign();
            } catch (Exception failure) {
                throw new java.io.IOException("FAKE signing failed", failure);
            }
        });
    }

    @Test
    @DisplayName("should post the reference, the limits and the sealed copies, and nothing readable")
    void shouldPostUploadRequest_withSealedCopiesOnly() throws Exception {
        Exchange exchange = new Exchange().reply(201, stored(true, REF, 1_048_576)).reply(200, stored(false, REF, 1_048_576));
        var request = composed();

        assertThat(service(exchange).createUploadRequest(4242, request, STAFF)).isTrue();
        // The same request again is answered as already stored.
        assertThat(service(exchange).createUploadRequest(4242, request, STAFF)).isFalse();

        ClassicHttpRequest sent = exchange.sent.get(0);
        assertThat(sent.getMethod()).isEqualTo("POST");
        assertThat(sent.getUri().getPath()).isEqualTo("/internal/carlos/patients/4242/upload-requests");
        assertThat(sent.getFirstHeader(PatientPortalService.STAFF_ASSERTION_HEADER)).isNotNull();
        JsonNode body = exchange.body(0);
        List<String> names = new ArrayList<>();
        body.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("request_ref", "recipient_id", "created_at", "expires_at",
                "max_files", "max_bytes", "copies");
        assertThat(body.get("request_ref").textValue()).isEqualTo(REF);
        assertThat(body.get("expires_at").longValue()).isEqualTo(NOW + 7 * 86_400);
        assertThat(body.get("copies")).hasSize(1);
        JsonNode copy = body.get("copies").get(0);
        assertThat(copy.get("device_key_id").textValue()).isEqualTo("FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekeyid0");
        assertThat(PortalMyCarlosSendJson.base64UrlDecode(copy.get("sealed").textValue()))
                .isEqualTo(request.copies().get(0).sealed().copy());
        // The signed request itself is not sent: the portal gets only what is sealed.
        assertThat(body.toString()).doesNotContain("a.b");
    }

    @Test
    @DisplayName("should not take another request's answer, or a wrong status, for a confirmation")
    void shouldRefuseConfirmation_whenThePortalAnswersForSomethingElse() {
        var request = composed();
        String[] wrong = {
            stored(true, "FAKEotherFAKEotherFAK0", 1_048_576),
            stored(true, REF, 2_000_000),
            stored(true, REF, 1_048_576).replace("\"open\"", "\"withdrawn\""),
            stored(true, REF, 1_048_576).replace("4242", "4243"),
            // "created" must agree with the status: false with 201.
            stored(false, REF, 1_048_576),
        };
        for (String reply : wrong) {
            Exchange exchange = new Exchange().reply(201, reply);
            assertThatThrownBy(() -> service(exchange).createUploadRequest(4242, request, STAFF))
                    .as(reply)
                    .isInstanceOf(PatientPortalException.class);
        }
    }

    @Test
    @DisplayName("should carry the portal's refusal code so the clinic can say what happened")
    void shouldCarryRefusalCode_whenThePortalRefuses() {
        Exchange exchange = new Exchange().reply(422, "{\"detail\":\"device_not_accepted\"}")
                .reply(409, "{\"detail\":\"request_conflict\"}").reply(422, "{\"detail\":\"FAKE free text\"}");

        assertThatThrownBy(() -> service(exchange).createUploadRequest(4242, composed(), STAFF))
                .isInstanceOfSatisfying(PatientPortalException.class, failure -> {
                    assertThat(failure.statusCode()).isEqualTo(422);
                    assertThat(failure.detail()).isEqualTo("device_not_accepted");
                });
        assertThatThrownBy(() -> service(exchange).createUploadRequest(4242, composed(), STAFF))
                .isInstanceOfSatisfying(PatientPortalException.class,
                        failure -> assertThat(failure.detail()).isEqualTo("request_conflict"));
        // Control: text the contract does not name is not passed on.
        assertThatThrownBy(() -> service(exchange).createUploadRequest(4242, composed(), STAFF))
                .isInstanceOfSatisfying(PatientPortalException.class,
                        failure -> assertThat(failure.detail()).isNull());
    }

    @Test
    @DisplayName("should put the statement to its own route as the key-publish job")
    void shouldPutInboxKeyStatement_asTheKeyPublishJob() throws Exception {
        Exchange exchange = new Exchange()
                .reply(200, "{\"serial\":4,\"not_after\":1794956100,\"changed\":true}")
                .reply(200, "{\"serial\":5,\"not_after\":1794956100,\"changed\":true}")
                .reply(409, "{\"detail\":\"serial_rollback\"}");

        var published = service(exchange).publishInboxKeyStatement("FAKEpayload.FAKEsignature", 4, PUBLISH);

        assertThat(published.serial()).isEqualTo(4);
        assertThat(published.changed()).isTrue();
        ClassicHttpRequest sent = exchange.sent.get(0);
        assertThat(sent.getMethod()).isEqualTo("PUT");
        assertThat(sent.getUri().getPath()).isEqualTo("/internal/carlos/mycarlos/send/inbox-key-statement");
        assertThat(sent.getFirstHeader(PatientPortalService.STAFF_ASSERTION_HEADER)).isNull();
        assertThat(exchange.body(0).toString()).isEqualTo("{\"statement\":\"FAKEpayload.FAKEsignature\"}");
        // The portal confirming another serial is not a confirmation.
        assertThatThrownBy(() -> service(exchange).publishInboxKeyStatement("FAKEpayload.FAKEsignature", 4, PUBLISH))
                .isInstanceOf(PatientPortalException.class);
        assertThatThrownBy(() -> service(exchange).publishInboxKeyStatement("FAKEpayload.FAKEsignature", 4, PUBLISH))
                .isInstanceOfSatisfying(PatientPortalException.class,
                        failure -> assertThat(failure.detail()).isEqualTo("serial_rollback"));
    }

    @Test
    @DisplayName("should send nothing for another job's identity or text that is not a compact object")
    void shouldSendNothing_forAnotherJobOrMalformedStatement() {
        Exchange exchange = new Exchange();

        assertThatThrownBy(() -> service(exchange).publishInboxKeyStatement("FAKEpayload.FAKEsignature", 4,
                        job(PortalJob.BOOKING_SYNC)))
                .isInstanceOf(PortalRequestPreparationException.class);
        for (String bad : new String[] {null, "", "FAKEpayload", "a.b.c", "a. b", "a.b=", "x".repeat(4096) + ".y"}) {
            assertThatThrownBy(() -> service(exchange).publishInboxKeyStatement(bad, 4, PUBLISH))
                    .as(String.valueOf(bad).length() > 20 ? "too long" : String.valueOf(bad))
                    .isInstanceOf(PortalRequestPreparationException.class);
        }
        assertThat(exchange.sent).isEmpty();
    }

    @Test
    @DisplayName("should publish a statement for the active inbox key that an app accepts")
    void shouldPublishActiveStatement_whenTheJobRuns() throws Exception {
        String privateKey = PortalMyCarlosSendJson.base64Url(new X25519PrivateKeyParameters(new SecureRandom()).getEncoded());
        var keyring = PortalMyCarlosInboxKeyring.parse(String.join("\n", "format=1", "active=1", "key.1=" + privateKey,
                "status.1=active", "serial.1=6").getBytes(StandardCharsets.US_ASCII));
        PatientPortalService portal = mock(PatientPortalService.class);
        boolean[] on = {true};
        var job = new PortalMyCarlosInboxKeyPublicationService(() -> on[0], () -> true, () -> portal,
                which -> Optional.empty(), () -> keyring, PortalMyCarlosSendCallsUnitTest::signer, () -> CLINIC,
                Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC));

        assertThat(job.runOnce(PUBLISH)).isTrue();

        var statement = ArgumentCaptor.forClass(String.class);
        verify(portal).publishInboxKeyStatement(statement.capture(), eq(6L), eq(PUBLISH));
        var parsed = PortalMyCarlosSendJson.parseCompactPayload(statement.getValue().split("\\.")[0]);
        assertThat(parsed.refused()).isNull();
        assertThat(PortalMyCarlosSendContract.checkInboxKey(parsed.value(), NOW, CLINIC, null)).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) parsed.value();
        assertThat(fields).containsEntry("kid", keyring.active().kid()).containsEntry("serial", 6L);
        assertThatThrownBy(() -> job.runOnce(job(PortalJob.BOOKING_SYNC))).isInstanceOf(IllegalArgumentException.class);
        // Off: nothing is read, signed or sent.
        on[0] = false;
        PatientPortalService untouched = mock(PatientPortalService.class);
        var off = new PortalMyCarlosInboxKeyPublicationService(() -> false, () -> true, () -> untouched,
                which -> Optional.empty(), () -> {
                    throw new AssertionError("the keyring must not be read when the feature is off");
                }, PortalMyCarlosSendCallsUnitTest::signer, () -> CLINIC,
                Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC));
        assertThat(off.runOnce(PUBLISH)).isFalse();
        verifyNoInteractions(untouched);
        verify(portal).publishInboxKeyStatement(anyString(), anyLong(), any());
    }

    @Test
    @DisplayName("should need both switches: the send switch alone turns nothing on")
    void shouldNeedBothSwitches_forTheFeatureToBeOn() {
        Map<String, String> sendOnly = Map.of(PortalMyCarlosSendSettings.ENABLED_KEY, "true");
        Map<String, String> both = Map.of(PortalMyCarlosSendSettings.ENABLED_KEY, "true",
                PortalMyCarlosDeliverySettings.ENABLED_KEY, "true");
        Map<String, String> deliveryOnly = Map.of(PortalMyCarlosDeliverySettings.ENABLED_KEY, "true");

        assertThat(PortalMyCarlosSendSettings.isEnabled(Map.<String, String>of()::get)).isFalse();
        assertThat(PortalMyCarlosSendSettings.isEnabled(sendOnly::get)).isFalse();
        assertThat(PortalMyCarlosSendSettings.isEnabled(deliveryOnly::get)).isFalse();
        assertThat(PortalMyCarlosSendSettings.isEnabled(both::get)).isTrue();
        assertThatThrownBy(() -> PortalMyCarlosSendSettings.isEnabled(
                Map.of(PortalMyCarlosSendSettings.ENABLED_KEY, "yes")::get))
                .isInstanceOf(PatientPortalConfigurationException.class);
    }
}
