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

import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Searches a patient's encounter notes for ChartSpace (#4349). The notes are listed exactly as the
 * legacy eChart lists them ({@link NoteService#findNotes}, which applies the CAISI program and role
 * filter), all of them rather than one page. A note matches when every word of the query appears
 * in it, in any order, ignoring case and punctuation ("tel progress" finds "Tel-Progress"); a word
 * may be the start or part of a longer one. Its text, author, editors, encounter type and issues are
 * searched. The legacy page's own view filters (providers, roles, issues) are a display choice made
 * in the notes frame, not a permission, and are not applied.
 *
 * <p>Typing runs one search per pause, so the searchable form of the notes is kept for
 * {@link #CACHE_SECONDS} seconds, per provider, patient, role names, program and email access, so
 * the same filters always decide what is kept. A note saved meanwhile is found once that passes, or
 * at once after {@link #forget}.</p>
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
    /** How long the searchable notes of one chart are kept for the next search. */
    public static final int CACHE_SECONDS = 30;
    /**
     * The most characters of notes kept at once, all charts together: each chart's notes are held
     * twice (their text and their searchable form), and a long-standing chart has thousands, so the
     * cache is bounded by size, not by count. 20 million characters is about 40 MB of patient text
     * on the heap at most, for 30 seconds.
     */
    static final long CACHE_CHARACTERS = 20_000_000L;
    // Anything that is not a letter or a digit separates words.
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final NoteService noteService;
    private final EmailComposeManager emailComposeManager;
    private final Cache<String, List<Searchable>> charts;

    @Autowired
    public ChartSpaceNoteSearchLoader(NoteService noteService, EmailComposeManager emailComposeManager) {
        this(noteService, emailComposeManager, Duration.ofSeconds(CACHE_SECONDS));
    }

    /** Test seam: {@code keep} replaces the cache lifetime. */
    ChartSpaceNoteSearchLoader(NoteService noteService, EmailComposeManager emailComposeManager, Duration keep) {
        this.noteService = noteService;
        this.emailComposeManager = emailComposeManager;
        this.charts = Caffeine.newBuilder().expireAfterWrite(keep)
                .maximumWeight(CACHE_CHARACTERS)
                .weigher((String key, List<Searchable> notes) -> weight(notes))
                .build();
    }

    /** A chart's weight in the cache: the characters it holds, at least one. */
    static int weight(List<Searchable> notes) {
        long characters = 1;
        for (Searchable note : notes) {
            characters += note.text().length() + (long) note.words().length();
        }
        return (int) Math.min(Integer.MAX_VALUE, characters);
    }

    /** One note the provider may search, already in searchable form. */
    private record Searchable(String anchor, Date date, String provider, String text, String words) {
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

    /** @return the query to search for, lower case, or empty when it is too short, too long or has no word */
    public static Optional<String> normalize(String raw) {
        String query = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
        return query.length() >= MIN_QUERY && query.length() <= MAX_QUERY && !words(query).isEmpty()
                ? Optional.of(query) : Optional.empty();
    }

    /** @return the query's words: lower case, split at anything that is not a letter or a digit */
    static List<String> words(String query) {
        return Arrays.stream(NOT_WORD.split(query.toLowerCase(Locale.ROOT))).filter(w -> !w.isEmpty()).distinct().toList();
    }

    /** Lower case, every run of non-word characters one space, padded so a word can be found whole. */
    static String searchable(String text) {
        return " " + NOT_WORD.matcher(text == null ? "" : text.toLowerCase(Locale.ROOT)).replaceAll(" ").strip() + " ";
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
        String program = programId != null && !programId.isBlank() && !"0".equals(programId) ? programId : null;
        boolean mayReadEmail = emailComposeManager.hasEmailPrivilege(loggedIn, SecurityInfoManager.READ);
        // Everything that decides which notes are offered is in the key.
        String key = String.join("|", String.valueOf(loggedIn.getLoggedInProviderNo()), String.valueOf(patient),
                String.valueOf(userRole), String.valueOf(userName), String.valueOf(program), String.valueOf(mayReadEmail));
        List<Searchable> notes = charts.get(key, k -> load(loggedIn, patient, userRole, userName, program, mayReadEmail));

        List<String> words = words(query);
        List<Searchable> matches = new ArrayList<>();
        for (Searchable note : notes) {
            if (words.stream().allMatch(note.words()::contains)) {
                matches.add(note);
            }
        }
        matches.sort(Comparator.comparing(Searchable::date, Comparator.nullsLast(Comparator.<Date>reverseOrder())));
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        List<Hit> hits = matches.stream().limit(MAX_HITS).map(note -> new Hit(note.anchor(),
                note.date() == null ? "" : day.format(note.date()), note.provider(),
                snippet(note.text(), words))).toList();
        return new Result(matches.size(), hits);
    }

    /**
     * Drops the searchable notes kept for a patient, so the next search sees a note just saved.
     *
     * @param patient the patient's demographic number
     */
    public void forget(int patient) {
        String marker = "|" + patient + "|";
        charts.asMap().keySet().removeIf(key -> key.contains(marker));
    }

    private List<Searchable> load(LoggedInInfo loggedIn, int patient, String userRole, String userName,
                                  String program, boolean mayReadEmail) {
        NoteSelectionCriteria criteria = new NoteSelectionCriteria();
        criteria.setDemographicId(patient);
        criteria.setUserRole(userRole);
        criteria.setUserName(userName);
        criteria.setMaxResults(ALL_NOTES);
        if (program != null) {
            criteria.setProgramId(program);
        }
        NoteSelectionResult found = noteService.findNotes(loggedIn, criteria);
        List<Searchable> notes = new ArrayList<>();
        for (NoteDisplay note : found.getNotes()) {
            if (note == null || note.isLocked() || (note.isEmailNote() && !mayReadEmail)) {
                continue;
            }
            // Shown without its formatting marks (NoteMarkdown): the snippet is plain text.
            String text = NoteMarkdown.toPlainText(note.getNote());
            String provider = note.getProviderName() == null ? "" : note.getProviderName();
            StringBuilder all = new StringBuilder(text).append('\n').append(provider);
            if (note.getEditorNames() != null) {
                note.getEditorNames().forEach(name -> all.append('\n').append(name));
            }
            if (note.getEncounterType() != null) {
                all.append('\n').append(note.getEncounterType());
            }
            if (note.getIssueDescriptions() != null) {
                note.getIssueDescriptions().forEach(issue -> all.append('\n').append(issue));
            }
            notes.add(new Searchable(anchor(note), note.getObservationDate(), provider, text, searchable(all.toString())));
        }
        return List.copyOf(notes);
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

    /** Plain text around the first word found, with an ellipsis where the note goes on. */
    static String snippet(String text, List<String> words) {
        String flat = text.replaceAll("\\s+", " ").strip();
        String lower = flat.toLowerCase(Locale.ROOT);
        int at = -1;
        int length = 0;
        for (String word : words) {
            int found = lower.indexOf(word);
            if (found >= 0 && (at < 0 || found < at)) {
                at = found;
                length = word.length();
            }
        }
        if (at < 0) {
            at = 0; // matched in the author, encounter type or an issue, not the text
        }
        int from = Math.max(0, at - BEFORE);
        int to = Math.min(flat.length(), at + length + AFTER);
        return (from > 0 ? "…" : "") + flat.substring(from, to) + (to < flat.length() ? "…" : "");
    }
}
