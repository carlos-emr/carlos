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
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The rules by which a chart note's edit lock is taken, kept and given up (issues #3423, #6992).
 *
 * <p>What a clinician sees is unchanged from OSCAR 19: a note another provider is editing answers
 * "being edited by another user", a note the same provider has open in another window asks whether
 * to continue here, and a new note is never blocked. What changes is how long a lock is believed.
 * A lock is a lease on {@code casemgmt_note_lock.lock_acquired}: the open editor renews it about
 * once a minute, and so does each of its saves and draft saves. A lock nobody has renewed for
 * {@value #TIMEOUT_PROPERTY} minutes has no editor behind it (a closed laptop, a crashed browser,
 * a server that stopped without ending its sessions, a row left by an import) and goes to the next
 * person who opens the note, without a prompt. A row with no time at all counts as idle, and so
 * does one dated more than a lease ahead.</p>
 *
 * <p>Idle locks are never swept away. One is only ever handed over, to someone who asks for that
 * note, so a second server on the same database, or an editor whose window slept and woke with
 * nobody else wanting the note, is not disturbed.</p>
 *
 * <p>Idleness only matters when someone else asks for the note. The holder's own saves are checked
 * against the row's provider and session alone, so a holder who was never displaced saves normally
 * however long the editor sat untouched.</p>
 *
 * <p>A new note has no id, so every provider writing one holds a lock on note id 0 of the patient.
 * Those locks are looked up per provider: one provider's new note never answers for another's.</p>
 *
 * @since 2026-12-08
 */
public final class NoteLockLease {

    /** Minutes without a renewal after which a lock no longer blocks anyone. */
    public static final String TIMEOUT_PROPERTY = "casemgmt.note_lock_timeout_minutes";

    static final int DEFAULT_TIMEOUT_MINUTES = 5;

    /**
     * The open editor renews about once a minute and browsers hold a hidden window's timers back
     * to about that rate, so a shorter lease would expire under an editor that is still open.
     */
    static final int MIN_TIMEOUT_MINUTES = 2;

    static final int MAX_TIMEOUT_MINUTES = 24 * 60;

