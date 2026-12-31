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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.Serializable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.util.WebUtils;

/**
 * Per-patient reprint workspace: the saved script a reprint loaded, and its script comment,
 * keyed by the patient's demographic number.
 * <p>
 * Reprint used to keep one session-wide {@code tmpBeanRX} bean, a session-wide {@code rePrint}
 * flag and a session-wide {@code comment}. With two patients' Rx windows open, a reprint in one
 * window put the other window into reprint mode too, and ViewScript2 / Preview2 / the fax header
 * then rendered the first patient's prescription under the second patient's chart (#3908). The
 * workspace replaces all three: a patient is "reprinting" exactly when an entry exists for that
 * patient, and readers look the entry up by the patient their own request resolved to, so one
 * patient's reprint can never be rendered for another.
 * <p>
 * Writers are {@code RxRePrescribeController.reprint} / {@code reprint2}; the save paths of
 * {@code RxSavePrescriptionController} and {@code RxViewScriptController} clear the patient's entry; readers
 * are {@code RxViewScriptController}, ViewScript2.jsp, Preview2.jsp and the fax header binding in
 * {@code FrmCustomedPDFServlet}.
 *
 * @since 2026-09-24
 */
public final class RxReprintWorkspace {

    /** Session attribute holding the per-patient map. Never read it directly; use this class. */
    static final String SESSION_ATTRIBUTE = "rxReprintByPatient";

    /** Saved reprints can be loaded again, so they retain a hard cap even when draft beans exceed it. */
    static final int MAX_REPRINTS = RxSessionBeanResolver.MAX_PATIENTS_PER_SESSION;

    /**
     * One patient's reprint: the script loaded for reprinting and its stored script comment.
     *
     * @param bean    the reprinted script's items, for the patient this entry is keyed by
     * @param comment the script's comment, or an empty string
     */
    public record Entry(RxSessionBean bean, String comment) implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    private RxReprintWorkspace() {
    }

    /** Name on the reprint annotation, independent of the original prescription's signature. */
    public static String reprintedBy(LoggedInInfo caller) {
        var actor = caller.getLoggedInProvider();
        return actor == null ? "" : (Objects.toString(actor.getFirstName(), "") + " "
                + Objects.toString(actor.getLastName(), "")).trim();
    }

    /**
     * Records a reprint for the patient {@code reprintBean} belongs to, replacing only that
     * patient's earlier reprint. The workspace follows the per-patient bean lifecycle: a reprint
     * whose patient the session no longer holds ({@link RxSessionBeanResolver#find}) is dropped,
     * and the map never holds more entries than {@link RxSessionBeanResolver#MAX_PATIENTS_PER_SESSION}
     * (oldest first), so reprinting for many patients cannot retain their scripts for the whole
     * session.
     *
     * @param session     the prescriber's session
     * @param reprintBean the reprinted script; its demographic number is the key
     * @param comment     the script comment, or {@code null}
     * @return the exact stored entry, for pinning the current render to this workspace
     */
    public static Entry store(HttpSession session, RxSessionBean reprintBean, String comment) {
        // Lookup, prune and put under the same session mutex, so a save that clears this patient's
        // reprint in another window cannot interleave between them and leave a stale entry behind.
        synchronized (WebUtils.getSessionMutex(session)) {
            Map<Integer, Entry> entries = map(session, true);
            entries.remove(reprintBean.getDemographicNo());
            pruneInactive(session);
            Iterator<Integer> oldestFirst = entries.keySet().iterator();
            while (entries.size() >= MAX_REPRINTS && oldestFirst.hasNext()) {
                oldestFirst.next();
                oldestFirst.remove();
            }
            Entry stored = new Entry(reprintBean, comment == null ? "" : comment);
            entries.put(reprintBean.getDemographicNo(), stored);
            return stored;
        }
    }

    /** Discards reprints as their patient beans are evicted, before reopening can revive them. */
    static void pruneInactive(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            map(session, false).entrySet().removeIf(entry -> RxSessionBeanResolver.find(session, entry.getKey()) == null);
        }
    }

    /**
     * The reprint pending for this patient, or {@code null} when the patient is not reprinting.
     *
     * @param session       the prescriber's session, may be {@code null}
     * @param demographicNo the patient the caller's request resolved to
     * @return the patient's reprint entry, or {@code null}
     */
    public static Entry find(HttpSession session, Integer demographicNo) {
        if (session == null || demographicNo == null) {
            return null;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            return map(session, false).get(demographicNo);
        }
    }

    /**
     * Whether this patient has a reprint pending.
     *
     * @param session       the prescriber's session, may be {@code null}
     * @param demographicNo the patient the caller's request resolved to
     * @return {@code true} only when a reprint was loaded for this same patient
     */
    public static boolean isReprinting(HttpSession session, Integer demographicNo) {
        return find(session, demographicNo) != null;
    }

    /**
     * Ends this patient's reprint mode, leaving other patients' reprints alone.
     *
     * @param session       the prescriber's session, may be {@code null}
     * @param demographicNo the patient whose reprint is finished
     */
    public static void clear(HttpSession session, Integer demographicNo) {
        if (session == null || demographicNo == null) {
            return;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            map(session, false).remove(demographicNo);
        }
    }

    private static final String REQUEST_ENTRY = RxReprintWorkspace.class.getName() + ".viewEntry";

    /** Pins the workspace chosen by the controller so concurrent reprints cannot change its render. */
    public static void pinForRequest(HttpServletRequest request, Entry entry) {
        request.setAttribute(REQUEST_ENTRY, entry == null ? Boolean.FALSE : entry);
    }

    /** Uses the controller's pinned workspace, or resolves it normally for a standalone view. */
    public static Entry findForRequest(HttpServletRequest request, HttpSession session, int demographicNo) {
        Object pinned = request.getAttribute(REQUEST_ENTRY);
        if (pinned instanceof Entry entry) {
            return entry.bean().getDemographicNo() == demographicNo ? entry : null;
        }
        return Boolean.FALSE.equals(pinned) ? null : find(session, demographicNo);
    }

    /** Clears the reprint seen before a save, preserving a newer reprint opened during that save. */
    public static void clearIfSame(HttpSession session, int demographicNo, Entry expected) {
        if (session == null || expected == null) {
            return;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            Map<Integer, Entry> entries = map(session, false);
            if (entries.get(demographicNo) == expected) {
                entries.remove(demographicNo);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, Entry> map(HttpSession session, boolean create) {
        // Two windows of one session can reprint at the same moment; every access runs under the
        // session mutex (the callers above), so neither request replaces the other's map.
        Object existing = session.getAttribute(SESSION_ATTRIBUTE);
        if (existing instanceof LinkedHashMap<?, ?> found) {
            return (Map<Integer, Entry>) found;
        }
        if (!create) {
            // Not stored: an empty view for readers, so callers never see null.
            return new LinkedHashMap<>();
        }
        LinkedHashMap<Integer, Entry> created = new LinkedHashMap<>();
        session.setAttribute(SESSION_ATTRIBUTE, created);
        return created;
    }
}
