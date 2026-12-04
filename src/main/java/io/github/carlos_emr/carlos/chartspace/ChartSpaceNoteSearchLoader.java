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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Searches a patient's encounter notes for ChartSpace (#4349). The notes are listed exactly as the
 * legacy eChart lists them ({@link NoteService#findNotes}, which applies the CAISI program and role
 * filter), all of them rather than one page, and a note matches when its text contains the query,
 * ignoring case. The legacy page's own view filters (providers, roles, issues) are a display choice
 * made in the notes frame, not a permission, and are not applied.
 *
 * <p>Two kinds of note never match: a locked note (its text is not offered to search at all) and an
 * email note when the provider may not read email, which the legacy page does not show either. The
 * query is never logged.</p>
 *
 * @since 2026-12-04
 */
@Service
public class ChartSpaceNoteSearchLoader {

    /** Shortest query searched: one letter matches nearly every note. */
    public static final int MIN_QUERY = 2;
    /** Longest query searched. */
    public static final int MAX_QUERY = 100;
    /** Most matches returned, newest first; the total says how many there are. */
    public static final int MAX_HITS = 50;
    // Characters of context kept before and after the first match in a snippet.
    private static final int BEFORE = 50;
    private static final int AFTER = 110;
    // As many notes as the legacy "Load all notes" asks for: every note the provider may see.
    private static final int ALL_NOTES = Integer.MAX_VALUE;

    private final NoteService noteService;
    private final EmailComposeManager emailComposeManager;

    public ChartSpaceNoteSearchLoader(NoteService noteService, EmailComposeManager emailComposeManager) {
        this.noteService = noteService;
        this.emailComposeManager = emailComposeManager;
    }

    /**
     * One matching note.
     *
     * @param anchor   the note's element id in the legacy notes frame without its "n" prefix (as
     *                 ChartNotesAjax.jsp builds it), or {@code null} when the note has none
     * @param date     the observation date, {@code yyyy-MM-dd}, or {@code ""}
     * @param provider the author's name, or {@code ""}
     * @param snippet  plain text around the first match, whitespace collapsed
     */
    public record Hit(String anchor, String date, String provider, String snippet) {
    }

    /**
     * @param total every matching note
     * @param hits  at most {@link #MAX_HITS} of them, newest first
     */
    public record Result(int total, List<Hit> hits) {
    }

    /** @return the query to search for, lower case, or empty when it is too short or too long */
    public static Optional<String> normalize(String raw) {
        String query = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
        return query.length() >= MIN_QUERY && query.length() <= MAX_QUERY ? Optional.of(query) : Optional.empty();
    }

    /**
     * @param loggedIn  the signed-in provider
     * @param patient   the patient's demographic number
     * @param userRole  the session's role names ({@code userrole}), as the legacy page passes them
     * @param userName  the session's user ({@code user})
     * @param programId the chart's program, or {@code null}
     * @param query     a query from {@link #normalize}
     * @return the matching notes
     */
    public Result search(LoggedInInfo loggedIn, int patient, String userRole, String userName, String programId,
                         String query) {
        NoteSelectionCriteria criteria = new NoteSelectionCriteria();
        criteria.setDemographicId(patient);
        criteria.setUserRole(userRole);
        criteria.setUserName(userName);
        criteria.setMaxResults(ALL_NOTES);
        if (programId != null && !programId.isBlank() && !"0".equals(programId)) {
            criteria.setProgramId(programId);
        }
        NoteSelectionResult found = noteService.findNotes(loggedIn, criteria);
        boolean mayReadEmail = emailComposeManager.hasEmailPrivilege(loggedIn, SecurityInfoManager.READ);

        List<NoteDisplay> matches = new ArrayList<>();
        for (NoteDisplay note : found.getNotes()) {
            if (note == null || note.isLocked() || (note.isEmailNote() && !mayReadEmail)) {
                continue;
            }
            String text = note.getNote();
            if (text != null && text.toLowerCase(Locale.ROOT).contains(query)) {
                matches.add(note);
            }
        }
        matches.sort(Comparator.comparing(NoteDisplay::getObservationDate,
                Comparator.nullsLast(Comparator.<Date>reverseOrder())));
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        List<Hit> hits = matches.stream().limit(MAX_HITS).map(note -> new Hit(anchor(note),
                note.getObservationDate() == null ? "" : day.format(note.getObservationDate()),
                note.getProviderName() == null ? "" : note.getProviderName(),
                snippet(note.getNote(), query))).toList();
        return new Result(matches.size(), hits);
    }

    /** The frame's element id for the note, as ChartNotesAjax.jsp builds {@code globalNoteId}. */
    static String anchor(NoteDisplay note) {
        Integer id = note.getNoteId();
        if (id == null) {
            return null;
        }
        if (note.isDocument()) {
            return "DOC" + id;
        }
        if (note.isEformData()) {
            return "EFORM" + id;
        }
        if (note.isInvoice()) {
            return "INV" + id;
        }
        return String.valueOf(id);
    }

    /** Plain text around the first match, with an ellipsis where the note goes on. */
    static String snippet(String text, String query) {
        String flat = text.replaceAll("\\s+", " ").strip();
        int at = flat.toLowerCase(Locale.ROOT).indexOf(query);
        if (at < 0) {
            at = 0; // the match spanned a line break that was collapsed
        }
        int from = Math.max(0, at - BEFORE);
        int to = Math.min(flat.length(), at + query.length() + AFTER);
        return (from > 0 ? "…" : "") + flat.substring(from, to) + (to < flat.length() ? "…" : "");
    }
}
