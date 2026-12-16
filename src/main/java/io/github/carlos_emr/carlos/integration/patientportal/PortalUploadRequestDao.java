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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Checks;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Jdbc;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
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
import org.hibernate.jdbc.ReturningWork;

/**
 * The clinic's own record of the upload requests it made ({@code mycarlos_upload_request}). The
 * portal holds only the opaque reference and the limits; this table is where the clinic can see
 * what it asked, and it is the authority on whether a request is still open.
 *
 * <p>Every call runs inside the caller's myCarlos transaction, as the other myCarlos tables do. A
 * state change names the row version it read, so two staff acting on one request cannot both win.
 * Every statement is a fixed text with bound parameters.
 *
 * @since 2026-12-15
 */
final class PortalUploadRequestDao {
    static final String OPEN = "open";
    static final String WITHDRAWN = "withdrawn";
    static final String ANSWERED = "answered";
    static final String ANSWER_REFUSED = "answer_refused";
    /** The patient declined it at the portal. */
    static final String DECLINED = "declined";
    /** Its time ran out at the portal with nothing sent. */
    static final String EXPIRED = "expired";

    /** One request. {@code need} and {@code why} are the staff member's words to the patient. */
    record Row(long id, String clinicId, String requestRef, int demographicNo, String recipientId,
            String providerNo, String need, String why, int maxFiles, long maxBytes, long createdAt,
            long expiresAt, String signerKid, String signedRequest, byte[] requestSha256, String state,
            Long reAsksRequestId, String createdByProviderNo, long stateChangedAt, long rowVersion) {
        /** Open and not past its time: the patient can still answer it. */
        boolean openAt(long now) {
            return OPEN.equals(state) && now < expiresAt;
        }

        Row withId(long newId) {
            return new Row(newId, clinicId, requestRef, demographicNo, recipientId, providerNo, need, why, maxFiles,
                    maxBytes, createdAt, expiresAt, signerKid, signedRequest, requestSha256, state, reAsksRequestId,
                    createdByProviderNo, stateChangedAt, rowVersion);
        }

        /** Two rows are equal when every column is, the digest by its bytes (a record compares arrays by identity). */
        @Override
        public boolean equals(Object other) {
            return other instanceof Row that && id == that.id && demographicNo == that.demographicNo
                    && maxFiles == that.maxFiles && maxBytes == that.maxBytes && createdAt == that.createdAt
                    && expiresAt == that.expiresAt && stateChangedAt == that.stateChangedAt
                    && rowVersion == that.rowVersion && texts().equals(that.texts())
                    && Objects.equals(reAsksRequestId, that.reAsksRequestId)
                    && Arrays.equals(requestSha256, that.requestSha256);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(id, clinicId, requestRef, rowVersion) + Arrays.hashCode(requestSha256);
        }

        private List<String> texts() {
            return Arrays.asList(clinicId, requestRef, recipientId, providerNo, need, why, signerKid, signedRequest,
                    state, createdByProviderNo);
        }

        @Override
        public String toString() {
            return "UploadRequestRow[REDACTED]";
        }
    }

