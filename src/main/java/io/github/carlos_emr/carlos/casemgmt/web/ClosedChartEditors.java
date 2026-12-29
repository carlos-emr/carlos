/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import org.springframework.web.util.WebUtils;

/**
 * Lets go of the editors that closed chart windows would leave in the session until logout.
 *
 * <p>Every chart window has its own editor form in the session. A window says when it closes, but that
 * message can be late or never come, and the form may be all that is left of text that was not saved.
 * An editor is therefore released only while it holds nothing unsaved, and only for the page it was
 * rendered for: a window that loads its chart again has a new editor under the same key.</p>
 *
 * @since 2026-12-24
 */
final class ClosedChartEditors {
    private static final String FORM_KEY = "caseManagementEntryForm";
    private static final long DEFAULT_IDLE_SECONDS = 7200;

    private ClosedChartEditors() { }

    /** Releases one window's editor, unless another page has taken its place or it holds unsaved work. */
    static void release(HttpSession session, String key, String pageId) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (pageId != null && session.getAttribute(key) instanceof CaseManagementEntryFormBean form // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session editor selected by authenticated chart context
                    && pageId.equals(form.getPageId()) && !form.holdsUnsavedWork()) {
                session.removeAttribute(key); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session editor selected by authenticated chart context
            }
        }
    }

    /**
     * Releases the editors of windows that never said they closed. An open window reports about once a
     * minute, so an editor nobody used for as long as an idle sign-in lasts has no window. Even so only
     * a new note that holds nothing of the provider's is let go.
     */
    static void releaseUnused(HttpSession session) {
        long idleSeconds = session.getMaxInactiveInterval() > 0 ? session.getMaxInactiveInterval() : DEFAULT_IDLE_SECONDS;
        long before = System.currentTimeMillis() - 1000 * idleSeconds;
        synchronized (WebUtils.getSessionMutex(session)) {
            for (String key : Collections.list(session.getAttributeNames())) {
                if (key.startsWith(FORM_KEY) && session.getAttribute(key) instanceof CaseManagementEntryFormBean form
                        && form.isUnusedNewNote(before)) {
                    session.removeAttribute(key);
                }
            }
        }
    }
}
