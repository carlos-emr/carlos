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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.Serializable;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.SerializationUtils;
import org.springframework.web.util.WebUtils;

/**
 * Holds each open BC bill under its own key while it moves from the bill form
 * ({@code billingBC.jsp}) through review ({@code billingCreated.jsp}) to the save (issue #4673).
 *
 * <p>The bill being built used to be one login-wide session attribute,
 * {@code billingSessionBean}. With two patients' bills open in two windows, the second bill
 * replaced the first, so reviewing or saving in the first window billed the second window's
 * patient and appointment with the first window's codes. Each bill is now staged under a random
 * key that its pages carry ({@code billKey}) and every step reads exactly that bill. A missing,
 * malformed or dropped key finds nothing, never another window's bill.</p>
 *
 * <p>The steps hand the bill to their JSP as the request attribute {@value #BEAN_ATTRIBUTE},
 * the name the pages have always looked up, together with the key as {@value #KEY_ATTRIBUTE}.
 * The session holds at most {@value #MAX_ENTRIES} bills; opening another drops the one that has
 * gone longest unused. Every step that finds a bill counts as use, and a saved bill is closed
 * ({@link #finish}), so the bills dropped are the ones left idle longest. A window whose bill was
 * dropped or saved is told its billing session expired. As in
 * {@code EmailAttachmentStaging}, the map in the session is replaced, never changed in place, and
 * every change happens under the session mutex.</p>
 *
 * <p>Each open bill also has a revision, advanced every time the bill is stored, and the review
 * page posts the revision it shows ({@value #REVISION_PARAMETER}): the revision of the very copy it
 * was handed, read with that copy under the session mutex, never the bill's revision when the page
 * renders, which another window's Continue may already have advanced. A save starts only through
 * {@link #beginSave}, which takes the bill for that one request (issue #7115): a second save of the
 * same bill is refused while the first runs, and a review rendered before the bill last changed
 * (another review of it, or one saved with "Another Bill") is refused rather than billing the
 * bill again.</p>
 *
 * <p>No request ever holds a staged bill object itself. Storing a bill stages a copy of it, and
 * {@link #resume} and {@link #beginSave} hand each request a copy of its own, so a step changes the
 * staged bill only by storing its copy again. A save therefore bills one fixed state of the bill:
 * a Continue in another window (a duplicated tab, or Back, edit and Continue) that changes the
 * same bill while it saves changes only that window's copy, instead of the header fields the save
 * is still reading line by line.</p>
 *
 * @since 2026-10-16
 */
public final class BcBillStaging {

    /** Form and query parameter carrying a bill's key. */
    public static final String KEY_PARAMETER = "billKey";

    /** Request attribute carrying the bill's key to its page (and through a forward). */
    public static final String KEY_ATTRIBUTE = "billKey";

    /** Request attribute under which the pages find the bill. */
    public static final String BEAN_ATTRIBUTE = "billingSessionBean";

    /** Form parameter carrying the revision of the bill a review page shows. */
    public static final String REVISION_PARAMETER = "billRevision";

    /** Request attribute carrying the revision of the bill handed to this request (see {@link #revision}). */
    private static final String REVISION_ATTRIBUTE = BcBillStaging.class.getName() + ".revision";

    /** Open bills per session; opening another drops the one unused longest. */
    public static final int MAX_ENTRIES = 8;

    private static final String ATTRIBUTE = BcBillStaging.class.getName() + ".bills";

    /** Each open bill's {@link SaveState}, by key; kept beside the bills so their map keeps its shape. */
    private static final String STATE_ATTRIBUTE = BcBillStaging.class.getName() + ".saveStates";

    private static final SaveState NEVER_STORED = new SaveState(0, false);

    /** A bill's revision, advanced each time it is stored, and whether a save of it is running. */
    private record SaveState(long revision, boolean saving) implements Serializable { }

    /** How {@link #beginSave} answered. */
    public enum SaveStart {
        /** The bill is this request's to save; end with {@link #endSave}. */
        STARTED,
        /** The request names no open bill: it was saved and closed, dropped, or never staged. */
        EXPIRED,
        /** Another request is saving this bill now. */
        BUSY,
        /** The review shows an older revision of the bill than the one open now. */
        STALE
    }

    /**
     * The answer of {@link #beginSave}.
     *
     * @param outcome whether the save may go ahead
     * @param bill for {@link SaveStart#STARTED}, the bill to save; otherwise null
     */
    public record SaveAttempt(SaveStart outcome, BillingSessionBean bill) { }