    private static final String INSERT = """
            INSERT INTO mycarlos_upload_request (clinic_id,request_ref,demographic_no,recipient_id,provider_no,
            need,why,max_files,max_bytes,created_at,expires_at,signer_kid,signed_request,request_sha256,state,
            re_asks_request_id,created_by_provider_no,state_changed_at,row_version)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""";
    private static final String FIND_FOR_UPDATE = """
            SELECT id,clinic_id,request_ref,demographic_no,recipient_id,provider_no,need,why,max_files,max_bytes,
            created_at,expires_at,signer_kid,signed_request,request_sha256,state,re_asks_request_id,
            created_by_provider_no,state_changed_at,row_version
            FROM mycarlos_upload_request
            WHERE BINARY clinic_id=BINARY ? AND demographic_no=? AND BINARY request_ref=BINARY ? FOR UPDATE""";
    // No BINARY in this one: both columns have a binary collation in the table, so the plain comparison
    // tells case and letters apart, and a function on them keeps this locking read off a single-row
    // lookup of the (clinic_id, request_ref) unique key (on MariaDB it scanned the whole key instead).
    // The one thing the plain comparison lets through, spaces at the end, findByRefForUpdate refuses.
    private static final String FIND_BY_REF_FOR_UPDATE = """
            SELECT id,clinic_id,request_ref,demographic_no,recipient_id,provider_no,need,why,max_files,max_bytes,
            created_at,expires_at,signer_kid,signed_request,request_sha256,state,re_asks_request_id,
            created_by_provider_no,state_changed_at,row_version
            FROM mycarlos_upload_request
            WHERE clinic_id=? AND request_ref=? FOR UPDATE""";
    private static final String FIND_BY_ID_FOR_UPDATE = """
            SELECT id,clinic_id,request_ref,demographic_no,recipient_id,provider_no,need,why,max_files,max_bytes,
            created_at,expires_at,signer_kid,signed_request,request_sha256,state,re_asks_request_id,
            created_by_provider_no,state_changed_at,row_version
            FROM mycarlos_upload_request
            WHERE id=? AND BINARY clinic_id=BINARY ? FOR UPDATE""";
    private static final String OPEN_FOR_UPDATE = """
            SELECT id,clinic_id,request_ref,demographic_no,recipient_id,provider_no,need,why,max_files,max_bytes,
            created_at,expires_at,signer_kid,signed_request,request_sha256,state,re_asks_request_id,
            created_by_provider_no,state_changed_at,row_version
            FROM mycarlos_upload_request
            WHERE BINARY clinic_id=BINARY ? AND demographic_no=? AND state='open' AND expires_at>?
            ORDER BY id FOR UPDATE""";
    private static final String LATEST = """
            SELECT id,clinic_id,request_ref,demographic_no,recipient_id,provider_no,need,why,max_files,max_bytes,
            created_at,expires_at,signer_kid,signed_request,request_sha256,state,re_asks_request_id,
            created_by_provider_no,state_changed_at,row_version
            FROM mycarlos_upload_request
            WHERE BINARY clinic_id=BINARY ? AND demographic_no=? ORDER BY id DESC LIMIT ?""";
    private static final String CLOSE_OPEN = """
            UPDATE mycarlos_upload_request SET state=?,state_changed_at=?,row_version=row_version+1
            WHERE id=? AND row_version=? AND state='open'""";
    private static final String CLOSED_THROUGH = """
            SELECT closed_through FROM mycarlos_upload_request_closed_cursor WHERE BINARY clinic_id=BINARY ?""";
    // Creating the row if absent takes its lock, so two runs applying the same page queue here.
    private static final String CLOSED_CURSOR_ROW = """
            INSERT INTO mycarlos_upload_request_closed_cursor (clinic_id,closed_through) VALUES (?,0)
            ON DUPLICATE KEY UPDATE clinic_id=VALUES(clinic_id)""";
    private static final String ADVANCE_CLOSED = """
            UPDATE mycarlos_upload_request_closed_cursor SET closed_through=?
            WHERE BINARY clinic_id=BINARY ? AND closed_through=?""";

    private final EntityManagerFactory factory;

