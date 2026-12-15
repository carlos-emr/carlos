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
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.hpke.HPKE;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.X25519PublicKeyParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Opening a patient's message and recomputing its hash chain, against the shared mycarlos-send/1
 * fixture (issue #282): every nonce, AAD and head here is the fixture's own bytes.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendSealUnitTest {
    private static final JsonNode FIXTURE = fixture();
    private static final JsonNode IDS = FIXTURE.get("identifiers");
    private static final UUID MESSAGE = UUID.fromString(IDS.get("message_id").asText());
    private static final UUID OTHER_MESSAGE = UUID.fromString(IDS.get("other_message_id").asText());
    private static final UUID ATTACHMENT_A = UUID.fromString(IDS.get("attachment_a").asText());
    private static final UUID ATTACHMENT_B = UUID.fromString(IDS.get("attachment_b").asText());
    private static final String CLINIC = IDS.get("clinic_id").asText();
    private static final String RECIPIENT = IDS.get("recipient_id").asText();
    private static final String DEVICE = FIXTURE.at("/end_to_end/envelope/device_key_id").asText();
    private static final HexFormat HEX = HexFormat.of();

    private static JsonNode fixture() {
        try (var input = PortalMyCarlosSendSealUnitTest.class.getResourceAsStream("/mycarlos/send-contract-v1.json")) {
            if (input == null) {
                throw new IllegalStateException("shared send fixture is not installed");
            }
            return new ObjectMapper().readTree(input);
        } catch (IOException unreadable) {
            throw new IllegalStateException("shared send fixture is unreadable", unreadable);
        }
    }

    private static byte[] fixtureBytes(String pointer) {
        return HEX.parseHex(FIXTURE.at(pointer).asText());
    }

    private static List<byte[]> hashes(String field) {
        List<byte[]> out = new ArrayList<>();
        FIXTURE.get("chain").get(field).forEach(node -> out.add(HEX.parseHex(node.asText())));
        return out;
    }

    private static String caseHead(String name) {
        for (JsonNode c : FIXTURE.at("/chain/cases")) {
            if (name.equals(c.get("name").asText())) {
                return c.get("head").asText();
            }
        }
        throw new IllegalArgumentException("no chain case " + name);
    }

    /** The fixture's stand-in sealed envelope: 1,831 bytes of 0xE0. */
    private static byte[] fixtureEnvelopeSha256() {
        byte[] envelope = new byte[FIXTURE.at("/chain/envelope_ciphertext/size").asInt()];
        Arrays.fill(envelope, (byte) Integer.parseInt(FIXTURE.at("/chain/envelope_ciphertext/fill").asText().substring(2), 16));
        return PortalMyCarlosSendChain.sha256(envelope);
    }

    @Nested
    @DisplayName("nonces and AADs")
    class NoncesAndAads {
        @Test
        @DisplayName("should build the fixture's nonces for the envelope and for chunks")
        void shouldBuildTheFixtureNonces_forEnvelopeAndChunks() {
            assertThat(PortalMyCarlosSendSeal.envelopeNonce()).isEqualTo(fixtureBytes("/aead/envelope_nonce/hex"));
            assertThat(PortalMyCarlosSendSeal.chunkNonce(0, 0)).isEqualTo(fixtureBytes("/aead/chunk_nonce_a0_n0/hex"));
            assertThat(PortalMyCarlosSendSeal.chunkNonce(1, 2)).isEqualTo(fixtureBytes("/aead/chunk_nonce_a1_n2/hex"));
        }

        @Test
        @DisplayName("should build the fixture's envelope, chunk and key AADs byte for byte")
        void shouldBuildTheFixtureAads_byteForByte() {
            assertThat(PortalMyCarlosSendSeal.envelopeAad(MESSAGE, RECIPIENT, DEVICE, CLINIC))
                    .isEqualTo(fixtureBytes("/aead/envelope_aad/hex"));
            assertThat(PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_A, 1, 3))
                    .isEqualTo(fixtureBytes("/aead/chunk_aad_a0_n1/hex"));
            assertThat(PortalMyCarlosSendSeal.keyAad(MESSAGE, RECIPIENT, DEVICE, CLINIC, fixtureEnvelopeSha256()))
                    .isEqualTo(fixtureBytes("/aead/key_aad/hex"));
        }

        @Test
        @DisplayName("should refuse a chunk index outside its count")
        void shouldRefuse_forAnIndexOutsideTheCount() {
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_A, 3, 3))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_A, -1, 3))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("the hash chain")
    class Chain {
        @Test
        @DisplayName("should recompute both attachment heads and the message head of the fixture")
        void shouldRecomputeTheFixtureHeads_fromChunkHashes() {
            byte[] a = PortalMyCarlosSendChain.attachmentHead(MESSAGE, ATTACHMENT_A, hashes("attachment_a_chunk_sha256"));
            byte[] b = PortalMyCarlosSendChain.attachmentHead(MESSAGE, ATTACHMENT_B, hashes("attachment_b_chunk_sha256"));

            assertThat(HEX.formatHex(a)).isEqualTo(FIXTURE.at("/chain/base/attachment_a_head").asText());
            assertThat(HEX.formatHex(b)).isEqualTo(FIXTURE.at("/chain/base/attachment_b_head").asText());
            assertThat(HEX.formatHex(PortalMyCarlosSendChain.messageHead(MESSAGE, fixtureEnvelopeSha256(), List.of(a, b))))
                    .isEqualTo(FIXTURE.at("/chain/base/message_head").asText())
                    .isEqualTo(FIXTURE.at("/end_to_end/outer/chain_head").asText());
        }

        @Test
        @DisplayName("should give the fixture's heads for swapped, dropped and repeated chunks")
        void shouldGiveTheFixtureHeads_forReorderedChunks() {
            List<byte[]> c = hashes("attachment_a_chunk_sha256");

            assertThat(head(MESSAGE, ATTACHMENT_A, List.of(c.get(0), c.get(2), c.get(1))))
                    .isEqualTo(caseHead("chunks 1 and 2 swapped"));
            assertThat(head(MESSAGE, ATTACHMENT_A, List.of(c.get(0), c.get(1))))
                    .isEqualTo(caseHead("last chunk dropped (count 2)"));
            assertThat(head(MESSAGE, ATTACHMENT_A, List.of(c.get(0), c.get(0), c.get(1), c.get(2))))
                    .isEqualTo(caseHead("first chunk repeated"));
        }

        @Test
        @DisplayName("should give the fixture's heads for the same chunks moved to another message or attachment")
        void shouldGiveTheFixtureHeads_forMovedChunks() {
            List<byte[]> c = hashes("attachment_a_chunk_sha256");

            assertThat(head(OTHER_MESSAGE, ATTACHMENT_A, c)).isEqualTo(caseHead("the same chunks under another message_id"));
            assertThat(head(MESSAGE, ATTACHMENT_B, c)).isEqualTo(caseHead("the same chunks as another attachment"));
        }

        @Test
        @DisplayName("should give the fixture's message head for the attachments in the other order")
        void shouldGiveTheFixtureMessageHead_forAttachmentsReordered() {
            byte[] a = HEX.parseHex(FIXTURE.at("/chain/base/attachment_a_head").asText());
            byte[] b = HEX.parseHex(FIXTURE.at("/chain/base/attachment_b_head").asText());

            assertThat(HEX.formatHex(PortalMyCarlosSendChain.messageHead(MESSAGE, fixtureEnvelopeSha256(), List.of(b, a))))
                    .isEqualTo(caseHead("message head with the attachments in the other order"));
        }

        private String head(UUID message, UUID attachment, List<byte[]> chunks) {
            return HEX.formatHex(PortalMyCarlosSendChain.attachmentHead(message, attachment, chunks));
        }
    }

    @Nested
    @DisplayName("opening")
    class Opening {
        private final HPKE hpke = PortalMyCarlosDeliveryComposer.hpke();
        private final AsymmetricCipherKeyPair inbox = hpke.generatePrivateKey();
        private final byte[] inboxPrivate = ((X25519PrivateKeyParameters) inbox.getPrivate()).getEncoded();
        private final byte[] inboxPublic = ((X25519PublicKeyParameters) inbox.getPublic()).getEncoded();
        private final byte[] contentKey = HEX.parseHex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f");

        private byte[] sealKey(byte[] info, byte[] aad) throws Exception {
            var context = hpke.setupBaseS(hpke.deserializePublicKey(inboxPublic), info);
            byte[] ciphertext = context.seal(aad, contentKey);
            byte[] out = new byte[32 + ciphertext.length];
            System.arraycopy(context.getEncapsulation(), 0, out, 0, 32);
            System.arraycopy(ciphertext, 0, out, 32, ciphertext.length);
            return out;
        }

        private byte[] seal(byte[] nonce, byte[] aad, byte[] plain) throws GeneralSecurityException {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(contentKey, "ChaCha20"), new IvParameterSpec(nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(plain);
        }

        private byte[] keyAad() {
            return PortalMyCarlosSendSeal.keyAad(MESSAGE, RECIPIENT, DEVICE, CLINIC, fixtureEnvelopeSha256());
        }

        @Test
        @DisplayName("should open the content key sealed to the inbox key for this message")
        void shouldOpenTheContentKey_forThisMessage() throws Exception {
            byte[] sealed = sealKey(PortalMyCarlosSendSeal.KEY_INFO_TEXT.getBytes(StandardCharsets.US_ASCII), keyAad());

            assertThat(sealed).hasSize(PortalMyCarlosSendSeal.SEALED_KEY_BYTES);
            assertThat(PortalMyCarlosSendSeal.openContentKey(sealed, inboxPrivate, inboxPublic, keyAad())).isEqualTo(contentKey);
        }

        @Test
        @DisplayName("should not open a content key bound to another envelope, sealed for requests, or to another key")
        void shouldNotOpenTheContentKey_whenAnythingDiffers() throws Exception {
            byte[] info = PortalMyCarlosSendSeal.KEY_INFO_TEXT.getBytes(StandardCharsets.US_ASCII);
            byte[] sealed = sealKey(info, keyAad());
            byte[] otherEnvelope = PortalMyCarlosSendSeal.keyAad(MESSAGE, RECIPIENT, DEVICE, CLINIC, new byte[32]);
            byte[] otherPrivate = ((X25519PrivateKeyParameters) hpke.generatePrivateKey().getPrivate()).getEncoded();
            byte[] damaged = sealed.clone();
            damaged[40] ^= 1;

            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openContentKey(sealed, inboxPrivate, inboxPublic, otherEnvelope))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openContentKey(
                    sealKey(PortalMyCarlosSendContract.REQUEST_SEAL_INFO, keyAad()), inboxPrivate, inboxPublic, keyAad()))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openContentKey(sealed, otherPrivate, inboxPublic, keyAad()))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openContentKey(damaged, inboxPrivate, inboxPublic, keyAad()))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openContentKey(Arrays.copyOf(sealed, 79), inboxPrivate, inboxPublic,
                    keyAad())).isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
        }

        @Test
        @DisplayName("should open the envelope and a chunk in their own places only")
        void shouldOpenEachPart_onlyInItsOwnPlace() throws Exception {
            byte[] envelopeAad = PortalMyCarlosSendSeal.envelopeAad(MESSAGE, RECIPIENT, DEVICE, CLINIC);
            byte[] compact = "FAKEpayload.FAKEsignature".getBytes(StandardCharsets.US_ASCII);
            byte[] sealedEnvelope = seal(PortalMyCarlosSendSeal.envelopeNonce(), envelopeAad, compact);
            byte[] chunkAad = PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_A, 1, 3);
            byte[] chunk = "FAKE chunk bytes".getBytes(StandardCharsets.US_ASCII);
            byte[] sealedChunk = seal(PortalMyCarlosSendSeal.chunkNonce(0, 1), chunkAad, chunk);

            assertThat(PortalMyCarlosSendSeal.openEnvelope(contentKey, sealedEnvelope, envelopeAad)).isEqualTo(compact);
            assertThat(PortalMyCarlosSendSeal.openChunk(contentKey, 0, 1, chunkAad, sealedChunk)).isEqualTo(chunk);

            // Moved to another index, another attachment, another message, or served as the envelope.
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openChunk(contentKey, 0, 2,
                    PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_A, 2, 3), sealedChunk))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openChunk(contentKey, 1, 1,
                    PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_B, 1, 3), sealedChunk))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openChunk(contentKey, 0, 1,
                    PortalMyCarlosSendSeal.chunkAad(OTHER_MESSAGE, ATTACHMENT_A, 1, 3), sealedChunk))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openChunk(contentKey, 0, 1,
                    PortalMyCarlosSendSeal.chunkAad(MESSAGE, ATTACHMENT_A, 1, 2), sealedChunk))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openEnvelope(contentKey, sealedChunk, envelopeAad))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
            assertThatThrownBy(() -> PortalMyCarlosSendSeal.openEnvelope(contentKey, sealedEnvelope,
                    PortalMyCarlosSendSeal.envelopeAad(MESSAGE, RECIPIENT, DEVICE, "clinic-FAKE0002")))
                    .isInstanceOf(PortalMyCarlosSendSeal.NotOpened.class);
        }

        @Test
        @DisplayName("should say nothing about why a part did not open")
        void shouldCarryNoDetail_whenAPartDoesNotOpen() {
            PortalMyCarlosSendSeal.NotOpened notOpened = new PortalMyCarlosSendSeal.NotOpened();

            assertThat(notOpened.getMessage()).isEqualTo("not opened");
            assertThat(notOpened.getCause()).isNull();
            assertThat(notOpened.getStackTrace()).isEmpty();
        }
    }
}
