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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;

/**
 * What a chart's Sign &amp; Save stored, as the {@link FormSubmissionGuard} remembers it for a repeated click.
 * It stays in the session until sign-out, so it holds a digest and nothing that was typed.
 *
 * @param noteId the stored note
 * @param editor the {@linkplain EncounterEditorDraft#named editor} that sent it, empty when the page named none
 * @param digest the {@linkplain #digest content} that was stored
 * @since 2026-12-25
 */
record ChartNoteSubmission(String noteId, String editor, String digest) {

    /**
     * Fields in which two clicks for the same note can differ: the request's own tokens, the draft that an
     * autosave stored in between, and what happens to the window. Bill stores the same note as Sign &amp; Save.
     */
    private static final Set<String> NOT_IN_THE_NOTE = Set.of(FormSubmissionGuard.PARAMETER, "CSRF-TOKEN",
            "encounterDraftId", "releaseEditor", "toBill");
    private static final ObjectMapper JSON = new ObjectMapper();

    static ChartNoteSubmission of(HttpServletRequest request, Long noteId) {
        return new ChartNoteSubmission(String.valueOf(noteId), editor(request), digest(request));
    }

    /** The text for {@link FormSubmissionGuard.Claim#saved}. */
    String result() {
        return noteId + ":" + editor + ":" + digest;
    }

    static ChartNoteSubmission parse(String result) {
        String[] parts = result.split(":", 3);
        return new ChartNoteSubmission(parts[0], parts[1], parts[2]);
    }

    boolean isFromEditorOf(HttpServletRequest request) {
        return editor.equals(editor(request));
    }

    boolean isRepeatedBy(HttpServletRequest request) {
        return digest.equals(digest(request));
    }

    private static String editor(HttpServletRequest request) {
        return StringUtils.defaultString(EncounterEditorDraft.named(request));
    }

    private static String digest(HttpServletRequest request) {
        Map<String, String[]> content = new TreeMap<>(request.getParameterMap());
        content.keySet().removeAll(NOT_IN_THE_NOTE);
        try {
            return DigestUtils.sha256Hex(JSON.writeValueAsBytes(content));
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("Posted text is always representable", impossible);
        }
    }
}