    /** A second renewal sooner than this would only add a database write. */
    static final long RENEWAL_INTERVAL_MILLIS = 30_000L;

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Per-patient lock stripes replacing global {@code static synchronized} on {@link #acquire},
     * so concurrent clinicians opening charts for unrelated patients never serialize behind each
     * other's database lock queries while same-patient/same-note acquisitions remain serialized.
     */
    private static final ReentrantLock[] ACQUIRE_STRIPES = createStripes(64);

    private static ReentrantLock[] createStripes(int count) {
        ReentrantLock[] stripes = new ReentrantLock[count];
        for (int i = 0; i < count; i++) {
            stripes[i] = new ReentrantLock();
        }
        return stripes;
    }

    private static ReentrantLock stripeFor(Integer demographicNo) {
        return ACQUIRE_STRIPES[Math.floorMod(Objects.hashCode(demographicNo), ACQUIRE_STRIPES.length)];
    }

    /**
     * Runs an operation while holding the per-patient acquisition stripe lock so database
     * transactions started inside {@code action} commit before the next waiter enters.
     *
     * @param demographicNo Integer patient demographic ID used to choose the stripe
     * @param action Supplier&lt;T&gt; work to execute under the stripe lock
     * @param <T> return type of {@code action}
     * @return T result returned by {@code action}
     * @since 2027-01-01
     */
    static <T> T withStripe(Integer demographicNo, Supplier<T> action) {
        ReentrantLock stripe = stripeFor(demographicNo);
        stripe.lock();
        try {
            return action.get();
        } finally {
            stripe.unlock();
        }
    }

    private NoteLockLease() {
    }

    /** The configured lease length in milliseconds. */
    public static long timeoutMillis() {
        CarlosProperties properties = CarlosProperties.getInstance();
        return parseTimeoutMillis(properties.hasProperty(TIMEOUT_PROPERTY) ? properties.getProperty(TIMEOUT_PROPERTY) : null);
    }

    /**
     * Reads a lease length in minutes. A missing or unreadable value is the default; a value
     * outside the supported range is brought to the nearest end of it.
     */
    static long parseTimeoutMillis(String configured) {
        int minutes = DEFAULT_TIMEOUT_MINUTES;
        if (configured != null && !configured.isBlank()) {
            try {
                minutes = Integer.parseInt(configured.trim());
            } catch (NumberFormatException unreadable) {
                logger.warn("{} is not a whole number of minutes; using {}", TIMEOUT_PROPERTY, DEFAULT_TIMEOUT_MINUTES);
            }
        }
        return Math.clamp(minutes, MIN_TIMEOUT_MINUTES, MAX_TIMEOUT_MINUTES) * 60_000L;
    }

    /**
     * Whether nobody has renewed this lock within the lease. A lock with no time is idle, and so
     * is one dated further ahead than a lease: no renewal wrote that time. It is what a clock set
     * back, or a row carried over from a server in another time zone, leaves behind, and it would
     * otherwise block for as long as the clocks differ.
     */
    static boolean isIdle(CasemgmtNoteLock lock, long now, long timeoutMillis) {
        Date renewed = lock.getLockAcquired();
        if (renewed == null) {
            return true;
        }
        long age = now - renewed.getTime();
        return age >= timeoutMillis || age < -timeoutMillis;
    }

    /**
     * Answers who holds the lock on a note, taking it for this editor when it is free.
     *
     * <p>The returned lock belongs to this provider and session unless one of its flags is set:
     * {@link CasemgmtNoteLock#isLocked()} when another provider is editing the note, and
     * {@link CasemgmtNoteLock#isLockedBySameUser()} when this provider already holds it (a holder
     * in another session is the "continue in this window?" case; callers compare the session).</p>
     *
     * @param noteId the note, or 0 for an unsaved new note
     * @param now the current time in epoch milliseconds
     * @param timeoutMillis the lease length, from {@link #timeoutMillis()}
     */
    static CasemgmtNoteLock acquire(CasemgmtNoteLockDao dao, Long noteId, Integer demographicNo,
                                    String providerNo, String ipAddress, String sessionId,
                                    long now, long timeoutMillis) {
        return withStripe(demographicNo, () -> acquireWithoutStripe(dao, noteId, demographicNo,
                providerNo, ipAddress, sessionId, now, timeoutMillis));
    }

    /**
     * Executes {@link #acquire} assuming the caller already holds the per-patient stripe lock
     * via {@link #withStripe(Integer, Supplier)}.
     *
     * @param dao CasemgmtNoteLockDao lock persistence DAO
     * @param noteId Long note ID, or 0 for an unsaved new note
     * @param demographicNo Integer patient demographic ID
     * @param providerNo String authenticated provider number
     * @param ipAddress String client IP address
     * @param sessionId String HTTP session ID
     * @param now long current time in epoch milliseconds
     * @param timeoutMillis long lease length from {@link #timeoutMillis()}
     * @return CasemgmtNoteLock resulting lock state
     * @since 2027-01-01
     */
    static CasemgmtNoteLock acquireWithoutStripe(CasemgmtNoteLockDao dao, Long noteId, Integer demographicNo,
                                                 String providerNo, String ipAddress, String sessionId,
                                                 long now, long timeoutMillis) {
        CasemgmtNoteLock held = find(dao, noteId, demographicNo, providerNo, sessionId, now, timeoutMillis);
        if (held != null && !heldBy(held, providerNo, sessionId) && isIdle(held, now, timeoutMillis)) {
            Date claimed = new Date(now);
            if (dao.claimIdle(held.getId(), held.getNoteId(), new Date(now - timeoutMillis), new Date(now + timeoutMillis),
                    providerNo, ipAddress, sessionId, claimed) > 0) {
                held.setProviderNo(providerNo);
                held.setIpAddress(ipAddress);
                held.setSessionId(sessionId);
                held.setLockAcquired(claimed);
                return held;
            }
            // Its holder renewed, moved or released it at this very moment. Look once more and
            // believe what is there now.
            held = find(dao, noteId, demographicNo, providerNo, sessionId, now, timeoutMillis);
        }
        if (held == null) {
            return create(dao, noteId, demographicNo, providerNo, ipAddress, sessionId, now);
        }
        if (heldBy(held, providerNo, sessionId)) {
            renew(dao, held, now);
            held.setLockedBySameUser(true);
        } else if (Objects.equals(held.getProviderNo(), providerNo)) {
            held.setLockedBySameUser(true);
        } else {
            held.setLocked(true);
        }
        return held;
    }

    /**
     * Answers whether a note opened only to be looked at is being edited, without taking or renewing its lock.
     *
     * @return another provider's live lock, flagged {@link CasemgmtNoteLock#isLocked()}, or the lock this
     *         session already holds; null when nothing keeps this provider from editing, or when only
     *         another window of the same provider does, which {@link #acquire} finds out once editing starts
     */
    static CasemgmtNoteLock look(CasemgmtNoteLockDao dao, Long noteId, Integer demographicNo, String providerNo,
                                 String sessionId, long now, long timeoutMillis) {
        CasemgmtNoteLock held = find(dao, noteId, demographicNo, providerNo, sessionId, now, timeoutMillis);
        if (held == null || heldBy(held, providerNo, sessionId)) return held;
        if (Objects.equals(held.getProviderNo(), providerNo) || isIdle(held, now, timeoutMillis)) return null;
        held.setLocked(true);
        return held;
    }

    /**
     * Returns whether a lock's acquisition timestamp is absent, in the future, or at least
     * {@link #RENEWAL_INTERVAL_MILLIS} old and therefore due for a renewal write.
     *
     * @param lock CasemgmtNoteLock lock row to inspect
     * @param now long current time in epoch milliseconds
     * @return boolean {@code true} when a renewal write is due
     * @since 2027-01-01
     */
    static boolean isRenewalDue(CasemgmtNoteLock lock, long now) {
        Date renewed = lock.getLockAcquired();
        return renewed == null || now - renewed.getTime() >= RENEWAL_INTERVAL_MILLIS || now < renewed.getTime();
    }

    /**
     * Records that the editor holding this lock is still open. Writes at most once every
     * {@link #RENEWAL_INTERVAL_MILLIS}.
     *
     * @return false only when the lock no longer belongs to its provider and session
     */
    static boolean renew(CasemgmtNoteLockDao dao, CasemgmtNoteLock lock, long now) {
        if (!isRenewalDue(lock, now)) {
            return true;
        }
        Date current = new Date(now);
        if (dao.renewForSession(lock.getId(), lock.getProviderNo(), lock.getSessionId(), current) == 0) {
            return false;
        }
        lock.setLockAcquired(current);
        return true;
    }

    private static boolean heldBy(CasemgmtNoteLock lock, String providerNo, String sessionId) {
        return Objects.equals(lock.getProviderNo(), providerNo) && Objects.equals(lock.getSessionId(), sessionId);
    }

    private static CasemgmtNoteLock find(CasemgmtNoteLockDao dao, Long noteId, Integer demographicNo,
                                         String providerNo, String sessionId, long now, long timeoutMillis) {
        return Long.valueOf(0L).equals(noteId)
                ? findNewNoteLock(dao, demographicNo, providerNo, sessionId, now, timeoutMillis)
                : dao.findByNoteDemo(demographicNo, noteId);
    }

    /**
     * This provider's new-note lock for a patient, as the given session meets it: the session's
     * own, else one another session still renews, else an idle one left behind. Null when the
     * provider holds none.
     */
    static CasemgmtNoteLock findNewNoteLock(CasemgmtNoteLockDao dao, Integer demographicNo, String providerNo,
                                            String sessionId, long now, long timeoutMillis) {
        List<CasemgmtNoteLock> held = dao.findNewNoteLocks(demographicNo, providerNo);
        CasemgmtNoteLock live = null;
        for (CasemgmtNoteLock lock : held) {
            if (Objects.equals(lock.getSessionId(), sessionId)) {
                return lock;
            }
            if (live == null && !isIdle(lock, now, timeoutMillis)) {
                live = lock;
            }
        }
        return live != null ? live : held.isEmpty() ? null : held.get(0);
    }

    private static CasemgmtNoteLock create(CasemgmtNoteLockDao dao, Long noteId, Integer demographicNo,
                                           String providerNo, String ipAddress, String sessionId, long now) {
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setDemographicNo(demographicNo);
        lock.setIpAddress(ipAddress);
        lock.setNoteId(noteId);
        lock.setProviderNo(providerNo);
        lock.setSessionId(sessionId);
        lock.setLockAcquired(new Date(now));
        dao.persist(lock);
        return lock;
    }
}
