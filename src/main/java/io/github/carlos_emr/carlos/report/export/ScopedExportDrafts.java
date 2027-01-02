/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.report.export;

import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;

/**
 * Bounded, token-keyed session store for clinical report and disease-registry export drafts.
 *
 * <p>Replaces login-wide mutable {@code HttpSession} attributes ({@code clinicalReportCSV},
 * {@code listview}) that allowed two open tabs in the same login to swap patient cohorts before
 * download and retained arbitrarily large PHI payloads in session heap until logout. Each report
 * run receives an unguessable 256-bit hex token bound to its owning session, signed-in provider,
 * and export {@link DraftKind}, so concurrent tabs download only the cohort they rendered.</p>
 *
 * <p>Memory bounds and lifecycle:</p>
 * <ul>
 *   <li>Every draft is subject to a per-draft byte ceiling (defaulting to
 *       {@code configured_report.max_csv_mb}). Oversized drafts are refused rather than retained.</li>
 *   <li>Each session keeps at most {@value #MAX_DRAFTS_PER_SESSION} drafts and at most
 *       {@value #MAX_DRAFTS_PER_SESSION} times the per-draft cap in aggregate, evicting oldest
 *       drafts first.</li>
 *   <li>All sessions together share a bounded fraction of the JVM maximum heap; past that cap,
 *       the oldest drafts across sessions are evicted.</li>
 *   <li>Drafts expire {@value #LIFETIME_MINUTES} minutes after creation and are swept on every
 *       store access as well as periodically via {@link #idleExpiryTask()} (wired on a 60-second
 *       schedule in {@code applicationContext.xml}).</li>
 *   <li>The session container is deliberately not {@link java.io.Serializable} and implements
 *       {@link HttpSessionBindingListener}, matching {@code ReportCsvDownloads} and CARLOS's
 *       single-node / sticky-session Tomcat deployment model so PHI payloads never serialize to
 *       session persistence stores on disk or over cluster replication channels and are released
 *       immediately when the session ends.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
public final class ScopedExportDrafts {

    /** Request/form parameter name carrying the opaque export draft token. */
    public static final String TOKEN_PARAMETER = "exportToken";
    /** Maximum number of concurrent export drafts kept per HTTP session. */
    public static final int MAX_DRAFTS_PER_SESSION = 5;
    /** Minutes an export draft remains downloadable before expiry. */
    public static final int LIFETIME_MINUTES = 30;
    /** Share of JVM maximum heap allocated to all sessions' export drafts together. */
    static final int HEAP_SHARE = 16;

    static final String SESSION_ATTRIBUTE = "carlos.report.scopedExportDrafts";
    private static final long LIFETIME_NANOS = TimeUnit.MINUTES.toNanos(LIFETIME_MINUTES);
    private static final long UNBOUNDED_HEAP_BUDGET = 128L * 1024 * 1024;
    private static final int TOKEN_BYTES = 32;
    private static final int TOKEN_LENGTH = 2 * TOKEN_BYTES;
    private static final long DRAFT_BASE_OVERHEAD_BYTES = 256L;
    private static final long DX_ROW_REFERENCE_BYTES = 8L;
    private static final long DX_ROW_OVERHEAD_BYTES = 160L;
    private static final long STRING_OBJECT_OVERHEAD_BYTES = 56L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Store PROCESS = new Store(heapBudget(Runtime.getRuntime().maxMemory()));

    /** Distinguishes draft consumers so a token from one report cannot be redeemed at another. */
    public enum DraftKind {
        CLINICAL_CSV,
        DX_REGISTRY
    }

    private ScopedExportDrafts() {
    }

    /**
     * Stores a clinical report CSV draft for the given session and provider.
     *
     * @param session HttpSession the authenticated session; null stores nothing
     * @param providerNo String the signed-in provider number; blank/null stores nothing
     * @param csv String the generated CSV text
     * @return Optional containing the opaque 64-hex token, or empty when refused (invalid input,
     *     oversized payload, or invalidated session)
     */
    public static Optional<String> putClinicalCsv(HttpSession session, String providerNo, String csv) {
        return putClinicalCsv(PROCESS, session, providerNo, csv, maxDraftBytes(), System.nanoTime());
    }

    /**
     * Retrieves a clinical report CSV draft by token for the owning session and provider.
     *
     * @param session HttpSession the requesting session
     * @param providerNo String the signed-in provider number
     * @param token String the opaque export token submitted with the download request
     * @return Optional containing the UTF-8 CSV string, or empty when absent, wrong kind/provider,
     *     or expired
     */
    public static Optional<String> getClinicalCsv(HttpSession session, String providerNo, String token) {
        return getClinicalCsv(session, providerNo, token, System.nanoTime());
    }

    /**
     * Stores an immutable snapshot of a Disease Registry query result for Excel export.
     *
     * @param session HttpSession the authenticated session
     * @param providerNo String the signed-in provider number
     * @param patients List of DxRegistedPTInfo rows rendered on screen
     * @return Optional containing the opaque 64-hex token, or empty when refused
     */
    public static Optional<String> putDxRegistry(HttpSession session, String providerNo, List<DxRegistedPTInfo> patients) {
        return putDxRegistry(PROCESS, session, providerNo, patients, maxDraftBytes(), System.nanoTime());
    }

    /**
     * Retrieves a Disease Registry export draft by token for the owning session and provider.
     *
     * @param session HttpSession the requesting session
     * @param providerNo String the signed-in provider number
     * @param token String the opaque export token submitted with the download request
     * @return Optional containing the immutable patient row snapshot, or empty when absent,
     *     wrong kind/provider, or expired
     */
    public static Optional<List<DxRegistedPTInfo>> getDxRegistry(HttpSession session, String providerNo, String token) {
        return getDxRegistry(session, providerNo, token, System.nanoTime());
    }

    /**
     * Checks whether a raw parameter has the syntactically valid 64-character lowercase hex token shape.
     *
     * @param token String the candidate token
     * @return boolean true when the token matches the 64-hex-digit format
     */
    public static boolean isValidTokenFormat(String token) {
        if (token == null || token.length() != TOKEN_LENGTH) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            char ch = token.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    /** Purges expired export drafts across all active sessions. */
    public static void purgeExpired() {
        PROCESS.purgeExpired(System.nanoTime());
    }

    /**
     * Returns a scheduled task runnable that sweeps expired export drafts even when no report
     * endpoint is actively receiving traffic.
     *
     * @return Runnable periodic expiry task for Spring's task scheduler
     */
    public static Runnable idleExpiryTask() {
        return ScopedExportDrafts::purgeExpired;
    }

    /**
     * Creates a bounded writer for clinical CSV report generation capped at the configured
     * per-draft byte limit so oversized reports stop buffering before exhausting JVM heap.
     *
     * @return BoundedCsvWriter bounded writer enforcing {@link #maxDraftBytes()}
     */
    public static BoundedCsvWriter newClinicalCsvWriter() {
        return new BoundedCsvWriter(maxDraftBytes());
    }

    /**
     * Streaming {@link Writer} enforcing a strict UTF-8 byte ceiling while a clinical report CSV
     * is assembled. Once exceeded, buffered characters are immediately released and subsequent
     * writes become no-ops so large reports cannot exhaust heap prior to draft rejection.
     */
    public static final class BoundedCsvWriter extends Writer {
        private final long maxBytes;
        private final StringBuilder buffer = new StringBuilder();
        private long byteCount;
        private boolean exceeded;
        /**
         * Whether the last character written was a high surrogate, counted (as {@link #utf8Length}
         * counts an unpaired one) as one byte. A low surrogate opening the next write completes the
         * pair, which encodes as four bytes, so the pair is never undercounted when a caller splits it.
         */
        private boolean pendingHighSurrogate;

        /**
         * Creates a bounded writer with the given UTF-8 byte ceiling.
         *
         * @param maxBytes long maximum UTF-8 bytes allowed before discarding buffered content
         */
        public BoundedCsvWriter(long maxBytes) {
            this.maxBytes = Math.max(0L, maxBytes);
        }

        @Override
        public void write(char[] cbuf, int off, int len) {
            if (exceeded || len <= 0) {
                return;
            }
            long added = 0L;
            int end = off + len;
            boolean trailingHighSurrogate = false;
            for (int i = off; i < end; i++) {
                char c = cbuf[i];
                trailingHighSurrogate = false;
                if (i == off && pendingHighSurrogate && Character.isLowSurrogate(c)) {
                    added += 3L; // the high half was already counted as one byte; the pair is four
                } else if (c < 0x80) {
                    added += 1L;
                } else if (c < 0x800) {
                    added += 2L;
                } else if (Character.isHighSurrogate(c) && i + 1 < end && Character.isLowSurrogate(cbuf[i + 1])) {
                    added += 4L;
                    i++;
                } else if (Character.isSurrogate(c)) {
                    added += 1L;
                    trailingHighSurrogate = Character.isHighSurrogate(c);
                } else {
                    added += 3L;
                }
                if (byteCount + added > maxBytes) {
                    exceeded = true;
                    buffer.setLength(0);
                    buffer.trimToSize();
                    return;
                }
            }
            byteCount += added;
            pendingHighSurrogate = trailingHighSurrogate;
            buffer.append(cbuf, off, len);
        }

        @Override
        public void flush() {
            // In-memory writer; nothing to flush.
        }

        @Override
        public void close() {
            // In-memory writer; buffer remains readable until GC.
        }

        /**
         * Returns whether writes exceeded the configured UTF-8 byte ceiling.
         *
         * @return boolean true when the payload was dropped for exceeding the byte limit
         */
        public boolean isExceeded() {
            return exceeded;
        }

        /**
         * Returns the buffered CSV content, or an empty string if the limit was exceeded.
         *
         * @return String buffered CSV content
         */
        @Override
        public String toString() {
            return exceeded ? "" : buffer.toString();
        }
    }

    static Optional<String> putClinicalCsv(Store store, HttpSession session, String providerNo,
                                           String csv, long maxBytes, long now) {
        if (session == null || providerNo == null || providerNo.isBlank() || csv == null || csv.isEmpty()) {
            return Optional.empty();
        }
        long byteLength = utf8Length(csv, maxBytes);
        if (byteLength < 0) {
            return Optional.empty();
        }
        byte[] payload = csv.getBytes(StandardCharsets.UTF_8);
        SessionDrafts holder = sessionDrafts(session, store);
        if (holder == null || holder.isClosed()) {
            return Optional.empty();
        }
        String token = newToken();
        long sessionBudget = Math.min(store.budget, (long) MAX_DRAFTS_PER_SESSION * maxBytes);
        Draft draft = new Draft(token, providerNo, DraftKind.CLINICAL_CSV, now, payload.length, payload, null);
        return store.add(holder, draft, sessionBudget, now) ? Optional.of(token) : Optional.empty();
    }

    static Optional<String> getClinicalCsv(HttpSession session, String providerNo, String token, long now) {
        Draft draft = lookup(session, providerNo, token, DraftKind.CLINICAL_CSV, now);
        if (draft == null || draft.csvUtf8 == null) {
            return Optional.empty();
        }
        return Optional.of(new String(draft.csvUtf8, StandardCharsets.UTF_8));
    }

    static Optional<String> putDxRegistry(Store store, HttpSession session, String providerNo,
                                          List<DxRegistedPTInfo> patients, long maxBytes, long now) {
        if (session == null || providerNo == null || providerNo.isBlank() || patients == null || patients.isEmpty()) {
            return Optional.empty();
        }
        int rowCount = patients.size();
        long limit = Math.min(store.budget, maxBytes);
        long minimumBytes = DRAFT_BASE_OVERHEAD_BYTES + rowCount * (DX_ROW_REFERENCE_BYTES + DX_ROW_OVERHEAD_BYTES);
        if (minimumBytes > limit) {
            return Optional.empty();
        }
        List<DxRegistedPTInfo> snapshot = new ArrayList<>(rowCount);
        long estimatedBytes = DRAFT_BASE_OVERHEAD_BYTES;
        for (DxRegistedPTInfo row : patients) {
            if (row == null) {
                return Optional.empty();
            }
            DxRegistedPTInfo copy = copyDxRow(row);
            long rowBytes = estimateDxRowBytes(copy);
            estimatedBytes += DX_ROW_REFERENCE_BYTES + rowBytes;
            if (estimatedBytes > limit) {
                return Optional.empty();
            }
            snapshot.add(copy);
        }
        SessionDrafts holder = sessionDrafts(session, store);
        if (holder == null || holder.isClosed()) {
            return Optional.empty();
        }
        String token = newToken();
        long sessionBudget = Math.min(store.budget, (long) MAX_DRAFTS_PER_SESSION * maxBytes);
        Draft draft = new Draft(token, providerNo, DraftKind.DX_REGISTRY, now, estimatedBytes,
                null, Collections.unmodifiableList(snapshot));
        return store.add(holder, draft, sessionBudget, now) ? Optional.of(token) : Optional.empty();
    }

    static Optional<List<DxRegistedPTInfo>> getDxRegistry(HttpSession session, String providerNo, String token, long now) {
        Draft draft = lookup(session, providerNo, token, DraftKind.DX_REGISTRY, now);
        if (draft == null || draft.dxRows == null) {
            return Optional.empty();
        }
        return Optional.of(draft.dxRows);
    }

    private static Draft lookup(HttpSession session, String providerNo, String token, DraftKind kind, long now) {
        if (session == null || providerNo == null || providerNo.isBlank() || !isValidTokenFormat(token)) {
            return null;
        }
        SessionDrafts holder = sessionDrafts(session, null);
        if (holder == null) {
            return null;
        }
        Draft draft = holder.store.get(holder, token, now);
        if (draft == null || draft.kind != kind || !providerNo.equals(draft.providerNo)) {
            return null;
        }
        return draft;
    }

    private static long maxDraftBytes() {
        int maxMb = ConfiguredReportQuery.Limit.CSV.configured();
        return (long) maxMb * 1024 * 1024;
    }

    static long heapBudget(long maxHeap) {
        return maxHeap == Long.MAX_VALUE || maxHeap <= 0 ? UNBOUNDED_HEAP_BUDGET : Math.max(1024L * 1024, maxHeap / HEAP_SHARE);
    }

    private static DxRegistedPTInfo copyDxRow(DxRegistedPTInfo src) {
        var copy = new DxRegistedPTInfo(
                src.getStrFirstName(),
                src.getStrLastName(),
                src.getStrSex(),
                src.getStrDOB(),
                src.getStrPhone(),
                src.getStrHIN(),
                src.getStrCodeSys(),
                src.getStrCode(),
                src.getStrStartDate(),
                src.getStrUpdateDate(),
                src.getStrStatus());
        copy.setDemographicNo(src.getDemographicNo());
        return copy;
    }

    private static long estimateDxRowBytes(DxRegistedPTInfo row) {
        long total = DX_ROW_OVERHEAD_BYTES;
        total += fieldBytes(row.getStrFirstName());
        total += fieldBytes(row.getStrLastName());
        total += fieldBytes(row.getStrSex());
        total += fieldBytes(row.getStrDOB());
        total += fieldBytes(row.getStrPhone());
        total += fieldBytes(row.getStrHIN());
        total += fieldBytes(row.getStrCodeSys());
        total += fieldBytes(row.getStrCode());
        total += fieldBytes(row.getStrStartDate());
        total += fieldBytes(row.getStrUpdateDate());
        total += fieldBytes(row.getStrStatus());
        return total;
    }

    private static long fieldBytes(String value) {
        return value == null ? 0L : STRING_OBJECT_OVERHEAD_BYTES + (long) value.length() * 2L;
    }

    static long utf8Length(String text, long limit) {
        if (text.length() > limit) {
            return -1;
        }
        long bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                bytes += 1;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                bytes += 4;
                i++;
            } else if (Character.isSurrogate(c)) {
                bytes += 1;
            } else {
                bytes += 3;
            }
            if (bytes > limit) {
                return -1;
            }
        }
        return bytes;
    }

    private static String newToken() {
        byte[] random = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(random);
        return HexFormat.of().formatHex(random);
    }

    @SuppressWarnings("java:S2441")
    private static SessionDrafts sessionDrafts(HttpSession session, Store store) {
        try {
            Object existing = session.getAttribute(SESSION_ATTRIBUTE);
            if (existing instanceof SessionDrafts drafts) {
                return drafts;
            }
            if (store == null) {
                return null;
            }
            synchronized (WebUtils.getSessionMutex(session)) {
                existing = session.getAttribute(SESSION_ATTRIBUTE);
                if (existing instanceof SessionDrafts drafts) {
                    return drafts;
                }
                SessionDrafts created = new SessionDrafts(store);
                // S2441: deliberately non-Serializable so PHI export drafts never persist to disk
                session.setAttribute(SESSION_ATTRIBUTE, created);
                return created;
            }
        } catch (IllegalStateException invalidated) {
            return store == null ? null : SessionDrafts.closed(store);
        }
    }

    private static final class Draft {
        private final String token;
        private final String providerNo;
        private final DraftKind kind;
        private final long keptAt;
        private final long bytes;
        private final byte[] csvUtf8;
        private final List<DxRegistedPTInfo> dxRows;
        private SessionDrafts owner;

        Draft(String token, String providerNo, DraftKind kind, long keptAt, long bytes,
              byte[] csvUtf8, List<DxRegistedPTInfo> dxRows) {
            this.token = token;
            this.providerNo = providerNo;
            this.kind = kind;
            this.keptAt = keptAt;
            this.bytes = bytes;
            this.csvUtf8 = csvUtf8;
            this.dxRows = dxRows;
        }
    }

    static final class Store {
        private final long budget;
        private final List<Draft> drafts = new ArrayList<>();
        private long bytes;

        Store(long budget) {
            this.budget = budget;
        }

        synchronized boolean add(SessionDrafts owner, Draft draft, long sessionBudget, long now) {
            dropExpired(now);
            if (owner.closed || draft.bytes > budget) {
                return false;
            }
            while (!owner.byToken.isEmpty()
                    && (owner.byToken.size() >= MAX_DRAFTS_PER_SESSION
                    || owner.bytes + draft.bytes > sessionBudget)) {
                drop(oldest(owner.byToken.values()));
            }
            while (!drafts.isEmpty() && bytes + draft.bytes > budget) {
                drop(oldest(drafts));
            }
            draft.owner = owner;
            owner.byToken.put(draft.token, draft);
            owner.bytes += draft.bytes;
            drafts.add(draft);
            bytes += draft.bytes;
            return true;
        }

        synchronized Draft get(SessionDrafts owner, String token, long now) {
            dropExpired(now);
            if (owner.closed) {
                return null;
            }
            return owner.byToken.get(token);
        }

        synchronized void purgeExpired(long now) {
            dropExpired(now);
        }

        synchronized void release(SessionDrafts owner) {
            owner.closed = true;
            for (Draft draft : new ArrayList<>(owner.byToken.values())) {
                drop(draft);
            }
        }

        synchronized long bytes() {
            return bytes;
        }

        private void dropExpired(long now) {
            for (Draft draft : new ArrayList<>(drafts)) {
                if (now - draft.keptAt >= LIFETIME_NANOS) {
                    drop(draft);
                }
            }
        }

        private void drop(Draft draft) {
            if (draft == null) {
                return;
            }
            drafts.remove(draft);
            bytes -= draft.bytes;
            SessionDrafts owner = draft.owner;
            if (owner != null && owner.byToken.remove(draft.token) != null) {
                owner.bytes -= draft.bytes;
            }
        }

        private static Draft oldest(Collection<Draft> candidates) {
            Draft oldest = null;
            for (Draft candidate : candidates) {
                if (oldest == null || candidate.keptAt - oldest.keptAt < 0) {
                    oldest = candidate;
                }
            }
            return oldest;
        }
    }

    private static final class SessionDrafts implements HttpSessionBindingListener {
        private final Store store;
        private final Map<String, Draft> byToken = new LinkedHashMap<>();
        private long bytes;
        private volatile boolean closed;

        SessionDrafts(Store store) {
            this.store = store;
        }

        static SessionDrafts closed(Store store) {
            SessionDrafts drafts = new SessionDrafts(store);
            drafts.closed = true;
            return drafts;
        }

        boolean isClosed() {
            return closed;
        }

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            store.release(this);
        }
    }
}
