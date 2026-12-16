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

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.DeviceKeys;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.hpke.HPKE;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The upload request as the patient's app receives it: each device opens its own copy with its own
 * key, the clinic's signature verifies over the request's own domain, and the app's rules accept
 * what was signed. FAKE keys and FAKE words only.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalUploadRequestComposerUnitTest {
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final long NOW = 1_792_364_400L;
    private static final KeyPair CLINIC_PAIR = PortalMyCarlosKeyTestFixtures.pair();
    private static final PatientPortalClinicKeysPublishRequest.Key CLINIC_KEY =
            PortalMyCarlosKeyTestFixtures.key(CLINIC_PAIR);

    /** A FAKE device: its private X25519 key and the keys CARLOS holds for it. */
    private record Device(X25519PrivateKeyParameters secret, DeviceKeys keys) {
        static Device fake() {
            SecureRandom random = new SecureRandom();
            var secret = new X25519PrivateKeyParameters(random);
            byte[] x = secret.generatePublicKey().getEncoded();
            byte[] ed = new Ed25519PrivateKeyParameters(random).generatePublicKey().getEncoded();
            return new Device(secret, new DeviceKeys(PortalMyCarlosDeviceApprovalCrypto.deviceKeyId(x, ed),
                    new Bytes(x), new Bytes(ed)));
        }

        /** What the app does with a copy: opens it under the request's own info and the routing AAD. */
        String open(byte[] sealed, String requestRef, String recipientId) throws Exception {
            HPKE hpke = PortalMyCarlosDeliveryComposer.hpke();
            var pair = new AsymmetricCipherKeyPair(secret.generatePublicKey(), secret);
            var context = hpke.setupBaseR(Arrays.copyOf(sealed, 32), pair, PortalMyCarlosSendContract.REQUEST_SEAL_INFO);
            byte[] plaintext = context.open(
                    PortalMyCarlosSendContract.requestSealAad(requestRef, recipientId, keys.kid()),
                    Arrays.copyOfRange(sealed, 32, sealed.length));
            return new String(plaintext, StandardCharsets.US_ASCII);
        }
    }

    private static PortalMyCarlosSendCompactComposer signer() {
        return new PortalMyCarlosSendCompactComposer(CLINIC_KEY, (bytes, kid) -> {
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

    private static PortalUploadRequestComposer.Ask ask() {
        return new PortalUploadRequestComposer.Ask("Dr. FAKE Provider",
                "FAKE: a recent blood test result, as a PDF or a photo.",
                "FAKE: so the doctor can review it before your next visit.", 3, 40L * 1024 * 1024, NOW,
                NOW + 7 * 86_400);
    }

    private static boolean verifies(String compact, PortalMyCarlosSendContract.SignedObject as) throws Exception {
        String[] halves = compact.split("\\.", -1);
        assertThat(halves).hasSize(2);
        Signature check = Signature.getInstance("SHA256withECDSAinP1363Format");
        check.initVerify(CLINIC_PAIR.getPublic());
        check.update(as.signingInput(PortalMyCarlosSendJson.base64UrlDecode(halves[0])));
        return check.verify(PortalMyCarlosSendJson.base64UrlDecode(halves[1]));
    }

    @Test
    @DisplayName("should give every device the same signed request, sealed to that device alone")
    void shouldSealOneCopyPerDevice_withTheSameSignedRequest() throws Exception {
        Device first = Device.fake();
        Device second = Device.fake();
        String ref = PortalUploadRequestComposer.newRequestRef();

        var composed = PortalUploadRequestComposer.compose(ref, CLINIC, RECIPIENT,
                List.of(first.keys(), second.keys()), ask(), signer());

        assertThat(composed.copies()).extracting(PortalUploadRequestComposer.Copy::deviceKeyId)
                .containsExactly(first.keys().kid(), second.keys().kid());
        byte[] toFirst = composed.copies().get(0).sealed().copy();
        byte[] toSecond = composed.copies().get(1).sealed().copy();
        assertThat(first.open(toFirst, ref, RECIPIENT)).isEqualTo(composed.signed());
        assertThat(second.open(toSecond, ref, RECIPIENT)).isEqualTo(composed.signed());
        // Controls: a copy does not open for the other device, under another reference or recipient,
        // or as a delivery copy (the delivery info).
        assertThatThrownBy(() -> second.open(toFirst, ref, RECIPIENT)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> first.open(toFirst, PortalUploadRequestComposer.newRequestRef(), RECIPIENT))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> first.open(toFirst, ref, "rcp-FAKE0002bbbbbbbbbbbb")).isInstanceOf(Exception.class);
        HPKE hpke = PortalMyCarlosDeliveryComposer.hpke();
        var pair = new AsymmetricCipherKeyPair(first.secret().generatePublicKey(), first.secret());
        assertThatThrownBy(() -> hpke.setupBaseR(Arrays.copyOf(toFirst, 32), pair,
                        "carlos-emr/mycarlos-delivery/v1".getBytes(StandardCharsets.US_ASCII))
                .open(PortalMyCarlosSendContract.requestSealAad(ref, RECIPIENT, first.keys().kid()),
                        Arrays.copyOfRange(toFirst, 32, toFirst.length)))
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("should sign the request under its own domain with fields the app accepts")
    void shouldSignRequest_underItsOwnDomain() throws Exception {
        Device device = Device.fake();
        String ref = PortalUploadRequestComposer.newRequestRef();

        var composed = PortalUploadRequestComposer.compose(ref, CLINIC, RECIPIENT, List.of(device.keys()), ask(),
                signer());

        assertThat(verifies(composed.signed(), PortalMyCarlosSendContract.SignedObject.REQUEST)).isTrue();
        // Control: the same signature is not one for an inbox key statement.
        assertThat(verifies(composed.signed(), PortalMyCarlosSendContract.SignedObject.INBOX_KEY)).isFalse();
        var parsed = PortalMyCarlosSendJson.parseCompactPayload(composed.signed().split("\\.")[0]);
        assertThat(parsed.refused()).isNull();
        assertThat(PortalMyCarlosSendContract.checkRequest(parsed.value(), NOW, CLINIC, RECIPIENT,
                        PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES))
                .isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> request = (Map<String, Object>) parsed.value();
        assertThat(request).containsEntry("request_ref", ref).containsEntry("recipient_id", RECIPIENT)
                .containsEntry("clinic_id", CLINIC).containsEntry("kid", CLINIC_KEY.kid())
                .containsEntry("provider", "Dr. FAKE Provider").containsEntry("max_files", 3L)
                .containsEntry("max_bytes", 40L * 1024 * 1024).containsEntry("created_at", NOW)
                .containsEntry("expires_at", NOW + 7 * 86_400);
        assertThat(composed.signerKid()).isEqualTo(CLINIC_KEY.kid());
        assertThat(composed.maxFiles()).isEqualTo(3);
    }

    @Test
    @DisplayName("should refuse before signing what the app would refuse, naming the rule")
    void shouldRefuseBeforeSigning_whenTheAppWouldRefuse() {
        Device device = Device.fake();
        int[] signed = {0};
        var counting = new PortalMyCarlosSendCompactComposer(CLINIC_KEY, (bytes, kid) -> {
            signed[0]++;
            throw new java.io.IOException("must not be asked to sign");
        });
        var good = ask();
        Map<String, PortalUploadRequestComposer.Ask> refused = Map.of(
                "need_too_long", new PortalUploadRequestComposer.Ask(good.provider(), "x".repeat(513), good.why(), 3,
                        good.maxBytes(), NOW, NOW + 86_400),
                "why_empty", new PortalUploadRequestComposer.Ask(good.provider(), good.need(), " \n ", 3,
                        good.maxBytes(), NOW, NOW + 86_400),
                // A right-to-left override, built from its number so the source holds no such character.
                "why_forbidden_character", new PortalUploadRequestComposer.Ask(good.provider(), good.need(),
                        "FAKE " + (char) 0x202E + " reason", 3, good.maxBytes(), NOW, NOW + 86_400),
                "provider_forbidden_character", new PortalUploadRequestComposer.Ask("Dr.\nFAKE", good.need(),
                        good.why(), 3, good.maxBytes(), NOW, NOW + 86_400),
                "lifetime_too_long", new PortalUploadRequestComposer.Ask(good.provider(), good.need(), good.why(), 3,
                        good.maxBytes(), NOW, NOW + 30 * 86_400 + 1),
                "bad_lifetime", new PortalUploadRequestComposer.Ask(good.provider(), good.need(), good.why(), 3,
                        good.maxBytes(), NOW, NOW),
                "bad_limit", new PortalUploadRequestComposer.Ask(good.provider(), good.need(), good.why(), 11,
                        good.maxBytes(), NOW, NOW + 86_400));

        refused.forEach((reason, bad) -> assertThatThrownBy(() -> PortalUploadRequestComposer.compose(
                        PortalUploadRequestComposer.newRequestRef(), CLINIC, RECIPIENT, List.of(device.keys()), bad,
                        counting))
                .as(reason)
                .isInstanceOfSatisfying(PortalUploadRequestComposer.Refused.class, failure -> {
                    assertThat(failure.reason()).isEqualTo(reason);
                    // The words never ride in the exception.
                    assertThat(failure.getMessage()).doesNotContain("FAKE").doesNotContain("xxxx");
                }));
        assertThat(signed[0]).as("nothing refused was signed").isZero();
        // Control: the good request reaches the signer.
        assertThatThrownBy(() -> PortalUploadRequestComposer.compose(PortalUploadRequestComposer.newRequestRef(),
                        CLINIC, RECIPIENT, List.of(device.keys()), good, counting))
                .isInstanceOf(IllegalStateException.class);
        assertThat(signed[0]).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse no device, a device twice and a signature from another key")
    void shouldRefuse_withoutUsableDevicesOrAHonestSignature() {
        Device device = Device.fake();
        String ref = PortalUploadRequestComposer.newRequestRef();

        assertThatThrownBy(() -> PortalUploadRequestComposer.compose(ref, CLINIC, RECIPIENT, List.of(), ask(), signer()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PortalUploadRequestComposer.compose(ref, CLINIC, RECIPIENT,
                        List.of(device.keys(), device.keys()), ask(), signer()))
                .isInstanceOf(IllegalArgumentException.class);
        // A key store that signs with another key is caught here, not by every patient's app.
        KeyPair other = PortalMyCarlosKeyTestFixtures.pair();
        var wrongKey = new PortalMyCarlosSendCompactComposer(CLINIC_KEY, (bytes, kid) -> {
            try {
                Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
                signature.initSign(other.getPrivate());
                signature.update(bytes);
                return signature.sign();
            } catch (Exception failure) {
                throw new java.io.IOException(failure);
            }
        });
        assertThatThrownBy(() -> PortalUploadRequestComposer.compose(ref, CLINIC, RECIPIENT, List.of(device.keys()),
                        ask(), wrongKey))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should make references of 22 base64url characters that do not repeat")
    void shouldMakeOpaqueReferences_forNewRequests() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String ref = PortalUploadRequestComposer.newRequestRef();
            assertThat(ref).matches("[A-Za-z0-9_-]{22}");
            assertThat(seen.add(ref)).isTrue();
        }
    }
}
