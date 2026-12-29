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

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves links for the authorized slice shared by both passes of ChartNotesAjax. */
@Component
public class ChartNoteLinkLoader {
    private final CaseManagementNoteLinkDAO links;
    private final EmailManager emails;
    private final DocumentDao documents;

    public ChartNoteLinkLoader(CaseManagementNoteLinkDAO links, EmailManager emails,
                               @Qualifier("documentDao") DocumentDao documents) {
        this.links = links;
        this.emails = emails;
        this.documents = documents;
    }

    /**
     * Classify local notes, including group notes, without changing selection, order or editability.
     * A missing or unreadable email stays classified as email so it cannot fall through to ordinary text.
     *
     * @param login current viewer
     * @param page request-local displays after chart authorization and selection
     * @return verified document and email targets keyed by their originating display
     */
    public Map<NoteDisplay, Integer> load(LoggedInInfo login, List<NoteDisplay> page) {
        List<NoteDisplayLocal> local = page.stream().filter(NoteDisplayLocal.class::isInstance)
                .map(NoteDisplayLocal.class::cast).filter(note -> note.localNoteId() != null).toList();
        if (local.isEmpty()) {
            return Map.of();
        }
        var latest = links.getLastLinksByNote(local.stream().map(NoteDisplayLocal::localNoteId).toList());
        Set<Integer> emailIds = new HashSet<>();
        Set<Integer> documentNos = new HashSet<>();
        Map<NoteDisplay, Integer> targets = new HashMap<>();
        for (NoteDisplayLocal note : local) {
            CaseManagementNoteLink link = latest.get(note.localNoteId());
            note.setLatestLink(link);
            if (!note.isEmailNote() && !note.isDocument()) {
                continue;
            }
            Long target = link.getTableId();
            if (target == null || target <= 0 || target > Integer.MAX_VALUE) {
                continue;
            }
            if (note.isEmailNote()) {
                emailIds.add(target.intValue());
            } else {
                documentNos.add(target.intValue());
            }
            targets.put(note, target.intValue());
        }
        Set<Integer> readable = emailIds.isEmpty() ? Set.of() : emails.findReadableEmailLogIds(login, emailIds);
        Set<Integer> stored = documentNos.isEmpty() ? Set.of() : documents.findExistingDocumentNos(documentNos);
        targets.entrySet().removeIf(entry -> entry.getKey().isEmailNote()
                ? !readable.contains(entry.getValue()) : !stored.contains(entry.getValue()));
        return targets;
    }
}
