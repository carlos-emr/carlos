/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.InvalidCipherTextException;
import org.bouncycastle.crypto.hpke.HPKE;

/**
 * Opening a message a patient sent through myCarlos (issue #282; the contract's "Sealing").
 *
 * <p>Each message has one random 32-byte content key, sealed to the clinic's inbox key with HPKE (base
 * mode, X25519, HKDF-SHA256, ChaCha20-Poly1305, info {@value #KEY_INFO_TEXT}) under {@link #keyAad}. The
 * envelope and every chunk are sealed with ChaCha20-Poly1305 under the content key, with a nonce from
 * the part's position and an AAD that binds the message, the attachment, the index and count and the
 * ids, so a part moved to another place or message does not open.
 *
 * <p>Every failure to open is the same {@link NotOpened}, which says nothing about why. Callers wipe
 * the content key ({@link Arrays#fill(byte[], byte)}) when they are done with it.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendSeal {
    static final String KEY_INFO_TEXT = "carlos-emr/mycarlos-send/v1";
    private static final byte[] KEY_INFO = KEY_INFO_TEXT.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] ENVELOPE = ascii("mycarlos-send/1 envelope");
    private static final byte[] CHUNK = ascii("mycarlos-send/1 chunk");
    private static final byte[] KEY = ascii("mycarlos-send/1 key");
    /** The envelope's position in the nonce: after every attachment. */
    private static final int ENVELOPE_POSITION = 0xFFFFFFFF;
    /** {@code enc} (32) + the sealed content key (32) + its tag (16). */
    static final int SEALED_KEY_BYTES = 80;
    static final int TAG_BYTES = 16;

    /** A part that does not open: wrong key, wrong place, or damaged. Deliberately without detail. */
    static final class NotOpened extends Exception {
        private static final long serialVersionUID = 1L;

        NotOpened() {
            super("not opened", null, false, false);
        }
    }

    private PortalMyCarlosSendSeal() {}

    /** The nonce of the envelope: {@code 0xFFFFFFFF}, then index 0. */
    static byte[] envelopeNonce() {
        return nonce(ENVELOPE_POSITION, 0);
    }

    /** The nonce of chunk {@code index} of attachment {@code position}. */
    static byte[] chunkNonce(int position, long index) {
        if (position < 0 || index < 0) {
            throw new IllegalArgumentException("a position and an index are not negative");
        }
        return nonce(position, index);
    }

    private static byte[] nonce(int position, long index) {
        return ByteBuffer.allocate(12).putInt(position).putLong(index).array();
    }

    /** {@code frame("mycarlos-send/1 envelope", message_id16, recipient_id, device_key_id, clinic_id)}. */
    static byte[] envelopeAad(UUID messageId, String recipientId, String deviceKeyId, String clinicId) {
        return PortalMyCarlosSendJson.frame(ENVELOPE, PortalMyCarlosSendChain.uuid(messageId), utf8(recipientId),
                utf8(deviceKeyId), utf8(clinicId));
    }

    /** {@code frame("mycarlos-send/1 chunk", message_id16, attachment_id16, index8, count8)}. */
    static byte[] chunkAad(UUID messageId, UUID attachmentId, long index, long count) {
        if (index < 0 || count <= index) {
            throw new IllegalArgumentException("the index is inside the count");
        }
        return PortalMyCarlosSendJson.frame(CHUNK, PortalMyCarlosSendChain.uuid(messageId),
                PortalMyCarlosSendChain.uuid(attachmentId), PortalMyCarlosSendChain.eight(index),
                PortalMyCarlosSendChain.eight(count));
    }

    /**
     * {@code frame("mycarlos-send/1 key", message_id16, recipient_id, device_key_id, clinic_id,
     * sha256(sealed envelope))}: the content key opens only for this message and this envelope.
     */
    static byte[] keyAad(UUID messageId, String recipientId, String deviceKeyId, String clinicId,
            byte[] sealedEnvelopeSha256) {
        if (sealedEnvelopeSha256 == null || sealedEnvelopeSha256.length != 32) {
            throw new IllegalArgumentException("the envelope hash is 32 bytes");
        }
        return PortalMyCarlosSendJson.frame(KEY, PortalMyCarlosSendChain.uuid(messageId), utf8(recipientId),
                utf8(deviceKeyId), utf8(clinicId), sealedEnvelopeSha256);
    }

    /**
     * Opens the message's content key with the clinic's inbox key.
     *
     * @param sealedKey {@code enc || ciphertext}, {@value #SEALED_KEY_BYTES} bytes
     * @param inboxPrivateKey the inbox key's 32-byte X25519 private key (not changed or kept)
     * @param inboxPublicKey its 32-byte public key
     * @param keyAad {@link #keyAad}
     * @return the 32-byte content key; the caller wipes it
     */
    static byte[] openContentKey(byte[] sealedKey, byte[] inboxPrivateKey, byte[] inboxPublicKey, byte[] keyAad)
            throws NotOpened {
        if (sealedKey == null || sealedKey.length != SEALED_KEY_BYTES || inboxPrivateKey == null
                || inboxPrivateKey.length != 32 || inboxPublicKey == null || inboxPublicKey.length != 32) {
            throw new NotOpened();
        }
        try {
            HPKE hpke = PortalMyCarlosDeliveryComposer.hpke();
            var recipient = hpke.deserializePrivateKey(inboxPrivateKey.clone(), inboxPublicKey.clone());
            var context = hpke.setupBaseR(Arrays.copyOfRange(sealedKey, 0, 32), recipient, KEY_INFO);
            byte[] contentKey = context.open(keyAad, Arrays.copyOfRange(sealedKey, 32, SEALED_KEY_BYTES));
            if (contentKey.length != 32) {
                Arrays.fill(contentKey, (byte) 0);
                throw new NotOpened();
            }
            return contentKey;
        } catch (InvalidCipherTextException | RuntimeException e) {
            throw new NotOpened();
        }
    }

    /** Opens the sealed envelope: the plaintext is the envelope's ASCII compact signed form. */
    static byte[] openEnvelope(byte[] contentKey, byte[] sealedEnvelope, byte[] envelopeAad) throws NotOpened {
        return open(contentKey, envelopeNonce(), envelopeAad, sealedEnvelope);
    }

    /** Opens one sealed chunk of attachment {@code position}. */
    static byte[] openChunk(byte[] contentKey, int position, long index, byte[] chunkAad, byte[] sealedChunk)
            throws NotOpened {
        return open(contentKey, chunkNonce(position, index), chunkAad, sealedChunk);
    }

    // FindSecBugs CIPHER_INTEGRITY: ChaCha20-Poly1305 is an AEAD cipher; the Poly1305 tag authenticates
    // the ciphertext and the AAD, and doFinal throws on a bad tag before any plaintext is returned.
    // The detector recognizes only AES/GCM as authenticated.
    @SuppressFBWarnings(value = "CIPHER_INTEGRITY", justification = "ChaCha20-Poly1305 is authenticated encryption (AEAD); doFinal rejects a bad Poly1305 tag; the detector knows only AES/GCM")
    private static byte[] open(byte[] contentKey, byte[] nonce, byte[] aad, byte[] sealed) throws NotOpened {
        Objects.requireNonNull(aad, "aad");
        if (contentKey == null || contentKey.length != 32 || sealed == null || sealed.length < TAG_BYTES) {
            throw new NotOpened();
        }
        try {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305"); // NOSONAR java:S5542 — ChaCha20-Poly1305 is AEAD, a stream cipher with no padding; doFinal rejects a bad Poly1305 tag
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(contentKey, "ChaCha20"), new IvParameterSpec(nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(sealed);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new NotOpened();
        }
    }

    private static byte[] utf8(String value) {
        return Objects.requireNonNull(value, "id").getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
