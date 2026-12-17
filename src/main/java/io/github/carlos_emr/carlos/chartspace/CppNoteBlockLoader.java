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

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewAction;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A ChartSpace history box (#4349): the patient's notes filed under one CPP issue, such as Social
 * History or Risk Factors. One class serves all of them; {@link ChartSpaceCppBlocks} registers one
 * bean per issue.
 *
 * <p>It reads what the legacy box reads ({@code CaseManagementView?method=listNotes}): the active
 * notes linked to the issue (not archived, latest revision of each note), in the legacy order
 * (position, then newest observation date), filtered by the chart's CAISI program when there is
 * one. It makes the legacy box's check through the legacy code
 * ({@link ChartSpaceRoleChecks#canReadIssueNotes}): {@code _casemgmt.notes} read for the patient
 * with the optional {@code _<issue code>} override, and for four of the boxes a
 * {@code _newCasemgmt.*} read. ({@code _eChart} and {@code _demographic} reads are already checked
 * by the shared endpoint.) A box the user may not read answers {@link BlockStatus#NO_ACCESS}.</p>
 *
 * <p>Notes are read-only here. A row shows the note's first line, then any details the provider's
 * CPP preferences add; the whole note and those details are its tooltip.
 * Rows have no link, since the legacy box opens an inline editor rather than a page.</p>
 *
 * @since 2026-12-03
 */
public class CppNoteBlockLoader implements ChartSpaceBlockLoader {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** Longest tooltip, in characters: a whole note can be very long. */
    static final int MAX_HINT_LENGTH = 2000;

    private final String blockId;
    private final String issueCode;
    private final CaseManagementManager caseManagementManager;
    private final ChartSpaceRoleChecks roles;
    private final ChartSpaceCppPreferences preferences;

    /**
     * @param blockId               the block id in layouts and on the page
     * @param issueCode             the CPP issue code, such as {@code SocHistory}
     * @param caseManagementManager the notes
     * @param roles                 the legacy role-based checks
     */
    CppNoteBlockLoader(String blockId, String issueCode, CaseManagementManager caseManagementManager,
                       ChartSpaceRoleChecks roles) {
        this(blockId, issueCode, caseManagementManager, roles, ChartSpaceCppPreferences.LEGACY);
    }

    /** Test seam: {@code preferences} replaces the provider's stored CPP preferences. */
    CppNoteBlockLoader(String blockId, String issueCode, CaseManagementManager caseManagementManager,
                       ChartSpaceRoleChecks roles, ChartSpaceCppPreferences preferences) {
        this.blockId = blockId;
        this.issueCode = issueCode;
        this.caseManagementManager = caseManagementManager;
        this.roles = roles;
        this.preferences = preferences;
    }

    @Override
    public String blockId() {
        return blockId;
    }

    /** @return the CPP issue code the box lists */
    public String issueCode() {
        return issueCode;
    }

    @Override
    public boolean needsProgram() {
        return true;
    }

    /** Without the chart's program: the notes are not filtered by program. */
    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        return load(new ChartSpaceBlockContext(info, demographicNo));
    }

    @Override
    public RowBlockDto load(ChartSpaceBlockContext context) {
        LoggedInInfo info = context.loggedInInfo();
        String patient = String.valueOf(context.demographicNo());
        if (!roles.canReadIssueNotes(info, issueCode, context.demographicNo())) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        String providerNo = info.getLoggedInProviderNo();
        List<Issue> issues = caseManagementManager.getIssueInfoByCode(providerNo, new String[]{issueCode});
        if (issues == null || issues.isEmpty()) {
            return RowBlockDto.of(List.of());
        }
        String[] issueIds = issues.stream().map(issue -> String.valueOf(issue.getId())).toArray(String[]::new);
        List<CaseManagementNote> notes = caseManagementManager.getActiveNotes(info, patient, issueIds);
        String program = context.programId();
        // As the legacy box: no program (or "0") means no program filter.
        if (program != null && !program.isBlank() && !"0".equals(program)) {
            notes = caseManagementManager.filterNotes(info, providerNo, notes, program);
        }
        // As the legacy box: a provider whose CPP preferences are on sees the dates and details they
        // chose after each item (CaseManagementViewAction.getCppAdditionalData, read from the note's
        // extensions, which are only read then). Those details are optional: if they cannot be read,
        // the box still lists the notes, without details, rather than failing as a whole.
        List<CaseManagementNote> listed = notes == null ? List.of() : notes;
        List<String> details = details(listed, providerNo);
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (int i = 0; i < listed.size(); i++) {
            CaseManagementNote note = listed.get(i);
            // An empty note is skipped even when it has details: a row of details alone says nothing.
            String text = note.getNote() == null ? "" : note.getNote().strip();
            if (text.isEmpty()) {
                continue;
            }
            String extra = capDetails(details.get(i));
            // The details follow the first line, so a long or multi-line note still shows them.
            String hint = cap(text + extra);
            rows.add(new RowBlockDto.Row(firstLine(text) + extra, "", "", hint, "", List.of()));
        }
        return RowBlockDto.of(rows);
    }

    /**
     * The details the provider's CPP preferences add after each note, such as
     * {@code " (Start Date:2015-06-01 Resolution Date:2020-01-01)"}, in the notes' order; empty
     * strings when the preferences are off or cannot be read.
     */
    private List<String> details(List<CaseManagementNote> notes, String providerNo) {
        List<String> none = Collections.nCopies(notes.size(), "");
        if (notes.isEmpty()) {
            return none;
        }
        try {
            CppPreferencesUIBean prefs = preferences.enabledFor(providerNo);
            if (prefs == null) {
                return none;
            }
            List<String> details = new ArrayList<>(notes.size());
            for (CaseManagementNote note : notes) {
                details.add(note.getId() == null ? ""
                        : CaseManagementViewAction.getCppAdditionalData(note.getId(), "0;" + issueCode,
                                caseManagementManager.getExtByNote(note.getId()), prefs));
            }
            return details;
        } catch (RuntimeException failure) {
            // All or none: a box where only some notes show their dates would mislead. Logged by box
            // id and exception type only; the message could carry note text or identifiers.
            LOGGER.warn("ChartSpace box {}: CPP preference details could not be read; listing notes without them: {}",
                    LogSafe.sanitize(blockId), failure.getClass().getSimpleName());
            return none;
        }
    }

    /**
     * Longest preference details, in characters. They follow the row's first line, which has its own
     * cap, so a row's text stays short whatever the note. Dates come first in the details, before
     * free text such as a treatment or relationship, so a cut here keeps them.
     */
    static final int MAX_DETAILS_LENGTH = 300;

    /**
     * {@code details}, at most {@link #MAX_DETAILS_LENGTH} characters: a longer one is cut, never
     * between the two halves of a character, and closed with "…)" so it still reads as the
     * parenthesised details.
     */
    static String capDetails(String details) {
        if (details.length() <= MAX_DETAILS_LENGTH) {
            return details;
        }
        int keep = MAX_DETAILS_LENGTH - 2; // room for "…)"
        int cut = Character.isHighSurrogate(details.charAt(keep - 1)) ? keep - 1 : keep;
        return details.substring(0, cut) + "…)";
    }

    /** {@code text}, at most {@link #MAX_HINT_LENGTH} characters, with "…" when more follows. */
    private static String cap(String text) {
        if (text.length() <= MAX_HINT_LENGTH) {
            return text;
        }
        int cut = Character.isHighSurrogate(text.charAt(MAX_HINT_LENGTH - 1)) ? MAX_HINT_LENGTH - 1 : MAX_HINT_LENGTH;
        return text.substring(0, cut) + "…";
    }

    /** Longest row text, in characters: the box shows one line, and the whole note is the row's hint. */
    static final int MAX_ROW_LENGTH = 200;

    /** The note's first line, at most {@link #MAX_ROW_LENGTH} characters, with "…" when more follows. */
    static String firstLine(String text) {
        int end = text.indexOf('\n');
        String line = end < 0 ? text : text.substring(0, end).strip();
        boolean more = end >= 0;
        if (line.length() > MAX_ROW_LENGTH) {
            // Never cut between the two halves of a character outside the BMP.
            int cut = Character.isHighSurrogate(line.charAt(MAX_ROW_LENGTH - 1)) ? MAX_ROW_LENGTH - 1 : MAX_ROW_LENGTH;
            line = line.substring(0, cut).strip();
            more = true;
        }
        return more ? line + " …" : line;
    }
}
