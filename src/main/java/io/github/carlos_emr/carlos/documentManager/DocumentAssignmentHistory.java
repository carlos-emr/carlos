/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.Date;
import java.util.Set;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records both sides of a document correction in the transaction that changes its patient routing. */
@Service
public class DocumentAssignmentHistory {
    private final CaseManagementManager notes;
    private final CaseManagementNoteLinkDAO links;
    private final ProgramManager2 programs;
    private final SecRoleDao roles;

    public DocumentAssignmentHistory(CaseManagementManager notes, CaseManagementNoteLinkDAO links,
                                     ProgramManager2 programs, SecRoleDao roles) {
        this.notes = notes;
        this.links = links;
        this.programs = programs;
        this.roles = roles;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(LoggedInInfo info, Document document, Set<Integer> formerPatients, int target, boolean newlyAssigned) {
        long documentId = document.getDocumentNo();
        String actor = info.getLoggedInProviderNo();
        ProgramProvider membership = programs.getCurrentProgramInDomain(info, actor);
        if (Boolean.TRUE.equals(document.isRestrictToProgram()) && document.getProgramId() != null && document.getProgramId() != -1) {
            membership = programs.getProgramDomain(info, actor).stream()
                    .filter(p -> p.getProgramId() != null && p.getProgramId().intValue() == document.getProgramId())
                    .findFirst().orElseThrow(() -> new SecurityException("Document program access is required"));
        }
        String program = membership == null || membership.getProgramId() == null ? "0" : membership.getProgramId().toString();
        String role = membership == null || membership.getRoleId() == null
                ? roles.findByName("doctor").getId().toString() : membership.getRoleId().toString();

        for (int former : formerPatients) {
            links.detachDocumentFromChart(documentId, Integer.toString(former));
            addNote(former, actor, program, role, "Filing correction: document #" + documentId + " was removed from this chart.");
        }
        if (newlyAssigned) {
            long noteId = addNote(target, actor, program, role, "Document #" + documentId + " was filed on this chart.");
            var link = new CaseManagementNoteLink(CaseManagementNoteLink.DOCUMENT, documentId, noteId);
            link.setOtherId(CaseManagementNoteLink.DOCUMENT_ASSIGNMENT);
            links.save(link);
        }
    }

    private long addNote(int patient, String actor, String program, String role, String text) {
        Date now = new Date();
        CaseManagementNote note = new CaseManagementNote();
        note.setUpdate_date(now);
        note.setObservation_date(now);
        note.setDemographic_no(Integer.toString(patient));
        note.setProviderNo(actor);
        note.setSigning_provider_no(actor);
        note.setSigned(true);
        note.setEncounter_type("");
        note.setBilling_code("");
        note.setProgram_no(program);
        note.setReporter_caisi_role(role);
        note.setReporter_program_team("0");
        note.setNote(text);
        note.setHistory(text);
        return notes.saveNoteSimpleReturnID(note);
    }
}
