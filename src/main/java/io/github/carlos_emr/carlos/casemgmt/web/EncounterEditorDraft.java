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

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.WebUtils;

/**
 * The draft one open chart editor stored last, remembered on the server.
 *
 * <p>The page learns the number of a stored draft only from the answer to its autosave. When that
 * answer is lost the page keeps naming the draft before it, or none, and the draft it did not hear of
 * would survive the signed note and fill the editor at the next visit. The page therefore also names
 * its editor, with a random value it was rendered with. A remembered number decides only which draft
 * is replaced or removed: the manager still checks that the draft belongs to the provider, the patient
 * and the note.</p>
 *
 * @since 2026-12-24
 */
final class EncounterEditorDraft implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final String CATEGORY = EncounterEditorDraft.class.getName();
    private static final Pattern EDITOR = Pattern.compile("[0-9A-Za-z-]{1,64}(?:\\.[0-9]{1,9})?");

    private int lastStored;

    private EncounterEditorDraft() { }

    /** This request's editor; one that is remembered nowhere when the request names no editor. */
    static EncounterEditorDraft of(HttpServletRequest request, String patient) {
        String editor = named(request);
        EncounterEditorDraft draft = new EncounterEditorDraft();
        if (editor == null) return draft;
        String key = CATEGORY + "." + ChartProgramContext.formKey(request, patient) + "." + editor;
        HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) instanceof EncounterEditorDraft known) draft = known; // nosemgrep: java.servlets.security.tainted-session-from-http-request-deepsemgrep.tainted-session-from-http-request-deepsemgrep -- editor token matches [0-9A-Za-z-] pattern and key is namespaced under CATEGORY
            // Also moves the editor in use to the end of the queue that is retired from the front.
            BoundedSessionAttributes.put(session, CATEGORY, key, draft);
        }
        return draft;
    }

    /** The name of this request's editor: its page, and the number of the editor on that page. Null when none is named. */
    static String named(HttpServletRequest request) {
        String[] editors = request.getParameterValues("encounterDraftEditor");
        return editors != null && editors.length == 1 && EDITOR.matcher(editors[0]).matches() ? editors[0] : null;
    }

    /** The page this request's editor was rendered on; its editors count up behind a dot. Null when none is named. */
    static String page(HttpServletRequest request) {
        String editor = named(request);
        return editor == null ? null : editor.split("\\.", 2)[0];
    }

    /**
     * The draft this editor opened or stored last, whichever is later.
     *
     * @param posted the {@code encounterDraftId} of the request
     * @return null when an older client did not send the field and nothing is remembered; 0 when the
     *         editor has no draft, which never identifies a draft to remove
     */
    synchronized Integer opened(String posted) {
        if (posted == null && lastStored == 0) return null;
        return Math.max(NumberUtils.toInt(posted, 0), lastStored);
    }

    /** Replaces this editor's draft. A second autosave of the same editor waits, and replaces the first one's. */
    synchronized Integer replace(String posted, UnaryOperator<Integer> store) {
        Integer stored = store.apply(opened(posted));
        // A measurement group stores the draft in its own transaction, which can still be undone.
        if (stored != null) afterCommit(() -> remember(stored));
        return stored;
    }

    private synchronized void remember(int stored) {
        lastStored = Math.max(lastStored, stored);
    }

    /** Runs the action now, or once the surrounding transaction has stored what it speaks of. */
    static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
