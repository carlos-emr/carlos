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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Finds the note of an encounter to which the text of a prescription is added. It only reads.
 */
@Service
public class RxEncounterNoteResolver {

    /**
     * Where the text goes.
     *
     * @param note  the note that gets a new version; {@code null} for a new note
     * @param draft unsaved text that the new version contains as well; {@code null} if there is none
     */
    public record Target(CaseManagementNote note, CaseManagementTmpSave draft) {

        public Integer draftId() {
            return draft == null ? null : draft.getId();
        }
    }

    private final CaseManagementManager charts;
    private final CaseManagementTmpSaveDao drafts;

    public RxEncounterNoteResolver(CaseManagementManager charts,
            @Qualifier("caseManagementTmpSaveDao") CaseManagementTmpSaveDao drafts) {
        this.charts = charts;
        this.drafts = drafts;
    }

    /**
     * @param shown what the open editor shows, {@code null} without an editor
     * @throws ResponseStatusException 409 if the draft or its note is not the one that was shown, or cannot be continued;
     *         403 if the note is not visible in the program
     */
    public Target resolve(LoggedInInfo user, String patient, String program,
            CaseManagementEntryFormBean.Selection shown) {
        String provider = user.getLoggedInProviderNo();
        CaseManagementTmpSave draft = shown == null ? newestDraft(provider, patient, program)
                : draftOfEditor(shown, provider, patient);
        if (draft == null) {
            CaseManagementNote note = shown == null ? charts.getLastSaved(program, patient, provider)
                    : storedNote(shown.note());
            // The last note can belong to somebody else, or be hidden or signed. A new note is written then.
            boolean usable = note != null && patient.equals(note.getDemographic_no()) && isOpenNoteOf(note, provider)
                    && isVisible(note, user, program);
            return new Target(usable ? note : null, null);
        }
        if (draft.getId() == null || draft.getId() <= 0) {
            throw changed();
        }
        boolean ofStoredNote = draft.getNoteId() != null && draft.getNoteId() > 0;
        return new Target(ofStoredNote ? noteOfDraft(draft, user, patient, program) : null, draft);
    }

    /**
     * Text that was typed for an older version of a note cannot be saved there any more. The chart keeps it for
     * copying, so the prescription goes where it goes without a draft.
     */
    private CaseManagementTmpSave newestDraft(String provider, String patient, String program) {
        CaseManagementTmpSave draft = charts.getTmpSave(provider, patient, program);
        return charts.getNewerRevision(draft) == null ? draft : null;
    }

    private CaseManagementTmpSave draftOfEditor(CaseManagementEntryFormBean.Selection shown, String provider,
            String patient) {
        if (shown.draftId() == null) {
            return null;
        }
        CaseManagementTmpSave draft = drafts.find(shown.draftId().intValue());
        if (draft == null || !provider.equals(draft.getProviderNo())
                || !Integer.valueOf(patient).equals(draft.getDemographicNo())
                || Objects.requireNonNullElse(draft.getNoteId(), 0) != numberOf(shown.note())) {
            throw changed();
        }
        return draft;
    }

    private CaseManagementNote noteOfDraft(CaseManagementTmpSave draft, LoggedInInfo user, String patient,
            String program) {
        CaseManagementNote note = charts.getNote(String.valueOf(draft.getNoteId()));
        // An old or forged draft of this patient can name a note of another record.
        if (note == null || !patient.equals(note.getDemographic_no())
                || !isOpenNoteOf(note, user.getLoggedInProviderNo())) {
            throw changed();
        }
        if (!isVisible(note, user, program)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        // A draft must not replace text that was saved after it. The editor lets the user compare both.
        if (note.getUpdate_date() == null || draft.getUpdateDate() == null
                || note.getUpdate_date().after(draft.getUpdateDate())) {
            throw changed();
        }
        return note;
    }

    private CaseManagementNote storedNote(CaseManagementNote shown) {
        long number = numberOf(shown);
        return number == 0 ? null : charts.getNote(Long.toString(number));
    }

    /** @return 0 for a note that is not stored */
    private static long numberOf(CaseManagementNote note) {
        return note == null ? 0 : Math.max(0L, Objects.requireNonNullElse(note.getId(), 0L));
    }

    /** A signed note is amended in the editor, not from here. */
    private static boolean isOpenNoteOf(CaseManagementNote note, String provider) {
        return provider.equals(note.getProviderNo()) && !note.isSigned() && !note.isLocked() && !note.isArchived();
    }

    /** Program 0 hides notes only in a clinic that separates its facilities. */
    private boolean isVisible(CaseManagementNote note, LoggedInInfo user, String program) {
        boolean filtered = !"0".equals(program) || CarlosProperties.getInstance().isFacilityFilteringEnabled();
        return !filtered
                || !charts.filterNotes(user, user.getLoggedInProviderNo(), List.of(note), program).isEmpty();
    }

    private static ResponseStatusException changed() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