    PortalUploadRequestDao(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    private <T> T owned(ReturningWork<T> work) {
        return Jdbc.owned(factory, work);
    }

    private static Row map(ResultSet rows) throws SQLException {
        long reAsks = rows.getLong("re_asks_request_id");
        Long reAsksId = rows.wasNull() ? null : reAsks;
        Row row = new Row(rows.getLong("id"), rows.getString("clinic_id"), rows.getString("request_ref"),
                rows.getInt("demographic_no"), rows.getString("recipient_id"), rows.getString("provider_no"),
                rows.getString("need"), rows.getString("why"), rows.getInt("max_files"), rows.getLong("max_bytes"),
                rows.getLong("created_at"), rows.getLong("expires_at"), rows.getString("signer_kid"),
                Jdbc.ascii(rows.getBytes("signed_request")), rows.getBytes("request_sha256"), rows.getString("state"),
                reAsksId, rows.getString("created_by_provider_no"), rows.getLong("state_changed_at"),
                rows.getLong("row_version"));
        Checks.positive(row.id());
        return row;
    }

    /** Stores a new request as {@code open}. */
    Row insert(Row row) {
        return owned(c -> {
            Checks.require(row.id() == 0 && OPEN.equals(row.state()) && row.rowVersion() == 0);
            try (var q = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
                q.setString(1, row.clinicId());
                q.setString(2, row.requestRef());
                q.setInt(3, row.demographicNo());
                q.setString(4, row.recipientId());
                q.setString(5, row.providerNo());
                q.setString(6, row.need());
                q.setString(7, row.why());
                q.setInt(8, row.maxFiles());
                q.setLong(9, row.maxBytes());
                q.setLong(10, row.createdAt());
                q.setLong(11, row.expiresAt());
                q.setString(12, row.signerKid());
                q.setBytes(13, row.signedRequest().getBytes(StandardCharsets.US_ASCII));
                q.setBytes(14, row.requestSha256());
                q.setString(15, row.state());
                if (row.reAsksRequestId() == null) {
                    q.setNull(16, Types.BIGINT);
                } else {
                    q.setLong(16, row.reAsksRequestId());
                }
                q.setString(17, row.createdByProviderNo());
                q.setLong(18, row.stateChangedAt());
                q.setLong(19, row.rowVersion());
                Jdbc.changed(q.executeUpdate());
                try (var keys = q.getGeneratedKeys()) {
                    Checks.require(keys.next());
                    long id = keys.getLong(1);
                    Checks.positive(id);
                    return row.withId(id);
                }
            }
        });
    }

    /**
     * A request by its reference alone, locked for a state change: for what arrives from the
     * portal naming a request. The caller must still check that the row's patient and recipient
     * are the ones the sending device is bound to; the reference by itself proves neither.
     */
    Optional<Row> findByRefForUpdate(String clinicId, String requestRef) {
        List<Row> found = list(FIND_BY_REF_FOR_UPDATE, q -> {
            q.setString(1, clinicId);
            q.setString(2, requestRef);
        });
        Checks.require(found.size() <= 1);
        // The column comparison ignores spaces at the end (MariaDB pads these collations), which the
        // BINARY form did not: "ref " would find the row of "ref". The row is taken only when it is
        // for exactly the clinic and reference asked for.
        return found.stream()
                .filter(row -> row.clinicId().equals(clinicId) && row.requestRef().equals(requestRef))
                .findFirst();
    }

    /**
     * A request by its row id in this clinic, locked for a state change: for a claimed message that
     * recorded which request it answered, when a later step (the virus scan) closes that request.
     */
    Optional<Row> findByIdForUpdate(String clinicId, long id) {
        Checks.positive(id);
        List<Row> found = list(FIND_BY_ID_FOR_UPDATE, q -> {
            q.setLong(1, id);
            q.setString(2, clinicId);
        });
        Checks.require(found.size() <= 1);
        return found.stream().findFirst();
    }

    /** One patient's request by its reference, locked for a state change. */
    Optional<Row> findForUpdate(String clinicId, int demographicNo, String requestRef) {
        List<Row> found = list(FIND_FOR_UPDATE, q -> {
            q.setString(1, clinicId);
            q.setInt(2, demographicNo);
            q.setString(3, requestRef);
        });
        Checks.require(found.size() <= 1);
        return found.stream().findFirst();
    }

    /**
     * One patient's requests that are open and not past their time, locked, so the caps hold when
     * two staff ask at once.
     */
    List<Row> openForPatientForUpdate(String clinicId, int demographicNo, long now) {
        return list(OPEN_FOR_UPDATE, q -> {
            q.setString(1, clinicId);
            q.setInt(2, demographicNo);
            q.setLong(3, now);
        });
    }

    /** One patient's latest requests, newest first. */
    List<Row> latestForPatient(String clinicId, int demographicNo, int limit) {
        Checks.require(limit >= 1 && limit <= 200);
        return list(LATEST, q -> {
            q.setString(1, clinicId);
            q.setInt(2, demographicNo);
            q.setInt(3, limit);
        });
    }

    // FindSecBugs SQL_INJECTION_JDBC: every caller passes one of this class's private static final
    // SQL constants; no request value reaches the SQL text, and every value is bound by the caller.
    @SuppressWarnings("java:S2077")
    @SuppressFBWarnings(value = "SQL_INJECTION_JDBC", justification = "private helper; every caller passes a private static final SQL constant and binds all values as JDBC parameters")
    private List<Row> list(String fixedStatement, Jdbc.Parameters parameters) {
        return owned(c -> {
            try (PreparedStatement q = c.prepareStatement(fixedStatement)) {
                parameters.bind(q);
                try (var rows = q.executeQuery()) {
                    List<Row> out = new ArrayList<>();
                    while (rows.next()) {
                        out.add(map(rows));
                    }
                    return out;
                }
            }
        });
    }

    /**
     * Moves an open request to another state.
     *
     * @return false when the row is no longer open at the version read, so nothing changed
     */
    boolean closeOpen(Row read, String state, long at) {
        Checks.require(!OPEN.equals(state));
        return owned(c -> {
            try (var q = c.prepareStatement(CLOSE_OPEN)) {
                q.setString(1, state);
                q.setLong(2, at);
                q.setLong(3, read.id());
                q.setLong(4, read.rowVersion());
                return q.executeUpdate() == 1;
            }
        });
    }

    /**
     * The portal's last closed-request number this clinic has recorded ({@code mycarlos_upload_request_closed_cursor}),
     * 0 before the first.
     */
    long closedThrough(String clinicId) {
        return owned(c -> {
            try (var q = c.prepareStatement(CLOSED_THROUGH)) {
                q.setString(1, clinicId);
                try (var rows = q.executeQuery()) {
                    long through = rows.next() ? rows.getLong(1) : 0;
                    Checks.require(through >= 0 && !rows.next());
                    return through;
                }
            }
        });
    }

    /**
     * Moves the cursor from {@code from} to {@code to}, locking the clinic's cursor row for the rest of the
     * caller's transaction.
     *
     * @return false when another run moved it first, so the caller must not apply its page
     */
    boolean advanceClosedThrough(String clinicId, long from, long to) {
        Checks.require(from >= 0 && to > from);
        return owned(c -> {
            try (var row = c.prepareStatement(CLOSED_CURSOR_ROW)) {
                row.setString(1, clinicId);
                row.executeUpdate();
            }
            try (var q = c.prepareStatement(ADVANCE_CLOSED)) {
                q.setLong(1, to);
                q.setString(2, clinicId);
                q.setLong(3, from);
                return q.executeUpdate() == 1;
            }
        });
    }
}