    /** 16 random bytes, URL-safe Base64 without padding. */
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{22}");

    private static final SecureRandom RANDOM = new SecureRandom();

    private BcBillStaging() {
    }

    /**
     * Stages a newly opened bill and hands it to this request's page.
     *
     * @return the new bill's key
     */
    public static String open(HttpServletRequest request, BillingSessionBean bill) {
        String key = newKey();
        long revision = store(request.getSession(), key, bill);
        publish(request, key, bill, revision);
        return key;
    }

    /**
     * Hands a bill to this request's page without staging it, for a request that only re-renders
     * part of an open bill form. The form reloads its patient bar and code table in place when the
     * provider, bill type or form changes; it keeps posting the key of the bill it opened with, so
     * staging each reload would only push that bill, and other windows' bills, out of the session.
     */
    public static void render(HttpServletRequest request, BillingSessionBean bill) {
        request.removeAttribute(KEY_ATTRIBUTE);
        request.removeAttribute(REVISION_ATTRIBUTE);
        request.setAttribute(BEAN_ATTRIBUTE, bill);
    }

    /**
     * The bill this request continues, named by its {@value #KEY_PARAMETER} parameter or, after a
     * forward, its {@value #KEY_ATTRIBUTE} request attribute. When found, it is also handed to
     * this request's page, and counts as in use: it becomes the last bill to be dropped.
     *
     * @return the bill, or null when the request names none that is still open
     */
    public static BillingSessionBean resume(HttpServletRequest request) {
        String key = request.getParameter(KEY_PARAMETER);
        if (key == null && request.getAttribute(KEY_ATTRIBUTE) instanceof String forwarded) {
            key = forwarded;
        }
        return resume(request, key);
    }

    /** Resume only the server-recorded draft, never a different bill supplied by a retry. */
    static BillingSessionBean resume(HttpServletRequest request, String key) {
        if (!isKey(key)) {
            return null;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        BillingSessionBean staged;
        long revision;
        synchronized (WebUtils.getSessionMutex(session)) {
            staged = bills(session).get(key);
            if (staged == null) {
                return null;
            }
            // Read with the bill, under the lock every store takes, so the two always belong together.
            revision = saveStates(session).getOrDefault(key, NEVER_STORED).revision();
        }
        BillingSessionBean bill = copyOf(staged);
        moveToNewest(session, key);
        publish(request, key, bill, revision);
        return bill;
    }

    /**
     * Stores {@code bill} again under the key this request carries, after a step changed it, so a
     * container that persists or replicates sessions sees the change. The page this request renders
     * then shows the revision this store gave the bill. Does nothing when the request carries no open
     * bill's key, or when its session has ended.
     */
    public static void save(HttpServletRequest request, BillingSessionBean bill) {
        storeStep(request, bill, false);
    }

    /**
     * Restages an "Another Bill" after commit only if Continue has not replaced the reviewed
     * revision. The check and store share the session mutex. A plain final save still calls finish.
     *
     * @return true if a newer draft was preserved
     */
    static boolean keepNewerDraftAfterSave(HttpServletRequest request, BillingSessionBean bill) {
        return storeStep(request, bill, true) == StoreResult.STALE;
    }

    private enum StoreResult { STORED, STALE, MISSING }

    /** Compare the editor with the copy read by Continue, then compare that copy under the store lock. */
    static boolean saveEditor(HttpServletRequest request, BillingSessionBean bill) {
        String posted = request.getParameter(REVISION_PARAMETER);
        // A key alone cannot establish which version the user saw. Reopen pre-deployment pages.
        return revision(request).equals(posted) && saveCurrent(request, bill);
    }

    /** A validation return must not overwrite edits made since Continue stored its copy either. */
    static boolean saveCurrent(HttpServletRequest request, BillingSessionBean bill) {
        return storeStep(request, bill, true) == StoreResult.STORED;
    }

    private static StoreResult storeStep(HttpServletRequest request, BillingSessionBean bill, boolean checkRevision) {
        Object key = request.getAttribute(KEY_ATTRIBUTE);
        HttpSession session = request.getSession(false);
        if (session == null || !(key instanceof String k) || !isKey(k)) {
            return StoreResult.MISSING;
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                // Looked up and stored under one lock, with the session's own key: a bill another
                // request dropped in the meantime stays dropped instead of coming back.
                String held = heldKey(bills(session), k);
                if (held != null) {
                    if (checkRevision && !Long.valueOf(saveStates(session).getOrDefault(held, NEVER_STORED).revision())
                            .equals(request.getAttribute(REVISION_ATTRIBUTE))) {
                        return StoreResult.STALE;
                    }
                    request.setAttribute(REVISION_ATTRIBUTE, store(session, held, bill));
                    return StoreResult.STORED;
                }
            }
        } catch (IllegalStateException invalidated) {
            // The session ended while this request ran (a logout in another tab), and its bills
            // with it. After an "Another Bill" save this runs once the bill is committed, so that
            // save must not be turned into an error page.
        }
        return StoreResult.MISSING;
    }

