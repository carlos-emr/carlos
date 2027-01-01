/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.prescript.service;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the text of a prescription in the encounter: as a new version of a note, or as a new note.
 */
@Service
public class RxEncounterNoteService {

    /**
     * What is added.
     *
     * @param body plain text; a page encodes it when it shows the note
     * @param sign whether a new note is signed; a new version of a note never is
     */
    public record Text(String patient, String program, String body, boolean sign) { }

    private final CaseManagementManager charts;
    private final CaseManagementTmpSaveDao drafts;
    private final ProgramManager programs;

    public RxEncounterNoteService(CaseManagementManager charts,
            @Qualifier("caseManagementTmpSaveDao") CaseManagementTmpSaveDao drafts, ProgramManager programs) {
        this.charts = charts;
        this.drafts = drafts;
        this.programs = programs;
    }

    /**
     * Stores the note and removes the draft that it now contains, both or none. A newer draft, written while this one is
     * stored, stays: a revision save is already guarded by {@code saveNoteRevisionSimple}, while a new note must capture
     * the draft and fails if another request already captured or replaced it.
     *
     * @return the stored note
     * @throws RuntimeException one that {@code StaleNoteRevisionException.isConflict} recognises if somebody else has
     *         saved the note meanwhile, or captured or replaced the draft of a new note
     */
    @Transactional
    public CaseManagementNote append(RxEncounterNoteResolver.Target target, Text text, LoggedInInfo user) {
        CaseManagementNote source = target.note();
        String before = target.draft() != null ? target.draft().getNote() : null;
        CaseManagementNote saved;
        if (source != null) {
            saved = saveRevision(source, (target.draft() == null ? source.getNote() : before) + "\n" + text.body());
        } else {
            saved = saveNew(text, target.draft() == null ? dated(text.body()) : before + "\n" + text.body(), user);
        }
        if (target.draft() != null) {
            int removed = drafts.removeCaptured(target.draftId());
            // A revision save is already guarded by saveNoteRevisionSimple, and a newer autosave
            // may replace the draft while the revision is stored. A new note has no stored note
            // to guard against two concurrent captures of the same draft.
            if (removed == 0 && source == null) {
                throw new StaleNoteRevisionException();
            }
        }
        return saved;
    }

    private static String dated(String body) {
        return "[" + LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.getDefault())) + " .:Rx]\n\n"
                + body;
    }

    /** The manager refuses the version if the source is no longer the newest one, so the source itself stays as read. */
    private CaseManagementNote saveRevision(CaseManagementNote source, String text) {
        CaseManagementNote revision = source.copyForRevision();
        revision.setId(source.getId());
        revision.setNote(text);
        revision.setUpdate_date(new Date());
        revision.setRevision(String.valueOf(NumberUtils.toInt(source.getRevision()) + 1));
        revision.setHistory(text + "\n   ----------------History Record----------------   "
                + (StringUtils.isEmpty(source.getHistory()) ? source.getNote() : source.getHistory()));
        return Objects.requireNonNull(charts.saveNoteRevisionSimple(revision));
    }

    private CaseManagementNote saveNew(Text added, String text, LoggedInInfo user) {
        Date now = new Date();
        CaseManagementNote note = new CaseManagementNote();
        note.setObservation_date(now);
        note.setCreate_date(now);
        note.setUpdate_date(now);
        note.setDemographic_no(added.patient());
        note.setProvider(user.getLoggedInProvider());
        note.setProviderNo(user.getLoggedInProviderNo());
        note.setSigned(added.sign());
        note.setSigning_provider_no(added.sign() ? user.getLoggedInProviderNo() : "");
        note.setProgram_no(added.program());
        note.setReporter_caisi_role(role(user.getLoggedInProviderNo(), added.program()));
        note.setReporter_program_team("0");
        note.setNote(text);
        note.setHistory(text);
        note.setIncludeissue(false);
        note.setLocked(false);
        charts.saveNoteSimple(note);
        return note;
    }

    /** @return the role of the user in the program, 0 without a program or a role */
    private String role(String provider, String program) {
        if ("0".equals(program) || !NumberUtils.isDigits(program)) {
            return "0";
        }
        ProgramProvider member = programs.getProgramProvider(provider, program);
        return member == null || member.getRole() == null ? "0" : String.valueOf(member.getRole().getId());
    }
}
