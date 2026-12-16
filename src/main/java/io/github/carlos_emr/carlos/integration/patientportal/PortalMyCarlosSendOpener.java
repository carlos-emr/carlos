/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Opens and checks one message a patient sent through myCarlos, as CARLOS claims it (issue #282; the
 * contract's "Adapter" order): the outer record, the sealing key, the sealed envelope against its declared
 * size and hash, the content key and the envelope, the sending device, the device's signature and the
 * envelope's fields, the pairing of the outer record with the signed envelope, and then every file. Each
 * file is opened chunk by chunk into the quarantine; then come its chain head, its sizes and SHA-256, its
 * type by content and active content.
 *
 * <p>The result names the stage a message failed at and the shared checks' own reason, never the signed
 * refusal: which refusal each reason becomes, and whether it closes the request, is decided once
 * elsewhere. Every stage at or after {@link Stage#ENVELOPE} has a verified device signature, which is what
 * lets a refusal close the request the envelope answers. A part the portal cannot serve is not a refusal: the
 * {@link IOException} reaches the caller, which leaves the message leased for a later try. On any failure
 * the files already in quarantine are deleted. Nothing here logs; the envelope holds the patient's words.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendOpener {
    /** How far a message got. */
    enum Stage {
        /** The outer record the portal held. */
        OUTER,
        /** The sealing key, the sealed envelope's size and hash, and opening it. */
        OPENING,
        /** The device and its signature: nothing the device said is trusted yet. */
        SIGNATURE,
        /** The signed envelope's fields: the device's signature verified. */
        ENVELOPE,
        /** The outer record against the signed envelope. */
        PAIR,
        /** The caller's gate: the request the message answers, and whether it was already seen. */
        REQUEST,
        /** The files: chunks, chain heads, sizes and hashes, types and active content. */
        CONTENT,
        /** Every check passed; the files wait in quarantine for the scanner. */
        OPENED;

        /** Whether the device's signature had verified by this stage. */
        boolean authenticated() {
            return compareTo(ENVELOPE) >= 0;
        }
    }

    /** The parts of one claimed message, as the portal serves them under its lease. */
    interface Parts {
        byte[] envelope() throws IOException;

        byte[] chunk(int position, long index) throws IOException;
    }

    /** The clinic's inbox keys, by key id. */
    interface InboxKeys {
        /** The 32-byte private key (a copy the caller wipes), or {@code null} for a key not held. */
        byte[] privateKey(String kid);

        /** The 32-byte public key, or {@code null} for a key not held. */
        byte[] publicKey(String kid);

        /** Whether CARLOS revoked this key; what was sealed to it is refused, never opened. */
        boolean revoked(String kid);
    }

    /**
     * The caller's checks of a signed, paired envelope before its files are opened: the request it answers
     * and whether it was already seen.
     */
    interface Gate {
        /** @return {@code null} to go on to the files, else the refusal reason */
        String check(Map<?, ?> envelope, Device device) throws IOException;
    }

    /** A device CARLOS accepted for a patient: only accepted devices are ever returned. */
    record Device(long id, int demographicNo, String recipientId, byte[] ed25519) {
        Device {
            ed25519 = ed25519.clone();
        }

        @Override
        public byte[] ed25519() {
            return ed25519.clone();
        }

        /** Compares the public key by its bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof Device that && id == that.id && demographicNo == that.demographicNo
                    && Objects.equals(recipientId, that.recipientId) && Arrays.equals(ed25519, that.ed25519);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(id, demographicNo, recipientId) + Arrays.hashCode(ed25519);
        }

        @Override
        public String toString() {
            return "Device[REDACTED]";
        }
    }

    /** The accepted-device table, by device key id: empty for a pending, removed or unknown device. */
    interface Devices {
        Optional<Device> accepted(String deviceKeyId);
    }

    /** One file opened into the quarantine. */
    record StoredFile(UUID attachmentId, String mediaType, long plainBytes, byte[] sha256, String token) {
        StoredFile {
            sha256 = sha256 == null ? null : sha256.clone();
        }

        @Override
        public byte[] sha256() {
            return sha256 == null ? null : sha256.clone();
        }

        /** Compares the digest by its bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof StoredFile that && plainBytes == that.plainBytes
                    && Objects.equals(attachmentId, that.attachmentId) && Objects.equals(mediaType, that.mediaType)
                    && Objects.equals(token, that.token) && Arrays.equals(sha256, that.sha256);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(attachmentId, mediaType, plainBytes, token) + Arrays.hashCode(sha256);
        }

        @Override
        public String toString() {
            return "StoredFile[REDACTED]";
        }
    }

    /**
     * The outcome. {@code reason} is {@code null} only at {@link Stage#OPENED}, which carries the parsed
     * records, the device and the files. A failure before the signature verified carries nothing but its
     * stage and reason; an authenticated failure also carries what was verified (see
     * {@link #refusedAuthenticated}).
     */
    record Result(Stage stage, String reason, Map<?, ?> outer, Map<?, ?> envelope, Device device,
            List<StoredFile> files) {
        static Result refused(Stage stage, String reason) {
            return new Result(stage, Objects.requireNonNull(reason), null, null, null, List.of());
        }

        /**
         * A refusal after the device's signature verified: it carries the outer record, the device and (from
         * {@link Stage#PAIR} on) the signed envelope, so the caller can record the refusal against the
         * patient and apply the request-closing rule. No files: none are left in quarantine.
         */
        static Result refusedAuthenticated(Stage stage, String reason, Map<?, ?> outer, Map<?, ?> envelope,
                Device device) {
            if (!stage.authenticated() || stage == Stage.OPENED) {
                throw new IllegalArgumentException("not an authenticated refusal");
            }
            return new Result(stage, Objects.requireNonNull(reason), Objects.requireNonNull(outer), envelope,
                    Objects.requireNonNull(device), List.of());
        }

        @Override
        public String toString() {
            return reason == null ? "Opened[" + files.size() + " files]" : "Refused[" + stage + " " + reason + "]";
        }
    }

    private static final HexFormat HEX = HexFormat.of();

    private PortalMyCarlosSendOpener() {}

    /**
     * Opens and checks one claimed message.
     *
     * @param outer the outer record as parsed from the claim
     * @param clinicId this clinic's id
     * @param now Unix seconds
     * @param gate the request and already-seen checks, run after the pairing and before the files
     * @throws IOException when a part cannot be fetched or the quarantine cannot be written (not a refusal)
     */
    static Result open(Object outer, String clinicId, PortalMyCarlosSendEnvelope.Phase working, boolean anytime,
            long now, Parts parts, InboxKeys keys, Devices devices, Gate gate, PortalMyCarlosSendQuarantine quarantine)
            throws IOException {
        String reason = PortalMyCarlosSendOuter.check(outer, working, now, anytime);
        if (reason != null) {
            return Result.refused(Stage.OUTER, reason);
        }
        Map<?, ?> record = (Map<?, ?>) outer;
        if (!clinicId.equals(record.get("clinic_id"))) {
            return Result.refused(Stage.OUTER, "clinic_mismatch");
        }
        UUID messageId = UUID.fromString((String) record.get("message_id"));
        String recipientId = (String) record.get("recipient_id");
        String deviceKeyId = (String) record.get("device_key_id");
        String kid = (String) record.get("sealed_key_kid");
        if (keys.revoked(kid)) {
            return Result.refused(Stage.OPENING, "key_revoked");
        }
        byte[] inboxPrivate = keys.privateKey(kid);
        byte[] inboxPublic = keys.publicKey(kid);
        if (inboxPrivate == null || inboxPublic == null) {
            wipe(inboxPrivate);
            return Result.refused(Stage.OPENING, "key_not_held");
        }
        byte[] sealedEnvelope = parts.envelope();
        byte[] envelopeSha256 = PortalMyCarlosSendChain.sha256(sealedEnvelope);
        if (sealedEnvelope.length != number(record.get("envelope_size"))
                || !HEX.formatHex(envelopeSha256).equals(record.get("envelope_sha256"))) {
            wipe(inboxPrivate);
            return Result.refused(Stage.OPENING, "envelope_hash");
        }
        byte[] contentKey;
        byte[] compact;
        try {
            contentKey = PortalMyCarlosSendSeal.openContentKey(
                    PortalMyCarlosSendJson.base64UrlDecode((String) record.get("sealed_key")), inboxPrivate,
                    inboxPublic, PortalMyCarlosSendSeal.keyAad(messageId, recipientId, deviceKeyId, clinicId,
                            envelopeSha256));
        } catch (PortalMyCarlosSendSeal.NotOpened notOpened) {
            return Result.refused(Stage.OPENING, "not_opened");
        } finally {
            wipe(inboxPrivate);
        }
        try {
            try {
                compact = PortalMyCarlosSendSeal.openEnvelope(contentKey, sealedEnvelope,
                        PortalMyCarlosSendSeal.envelopeAad(messageId, recipientId, deviceKeyId, clinicId));
            } catch (PortalMyCarlosSendSeal.NotOpened notOpened) {
                return Result.refused(Stage.OPENING, "not_opened");
            }
            Optional<Device> found = devices.accepted(deviceKeyId);
            if (found.isEmpty() || !recipientId.equals(found.get().recipientId())) {
                return Result.refused(Stage.SIGNATURE, "device_not_accepted");
            }
            Device device = found.get();
            PortalMyCarlosSendEnvelope.Verified verified =
                    PortalMyCarlosSendEnvelope.verify(compact, device.ed25519(), working, anytime);
            if (verified.refused() != null) {
                boolean unsigned = "not_base64url".equals(verified.refused())
                        || "bad_signature".equals(verified.refused());
                return unsigned ? Result.refused(Stage.SIGNATURE, verified.refused())
                        : Result.refusedAuthenticated(Stage.ENVELOPE, verified.refused(), record, null, device);
            }
            Map<?, ?> envelope = verified.envelope();
            reason = PortalMyCarlosSendEnvelope.checkPair(record, envelope);
            if (reason != null) {
                return Result.refusedAuthenticated(Stage.PAIR, reason, record, envelope, device);
            }
            // The contract's adapter order puts the request and the already-seen checks here: after the
            // signature, the ids and the clock, before the chain heads, sizes, hashes and types.
            reason = gate.check(envelope, device);
            if (reason != null) {
                return Result.refusedAuthenticated(Stage.REQUEST, reason, record, envelope, device);
            }
            return openFiles(record, envelope, device, messageId, envelopeSha256, contentKey, working, parts,
                    quarantine);
        } finally {
            wipe(contentKey);
        }
    }

    /** One attachment as it was read: what was stored, and what was recomputed from the sealed chunks. */
    private record Read(StoredFile file, long sealedBytes, byte[] head) {
        /** Compares the head by its bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof Read that && sealedBytes == that.sealedBytes && Objects.equals(file, that.file)
                    && Arrays.equals(head, that.head);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(file, sealedBytes) + Arrays.hashCode(head);
        }

        @Override
        public String toString() {
            return "Read[REDACTED]";
        }
    }

    private static Result openFiles(Map<?, ?> outer, Map<?, ?> envelope, Device device, UUID messageId,
            byte[] envelopeSha256, byte[] contentKey, PortalMyCarlosSendEnvelope.Phase working, Parts parts,
            PortalMyCarlosSendQuarantine quarantine) throws IOException {
        List<?> described = (List<?>) envelope.get("attachments");
        List<Read> read = new ArrayList<>();
        boolean kept = false;
        try {
            for (int position = 0; position < described.size(); position++) {
                Map<?, ?> item = (Map<?, ?>) described.get(position);
                try {
                    read.add(readAttachment(item, position, messageId, contentKey, parts, quarantine));
                } catch (Refused refused) {
                    return Result.refusedAuthenticated(Stage.CONTENT, refused.reason, outer, envelope, device);
                }
            }
            // The contract's order: chain heads, then sizes and hashes, then types by content, then active content.
            List<byte[]> heads = new ArrayList<>();
            for (int i = 0; i < read.size(); i++) {
                Map<?, ?> item = (Map<?, ?>) described.get(i);
                if (!HEX.formatHex(read.get(i).head()).equals(item.get("chain_head"))) {
                    return Result.refusedAuthenticated(Stage.CONTENT, "chain_mismatch", outer, envelope, device);
                }
                heads.add(read.get(i).head());
            }
            if (!HEX.formatHex(PortalMyCarlosSendChain.messageHead(messageId, envelopeSha256, heads))
                    .equals(outer.get("chain_head"))) {
                return Result.refusedAuthenticated(Stage.CONTENT, "chain_mismatch", outer, envelope, device);
            }
            List<?> visible = (List<?>) outer.get("attachments");
            for (int i = 0; i < read.size(); i++) {
                Map<?, ?> item = (Map<?, ?>) described.get(i);
                StoredFile file = read.get(i).file();
                // The pairing made the visible sealed size sealedSize(the signed size), and every chunk is its
                // plaintext and one tag, so equal sealed bytes mean the signed plaintext size too.
                if (read.get(i).sealedBytes() != number(((Map<?, ?>) visible.get(i)).get("size"))
                        || !HEX.formatHex(file.sha256()).equals(item.get("sha256"))) {
                    return Result.refusedAuthenticated(Stage.CONTENT, "hash_mismatch", outer, envelope, device);
                }
            }
            for (String rule : new String[] {"type_not_allowed", "active_content"}) {
                for (Read one : read) {
                    Optional<String> found = PortalMyCarlosSendContentValidator.check(
                            quarantine.file(one.file().token()), one.file().mediaType(), working.mediaTypes());
                    if (found.isPresent() && found.get().equals(rule)) {
                        return Result.refusedAuthenticated(Stage.CONTENT, rule, outer, envelope, device);
                    }
                }
            }
            kept = true;
            return new Result(Stage.OPENED, null, outer, envelope, device, read.stream().map(Read::file).toList());
        } finally {
            if (!kept) {
                for (Read one : read) {
                    quarantine.delete(one.file().token());
                }
            }
        }
    }

    /** Signals, inside the stream the quarantine reads, that a chunk did not open. */
    private static final class ChunkNotOpened extends IOException {
        private static final long serialVersionUID = 1L;

        ChunkNotOpened() {
            super("chunk not opened");
        }

        // No stack: it only carries the outcome from inside the stream the quarantine reads.
        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    }

    /** A file that cannot be kept, with the reason (the quarantine kept nothing of it). */
    private static final class Refused extends Exception {
        private static final long serialVersionUID = 1L;
        private final String reason;

        Refused(String reason) {
            super(reason, null, false, false);
            this.reason = reason;
        }
    }

    /**
     * Opens one attachment's chunks into the quarantine, recomputing its chain head from the sealed chunks and
     * its SHA-256 from the plaintext as they pass.
     *
     * @throws Refused when a chunk did not open, or the chunks hold more than the envelope declared
     */
    private static Read readAttachment(Map<?, ?> item, int position, UUID messageId, byte[] contentKey, Parts parts,
            PortalMyCarlosSendQuarantine quarantine) throws IOException, Refused {
        UUID attachmentId = UUID.fromString((String) item.get("attachment_id"));
        long count = number(item.get("chunk_count"));
        long declared = number(item.get("size"));
        List<byte[]> chunkHashes = new ArrayList<>();
        long[] sealedBytes = {0};
        InputStream chunks = new InputStream() {
            private long next;
            private InputStream current = InputStream.nullInputStream();

            private boolean advance() throws IOException {
                while (current.available() == 0 && next < count) {
                    byte[] sealed = parts.chunk(position, next);
                    sealedBytes[0] += sealed.length;
                    chunkHashes.add(PortalMyCarlosSendChain.sha256(sealed));
                    try {
                        current = new ByteArrayInputStream(PortalMyCarlosSendSeal.openChunk(contentKey, position, next,
                                PortalMyCarlosSendSeal.chunkAad(messageId, attachmentId, next, count), sealed));
                    } catch (PortalMyCarlosSendSeal.NotOpened notOpened) {
                        throw new ChunkNotOpened();
                    }
                    next++;
                }
                return current.available() > 0;
            }

            @Override
            public int read() throws IOException {
                return advance() ? current.read() : -1;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                return advance() ? current.read(buffer, offset, length) : -1;
            }
        };
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required", e);
        }
        String token;
        try (DigestInputStream plain = new DigestInputStream(chunks, digest)) {
            token = quarantine.store(plain, declared);
        } catch (ChunkNotOpened notOpened) {
            throw new Refused("not_opened");
        } catch (PortalMyCarlosSendQuarantine.LargerThanDeclaredException larger) {
            // More plaintext than the signed envelope said; the quarantine kept nothing.
            throw new Refused("hash_mismatch");
        }
        StoredFile file = new StoredFile(attachmentId, (String) item.get("media_type"),
                quarantine.file(token).length(), digest.digest(), token);
        return new Read(file, sealedBytes[0], PortalMyCarlosSendChain.attachmentHead(messageId, attachmentId,
                chunkHashes));
    }

    private static long number(Object value) {
        return ((Number) value).longValue();
    }

    private static void wipe(byte[] secret) {
        if (secret != null) {
            Arrays.fill(secret, (byte) 0);
        }
    }
}
