/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The hash chain of mycarlos-send/1 (issue #282; the contract's "The hash chain"), recomputed by CARLOS
 * from the sealed parts it fetched. The portal recomputes the same heads, which finds damage and loss
 * in transit; it cannot protect against the portal itself. That is this check: after the envelope is
 * opened and its device signature verified, the heads the <em>signed</em> envelope names must equal the
 * ones computed here, or the message is refused ({@code chain_mismatch}).
 *
 * <ul>
 *   <li>start: {@code sha256(frame("mycarlos-send/1 chain-start", message_id16, attachment_id16, count8))}</li>
 *   <li>link: {@code sha256(frame("mycarlos-send/1 chain-link", previous32, index8, sha256(sealed_chunk)))}</li>
 *   <li>an attachment's head is the link after its last chunk</li>
 *   <li>message: {@code sha256(frame("mycarlos-send/1 message", message_id16, sha256(sealed_envelope),
 *       head_0, head_1, ...))}</li>
 * </ul>
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendChain {
    private static final byte[] START = ascii("mycarlos-send/1 chain-start");
    private static final byte[] LINK = ascii("mycarlos-send/1 chain-link");
    private static final byte[] MESSAGE = ascii("mycarlos-send/1 message");

    private PortalMyCarlosSendChain() {}

    /**
     * The head of one attachment's chain.
     *
     * @param chunkSha256 the SHA-256 of each sealed chunk, in order (at least one)
     */
    static byte[] attachmentHead(UUID messageId, UUID attachmentId, List<byte[]> chunkSha256) {
        Objects.requireNonNull(chunkSha256, "chunkSha256");
        if (chunkSha256.isEmpty()) {
            throw new IllegalArgumentException("an attachment has at least one chunk");
        }
        byte[] link = sha256(PortalMyCarlosSendJson.frame(START, uuid(messageId), uuid(attachmentId),
                eight(chunkSha256.size())));
        for (int i = 0; i < chunkSha256.size(); i++) {
            byte[] chunk = chunkSha256.get(i);
            if (chunk == null || chunk.length != 32) {
                throw new IllegalArgumentException("a chunk hash is 32 bytes");
            }
            link = sha256(PortalMyCarlosSendJson.frame(LINK, link, eight(i), chunk));
        }
        return link;
    }

    /**
     * The head of the whole message.
     *
     * @param envelopeSha256 the SHA-256 of the sealed envelope
     * @param attachmentHeads each attachment's head, in the envelope's order (none for a message without files)
     */
    static byte[] messageHead(UUID messageId, byte[] envelopeSha256, List<byte[]> attachmentHeads) {
        if (envelopeSha256 == null || envelopeSha256.length != 32) {
            throw new IllegalArgumentException("the envelope hash is 32 bytes");
        }
        List<byte[]> parts = new ArrayList<>();
        parts.add(MESSAGE);
        parts.add(uuid(messageId));
        parts.add(envelopeSha256);
        for (byte[] head : attachmentHeads) {
            if (head == null || head.length != 32) {
                throw new IllegalArgumentException("a head is 32 bytes");
            }
            parts.add(head);
        }
        return sha256(PortalMyCarlosSendJson.frame(parts.toArray(byte[][]::new)));
    }

    /** A UUID as its 16 bytes, most significant first. */
    static byte[] uuid(UUID id) {
        Objects.requireNonNull(id, "id");
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }

    static byte[] eight(long value) {
        return ByteBuffer.allocate(Long.BYTES).putLong(value).array();
    }

    static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
