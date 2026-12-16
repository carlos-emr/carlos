/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Checks;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Jdbc;
import jakarta.persistence.EntityManagerFactory;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.hibernate.jdbc.ReturningWork;

/**
 * CARLOS's record of each message a patient sent through myCarlos that it claimed from the portal
 * ({@code mycarlos_inbound_send}) and of each of its files ({@code mycarlos_inbound_send_file}), issue
 * #282. The message text and file names are never stored here: only ids, sizes, hashes, states and the
 * signed acknowledgement CARLOS answered with, so the same answer is re-sent if the portal asks again.
 *
 * <p>Every call runs inside the caller's myCarlos transaction, as the other myCarlos tables do. A state
 * change names the state and row version it read, so the sync job and a staff action (or a recall) on one
 * message cannot both win. Every statement is a fixed text with bound parameters.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosInboundSendDao {
    static final String CLAIMED = "claimed";
    static final String QUARANTINED = "quarantined";
    static final String PENDING_SCAN = "pending_scan";
    static final String SCANNER_UNAVAILABLE = "scanner_unavailable";
    static final String CLEAN = "clean";
    static final String REJECTED = "rejected";
    static final String FILED = "filed";
    static final String REFUSED = "refused";
    /** The states a message may be in: the table's own CHECK. */
    static final Set<String> STATES = Set.of(CLAIMED, QUARANTINED, PENDING_SCAN, SCANNER_UNAVAILABLE, CLEAN, REJECTED,
            FILED, REFUSED);
    /** The states with a signed answer: nothing moves a message out of them. */
    static final Set<String> FINISHED = Set.of(FILED, REFUSED);
    static final int ACK_MAX_BYTES = 4096;

    /** One claimed message. Times are Unix seconds. */
    record Send(long id, String clinicId, String deviceKeyId, String messageId, String chainHead, Long requestId,
            int demographicNo, long acceptedDeviceId, String state, String refusalReason, int fileCount,
            long totalBytes, String routedProviderNo, Integer messageRowId, long deviceCreatedAt,
            long deviceExpiresAt, long claimedAt, Long finishedAt, byte[] ackSha256, byte[] signedAck,
            long rowVersion) {
        Send {
            ackSha256 = ackSha256 == null ? null : ackSha256.clone();
            signedAck = signedAck == null ? null : signedAck.clone();
        }

        @Override
        public byte[] ackSha256() {
            return ackSha256 == null ? null : ackSha256.clone();
        }

        @Override
        public byte[] signedAck() {
            return signedAck == null ? null : signedAck.clone();
        }

        /** Compares the acknowledgement and its digest by their bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof Send that && id == that.id && demographicNo == that.demographicNo
                    && acceptedDeviceId == that.acceptedDeviceId && fileCount == that.fileCount
                    && totalBytes == that.totalBytes && deviceCreatedAt == that.deviceCreatedAt
                    && deviceExpiresAt == that.deviceExpiresAt && claimedAt == that.claimedAt
                    && rowVersion == that.rowVersion && Objects.equals(clinicId, that.clinicId)
                    && Objects.equals(deviceKeyId, that.deviceKeyId) && Objects.equals(messageId, that.messageId)
                    && Objects.equals(chainHead, that.chainHead) && Objects.equals(requestId, that.requestId)
                    && Objects.equals(state, that.state) && Objects.equals(refusalReason, that.refusalReason)
                    && Objects.equals(routedProviderNo, that.routedProviderNo)
                    && Objects.equals(messageRowId, that.messageRowId) && Objects.equals(finishedAt, that.finishedAt)
                    && Arrays.equals(ackSha256, that.ackSha256) && Arrays.equals(signedAck, that.signedAck);
        }

        @Override
        public int hashCode() {
            int hash = Objects.hash(id, clinicId, deviceKeyId, messageId, chainHead, requestId, demographicNo,
                    acceptedDeviceId, state, refusalReason, fileCount, totalBytes, routedProviderNo, messageRowId,
                    deviceCreatedAt, deviceExpiresAt, claimedAt, finishedAt, rowVersion);
            return 31 * (31 * hash + Arrays.hashCode(ackSha256)) + Arrays.hashCode(signedAck);
        }

        Send withId(long newId) {
            return new Send(newId, clinicId, deviceKeyId, messageId, chainHead, requestId, demographicNo,
                    acceptedDeviceId, state, refusalReason, fileCount, totalBytes, routedProviderNo, messageRowId,
                    deviceCreatedAt, deviceExpiresAt, claimedAt, finishedAt, ackSha256, signedAck, rowVersion);
        }

        Send movedTo(String newState) {
            return new Send(id, clinicId, deviceKeyId, messageId, chainHead, requestId, demographicNo,
                    acceptedDeviceId, newState, refusalReason, fileCount, totalBytes, routedProviderNo, messageRowId,
                    deviceCreatedAt, deviceExpiresAt, claimedAt, finishedAt, ackSha256, signedAck, rowVersion + 1);
        }

        @Override
        public String toString() {
            return "InboundSend[REDACTED]";
        }
    }

    /**
     * One file of a claimed message, in its envelope order. {@code description} is the patient's own name for
     * the file, already cut to the document description column, kept only until the file is filed or its
     * message refused (the 1e kit's column); {@code null} once cleared.
     */
    record SendFile(long id, long sendId, int ordinal, String attachmentId, String mediaType, String description,
            long plainBytes, byte[] plainSha256, String scanState, String scanBackend, Long scannedAt,
            String quarantineToken, Integer documentNo) {
        SendFile {
            plainSha256 = plainSha256 == null ? null : plainSha256.clone();
        }

        @Override
        public byte[] plainSha256() {
            return plainSha256 == null ? null : plainSha256.clone();
        }

        /** Compares the digest by its bytes. */
        @Override
        public boolean equals(Object other) {
            return other instanceof SendFile that && id == that.id && sendId == that.sendId
                    && ordinal == that.ordinal && plainBytes == that.plainBytes
                    && Objects.equals(attachmentId, that.attachmentId) && Objects.equals(mediaType, that.mediaType)
                    && Objects.equals(description, that.description) && Objects.equals(scanState, that.scanState)
                    && Objects.equals(scanBackend, that.scanBackend) && Objects.equals(scannedAt, that.scannedAt)
                    && Objects.equals(quarantineToken, that.quarantineToken)
                    && Objects.equals(documentNo, that.documentNo) && Arrays.equals(plainSha256, that.plainSha256);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(id, sendId, ordinal, attachmentId, mediaType, description, plainBytes,
                    scanState, scanBackend, scannedAt, quarantineToken, documentNo) + Arrays.hashCode(plainSha256);
        }

        SendFile withId(long newId) {
            return new SendFile(newId, sendId, ordinal, attachmentId, mediaType, description, plainBytes,
                    plainSha256, scanState, scanBackend, scannedAt, quarantineToken, documentNo);
        }

        @Override
        public String toString() {
            return "InboundSendFile[REDACTED]";
        }
    }

    /** How many messages wait for the scanner, and since when: the administrators' outage view. */
    record Waiting(long count, Long oldestClaimedAt) {}

    private static final String INSERT_SEND = """
            INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,request_id,
            demographic_no,accepted_device_id,state,file_count,total_bytes,device_created_at,device_expires_at,
            claimed_at,row_version) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,0)""";
    private static final String FIND_SEND_FOR_UPDATE = """
            SELECT id,clinic_id,device_key_id,message_id,chain_head,request_id,demographic_no,accepted_device_id,
            state,refusal_reason,file_count,total_bytes,routed_provider_no,message_row_id,device_created_at,
            device_expires_at,claimed_at,finished_at,ack_sha256,signed_ack,row_version
            FROM mycarlos_inbound_send
            WHERE BINARY clinic_id=BINARY ? AND BINARY device_key_id=BINARY ? AND BINARY message_id=BINARY ?
            AND BINARY chain_head=BINARY ? FOR UPDATE""";
    private static final String FIND_MESSAGE_FOR_UPDATE = """
            SELECT id,clinic_id,device_key_id,message_id,chain_head,request_id,demographic_no,accepted_device_id,
            state,refusal_reason,file_count,total_bytes,routed_provider_no,message_row_id,device_created_at,
            device_expires_at,claimed_at,finished_at,ack_sha256,signed_ack,row_version
            FROM mycarlos_inbound_send
            WHERE BINARY clinic_id=BINARY ? AND BINARY device_key_id=BINARY ? AND BINARY message_id=BINARY ?
            ORDER BY id FOR UPDATE""";
    private static final String WAITING_FOR_SCAN = """
            SELECT id,clinic_id,device_key_id,message_id,chain_head,request_id,demographic_no,accepted_device_id,
            state,refusal_reason,file_count,total_bytes,routed_provider_no,message_row_id,device_created_at,
            device_expires_at,claimed_at,finished_at,ack_sha256,signed_ack,row_version
            FROM mycarlos_inbound_send
            WHERE BINARY clinic_id=BINARY ? AND state IN ('pending_scan','scanner_unavailable')
            ORDER BY claimed_at, id LIMIT ? FOR UPDATE""";
    private static final String CLEAN_FOR_FILING = """
            SELECT id,clinic_id,device_key_id,message_id,chain_head,request_id,demographic_no,accepted_device_id,
            state,refusal_reason,file_count,total_bytes,routed_provider_no,message_row_id,device_created_at,
            device_expires_at,claimed_at,finished_at,ack_sha256,signed_ack,row_version
            FROM mycarlos_inbound_send
            WHERE BINARY clinic_id=BINARY ? AND state='clean'
            ORDER BY claimed_at, id LIMIT ? FOR UPDATE""";
    private static final String WAITING_SUMMARY = """
            SELECT COUNT(*) AS n, MIN(claimed_at) AS oldest FROM mycarlos_inbound_send
            WHERE BINARY clinic_id=BINARY ? AND state IN ('pending_scan','scanner_unavailable')""";
    private static final String FILE_TALLY = """
            SELECT COUNT(*) AS n,
            COALESCE(SUM(CASE WHEN scan_state='clean' THEN 1 ELSE 0 END),0) AS clean_files,
            COALESCE(SUM(CASE WHEN document_no IS NOT NULL THEN 1 ELSE 0 END),0) AS filed_files
            FROM mycarlos_inbound_send_file WHERE send_id=?""";
    private static final String MOVE = """
            UPDATE mycarlos_inbound_send SET state=?,row_version=row_version+1
            WHERE id=? AND row_version=? AND BINARY state=BINARY ?""";
    private static final String FINISH = """
            UPDATE mycarlos_inbound_send SET state=?,refusal_reason=?,routed_provider_no=?,message_row_id=?,
            finished_at=?,ack_sha256=?,signed_ack=?,row_version=row_version+1
            WHERE id=? AND row_version=? AND BINARY state=BINARY ?""";
    private static final String INSERT_FILE = """
            INSERT INTO mycarlos_inbound_send_file (send_id,ordinal,attachment_id,media_type,description,plain_bytes,
            plain_sha256,scan_state,quarantine_token) VALUES (?,?,?,?,?,?,?,'pending_scan',?)""";
    private static final String FILES = """
            SELECT id,send_id,ordinal,attachment_id,media_type,description,plain_bytes,plain_sha256,scan_state,
            scan_backend,scanned_at,quarantine_token,document_no
            FROM mycarlos_inbound_send_file WHERE send_id=? ORDER BY ordinal FOR UPDATE""";
    private static final String FILE_SCANNED = """
            UPDATE mycarlos_inbound_send_file SET scan_state=?,scan_backend=?,scanned_at=?
            WHERE id=? AND send_id=? AND scan_state IN ('pending_scan','scanner_unavailable')""";
    private static final String FILE_FILED = """
            UPDATE mycarlos_inbound_send_file SET quarantine_token=NULL,description=NULL,document_no=?
            WHERE id=? AND send_id=? AND scan_state='clean' AND document_no IS NULL""";
    // The statements below use the 1e kit's columns and tables (collected answer, any-time switches).
    private static final String COLLECTED = """
            UPDATE mycarlos_inbound_send SET collected_at=?,collected_ack_sha256=?,collected_ack=?,
            row_version=row_version+1
            WHERE id=? AND row_version=? AND BINARY state=BINARY ? AND collected_at IS NULL""";
    private static final String COLLECTED_ACK = """
            SELECT collected_ack FROM mycarlos_inbound_send WHERE id=? AND collected_ack IS NOT NULL""";
    private static final String CLINIC_SWITCH = """
            SELECT requested_on,any_time_on,any_time_daily_cap FROM mycarlos_send_clinic_switch
            WHERE BINARY clinic_id=BINARY ?""";
    private static final String PATIENT_SWITCH = """
            SELECT any_time_on FROM mycarlos_send_patient_switch WHERE demographic_no=?""";
    private static final String ANY_TIME_SINCE = """
            SELECT COUNT(*) AS n FROM mycarlos_inbound_send
            WHERE demographic_no=? AND request_id IS NULL AND claimed_at>=? AND id<>? AND BINARY clinic_id=BINARY ?""";
    private static final String FILE_DISCARDED = """
            UPDATE mycarlos_inbound_send_file SET quarantine_token=NULL,description=NULL
            WHERE id=? AND send_id=? AND document_no IS NULL""";

    private final EntityManagerFactory factory;

    PortalMyCarlosInboundSendDao(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    private <T> T owned(ReturningWork<T> work) {
        return Jdbc.owned(factory, work);
    }

    /** A message's file rows: how many, how many scanned clean, how many name their document. */
    private record FileTally(long files, long clean, long filed) {}

    private static FileTally tally(java.sql.Connection c, long sendId) throws SQLException {
        try (PreparedStatement q = c.prepareStatement(FILE_TALLY)) {
            q.setLong(1, sendId);
            try (var rows = q.executeQuery()) {
                Checks.require(rows.next());
                return new FileTally(rows.getLong("n"), rows.getLong("clean_files"), rows.getLong("filed_files"));
            }
        }
    }

    private static Long nullableLong(ResultSet rows, String column) throws SQLException {
        long value = rows.getLong(column);
        return rows.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rows, String column) throws SQLException {
        int value = rows.getInt(column);
        return rows.wasNull() ? null : value;
    }

    private static Send mapSend(ResultSet rows) throws SQLException {
        Send send = new Send(rows.getLong("id"), rows.getString("clinic_id"), rows.getString("device_key_id"),
                rows.getString("message_id"), rows.getString("chain_head"), nullableLong(rows, "request_id"),
                rows.getInt("demographic_no"), rows.getLong("accepted_device_id"), rows.getString("state"),
                rows.getString("refusal_reason"), rows.getInt("file_count"), rows.getLong("total_bytes"),
                rows.getString("routed_provider_no"), nullableInt(rows, "message_row_id"),
                rows.getLong("device_created_at"), rows.getLong("device_expires_at"), rows.getLong("claimed_at"),
                nullableLong(rows, "finished_at"), rows.getBytes("ack_sha256"), rows.getBytes("signed_ack"),
                rows.getLong("row_version"));
        Checks.positive(send.id());
        Checks.require(STATES.contains(send.state()));
        return send;
    }

    private static SendFile mapFile(ResultSet rows) throws SQLException {
        SendFile file = new SendFile(rows.getLong("id"), rows.getLong("send_id"), rows.getInt("ordinal"),
                rows.getString("attachment_id"), rows.getString("media_type"), rows.getString("description"),
                rows.getLong("plain_bytes"),
                rows.getBytes("plain_sha256"), rows.getString("scan_state"), rows.getString("scan_backend"),
                nullableLong(rows, "scanned_at"), rows.getString("quarantine_token"), nullableInt(rows, "document_no"));
        Checks.positive(file.id());
        return file;
    }

    /** Stores a newly claimed message as {@code claimed}, with no answer yet. */
    Send insertClaimed(Send send) {
        Checks.require(send.id() == 0 && CLAIMED.equals(send.state()) && send.rowVersion() == 0
                && send.refusalReason() == null && send.signedAck() == null && send.finishedAt() == null);
        Checks.positive(send.demographicNo());
        Checks.positive(send.acceptedDeviceId());
        Checks.nullablePositive(send.requestId());
        return owned(c -> {
            try (var q = c.prepareStatement(INSERT_SEND, Statement.RETURN_GENERATED_KEYS)) {
                q.setString(1, send.clinicId());
                q.setString(2, send.deviceKeyId());
                q.setString(3, send.messageId());
                q.setString(4, send.chainHead());
                if (send.requestId() == null) {
                    q.setNull(5, Types.BIGINT);
                } else {
                    q.setLong(5, send.requestId());
                }
                q.setInt(6, send.demographicNo());
                q.setLong(7, send.acceptedDeviceId());
                q.setString(8, CLAIMED);
                q.setInt(9, send.fileCount());
                q.setLong(10, send.totalBytes());
                q.setLong(11, send.deviceCreatedAt());
                q.setLong(12, send.deviceExpiresAt());
                q.setLong(13, send.claimedAt());
                Jdbc.changed(q.executeUpdate());
                try (var keys = q.getGeneratedKeys()) {
                    Checks.require(keys.next());
                    long id = keys.getLong(1);
                    Checks.positive(id);
                    return send.withId(id);
                }
            }
        });
    }

    /**
     * One message by its full identity (device, message id and chain head), locked: the "already seen"
     * rule, so the same message claimed again gets the answer CARLOS already gave.
     */
    Optional<Send> findForUpdate(String clinicId, String deviceKeyId, String messageId, String chainHead) {
        List<Send> found = sends(FIND_SEND_FOR_UPDATE, q -> {
            q.setString(1, clinicId);
            q.setString(2, deviceKeyId);
            q.setString(3, messageId);
            q.setString(4, chainHead);
        });
        Checks.require(found.size() <= 1);
        return found.stream().findFirst();
    }

    /** Every claim of one device's message id, whatever its chain head, locked: for recall handling. */
    List<Send> findMessageForUpdate(String clinicId, String deviceKeyId, String messageId) {
        return sends(FIND_MESSAGE_FOR_UPDATE, q -> {
            q.setString(1, clinicId);
            q.setString(2, deviceKeyId);
            q.setString(3, messageId);
        });
    }

    /** The oldest messages waiting for the scanner, locked, for one pass of the scan job. */
    List<Send> waitingForScanForUpdate(String clinicId, int limit) {
        Checks.require(limit >= 1 && limit <= 200);
        return sends(WAITING_FOR_SCAN, q -> {
            q.setString(1, clinicId);
            q.setInt(2, limit);
        });
    }

    /** The oldest messages every file of which scanned clean, waiting to be filed, locked. */
    List<Send> cleanForFilingForUpdate(String clinicId, int limit) {
        Checks.require(limit >= 1 && limit <= 200);
        return sends(CLEAN_FOR_FILING, q -> {
            q.setString(1, clinicId);
            q.setInt(2, limit);
        });
    }

    /** How many messages wait for the scanner, and the oldest one's claim time ({@code null} when none). */
    Waiting waitingSummary(String clinicId) {
        return owned(c -> {
            try (PreparedStatement q = c.prepareStatement(WAITING_SUMMARY)) {
                q.setString(1, clinicId);
                try (var rows = q.executeQuery()) {
                    Checks.require(rows.next());
                    long count = rows.getLong("n");
                    return new Waiting(count, nullableLong(rows, "oldest"));
                }
            }
        });
    }

    /** The forward moves of an unfinished message; the scan moves are the contract's. */
    static boolean allowedMove(String from, String to) {
        return switch (from) {
            case CLAIMED -> QUARANTINED.equals(to);
            case QUARANTINED -> PENDING_SCAN.equals(to);
            case PENDING_SCAN -> SCANNER_UNAVAILABLE.equals(to) || CLEAN.equals(to) || REJECTED.equals(to);
            case SCANNER_UNAVAILABLE -> PENDING_SCAN.equals(to);
            default -> false;
        };
    }

    /**
     * Moves an unfinished message from the state it was read in to the next unfinished one.
     *
     * @return the row as it now is
     * @throws IllegalArgumentException for a move the states do not allow
     * @throws RuntimeException when someone else changed the row first (the shared approval conflict)
     */
    Send move(Send read, String to) {
        Checks.require(allowedMove(read.state(), to));
        owned(c -> {
            if (CLEAN.equals(to)) {
                // "Never file unscanned", kept where the data is: a message is clean only when it has every
                // file row it declared and each scanned clean. (A message of words alone has none to scan.)
                FileTally tally = tally(c, read.id());
                Checks.require(tally.files() == read.fileCount() && tally.clean() == tally.files());
            }
            try (var q = c.prepareStatement(MOVE)) {
                q.setString(1, to);
                q.setLong(2, read.id());
                q.setLong(3, read.rowVersion());
                q.setString(4, read.state());
                Jdbc.changed(q.executeUpdate());
                return null;
            }
        });
        return read.movedTo(to);
    }

    /**
     * Finishes a message with the signed acknowledgement CARLOS answered: {@code filed} (only from
     * {@code clean}, with the provider it was routed to) or {@code refused} with its reason (from any
     * unfinished state).
     *
     * <p>A filed message's files are the documents its file rows name. The Messenger message "from the
     * patient" ({@code messageRowId}) is not built yet, so it may be {@code null}; but a message is filed
     * only if something lands: at least one file, or that row. A message of words alone waits for the
     * Messenger row rather than being acknowledged as filed with nothing in CARLOS.
     *
     * @param messageRowId the Messenger message it became, or {@code null} while there is none
     * @throws IllegalArgumentException for a finish the states do not allow
     * @throws RuntimeException when someone else changed the row first (the shared approval conflict)
     */
    void finish(Send read, String to, String refusalReason, String routedProviderNo, Integer messageRowId,
            long finishedAt, byte[] ackSha256, byte[] signedAck) {
        Checks.require(!FINISHED.contains(read.state()));
        if (FILED.equals(to)) {
            Checks.require(CLEAN.equals(read.state()) && refusalReason == null);
            Checks.require(routedProviderNo != null && !routedProviderNo.isEmpty());
            Checks.require(messageRowId == null ? read.fileCount() > 0 : messageRowId > 0);
        } else {
            Checks.require(REFUSED.equals(to) && refusalReason != null && !refusalReason.isEmpty()
                    && messageRowId == null);
        }
        Checks.require(signedAck != null && signedAck.length >= 1 && signedAck.length <= ACK_MAX_BYTES);
        Checks.require(ackSha256 != null && ackSha256.length == 32);
        Checks.nonnegative(finishedAt);
        owned(c -> {
            if (FILED.equals(to)) {
                // Filed means every declared file landed: each row clean and naming its document.
                FileTally tally = tally(c, read.id());
                Checks.require(tally.files() == read.fileCount() && tally.clean() == tally.files()
                        && tally.filed() == tally.files());
            }
            try (var q = c.prepareStatement(FINISH)) {
                q.setString(1, to);
                q.setString(2, refusalReason);
                q.setString(3, routedProviderNo);
                if (messageRowId == null) {
                    q.setNull(4, Types.INTEGER);
                } else {
                    q.setInt(4, messageRowId);
                }
                q.setLong(5, finishedAt);
                q.setBytes(6, ackSha256);
                q.setBytes(7, signedAck);
                q.setLong(8, read.id());
                q.setLong(9, read.rowVersion());
                q.setString(10, read.state());
                Jdbc.changed(q.executeUpdate());
                return null;
            }
        });
    }

    /** The states in which a message has been opened and checked into quarantine but not answered. */
    static final Set<String> COLLECTABLE = Set.of(QUARANTINED, PENDING_SCAN, SCANNER_UNAVAILABLE, CLEAN, REJECTED);

    /**
     * Stores the signed "collected" answer, once, for a message that is in quarantine and not finished. The
     * exact bytes are kept: ES256 signatures are randomised, so the answer is re-sent from here, never signed
     * again (needs the 1e kit's columns).
     *
     * @return the row as it now is (its version moved on)
     * @throws IllegalArgumentException outside {@link #COLLECTABLE} or for an answer of the wrong shape
     * @throws RuntimeException when someone else changed the row first, or it was already collected
     */
    Send collected(Send read, long collectedAt, byte[] ackSha256, byte[] signedAck) {
        Checks.require(COLLECTABLE.contains(read.state()));
        Checks.require(signedAck != null && signedAck.length >= 1 && signedAck.length <= ACK_MAX_BYTES);
        Checks.require(ackSha256 != null && ackSha256.length == 32);
        Checks.nonnegative(collectedAt);
        owned(c -> {
            try (var q = c.prepareStatement(COLLECTED)) {
                q.setLong(1, collectedAt);
                q.setBytes(2, ackSha256);
                q.setBytes(3, signedAck);
                q.setLong(4, read.id());
                q.setLong(5, read.rowVersion());
                q.setString(6, read.state());
                Jdbc.changed(q.executeUpdate());
                return null;
            }
        });
        return read.movedTo(read.state());
    }

    /** The stored "collected" answer, byte for byte, or empty when the message has none. */
    Optional<byte[]> collectedAck(long sendId) {
        return owned(c -> {
            try (var q = c.prepareStatement(COLLECTED_ACK)) {
                q.setLong(1, sendId);
                try (var rows = q.executeQuery()) {
                    return rows.next() ? Optional.of(rows.getBytes("collected_ack")) : Optional.<byte[]>empty();
                }
            }
        });
    }

    /**
     * The clinic's two send switches and its daily cap, as CARLOS recorded them; the contract's defaults when
     * it has recorded none (answers to requests on, any-time off, a cap of 5).
     */
    record ClinicSwitches(boolean requestedOn, boolean anyTimeOn, int anyTimeDailyCap) {
        static final ClinicSwitches DEFAULTS = new ClinicSwitches(true, false, 5);
    }

    ClinicSwitches clinicSwitches(String clinicId) {
        Checks.require(clinicId != null && !clinicId.isEmpty());
        return owned(c -> {
            try (var q = c.prepareStatement(CLINIC_SWITCH)) {
                q.setString(1, clinicId);
                try (var rows = q.executeQuery()) {
                    if (!rows.next()) return ClinicSwitches.DEFAULTS;
                    return new ClinicSwitches(rows.getBoolean("requested_on"), rows.getBoolean("any_time_on"),
                            rows.getInt("any_time_daily_cap"));
                }
            }
        });
    }

    /**
     * The any-time rule's inputs for one patient: the clinic's switch and cap, the patient's own switch (on
     * when CARLOS has recorded none) and how many any-time messages of theirs were claimed since
     * {@code since}, not counting {@code exceptSendId} (the one being decided, or 0).
     */
    PortalMyCarlosSendRequestRule.AnyTime anyTime(String clinicId, int demographicNo, long since, long exceptSendId) {
        Checks.positive(demographicNo);
        Checks.nonnegative(since);
        ClinicSwitches clinic = clinicSwitches(clinicId);
        return owned(c -> {
            boolean patientOn = true;
            try (var q = c.prepareStatement(PATIENT_SWITCH)) {
                q.setInt(1, demographicNo);
                try (var rows = q.executeQuery()) {
                    if (rows.next()) patientOn = rows.getBoolean("any_time_on");
                }
            }
            int sent;
            try (var q = c.prepareStatement(ANY_TIME_SINCE)) {
                q.setInt(1, demographicNo);
                q.setLong(2, since);
                q.setLong(3, exceptSendId);
                q.setString(4, clinicId);
                try (var rows = q.executeQuery()) {
                    rows.next();
                    sent = Math.toIntExact(rows.getLong("n"));
                }
            }
            return new PortalMyCarlosSendRequestRule.AnyTime(clinic.anyTimeOn(), patientOn, sent,
                    clinic.anyTimeDailyCap());
        });
    }

    /** Stores one file of a claimed message as waiting for the scanner, with its quarantine token. */
    SendFile insertFile(SendFile file) {
        Checks.require(file.id() == 0 && PENDING_SCAN.equals(file.scanState()) && file.scanBackend() == null
                && file.scannedAt() == null && file.documentNo() == null && file.quarantineToken() != null);
        Checks.positive(file.sendId());
        Checks.require(file.ordinal() >= 0 && file.plainBytes() >= 0 && file.plainSha256() != null
                && file.plainSha256().length == 32);
        // Already cut to the document column by the caller; an empty name is stored as none.
        Checks.require(file.description() == null || (!file.description().isEmpty()
                && Document.descriptionFits(file.description())));
        return owned(c -> {
            try (var q = c.prepareStatement(INSERT_FILE, Statement.RETURN_GENERATED_KEYS)) {
                q.setLong(1, file.sendId());
                q.setInt(2, file.ordinal());
                q.setString(3, file.attachmentId());
                q.setString(4, file.mediaType());
                q.setString(5, file.description());
                q.setLong(6, file.plainBytes());
                q.setBytes(7, file.plainSha256());
                q.setString(8, file.quarantineToken());
                Jdbc.changed(q.executeUpdate());
                try (var keys = q.getGeneratedKeys()) {
                    Checks.require(keys.next());
                    long id = keys.getLong(1);
                    Checks.positive(id);
                    return file.withId(id);
                }
            }
        });
    }

    /** A message's files in envelope order, locked. */
    List<SendFile> filesForUpdate(long sendId) {
        Checks.positive(sendId);
        return owned(c -> {
            try (PreparedStatement q = c.prepareStatement(FILES)) {
                q.setLong(1, sendId);
                try (var rows = q.executeQuery()) {
                    List<SendFile> out = new ArrayList<>();
                    while (rows.next()) {
                        out.add(mapFile(rows));
                    }
                    return out;
                }
            }
        });
    }

    /**
     * Records one file's scan: {@code clean} or {@code rejected} with the backend and time, or
     * {@code scanner_unavailable} / {@code pending_scan} with neither. Only a file still waiting changes.
     */
    void fileScanned(SendFile file, String scanState, String backend, Long scannedAt) {
        boolean finalScan = CLEAN.equals(scanState) || REJECTED.equals(scanState);
        Checks.require(finalScan || SCANNER_UNAVAILABLE.equals(scanState) || PENDING_SCAN.equals(scanState));
        if (finalScan) {
            Checks.require(backend != null && !backend.isEmpty() && scannedAt != null && scannedAt >= 0);
        } else {
            Checks.require(backend == null && scannedAt == null);
        }
        owned(c -> {
            try (var q = c.prepareStatement(FILE_SCANNED)) {
                q.setString(1, scanState);
                q.setString(2, backend);
                if (scannedAt == null) {
                    q.setNull(3, Types.BIGINT);
                } else {
                    q.setLong(3, scannedAt);
                }
                q.setLong(4, file.id());
                q.setLong(5, file.sendId());
                Jdbc.changed(q.executeUpdate());
                return null;
            }
        });
    }

    /** A clean file filed as document {@code documentNo}: its quarantine token is cleared. */
    void fileFiled(SendFile file, int documentNo) {
        Checks.positive(documentNo);
        owned(c -> {
            try (var q = c.prepareStatement(FILE_FILED)) {
                q.setInt(1, documentNo);
                q.setLong(2, file.id());
                q.setLong(3, file.sendId());
                Jdbc.changed(q.executeUpdate());
                return null;
            }
        });
    }

    /** A file whose quarantine copy was deleted without filing (a refused message): its token is cleared. */
    void fileDiscarded(SendFile file) {
        owned(c -> {
            try (var q = c.prepareStatement(FILE_DISCARDED)) {
                q.setLong(1, file.id());
                q.setLong(2, file.sendId());
                Jdbc.changed(q.executeUpdate());
                return null;
            }
        });
    }

    // FindSecBugs SQL_INJECTION_JDBC: every caller passes one of this class's private static final
    // SQL constants; no request value reaches the SQL text, and every value is bound by the caller.
    @SuppressWarnings("java:S2077")
    @SuppressFBWarnings(value = "SQL_INJECTION_JDBC", justification = "private helper; every caller passes a private static final SQL constant and binds all values as JDBC parameters")
    private List<Send> sends(String fixedStatement, Jdbc.Parameters parameters) {
        return owned(c -> {
            try (PreparedStatement q = c.prepareStatement(fixedStatement)) {
                parameters.bind(q);
                try (var rows = q.executeQuery()) {
                    List<Send> out = new ArrayList<>();
                    while (rows.next()) {
                        out.add(mapSend(rows));
                    }
                    return out;
                }
            }
        });
    }
}