    /**
     * Closes the bill this request carries, once it is saved and finished with (issue #7115). A
     * repeat of the same review is answered by its {@code FormSubmissionGuard} token; anything else
     * that names the bill afterwards (Back to the bill form and Continue, a review rendered before the
     * save) finds no bill and is told the billing session expired, instead of billing it again. Does
     * nothing when the request carries no open bill's key, or when its session has ended.
     */
    public static void finish(HttpServletRequest request) {
        Object key = request.getAttribute(KEY_ATTRIBUTE);
        HttpSession session = request.getSession(false);
        if (session == null || !(key instanceof String k) || !isKey(k)) {
            return;
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                Map<String, BillingSessionBean> current = bills(session);
                String held = heldKey(current, k);
                if (held == null) {
                    return;
                }
                LinkedHashMap<String, BillingSessionBean> next = new LinkedHashMap<>(current);
                next.remove(held);
                session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
                keepSaveStatesOf(session, next);
            }
        } catch (IllegalStateException invalidated) {
            // The session ended after the bill was committed (a logout in another tab). Its bills
            // went with it, so nothing is left to close, and the saved bill must not be answered
            // with an error page that invites billing it again.
        }
    }

    /**
     * The revision of the bill handed to this request's page, for its review form to post back as
     * {@value #REVISION_PARAMETER}: the revision the bill had when this request was handed its copy,
     * or the one this request's own {@link #save} gave it. Never read from the session when the page
     * renders: another window's Continue may have stored a different version of the bill by then,
     * and a review that showed one version while posting the other's revision would bill the
     * version it did not show.
     *
     * @return the revision, or an empty string when the request was handed no open bill
     */
    public static String revision(HttpServletRequest request) {
        return request.getAttribute(REVISION_ATTRIBUTE) instanceof Long revision ? Long.toString(revision) : "";
    }

    /**
     * Takes the bill this request names for saving, so that no other request saves it until
     * {@link #endSave} (issue #7115). Two reviews of one bill carry different submission tokens, so
     * the token alone cannot stop both from billing it. On {@link SaveStart#STARTED} the bill is
     * also handed to this request's page, as {@link #resume} does.
     *
     * @param revision the revision the review page showed ({@value #REVISION_PARAMETER})
     * @return the bill to save, or why there is none
     */
    public static SaveAttempt beginSave(HttpServletRequest request, String revision) {
        String key = request.getParameter(KEY_PARAMETER);
        HttpSession session = request.getSession(false);
        if (session == null || !isKey(key)) {
            return new SaveAttempt(SaveStart.EXPIRED, null);
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            Map<String, BillingSessionBean> current = bills(session);
            String held = heldKey(current, key);
            if (held == null) {
                return new SaveAttempt(SaveStart.EXPIRED, null);
            }
            SaveState state = saveStates(session).getOrDefault(held, NEVER_STORED);
            if (state.saving()) {
                return new SaveAttempt(SaveStart.BUSY, null);
            }
            if (!Long.toString(state.revision()).equals(revision)) {
                return new SaveAttempt(SaveStart.STALE, null);
            }
            putSaveState(session, held, new SaveState(state.revision(), true));
            // The save's own copy: a step storing the bill while it runs cannot change what it bills.
            BillingSessionBean bill = copyOf(current.get(held));
            moveToNewest(session, held);
            publish(request, held, bill, state.revision());
            return new SaveAttempt(SaveStart.STARTED, bill);
        }
    }

    /**
     * Ends the save {@link #beginSave} started for this request, whatever its outcome, so the bill
     * can be saved again if it is still open. Call it in a {@code finally} block. Does nothing when
     * the bill was closed meanwhile.
     */
    public static void endSave(HttpServletRequest request) {
        Object key = request.getAttribute(KEY_ATTRIBUTE);
        HttpSession session = request.getSession(false);
        if (session == null || !(key instanceof String k) || !isKey(k)) {
            return;
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                String held = heldKey(bills(session), k);
                SaveState state = held == null ? null : saveStates(session).get(held);
                if (state != null && state.saving()) {
                    putSaveState(session, held, new SaveState(state.revision(), false));
                }
            }
        } catch (IllegalStateException invalidated) {
            // The session ended while the bill was saved (a logout in another tab); its bills went with it.
        }
    }

    /**
     * A deep copy of {@code bill}, so that the staged bill and the bill a request works on never
     * share an object (the bill and its lines are {@link Serializable}, as session attributes must be).
     */
    private static BillingSessionBean copyOf(BillingSessionBean bill) {
        return SerializationUtils.clone(bill);
    }

    /** @return whether {@code key} has the shape of a bill key; says nothing about what is open */
    public static boolean isKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    private static void publish(HttpServletRequest request, String key, BillingSessionBean bill, long revision) {
        request.setAttribute(KEY_ATTRIBUTE, key);
        request.setAttribute(BEAN_ATTRIBUTE, bill);
        request.setAttribute(REVISION_ATTRIBUTE, revision);
    }

    /**
     * Stages a copy of {@code bill} under {@code key}.
     *
     * @return the revision the stored copy has
     */
    private static long store(HttpSession session, String key, BillingSessionBean bill) {
        synchronized (WebUtils.getSessionMutex(session)) {
            LinkedHashMap<String, BillingSessionBean> next = new LinkedHashMap<>(bills(session));
            next.remove(key);
            next.put(key, copyOf(bill));
            Iterator<String> oldest = next.keySet().iterator();
            while (next.size() > MAX_ENTRIES) {
                oldest.next();
                oldest.remove();
            }
            session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
            // A new revision: a review rendered before this change can no longer save the bill.
            SaveState state = saveStates(session).getOrDefault(key, NEVER_STORED);
            long revision = state.revision() + 1;
            putSaveState(session, key, new SaveState(revision, state.saving()));
            keepSaveStatesOf(session, next);
            return revision;
        }
    }

    /** Moves the bill held under {@code key} to the end that is dropped last. */
    private static void moveToNewest(HttpSession session, String key) {
        synchronized (WebUtils.getSessionMutex(session)) {
            Map<String, BillingSessionBean> current = bills(session);
            String held = heldKey(current, key);
            String newest = null;
            for (String k : current.keySet()) {
                newest = k;
            }
            if (held == null || held.equals(newest)) {
                return;
            }
            LinkedHashMap<String, BillingSessionBean> next = new LinkedHashMap<>(current);
            BillingSessionBean bill = next.remove(held);
            next.put(held, bill);
            session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
        }
    }

    /**
     * The session's own copy of {@code key}, or null when no bill is held under it. The session
     * is rewritten with the key it issued, never with the request's copy, which only selects it.
     */
    private static String heldKey(Map<String, BillingSessionBean> bills, String key) {
        for (String held : bills.keySet()) {
            if (held.equals(key)) {
                return held;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, SaveState> saveStates(HttpSession session) {
        Object value = session.getAttribute(STATE_ATTRIBUTE);
        return value instanceof Map<?, ?> map ? (Map<String, SaveState>) map : Map.of();
    }

    private static void putSaveState(HttpSession session, String key, SaveState state) {
        LinkedHashMap<String, SaveState> next = new LinkedHashMap<>(saveStates(session));
        next.put(key, state);
        session.setAttribute(STATE_ATTRIBUTE, Collections.unmodifiableMap(next));
    }

    /** Forgets the save state of every bill no longer open. */
    private static void keepSaveStatesOf(HttpSession session, Map<String, BillingSessionBean> open) {
        Map<String, SaveState> current = saveStates(session);
        if (open.keySet().containsAll(current.keySet())) {
            return;
        }
        LinkedHashMap<String, SaveState> next = new LinkedHashMap<>(current);
        next.keySet().retainAll(open.keySet());
        session.setAttribute(STATE_ATTRIBUTE, Collections.unmodifiableMap(next));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, BillingSessionBean> bills(HttpSession session) {
        Object value = session.getAttribute(ATTRIBUTE);
        return value instanceof Map<?, ?> map ? (Map<String, BillingSessionBean>) map : Map.of();
    }

    private static String newKey() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
