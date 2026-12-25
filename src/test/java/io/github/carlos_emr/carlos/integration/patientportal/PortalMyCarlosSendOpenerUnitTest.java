/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Device;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Result;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendOpener.Stage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.hpke.HPKE;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.X25519PublicKeyParameters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Opening and checking a claimed message (issue #282), end to end: a FAKE sender here seals a whole message
 * the way the app does (the content key sealed to the inbox key, the device-signed envelope, the files in
 * 4 MiB chunks with their chain heads), and each case breaks one thing.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendOpenerUnitTest {
    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final String DEVICE_KID = "FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekey";
    private static final String INBOX_KID = "inbox-FAKE-1";
    private static final String REQUEST_REF = "FAKErequestrefFAKEref0";
    private static final int CHUNK = (int) PortalMyCarlosSendEnvelope.CHUNK_PLAIN_MAX;
    private static final long NOW = 1_792_451_000L;
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};

    @TempDir
    Path dir;

    private final HPKE hpke = PortalMyCarlosDeliveryComposer.hpke();
    private final AsymmetricCipherKeyPair inbox = hpke.generatePrivateKey();
    private final byte[] inboxPrivate = ((X25519PrivateKeyParameters) inbox.getPrivate()).getEncoded();
    private final byte[] inboxPublic = ((X25519PublicKeyParameters) inbox.getPublic()).getEncoded();
    private KeyPair device;
    private PortalMyCarlosSendQuarantine quarantine;
    private boolean revoked;
    private Optional<Device> accepted;
    private final List<String> gated = new ArrayList<>();
    private String gateAnswer;
    private final PortalMyCarlosSendOpener.Gate gate = (envelope, device) -> {
        gated.add(envelope.get("message_id") + " " + device.demographicNo());
        return gateAnswer;
    };

    @BeforeEach
    void setUp() throws Exception {
        device = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Path documents = Files.createDirectories(dir.resolve("documents"));
        quarantine = new PortalMyCarlosSendQuarantine(dir.resolve("quarantine").toFile(), documents.toFile());
        revoked = false;
        accepted = Optional.of(new Device(3, 7, RECIPIENT, raw(device)));
        gated.clear();
        gateAnswer = null;
    }

    private static byte[] raw(KeyPair pair) {
        byte[] spki = pair.getPublic().getEncoded();
        return Arrays.copyOfRange(spki, spki.length - 32, spki.length);
    }

    /** A FAKE PNG of {@code size} bytes: the signature, then FAKE filler. */
    private static byte[] png(int size) {
        byte[] out = new byte[size];
        Arrays.fill(out, (byte) 'F');
        System.arraycopy(PNG_SIGNATURE, 0, out, 0, PNG_SIGNATURE.length);
        return out;
    }

    /** One file to send. */
    private record Plain(String name, String mediaType, byte[] bytes) {}

    /** A whole sealed message, every part of which a case may change before opening. */
    private final class Sent {
        final UUID messageId = UUID.randomUUID();
        final byte[] contentKey = new byte[32];
        Map<String, Object> envelope;
        Map<String, Object> outer;
        byte[] sealedEnvelope;
        final Map<String, byte[]> chunks = new HashMap<>();

        Sent(List<Plain> files) throws Exception {
            RANDOM.nextBytes(contentKey);
            List<Object> described = new ArrayList<>();
            List<Object> visible = new ArrayList<>();
            List<byte[]> heads = new ArrayList<>();
            long sealedTotal = 0;
            long chunkTotal = 0;
            for (int position = 0; position < files.size(); position++) {
                Plain file = files.get(position);
                UUID attachmentId = UUID.randomUUID();
                int count = Math.max(1, (file.bytes().length + CHUNK - 1) / CHUNK);
                List<byte[]> hashes = new ArrayList<>();
                long sealedSize = 0;
                for (int index = 0; index < count; index++) {
                    byte[] plain = Arrays.copyOfRange(file.bytes(), index * CHUNK,
                            Math.min(file.bytes().length, (index + 1) * CHUNK));
                    byte[] sealed = seal(PortalMyCarlosSendSeal.chunkNonce(position, index),
                            PortalMyCarlosSendSeal.chunkAad(messageId, attachmentId, index, count), plain);
                    chunks.put(position + "/" + index, sealed);
                    hashes.add(PortalMyCarlosSendChain.sha256(sealed));
                    sealedSize += sealed.length;
                }
                byte[] head = PortalMyCarlosSendChain.attachmentHead(messageId, attachmentId, hashes);
                heads.add(head);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("attachment_id", attachmentId.toString());
                item.put("chain_head", HEX.formatHex(head));
                item.put("chunk_count", (long) count);
                item.put("chunk_size", (long) CHUNK);
                item.put("media_type", file.mediaType());
                item.put("name", file.name());
                item.put("provenance", Map.of("kind", "patient-original"));
                item.put("sha256", HEX.formatHex(PortalMyCarlosSendChain.sha256(file.bytes())));
                item.put("size", (long) file.bytes().length);
                described.add(item);
                Map<String, Object> seen = new LinkedHashMap<>();
                seen.put("attachment_id", attachmentId.toString());
                seen.put("chain_head", HEX.formatHex(head));
                seen.put("chunk_count", (long) count);
                seen.put("index", (long) position);
                seen.put("size", sealedSize);
                visible.add(seen);
                sealedTotal += sealedSize;
                chunkTotal += count;
            }
            envelope = new LinkedHashMap<>();
            envelope.put("attachments", described);
            envelope.put("body", "FAKE message body for the test");
            envelope.put("clinic_id", CLINIC);
            envelope.put("conversation_id", messageId.toString());
            envelope.put("created_at", NOW - 60);
            envelope.put("device_key_id", DEVICE_KID);
            envelope.put("expires_at", NOW + 86_400);
            envelope.put("in_reply_to", null);
            envelope.put("message_id", messageId.toString());
            envelope.put("recipient_id", RECIPIENT);
            envelope.put("request_ref", REQUEST_REF);
            envelope.put("typ", PortalMyCarlosSendEnvelope.TYPE);
            envelope.put("v", 1L);
            sealEnvelope(device);
            outer = new LinkedHashMap<>();
            outer.put("attachment_count", (long) files.size());
            outer.put("attachments", visible);
            outer.put("chain_head", HEX.formatHex(PortalMyCarlosSendChain.messageHead(messageId,
                    PortalMyCarlosSendChain.sha256(sealedEnvelope), heads)));
            outer.put("chunk_total", chunkTotal);
            outer.put("clinic_id", CLINIC);
            outer.put("created_at", NOW - 60);
            outer.put("device_key_id", DEVICE_KID);
            outer.put("envelope_sha256", HEX.formatHex(PortalMyCarlosSendChain.sha256(sealedEnvelope)));
            outer.put("envelope_size", (long) sealedEnvelope.length);
            outer.put("expires_at", NOW + 86_400);
            outer.put("kind", files.isEmpty() ? "message" : "documents");
            outer.put("message_id", messageId.toString());
            outer.put("recipient_id", RECIPIENT);
            outer.put("request_ref", REQUEST_REF);
            outer.put("sealed_key", PortalMyCarlosSendJson.base64Url(sealKey()));
            outer.put("sealed_key_kid", INBOX_KID);
            outer.put("total_size", sealedEnvelope.length + sealedTotal);
            outer.put("typ", PortalMyCarlosSendOuter.TYPE);
            outer.put("v", 1L);
        }

        /** Signs the envelope as {@code signer} and seals it; the outer record is not changed. */
        void sealEnvelope(KeyPair signer) throws Exception {
            sealEnvelope(PortalMyCarlosSendJson.canonical(envelope), signer);
        }

        void sealEnvelope(byte[] payload, KeyPair signer) throws Exception {
            Signature sign = Signature.getInstance("Ed25519");
            sign.initSign(signer.getPrivate());
            sign.update(PortalMyCarlosSendContract.SignedObject.ENVELOPE.signingInput(payload));
            byte[] compact = (PortalMyCarlosSendJson.base64Url(payload) + "."
                    + PortalMyCarlosSendJson.base64Url(sign.sign())).getBytes(StandardCharsets.US_ASCII);
            sealedEnvelope = seal(PortalMyCarlosSendSeal.envelopeNonce(),
                    PortalMyCarlosSendSeal.envelopeAad(messageId, RECIPIENT, DEVICE_KID, CLINIC), compact);
        }

        /** Re-seals the envelope and refreshes what the outer record says of it (its size, hash, key and head). */
        void resealEnvelope(KeyPair signer) throws Exception {
            sealEnvelope(signer);
            refreshOuter();
        }

        void refreshOuter() throws Exception {
            byte[] sha = PortalMyCarlosSendChain.sha256(sealedEnvelope);
            long previous = (Long) outer.get("envelope_size");
            outer.put("envelope_sha256", HEX.formatHex(sha));
            outer.put("envelope_size", (long) sealedEnvelope.length);
            outer.put("total_size", (Long) outer.get("total_size") - previous + sealedEnvelope.length);
            outer.put("sealed_key", PortalMyCarlosSendJson.base64Url(sealKey()));
            List<byte[]> heads = new ArrayList<>();
            for (Object item : (List<?>) envelope.get("attachments")) {
                heads.add(HEX.parseHex((String) ((Map<?, ?>) item).get("chain_head")));
            }
            outer.put("chain_head", HEX.formatHex(PortalMyCarlosSendChain.messageHead(messageId, sha, heads)));
        }

        byte[] sealKey() throws Exception {
            var context = hpke.setupBaseS(hpke.deserializePublicKey(inboxPublic),
                    PortalMyCarlosSendSeal.KEY_INFO_TEXT.getBytes(StandardCharsets.US_ASCII));
            byte[] aad = PortalMyCarlosSendSeal.keyAad(messageId, RECIPIENT, DEVICE_KID, CLINIC,
                    PortalMyCarlosSendChain.sha256(sealedEnvelope));
            byte[] ciphertext = context.seal(aad, contentKey);
            byte[] out = new byte[32 + ciphertext.length];
            System.arraycopy(context.getEncapsulation(), 0, out, 0, 32);
            System.arraycopy(ciphertext, 0, out, 32, ciphertext.length);
            return out;
        }

        byte[] seal(byte[] nonce, byte[] aad, byte[] plain) throws Exception {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(contentKey, "ChaCha20"), new IvParameterSpec(nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(plain);
        }

        /** Declares another plaintext size for a file, in the envelope and (as its sealed size) in the outer record. */
        @SuppressWarnings("unchecked")
        void declareSize(int position, long size) {
            described(position).put("size", size);
            Map<String, Object> seen = (Map<String, Object>) ((List<Object>) outer.get("attachments")).get(position);
            long before = (Long) seen.get("size");
            long after = PortalMyCarlosSendEnvelope.sealedSize(size);
            seen.put("size", after);
            outer.put("total_size", (Long) outer.get("total_size") - before + after);
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> described(int position) {
            return (Map<String, Object>) ((List<Object>) envelope.get("attachments")).get(position);
        }

        Result open() throws IOException {
            PortalMyCarlosSendOpener.Parts parts = new PortalMyCarlosSendOpener.Parts() {
                @Override
                public byte[] envelope() {
                    return sealedEnvelope.clone();
                }

                @Override
                public byte[] chunk(int position, long index) throws IOException {
                    byte[] chunk = chunks.get(position + "/" + index);
                    if (chunk == null) {
                        throw new IOException("FAKE part missing");
                    }
                    return chunk.clone();
                }
            };
            PortalMyCarlosSendOpener.InboxKeys keys = new PortalMyCarlosSendOpener.InboxKeys() {
                @Override
                public byte[] privateKey(String kid) {
                    return INBOX_KID.equals(kid) ? inboxPrivate.clone() : null;
                }

                @Override
                public byte[] publicKey(String kid) {
                    return INBOX_KID.equals(kid) ? inboxPublic.clone() : null;
                }

                @Override
                public boolean revoked(String kid) {
                    return revoked;
                }
            };
            return PortalMyCarlosSendOpener.open(outer, CLINIC, PortalMyCarlosSendEnvelope.PHASE1, false, NOW, parts,
                    keys, kid -> DEVICE_KID.equals(kid) ? accepted : Optional.empty(), gate, quarantine);
        }
    }

    private Sent twoFiles() throws Exception {
        return new Sent(List.of(new Plain("scan-1.png", "image/png", png(CHUNK + 1000)),
                new Plain("scan-2.png", "image/png", png(2000))));
    }

    private long quarantined() throws IOException {
        try (Stream<Path> files = Files.list(dir.resolve("quarantine"))) {
            return files.count();
        }
    }

    @Test
    @DisplayName("should open a whole message into quarantine, every file byte for byte")
    void shouldOpenAWholeMessage_intoQuarantine() throws Exception {
        Sent sent = twoFiles();

        Result result = sent.open();

        assertThat(result.reason()).isNull();
        assertThat(result.stage()).isEqualTo(Stage.OPENED);
        assertThat(result.device().demographicNo()).isEqualTo(7);
        assertThat(result.envelope().get("body")).isEqualTo("FAKE message body for the test");
        assertThat(result.files()).hasSize(2);
        for (int i = 0; i < 2; i++) {
            var file = result.files().get(i);
            assertThat(file.attachmentId().toString()).isEqualTo(sent.described(i).get("attachment_id"));
            assertThat(file.mediaType()).isEqualTo("image/png");
            assertThat(HEX.formatHex(file.sha256())).isEqualTo(sent.described(i).get("sha256"));
            try (var in = quarantine.open(file.token())) {
                assertThat(HEX.formatHex(PortalMyCarlosSendChain.sha256(in.readAllBytes())))
                        .isEqualTo(sent.described(i).get("sha256"));
            }
        }
        assertThat(quarantined()).isEqualTo(2);
    }

    @Test
    @DisplayName("should open a message with no files")
    void shouldOpenAMessage_withNoFiles() throws Exception {
        Result result = new Sent(List.of()).open();

        assertThat(result.stage()).isEqualTo(Stage.OPENED);
        assertThat(result.files()).isEmpty();
    }

    private void assertRefused(Sent sent, Stage stage, String reason) throws IOException {
        Result result = sent.open();
        assertThat(result.reason()).as("reason").isEqualTo(reason);
        assertThat(result.stage()).as("stage").isEqualTo(stage);
        if (stage.authenticated()) {
            // After the signature verified, the refusal names the device (and, from the pairing on, the
            // signed envelope) so it can be recorded against the patient.
            assertThat(result.device()).as("device").isNotNull();
            assertThat(result.device().demographicNo()).isEqualTo(7);
            assertThat(result.outer()).as("outer").isNotNull();
            assertThat(result.envelope()).as("envelope").matches(e -> stage == Stage.ENVELOPE ? e == null : e != null);
        } else {
            assertThat(result.device()).as("device").isNull();
            assertThat(result.outer()).as("outer").isNull();
            assertThat(result.envelope()).as("envelope").isNull();
        }
        assertThat(result.files()).isEmpty();
        assertThat(quarantined()).as("nothing left in quarantine").isZero();
    }

    @Test
    @DisplayName("should refuse at the outer record before opening anything")
    void shouldRefuse_atTheOuterRecord() throws Exception {
        Sent sent = twoFiles();
        sent.outer.put("created_at", NOW + 3600);
        assertRefused(sent, Stage.OUTER, "bad_time");

        Sent other = twoFiles();
        other.outer.put("clinic_id", "clinic-FAKE0002");
        assertRefused(other, Stage.OUTER, "clinic_mismatch");
    }

    @Test
    @DisplayName("should refuse a revoked or unknown sealing key, a changed envelope and a key that will not open")
    void shouldRefuse_atOpening() throws Exception {
        Sent sent = twoFiles();
        revoked = true;
        assertRefused(sent, Stage.OPENING, "key_revoked");
        revoked = false;

        sent.outer.put("sealed_key_kid", "inbox-FAKE-9");
        assertRefused(sent, Stage.OPENING, "key_not_held");

        Sent changed = twoFiles();
        changed.sealedEnvelope[10] ^= 1;
        assertRefused(changed, Stage.OPENING, "envelope_hash");

        Sent wrongKey = twoFiles();
        byte[] key = PortalMyCarlosSendJson.base64UrlDecode((String) wrongKey.outer.get("sealed_key"));
        key[40] ^= 1;
        wrongKey.outer.put("sealed_key", PortalMyCarlosSendJson.base64Url(key));
        assertRefused(wrongKey, Stage.OPENING, "not_opened");
    }

    @Test
    @DisplayName("should refuse a device that is not accepted, or is another patient's, or a signature by another key")
    void shouldRefuse_atTheSignature() throws Exception {
        Sent sent = twoFiles();
        accepted = Optional.empty();
        assertRefused(sent, Stage.SIGNATURE, "device_not_accepted");

        accepted = Optional.of(new Device(3, 8, "rcp-FAKE0002bbbbbbbbbbbb", raw(device)));
        assertRefused(sent, Stage.SIGNATURE, "device_not_accepted");

        accepted = Optional.of(new Device(3, 7, RECIPIENT, raw(device)));
        Sent forged = twoFiles();
        forged.resealEnvelope(KeyPairGenerator.getInstance("Ed25519").generateKeyPair());
        assertRefused(forged, Stage.SIGNATURE, "bad_signature");
    }

    @Test
    @DisplayName("should refuse a signed envelope with a bad field, as authenticated")
    void shouldRefuse_atTheSignedEnvelope() throws Exception {
        Sent sent = twoFiles();
        sent.envelope.put("conversation_id", UUID.randomUUID().toString());
        sent.resealEnvelope(device);

        Result result = sent.open();
        assertThat(result.reason()).isEqualTo("bad_conversation");
        assertThat(result.stage()).isEqualTo(Stage.ENVELOPE);
        assertThat(result.stage().authenticated()).isTrue();
        assertThat(Stage.SIGNATURE.authenticated()).isFalse();
        // Authenticated: the device and outer record come back to record it against; the envelope was refused.
        assertThat(result.device().demographicNo()).isEqualTo(7);
        assertThat(result.outer()).isNotNull();
        assertThat(result.envelope()).isNull();
        assertThatThrownBy(() -> Result.refusedAuthenticated(Stage.SIGNATURE, "bad_signature", Map.of(), null,
                result.device())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Result.refusedAuthenticated(Stage.OPENED, "x", Map.of(), null, result.device()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse when the outer record and the signed envelope disagree")
    void shouldRefuse_whenThePairDisagrees() throws Exception {
        Sent sent = twoFiles();
        sent.outer.put("request_ref", "FAKErequestrefOTHER000");
        assertRefused(sent, Stage.PAIR, "pair_request_ref");
    }

    @Test
    @DisplayName("should ask the caller's gate once, after the pairing, with the signed envelope and the device")
    void shouldAskTheGate_afterThePairing() throws Exception {
        Sent sent = twoFiles();

        Result opened = sent.open();
        assertThat(opened.stage()).isEqualTo(Stage.OPENED);
        assertThat(gated).containsExactly(sent.messageId + " 7");
        for (var file : opened.files()) {
            quarantine.delete(file.token());
        }

        gated.clear();
        Sent unpaired = twoFiles();
        unpaired.outer.put("request_ref", "FAKErequestrefOTHER000");
        assertRefused(unpaired, Stage.PAIR, "pair_request_ref");
        assertThat(gated).as("a pairing fault comes first").isEmpty();
    }

    @Test
    @DisplayName("should refuse as the gate says, authenticated, before any file is opened")
    void shouldRefuse_asTheGateSays() throws Exception {
        Sent sent = twoFiles();
        sent.chunks.get("0/0")[5] ^= 1;
        gateAnswer = "request_closed";

        Result result = sent.open();

        assertThat(result.reason()).as("the request comes before the files' faults").isEqualTo("request_closed");
        assertThat(result.stage()).isEqualTo(Stage.REQUEST);
        assertThat(result.stage().authenticated()).isTrue();
        assertThat(result.files()).isEmpty();
        assertThat(quarantined()).isZero();
        // The signed envelope comes back, so the caller can see which request it answered.
        assertThat(result.envelope()).isNotNull();
        assertThat(result.envelope().get("body")).isEqualTo("FAKE message body for the test");
        assertThat(result.device().demographicNo()).isEqualTo(7);
    }

    @Test
    @DisplayName("should refuse a chunk that will not open, or a chain the chunks do not make")
    void shouldRefuse_forDamagedChunks() throws Exception {
        Sent sent = twoFiles();
        sent.chunks.get("0/1")[5] ^= 1;
        assertRefused(sent, Stage.CONTENT, "not_opened");

        // Swapping the two files' chunk order inside one attachment: each chunk is bound to its own index.
        Sent swapped = new Sent(List.of(new Plain("a.png", "image/png", png(2 * CHUNK))));
        byte[] first = swapped.chunks.get("0/0");
        swapped.chunks.put("0/0", swapped.chunks.get("0/1"));
        swapped.chunks.put("0/1", first);
        assertRefused(swapped, Stage.CONTENT, "not_opened");
    }

    @Test
    @DisplayName("should refuse when the signed chain head is not what the chunks make")
    void shouldRefuse_whenTheChainDiffers() throws Exception {
        Sent sent = twoFiles();
        String head = "ab".repeat(32);
        sent.described(1).put("chain_head", head);
        ((Map<String, Object>) ((List<?>) sent.outer.get("attachments")).get(1)).put("chain_head", head);
        sent.resealEnvelope(device);
        assertRefused(sent, Stage.CONTENT, "chain_mismatch");

        Sent wrongMessageHead = twoFiles();
        wrongMessageHead.outer.put("chain_head", "cd".repeat(32));
        assertRefused(wrongMessageHead, Stage.CONTENT, "chain_mismatch");
    }

    @Test
    @DisplayName("should refuse a signed attachment head the chunks do not make, even when the message head matches them")
    void shouldRefuse_whenOnlyTheSignedAttachmentHeadDiffers() throws Exception {
        Sent sent = twoFiles();
        String realHead = (String) sent.described(1).get("chain_head");
        String head = "ab".repeat(32);
        sent.described(1).put("chain_head", head);
        ((Map<String, Object>) ((List<?>) sent.outer.get("attachments")).get(1)).put("chain_head", head);
        sent.resealEnvelope(device);
        // The outer record's message head (which the device does not sign) is made from the real chunks.
        List<byte[]> realHeads = List.of(HEX.parseHex((String) sent.described(0).get("chain_head")), HEX.parseHex(realHead));
        sent.outer.put("chain_head", HEX.formatHex(PortalMyCarlosSendChain.messageHead(sent.messageId,
                PortalMyCarlosSendChain.sha256(sent.sealedEnvelope), realHeads)));

        assertRefused(sent, Stage.CONTENT, "chain_mismatch");
    }
    @Test
    @DisplayName("should refuse when a file's size or SHA-256 is not what the device signed")
    void shouldRefuse_whenASizeOrHashDiffers() throws Exception {
        Sent sent = twoFiles();
        sent.described(1).put("sha256", "ef".repeat(32));
        sent.resealEnvelope(device);
        assertRefused(sent, Stage.CONTENT, "hash_mismatch");

        // The chunks hold more than the device declared: the quarantine stops at the declared size.
        Sent smaller = twoFiles();
        smaller.declareSize(1, 1999L);
        smaller.resealEnvelope(device);
        assertRefused(smaller, Stage.CONTENT, "hash_mismatch");

        // The chunks hold less: the sealed bytes fetched and the plaintext both fall short.
        Sent larger = twoFiles();
        larger.declareSize(1, 2001L);
        larger.resealEnvelope(device);
        assertRefused(larger, Stage.CONTENT, "hash_mismatch");
    }

    @Test
    @DisplayName("should refuse a file whose content is not its declared type, or holds active content")
    void shouldRefuse_forTypeAndActiveContent() throws Exception {
        Sent sent = new Sent(List.of(new Plain("a.png", "image/png", png(500)),
                new Plain("b.png", "image/png", "%PDF-1.4 FAKE not a picture".getBytes(StandardCharsets.US_ASCII))));
        assertRefused(sent, Stage.CONTENT, "type_not_allowed");
    }

    @Test
    @DisplayName("should leave a part the portal cannot serve to a later try, keeping nothing")
    void shouldThrow_whenAPartCannotBeFetched() throws Exception {
        Sent sent = twoFiles();
        sent.chunks.remove("1/0");

        assertThatThrownBy(sent::open).isInstanceOf(IOException.class);
        assertThat(quarantined()).isZero();
    }

    @Test
    @DisplayName("should check the chain before the sizes and hashes")
    void shouldCheckTheChain_beforeTheHashes() throws Exception {
        Sent sent = twoFiles();
        Consumer<Map<String, Object>> both = item -> {
            item.put("sha256", "ef".repeat(32));
            item.put("chain_head", "ab".repeat(32));
        };
        both.accept(sent.described(0));
        ((Map<String, Object>) ((List<?>) sent.outer.get("attachments")).get(0)).put("chain_head", "ab".repeat(32));
        sent.resealEnvelope(device);
        assertRefused(sent, Stage.CONTENT, "chain_mismatch");
    }
}
